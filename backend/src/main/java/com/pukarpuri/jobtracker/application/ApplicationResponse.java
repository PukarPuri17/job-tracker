package com.pukarpuri.jobtracker.application;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** What the API returns. Keeps the JPA entity out of the HTTP contract. */
public record ApplicationResponse(
        Long id,
        String company,
        String role,
        ApplicationStatus status,
        String location,
        String jobUrl,
        LocalDate appliedDate,
        String notes,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    static ApplicationResponse from(JobApplication a) {
        return new ApplicationResponse(a.getId(), a.getCompany(), a.getRole(), a.getStatus(), a.getLocation(),
                a.getJobUrl(), a.getAppliedDate(), a.getNotes(), a.getCreatedAt(), a.getUpdatedAt());
    }
}
