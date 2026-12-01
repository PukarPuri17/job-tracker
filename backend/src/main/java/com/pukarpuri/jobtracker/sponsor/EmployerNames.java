package com.pukarpuri.jobtracker.sponsor;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Builds the employer match key, using the same rules as the h1b-sponsor-pipeline SQL model,
 * so "Best Buy Co., Inc." typed here matches "BEST BUY CO., INC." in the government data.
 */
public final class EmployerNames {

    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^A-Z0-9 ]");
    private static final Pattern LEGAL_SUFFIXES = Pattern.compile(
            "\\b(INCORPORATED|INC|LLC|L L C|LLP|LTD|LIMITED|CORPORATION|CORP|CO|COMPANY|PLLC|PC|LP)\\b");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private EmployerNames() {
    }

    /** Upper-case, punctuation to spaces, legal suffixes removed, spaces collapsed. */
    public static String key(String name) {
        if (name == null) {
            return "";
        }
        String s = name.toUpperCase(Locale.ROOT);
        s = NON_ALPHANUMERIC.matcher(s).replaceAll(" ");
        s = LEGAL_SUFFIXES.matcher(s).replaceAll(" ");
        return SPACES.matcher(s).replaceAll(" ").trim();
    }
}
