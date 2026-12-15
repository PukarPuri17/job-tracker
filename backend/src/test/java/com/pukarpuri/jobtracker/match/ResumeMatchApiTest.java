package com.pukarpuri.jobtracker.match;

import com.pukarpuri.jobtracker.TestUsers;
import com.pukarpuri.jobtracker.application.JobApplicationRepository;
import com.pukarpuri.jobtracker.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class ResumeMatchApiTest {

    static final String RESUME = """
            Computer science graduate. Built a REST API in Java with Spring Boot and PostgreSQL, wrote JUnit tests,
            and deployed it with Docker. Comfortable with Git and code review.""";
    static final String BACKEND_JOB = """
            Build REST APIs in Java with Spring Boot on PostgreSQL. Experience with Kubernetes and Kafka is a plus.""";
    static final String SUPPORT_JOB = """
            Answer help desk tickets, reset passwords in Active Directory and set up printers for staff.""";

    @Autowired WebApplicationContext context;
    @Autowired JobApplicationRepository applications;
    @Autowired UserRepository users;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        applications.deleteAll();
        users.deleteAll();   // resumes go with their user (ON DELETE CASCADE)
        mvc = TestUsers.mvcAs(context, TestUsers.create(users, "pukar@example.com"));
    }

    private void saveResume(MockMvc as, String text) throws Exception {
        as.perform(put("/api/resume").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\": %s}".formatted(json(text))))
                .andExpect(status().isOk());
    }

    private String create(String role, String description) throws Exception {
        return mvc.perform(post("/api/applications").contentType(MediaType.APPLICATION_JSON).content("""
                        {"company": "Acme", "role": "%s", "status": "APPLIED", "description": %s}""".formatted(role, json(description))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString().replaceAll("(?s).*\"id\"\\s*:\\s*(\\d+).*", "$1");
    }

    private static String json(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    @Test
    void noResumeMeansNoMatch() throws Exception {
        mvc.perform(get("/api/resume")).andExpect(status().isNoContent());
        create("Software Engineer", BACKEND_JOB);
        mvc.perform(get("/api/applications")).andExpect(jsonPath("$[0].match").doesNotExist());
    }

    @Test
    void savedResumeIsScoredAgainstEachJobWithMissingSkills() throws Exception {
        saveResume(mvc, RESUME);
        mvc.perform(get("/api/resume")).andExpect(status().isOk()).andExpect(jsonPath("$.content").value(RESUME.strip()));
        String backend = create("Software Engineer", BACKEND_JOB);
        String support = create("IT Support Specialist", SUPPORT_JOB);

        mvc.perform(get("/api/applications/" + backend))
                .andExpect(jsonPath("$.match.fit").value("STRONG"))
                .andExpect(jsonPath("$.match.matchedSkills", hasItem("Spring Boot")))
                .andExpect(jsonPath("$.match.missingSkills", hasItem("Kubernetes")))
                .andExpect(jsonPath("$.match.missingSkills", hasItem("Kafka")))
                .andExpect(jsonPath("$.match.missingSkills", not(hasItem("Java"))));
        mvc.perform(get("/api/applications/" + support))
                .andExpect(jsonPath("$.match.fit").value("WEAK"));
    }

    @Test
    void changingOnlyTheStatusKeepsTheDescriptionAndMatch() throws Exception {
        saveResume(mvc, RESUME);
        String id = create("Software Engineer", BACKEND_JOB);
        mvc.perform(put("/api/applications/" + id).contentType(MediaType.APPLICATION_JSON).content("""
                        {"company": "Acme", "role": "Software Engineer", "status": "INTERVIEWING", "description": %s}"""
                        .formatted(json(BACKEND_JOB))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INTERVIEWING"))
                .andExpect(jsonPath("$.match.fit").value("STRONG"));
    }

    @Test
    void resumeIsPrivateAndValidated() throws Exception {
        saveResume(mvc, RESUME);
        MockMvc other = TestUsers.mvcAs(context, TestUsers.create(users, "other@example.com"));
        other.perform(get("/api/resume")).andExpect(status().isNoContent());
        other.perform(put("/api/resume").contentType(MediaType.APPLICATION_JSON).content("{\"content\": \"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void skillsMatchWholeNamesOnly() {
        Skills skills = new Skills();
        org.assertj.core.api.Assertions.assertThat(skills.find("JavaScript and GitHub Actions"))
                .contains("JavaScript", "GitHub Actions").doesNotContain("Java", "Git");
        org.assertj.core.api.Assertions.assertThat(skills.find("Analysis in R and SQL.")).contains("R", "SQL");
        org.assertj.core.api.Assertions.assertThat(skills.find("the rest of our team in spring")).isEmpty();
    }
}
