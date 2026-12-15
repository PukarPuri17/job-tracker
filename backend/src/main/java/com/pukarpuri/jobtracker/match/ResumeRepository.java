package com.pukarpuri.jobtracker.match;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Optional;

/** One resume per user, with its embedding. */
@Repository
public class ResumeRepository {

    public record Resume(String content, float[] embedding, LocalDateTime updatedAt) {
    }

    private final JdbcTemplate jdbc;

    public ResumeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Resume> find(long userId) {
        return jdbc.query("SELECT content, embedding, updated_at FROM resumes WHERE user_id = ?",
                (rs, i) -> new Resume(rs.getString(1), toFloats(rs.getArray(2)), rs.getTimestamp(3).toLocalDateTime()),
                userId).stream().findFirst();
    }

    public void save(long userId, String content, float[] embedding, LocalDateTime updatedAt) {
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    INSERT INTO resumes (user_id, content, embedding, updated_at) VALUES (?, ?, ?, ?)
                    ON CONFLICT (user_id) DO UPDATE
                    SET content = EXCLUDED.content, embedding = EXCLUDED.embedding, updated_at = EXCLUDED.updated_at""");
            ps.setLong(1, userId);
            ps.setString(2, content);
            ps.setArray(3, con.createArrayOf("real", toBoxed(embedding)));
            ps.setTimestamp(4, Timestamp.valueOf(updatedAt));
            return ps;
        });
    }

    public void delete(long userId) {
        jdbc.update("DELETE FROM resumes WHERE user_id = ?", userId);
    }

    private static float[] toFloats(Array array) throws java.sql.SQLException {
        Float[] boxed = (Float[]) array.getArray();
        float[] values = new float[boxed.length];
        for (int i = 0; i < boxed.length; i++) values[i] = boxed[i];
        return values;
    }

    private static Float[] toBoxed(float[] values) {
        Float[] boxed = new Float[values.length];
        for (int i = 0; i < values.length; i++) boxed[i] = values[i];
        return boxed;
    }
}
