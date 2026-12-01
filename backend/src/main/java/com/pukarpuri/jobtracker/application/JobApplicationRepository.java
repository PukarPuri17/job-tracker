package com.pukarpuri.jobtracker.application;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Every method takes the owner's id, so there is no way to query across users by accident. */
public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {

    List<JobApplication> findByUserId(Long userId, Sort sort);

    List<JobApplication> findByUserIdAndStatus(Long userId, ApplicationStatus status, Sort sort);

    Optional<JobApplication> findByIdAndUserId(Long id, Long userId);
}
