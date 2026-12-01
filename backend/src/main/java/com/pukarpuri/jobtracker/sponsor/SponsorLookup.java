package com.pukarpuri.jobtracker.sponsor;

import java.util.List;

/**
 * Result of looking up a company name.
 * EXACT: the normalized name matched one employer.
 * SIMILAR: no exact match, but employers whose names start with it (e.g. "Amazon" -> Amazon Web Services).
 * NONE: no filings found. That only means none in this data period, not that the company never sponsors.
 */
public record SponsorLookup(String query, MatchType matchType, List<Sponsor> matches, String dataPeriod) {

    public enum MatchType { EXACT, SIMILAR, NONE }

    public Sponsor best() {
        return matches.isEmpty() ? null : matches.getFirst();
    }
}
