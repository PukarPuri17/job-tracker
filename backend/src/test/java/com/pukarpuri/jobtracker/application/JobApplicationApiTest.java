package com.pukarpuri.jobtracker.application;

import com.pukarpuri.jobtracker.TestUsers;
import com.pukarpuri.jobtracker.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Calls the real HTTP endpoints, with the real service and an in-memory database. */
@SpringBootTest
class JobApplicationApiTest {

    @Autowired WebApplicationContext context;
    @Autowired JobApplicationRepository repository;
    @Autowired UserRepository users;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        users.deleteAll();
        mvc = TestUsers.mvcAs(context, TestUsers.create(users, "pukar@example.com"));
    }

    private static String body(String company, String role, String status) {
        return """
                {"company": "%s", "role": "%s", "status": "%s",
                 "location": "Minneapolis, MN", "jobUrl": "https://example.com/jobs/1",
                 "appliedDate": "2026-11-20", "notes": "Referred by a classmate"}
                """.formatted(company, role, status);
    }

    private long create(String company, String role, String status) throws Exception {
        MvcResult result = mvc.perform(post("/api/applications")
                        .contentType(MediaType.APPLICATION_JSON).content(body(company, role, status)))
                .andExpect(status().isCreated())
                .andReturn();
        String json = result.getResponse().getContentAsString();
        return Long.parseLong(json.replaceAll("(?s).*\"id\"\\s*:\\s*(\\d+).*", "$1"));
    }

    @Test
    void createReturns201WithLocationAndSavedFields() throws Exception {
        mvc.perform(post("/api/applications")
                        .contentType(MediaType.APPLICATION_JSON).content(body("Best Buy", "Software Engineer I", "APPLIED")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/applications/" + repository.findAll().getFirst().getId())))
                .andExpect(jsonPath("$.company").value("Best Buy"))
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.appliedDate").value("2026-11-20"))
                .andExpect(jsonPath("$.createdAt").exists());
    }

    @Test
    void listReturnsAllAndFiltersByStatus() throws Exception {
        create("Best Buy", "Software Engineer I", "APPLIED");
        create("Target", "Data Analyst", "INTERVIEWING");
        create("3M", "QA Engineer", "APPLIED");

        mvc.perform(get("/api/applications")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(3)));
        mvc.perform(get("/api/applications").param("status", "APPLIED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].company").value("3M"));   // newest first
    }

    @Test
    void updateChangesStatusAndBlankFieldsBecomeNull() throws Exception {
        long id = create("Target", "Data Analyst", "APPLIED");
        mvc.perform(put("/api/applications/{id}", id).contentType(MediaType.APPLICATION_JSON).content("""
                        {"company": "Target", "role": "Data Analyst", "status": "OFFER", "location": "  ", "notes": ""}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OFFER"))
                .andExpect(jsonPath("$.location").doesNotExist())
                .andExpect(jsonPath("$.notes").doesNotExist());
    }

    @Test
    void companyAndRoleAreTrimmed() throws Exception {   // regression test for QA BUG-001
        mvc.perform(post("/api/applications").contentType(MediaType.APPLICATION_JSON).content("""
                        {"company": "  Best Buy  ", "role": "  Software Engineer I ", "status": "APPLIED"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.company").value("Best Buy"))
                .andExpect(jsonPath("$.role").value("Software Engineer I"));
    }

    @Test
    void deleteRemovesTheApplication() throws Exception {
        long id = create("3M", "QA Engineer", "SAVED");
        mvc.perform(delete("/api/applications/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/applications/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void missingApplicationReturns404ProblemDetail() throws Exception {
        mvc.perform(get("/api/applications/{id}", 9999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Job application 9999 not found"));
    }

    @Test
    void invalidRequestReturns400WithFieldErrors() throws Exception {
        String tomorrow = LocalDate.now().plusDays(1).toString();
        mvc.perform(post("/api/applications").contentType(MediaType.APPLICATION_JSON).content("""
                        {"company": "", "role": "Engineer", "jobUrl": "ftp://bad", "appliedDate": "%s"}
                        """.formatted(tomorrow)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.company").exists())
                .andExpect(jsonPath("$.errors.status").exists())
                .andExpect(jsonPath("$.errors.jobUrl").value("must start with http:// or https://"))
                .andExpect(jsonPath("$.errors.appliedDate").exists());
        mvc.perform(get("/api/applications")).andExpect(jsonPath("$", hasSize(0)));   // nothing was saved
    }

    @Test
    void unknownStatusValueIsRejected() throws Exception {
        mvc.perform(post("/api/applications").contentType(MediaType.APPLICATION_JSON)
                        .content(body("Best Buy", "Engineer", "HIRED")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listMatchesEachCompanyToItsOwnSponsorResult() throws Exception {   // the list batches all lookups
        create("meta platforms, inc.", "Engineer", "APPLIED");
        create("Amazon", "Engineer", "APPLIED");
        create("Zzyzx Imaginary Widgets", "Engineer", "APPLIED");
        mvc.perform(get("/api/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.company == 'meta platforms, inc.')].sponsor.matchType").value("EXACT"))
                .andExpect(jsonPath("$[?(@.company == 'meta platforms, inc.')].sponsor.employerName")
                        .value("Meta Platforms, Inc"))
                .andExpect(jsonPath("$[?(@.company == 'Amazon')].sponsor.matchType").value("SIMILAR"))
                .andExpect(jsonPath("$[?(@.company == 'Amazon')].sponsor.employerName")
                        .value("AMAZON.COM SERVICES LLC"))
                .andExpect(jsonPath("$[?(@.company == 'Zzyzx Imaginary Widgets')].sponsor.matchType").value("NONE"));
    }

    @Test
    void searchFindsStemmedWordsAcrossFieldsBestMatchFirst() throws Exception {
        create("Target", "Data Analyst", "APPLIED");                  // body(): notes "Referred by a classmate"
        create("Best Buy", "Software Engineer I", "APPLIED");
        mvc.perform(post("/api/applications").contentType(MediaType.APPLICATION_JSON).content("""
                {"company": "3M", "role": "QA Engineer", "status": "SAVED", "notes": "ask about the analytics team"}
                """)).andExpect(status().isCreated());

        mvc.perform(get("/api/applications/search").param("q", "analysts"))      // stemming: analysts -> analyst
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].company").value("Target"));
        mvc.perform(get("/api/applications/search").param("q", "engineer -QA"))  // web-search syntax
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].company").value("Best Buy"))
                .andExpect(jsonPath("$[0].sponsor.matchType").value("EXACT"));
        mvc.perform(get("/api/applications/search").param("q", "engineer"))      // role (weight A) beats notes
                .andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/applications/search").param("q", "(((\"&|!"))     // junk never errors
                .andExpect(status().isOk());
        mvc.perform(get("/api/applications/search").param("q", " "))
                .andExpect(status().isBadRequest());
    }

    @Test
    void searchNeverReturnsAnotherUsersApplications() throws Exception {
        create("Target", "Data Analyst", "APPLIED");
        MockMvc other = TestUsers.mvcAs(context, TestUsers.create(users, "other@example.com"));
        other.perform(get("/api/applications/search").param("q", "analyst"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }
}
