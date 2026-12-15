package com.pukarpuri.jobtracker.sponsor;

import com.pukarpuri.jobtracker.application.JobApplicationRepository;
import com.pukarpuri.jobtracker.TestUsers;
import com.pukarpuri.jobtracker.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Uses the real bundled FY2026 Q4 sponsor file, loaded at startup. */
@SpringBootTest
class SponsorApiTest {

    @Autowired WebApplicationContext context;
    @Autowired SponsorRepository sponsors;
    @Autowired JobApplicationRepository applications;
    @Autowired UserRepository users;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        applications.deleteAll();
        users.deleteAll();
        mvc = TestUsers.mvcAs(context, TestUsers.create(users, "pukar@example.com"));
    }

    @Test
    void loaderImportsEveryRowOfTheBundledFile() throws Exception {
        assertThat(sponsors.count()).isEqualTo(SponsorImporter.parse(new ClassPathResource(SponsorImporter.DATA_FILE).getContentAsByteArray()).size()).isGreaterThan(20_000);
    }

    @Test
    void exactMatchIgnoresCaseAndPunctuation() throws Exception {
        mvc.perform(get("/api/sponsors/lookup").param("company", "meta platforms, inc."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchType").value("EXACT"))
                .andExpect(jsonPath("$.matches[0].employerKey").value("META PLATFORMS"))
                .andExpect(jsonPath("$.matches[0].entryTechFilings").value(269))
                .andExpect(jsonPath("$.dataPeriod").value("FY2026 Q4"));
    }

    @Test
    void partialNameReturnsSimilarEmployersBiggestFirst() throws Exception {
        mvc.perform(get("/api/sponsors/lookup").param("company", "Amazon"))
                .andExpect(jsonPath("$.matchType").value("SIMILAR"))
                .andExpect(jsonPath("$.matches[*].employerKey", everyItem(startsWith("AMAZON "))))
                .andExpect(jsonPath("$.matches[0].employerKey").value("AMAZON COM SERVICES"));
    }

    @Test
    void unknownCompanyReturnsNone() throws Exception {
        mvc.perform(get("/api/sponsors/lookup").param("company", "Zzyzx Imaginary Widgets"))
                .andExpect(jsonPath("$.matchType").value("NONE"))
                .andExpect(jsonPath("$.matches").isEmpty());
    }

    @Test
    void applicationsIncludeTheirCompanysSponsorSummary() throws Exception {
        mvc.perform(post("/api/applications").contentType(MediaType.APPLICATION_JSON).content("""
                        {"company": "Best Buy", "role": "Software Engineer I", "status": "APPLIED"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sponsor.matchType").value("EXACT"))
                .andExpect(jsonPath("$.sponsor.employerName").value("BEST BUY CO., INC."))
                .andExpect(jsonPath("$.sponsor.entryTechFilings").value(5));

        mvc.perform(get("/api/applications"))
                .andExpect(jsonPath("$[0].sponsor.totalFilings").value(39));
    }
}
