package com.pukarpuri.jobtracker.sponsor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    /** Exact matches for many keys in one query. */
    public Map<String, Sponsor> findByKeys(Collection<String> keys) {
        Map<String, Sponsor> found = new HashMap<>();
        if (keys.isEmpty()) {
            return found;
        }
        jdbc.query("SELECT * FROM h1b_sponsors WHERE employer_key = ANY(?)",
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("varchar", keys.toArray())),
                (ResultSet rs) -> {
                    Sponsor s = MAPPER.mapRow(rs, 0);
                    found.put(s.employerKey(), s);
                });
        return found;
    }

    /**
     * For each key, the employers whose name starts with it as whole words ("AMAZON" -> "AMAZON WEB SERVICES"),
     * largest first, all in one query. The prefix is a byte-wise range, key + ' ' up to key + '!' (the next byte
     * after a space), so the varchar_pattern_ops index serves it even as a parameterized query, which LIKE ? cannot.
     */
    public Map<String, List<Sponsor>> findByKeyPrefixes(Collection<String> keys, int limitEach) {
        Map<String, List<Sponsor>> found = new HashMap<>();
        if (keys.isEmpty()) {
            return found;
        }
        jdbc.query("""
                SELECT q.key AS query_key, s.*
                FROM unnest(?) AS q(key)
                CROSS JOIN LATERAL (
                    SELECT * FROM h1b_sponsors
                    WHERE employer_key ~>=~ (q.key || ' ') AND employer_key ~<~ (q.key || '!')
                    ORDER BY total_filings DESC, employer_key
                    LIMIT ?) s""",
                ps -> {
                    ps.setArray(1, ps.getConnection().createArrayOf("varchar", keys.toArray()));
                    ps.setInt(2, limitEach);
                },
                (ResultSet rs) -> {
                    found.computeIfAbsent(rs.getString("query_key"), k -> new ArrayList<>()).add(MAPPER.mapRow(rs, 0));
                });
        return found;
    }

    public long count() {
        Long n = jdbc.queryForObject("SELECT count(*) FROM h1b_sponsors", Long.class);
        return n == null ? 0 : n;
    }
}
