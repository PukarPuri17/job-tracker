package com.pukarpuri.jobtracker.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** What a client sends to create or update an application. Validated before it reaches the service. */
public record ApplicationRequest(
        @NotBlank @Size(max = 200) String company,
        @NotBlank @Size(max = 200) String role,
        @NotNull ApplicationStatus status,
        @Size(max = 200) String location,
        @Size(max = 1000) @Pattern(regexp = "^(https?://.*)?$", message = "must start with http:// or https://") String jobUrl,
        @PastOrPresent LocalDate appliedDate,
        @Size(max = 4000) String notes,
        @Size(max = 20000) String description
) {
}
