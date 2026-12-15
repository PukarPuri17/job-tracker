package com.pukarpuri.jobtracker.sponsor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Imports the H-1B sponsor file (exported by the h1b-sponsor-pipeline project) into h1b_sponsors.
 *
 * - Idempotent: a file whose SHA-256 was already imported successfully is skipped, so restarts cost one query.
 * - All or nothing: every row is validated before anything is written; one bad row fails the run.
 * - Atomic swap: rows go to a staging table, then one transaction inserts new employers, updates changed ones and
 *   deletes ones no longer in the file. Readers see the old data until it commits, never a half-loaded table.
 * - Safe with two app instances starting together: a transaction-scoped advisory lock lets only one import run.
 * - Recorded: every run that does work is a row in import_runs with its counts and any error.
 *
 * It runs at startup, before the app takes traffic, because sponsor lookups give wrong answers on an empty table.
 */
@Component
public class SponsorImporter implements ApplicationRunner {

    static final String DATA_FILE = "sponsors/h1b_sponsors_fy2026q4.tsv";
    static final String HEADER =
            "employer_key\temployer_name\ttotal_filings\tentry_tech_filings\tmedian_entry_wage\tmain_job_family";
    private static final long LOCK_ID = 0x5350_4F4E_534FL;   // any constant shared by all instances
    private static final Logger log = LoggerFactory.getLogger(SponsorImporter.class);

    public enum Outcome { SUCCEEDED, SKIPPED_UNCHANGED, SKIPPED_LOCKED, FAILED }

    public record Result(Outcome outcome, int read, int inserted, int updated, int deleted, String error) { }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public SponsorImporter(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        Result r = importFile(new ClassPathResource(DATA_FILE));
        if (r.outcome() == Outcome.FAILED) {
            // Keep serving the previous data rather than refuse to start; the failure is in import_runs and the log.
            log.error("Sponsor import failed: {}", r.error());
        }
    }

    public Result importFile(Resource file) {
        String source = file.getDescription();
        byte[] bytes;
        try (InputStream in = file.getInputStream()) {
            bytes = in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + source, e);
        }
        String checksum = sha256(bytes);
        Integer done = jdbc.queryForObject(
                "SELECT count(*) FROM import_runs WHERE checksum = ? AND status = 'SUCCEEDED'", Integer.class, checksum);
        if (done != null && done > 0) {
            log.info("Sponsor file unchanged ({}), import skipped", checksum.substring(0, 12));
            return new Result(Outcome.SKIPPED_UNCHANGED, 0, 0, 0, 0, null);
        }

        long started = System.nanoTime();
        Long runId = jdbc.queryForObject("""
                INSERT INTO import_runs (source, checksum, status, started_at) VALUES (?, ?, 'RUNNING', ?)
                RETURNING id""", Long.class, source, checksum, Timestamp.valueOf(LocalDateTime.now()));
        Result result;
        try {
            List<Sponsor> rows = parse(bytes);
            result = tx.execute(status -> load(rows));
        } catch (RuntimeException e) {
            result = new Result(Outcome.FAILED, 0, 0, 0, 0, e.getMessage());
        }
        if (result.outcome() == Outcome.SKIPPED_LOCKED) {
            jdbc.update("DELETE FROM import_runs WHERE id = ?", runId);
            return result;
        }
        jdbc.update("""
                UPDATE import_runs SET status = ?, rows_read = ?, rows_inserted = ?, rows_updated = ?, rows_deleted = ?,
                    error = ?, finished_at = ? WHERE id = ?""",
                result.outcome() == Outcome.SUCCEEDED ? "SUCCEEDED" : "FAILED", result.read(), result.inserted(),
                result.updated(), result.deleted(), truncate(result.error()), Timestamp.valueOf(LocalDateTime.now()),
                runId);
        log.info("Sponsor import {}: {} rows read, {} inserted, {} updated, {} deleted in {} ms", result.outcome(),
                result.read(), result.inserted(), result.updated(), result.deleted(),
                (System.nanoTime() - started) / 1_000_000);
        return result;
    }

    /** Runs inside one transaction: stage, then apply the difference. */
    private Result load(List<Sponsor> rows) {
        Boolean locked = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class, LOCK_ID);
        if (!Boolean.TRUE.equals(locked)) {
            return new Result(Outcome.SKIPPED_LOCKED, 0, 0, 0, 0, null);
        }
        jdbc.execute("CREATE TEMP TABLE sponsor_staging (LIKE h1b_sponsors INCLUDING ALL) ON COMMIT DROP");
        jdbc.batchUpdate("""
                INSERT INTO sponsor_staging
                (employer_key, employer_name, total_filings, entry_tech_filings, median_entry_wage, main_job_family)
                VALUES (?, ?, ?, ?, ?, ?)""", rows, 1000, (ps, s) -> {
            ps.setString(1, s.employerKey());
            ps.setString(2, s.employerName());
            ps.setInt(3, s.totalFilings());
            ps.setInt(4, s.entryTechFilings());
            ps.setObject(5, s.medianEntryWage());
            ps.setString(6, s.mainJobFamily());
        });
        int deleted = jdbc.update("""
                DELETE FROM h1b_sponsors h WHERE NOT EXISTS
                    (SELECT 1 FROM sponsor_staging s WHERE s.employer_key = h.employer_key)""");
        // xmax = 0 marks a freshly inserted row; otherwise ON CONFLICT updated it. Unchanged rows are not touched.
        Map<String, Object> upsert = jdbc.queryForMap("""
                WITH changed AS (
                    INSERT INTO h1b_sponsors
                    SELECT * FROM sponsor_staging
                    ON CONFLICT (employer_key) DO UPDATE SET
                        employer_name = EXCLUDED.employer_name, total_filings = EXCLUDED.total_filings,
                        entry_tech_filings = EXCLUDED.entry_tech_filings, median_entry_wage = EXCLUDED.median_entry_wage,
                        main_job_family = EXCLUDED.main_job_family
                    WHERE (h1b_sponsors.employer_name, h1b_sponsors.total_filings, h1b_sponsors.entry_tech_filings,
                           h1b_sponsors.median_entry_wage, h1b_sponsors.main_job_family)
                        IS DISTINCT FROM
                          (EXCLUDED.employer_name, EXCLUDED.total_filings, EXCLUDED.entry_tech_filings,
                           EXCLUDED.median_entry_wage, EXCLUDED.main_job_family)
                    RETURNING (xmax = 0) AS inserted)
                SELECT count(*) FILTER (WHERE inserted) AS inserted, count(*) FILTER (WHERE NOT inserted) AS updated
                FROM changed""");
        return new Result(Outcome.SUCCEEDED, rows.size(), ((Number) upsert.get("inserted")).intValue(),
                ((Number) upsert.get("updated")).intValue(), deleted, null);
    }

    /** Validates the whole file first: header, column count, numbers, duplicate keys. Line numbers are 1-based. */
    static List<Sponsor> parse(byte[] bytes) {
        List<Sponsor> rows = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(bytes), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (!HEADER.equals(header)) {
                throw new IllegalArgumentException("line 1: unexpected header " + header);
            }
            String line;
            int n = 1;
            while ((line = reader.readLine()) != null) {
                n++;
                if (line.isBlank()) {
                    continue;
                }
                String[] f = line.split("\t", -1);
                if (f.length != 6) {
                    throw new IllegalArgumentException("line " + n + ": expected 6 columns, found " + f.length);
                }
                if (f[0].isBlank() || f[1].isBlank()) {
                    throw new IllegalArgumentException("line " + n + ": employer key and name are required");
                }
                if (!keys.add(f[0])) {
                    throw new IllegalArgumentException("line " + n + ": duplicate employer key " + f[0]);
                }
                try {
                    rows.add(new Sponsor(f[0], f[1], nonNegative(f[2]), nonNegative(f[3]),
                            f[4].isEmpty() ? null : nonNegative(f[4]), f[5].isEmpty() ? null : f[5]));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("line " + n + ": not a valid count or wage: " + e.getMessage());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("file has no rows");   // never wipe the table with an empty export
        }
        return rows;
    }

    private static int nonNegative(String s) {
        int v = Integer.parseInt(s);
        if (v < 0) {
            throw new NumberFormatException("negative value " + s);
        }
        return v;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 2000 ? s : s.substring(0, 2000);
    }
}
