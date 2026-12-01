package com.pukarpuri.jobtracker.sponsor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/** Read-only reference data, so plain JDBC is simpler than a JPA entity here. */
@Repository
public class SponsorRepository {

    private static final RowMapper<Sponsor> MAPPER = (rs, i) -> new Sponsor(
            rs.getString("employer_key"),
            rs.getString("employer_name"),
            rs.getInt("total_filings"),
            rs.getInt("entry_tech_filings"),
            (Integer) rs.getObject("median_entry_wage"),
            rs.getString("main_job_family"));

    private final JdbcTemplate jdbc;

    public SponsorRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Sponsor> findByKey(String key) {
        return jdbc.query("SELECT * FROM h1b_sponsors WHERE employer_key = ?", MAPPER, key).stream().findFirst();
    }

    /** Employers whose name starts with the given words, e.g. "AMAZON" -> "AMAZON WEB SERVICES". */
    public List<Sponsor> findByKeyPrefix(String key, int limit) {
        return jdbc.query("""
                SELECT * FROM h1b_sponsors
                WHERE employer_key LIKE ?
                ORDER BY total_filings DESC, employer_key
                LIMIT ?""", MAPPER, key + " %", limit);
    }

    public long count() {
        Long n = jdbc.queryForObject("SELECT count(*) FROM h1b_sponsors", Long.class);
        return n == null ? 0 : n;
    }

    public void insertAll(List<Sponsor> sponsors) {
        jdbc.batchUpdate("""
                INSERT INTO h1b_sponsors
                (employer_key, employer_name, total_filings, entry_tech_filings, median_entry_wage, main_job_family)
                VALUES (?, ?, ?, ?, ?, ?)""", sponsors, 1000, (ps, s) -> {
            ps.setString(1, s.employerKey());
            ps.setString(2, s.employerName());
            ps.setInt(3, s.totalFilings());
            ps.setInt(4, s.entryTechFilings());
            ps.setObject(5, s.medianEntryWage());
            ps.setString(6, s.mainJobFamily());
        });
    }
}
