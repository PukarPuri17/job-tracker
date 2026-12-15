package com.pukarpuri.jobtracker.application;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Every method takes the owner's id, so there is no way to query across users by accident. */
public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {

    List<JobApplication> findByUserId(Long userId, Sort sort);

    List<JobApplication> findByUserIdAndStatus(Long userId, ApplicationStatus status, Sort sort);

    Optional<JobApplication> findByIdAndUserId(Long id, Long userId);

    /**
     * Full-text search within one user's applications, best match first. websearch_to_tsquery accepts what people
     * type ("data analyst" -intern, quoted phrases) and never throws on odd input, unlike to_tsquery.
     */
    @Query(value = """
            SELECT * FROM job_applications
            WHERE user_id = :userId AND search_vector @@ websearch_to_tsquery('english', :q)
            ORDER BY ts_rank(search_vector, websearch_to_tsquery('english', :q)) DESC, created_at DESC, id DESC
            LIMIT 50""", nativeQuery = true)
    List<JobApplication> search(@Param("userId") Long userId, @Param("q") String query);
}
