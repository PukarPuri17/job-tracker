package com.pukarpuri.jobtracker.sponsor;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class EmployerNamesTest {

    // Expected keys match what the pipeline's SQL produced for the same names.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "BEST BUY CO., INC.         | BEST BUY",
            "Best Buy                   | BEST BUY",
            "Meta Platforms, Inc        | META PLATFORMS",
            "Meta Platforms, Inc.       | META PLATFORMS",
            "AMAZON.COM SERVICES LLC    | AMAZON COM SERVICES",
            "Deloitte Consulting LLP    | DELOITTE CONSULTING",
            "Acme L.L.C.                | ACME",
            "  3M   Company             | 3M",
            "Incorporated Data Systems  | DATA SYSTEMS",
    })
    void normalizesLikeThePipeline(String name, String expectedKey) {
        assertThat(EmployerNames.key(name)).isEqualTo(expectedKey);
    }

    @ParameterizedTest
    @CsvSource(value = {"''", "'   '", "'Inc.'"})
    void blankOrSuffixOnlyNamesGiveAnEmptyKey(String name) {
        assertThat(EmployerNames.key(name)).isEmpty();
    }
}
