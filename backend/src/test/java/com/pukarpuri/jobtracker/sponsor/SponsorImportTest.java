package com.pukarpuri.jobtracker.sponsor;

import com.pukarpuri.jobtracker.sponsor.SponsorImporter.Outcome;
import com.pukarpuri.jobtracker.sponsor.SponsorImporter.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class SponsorImportTest {

    @Autowired SponsorImporter importer;
    @Autowired SponsorRepository sponsors;
    @Autowired JdbcTemplate jdbc;

    private static ByteArrayResource tsv(String... rows) {
        String body = SponsorImporter.HEADER + "\n" + String.join("\n", rows) + "\n";
        return new ByteArrayResource(body.getBytes(StandardCharsets.UTF_8), "test file");
    }

    /** Other test classes share this database and expect the real data, so put it back. */
    @AfterEach
    void restoreRealData() {
        jdbc.update("DELETE FROM import_runs");
        assertThat(importer.importFile(new ClassPathResource(SponsorImporter.DATA_FILE)).outcome())
                .isEqualTo(Outcome.SUCCEEDED);
    }

    @Test
    void anUnchangedFileIsSkipped() {
        assertThat(importer.importFile(new ClassPathResource(SponsorImporter.DATA_FILE)).outcome())
                .isEqualTo(Outcome.SKIPPED_UNCHANGED);   // already imported at startup
    }

    @Test
    void appliesOnlyTheDifferenceAndRecordsTheRun() {
        importer.importFile(tsv("ACME\tAcme Inc\t10\t2\t90000\tSoftware developer",
                "GLOBEX\tGlobex LLC\t5\t0\t\t"));
        assertThat(sponsors.count()).isEqualTo(2);

        Result r = importer.importFile(tsv(
                "ACME\tAcme Inc\t12\t3\t95000\tSoftware developer",   // changed
                "INITECH\tInitech\t1\t1\t80000\tData analyst"));       // new; GLOBEX removed
        assertThat(r).isEqualTo(new Result(Outcome.SUCCEEDED, 2, 1, 1, 1, null));
        assertThat(sponsors.findByKeys(List.of("ACME")).get("ACME").totalFilings()).isEqualTo(12);

        Result same = importer.importFile(tsv(
                "ACME\tAcme Inc\t12\t3\t95000\tSoftware developer",
                "INITECH\tInitech\t1\t1\t80000\tData analyst",
                ""));                                                  // different bytes, same content
        assertThat(same).isEqualTo(new Result(Outcome.SUCCEEDED, 2, 0, 0, 0, null));   // nothing rewritten

        Map<String, Object> run = jdbc.queryForMap(
                "SELECT * FROM import_runs WHERE rows_inserted = 1 AND rows_updated = 1 AND rows_deleted = 1");
        assertThat(run.get("status")).isEqualTo("SUCCEEDED");
        assertThat(run.get("finished_at")).isNotNull();
    }

    @Test
    void aBadFileChangesNothingAndIsRecordedAsFailed() {
        long before = sponsors.count();
        Result r = importer.importFile(tsv(
                "ACME\tAcme Inc\t10\t2\t90000\tSoftware developer",
                "GLOBEX\tGlobex LLC\tmany\t0\t\t"));
        assertThat(r.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(r.error()).startsWith("line 3: not a valid count");
        assertThat(sponsors.count()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT error FROM import_runs WHERE status = 'FAILED'", String.class))
                .startsWith("line 3");
    }

    @Test
    void rejectsFilesThatWouldDamageTheData() {
        assertThat(importer.importFile(tsv()).error()).isEqualTo("file has no rows");
        assertThat(importer.importFile(tsv("A\tA\t1\t0\t\t", "A\tA again\t2\t0\t\t")).error())
                .isEqualTo("line 3: duplicate employer key A");
        assertThat(importer.importFile(tsv("A\tA\t-1\t0\t\t")).error()).contains("negative");
        assertThat(importer.importFile(new ByteArrayResource("key\tname\n".getBytes(StandardCharsets.UTF_8)))
                .error()).startsWith("line 1: unexpected header");
        assertThat(sponsors.count()).isGreaterThan(20_000);
    }
}
