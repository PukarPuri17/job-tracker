package com.pukarpuri.jobtracker.application;

import com.pukarpuri.jobtracker.match.MatchService;
import com.pukarpuri.jobtracker.sponsor.SponsorLookup;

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
        String description,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        SponsorInfo sponsor,
        MatchService.Match match   // null without a saved resume or a job description
) {

    /** H-1B sponsorship summary for the application's company. */
    public record SponsorInfo(
            SponsorLookup.MatchType matchType,
            String employerName,
            Integer totalFilings,
            Integer entryTechFilings,
            Integer medianEntryWage,
            String dataPeriod
    ) {
        static SponsorInfo from(SponsorLookup lookup) {
            var best = lookup.best();
            return best == null
                    ? new SponsorInfo(lookup.matchType(), null, null, null, null, lookup.dataPeriod())
                    : new SponsorInfo(lookup.matchType(), best.employerName(), best.totalFilings(),
                            best.entryTechFilings(), best.medianEntryWage(), lookup.dataPeriod());
        }
    }

    static ApplicationResponse from(JobApplication a, SponsorLookup lookup, MatchService.Match match) {
        return new ApplicationResponse(a.getId(), a.getCompany(), a.getRole(), a.getStatus(), a.getLocation(),
                a.getJobUrl(), a.getAppliedDate(), a.getNotes(), a.getDescription(),
                a.getCreatedAt(), a.getUpdatedAt(), SponsorInfo.from(lookup), match);
    }
}
