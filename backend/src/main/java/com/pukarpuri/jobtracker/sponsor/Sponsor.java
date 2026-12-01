package com.pukarpuri.jobtracker.sponsor;

/** One employer's H-1B sponsorship record. */
public record Sponsor(
        String employerKey,
        String employerName,
        int totalFilings,
        int entryTechFilings,
        Integer medianEntryWage,
        String mainJobFamily
) {
}
