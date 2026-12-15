package com.pukarpuri.jobtracker.auth;

import com.pukarpuri.jobtracker.TestUsers;
import com.pukarpuri.jobtracker.application.JobApplicationRepository;
import com.pukarpuri.jobtracker.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real sign-up / sign-in flows through the full Spring Security filter chain, using session cookies. */
@SpringBootTest
class AuthApiTest {

    @Autowired LoginRateLimiter rateLimiter;
    @Autowired MeterRegistry meters;

    @Autowired WebApplicationContext context;
    @Autowired UserRepository users;
    @Autowired JobApplicationRepository applications;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        rateLimiter.clear();
        applications.deleteAll();
        users.deleteAll();
        mvc = TestUsers.anonymousMvc(context);
    }

    private MockHttpSession register(String email, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/register").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "%s", "displayName": "Pukar"}
                                """.formatted(email, password)))
                .andExpect(status().isCreated())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private MockHttpSession login(String email, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    void registerSignsYouInAndStoresOnlyAHashOfThePassword() throws Exception {
        MockHttpSession session = register("Pukar@Example.com", "correct-horse-1");

        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.user.email").value("pukar@example.com"))   // stored in lower case
                .andExpect(jsonPath("$.user.displayName").value("Pukar"));

        String hash = users.findByEmail("pukar@example.com").orElseThrow().getPasswordHash();
        assertThat(hash).startsWith("$2a$10$").doesNotContain("correct-horse-1");   // BCrypt, cost 10
    }

    @Test
    void duplicateEmailIsRejectedWith409() throws Exception {
        register("pukar@example.com", "correct-horse-1");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"email": "PUKAR@example.com", "password": "another-pass-2", "displayName": "Someone"}
                        """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors.email").value("An account with this email already exists"));
    }

    @Test
    void weakOrInvalidRegistrationGivesFieldErrors() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"email": "not-an-email", "password": "short", "displayName": ""}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").value("must be 8 to 72 characters"))
                .andExpect(jsonPath("$.errors.displayName").exists());
    }

    @Test
    void loginWorksAndWrongPasswordOrUnknownEmailGiveTheSame401() throws Exception {
        register("pukar@example.com", "correct-horse-1");
        mvc.perform(get("/api/auth/me").session(login("pukar@example.com", "correct-horse-1")))
                .andExpect(jsonPath("$.authenticated").value(true));

        for (String[] attempt : new String[][] {{"pukar@example.com", "wrong-pass"}, {"nobody@example.com", "whatever1"}}) {
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                            {"email": "%s", "password": "%s"}
                            """.formatted(attempt[0], attempt[1])))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("Email or password is incorrect"));
        }
    }

    @Test
    void applicationsRequireSignIn() throws Exception {
        mvc.perform(get("/api/applications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/sponsors/lookup").param("company", "Best Buy")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me")).andExpect(status().isOk()).andExpect(jsonPath("$.authenticated").value(false));
    }

    @Test
    void stateChangingRequestsWithoutACsrfTokenAreRejected() throws Exception {
        MockHttpSession session = register("pukar@example.com", "correct-horse-1");
        mvc.perform(post("/api/applications").session(session).contentType(MediaType.APPLICATION_JSON).content("""
                        {"company": "Best Buy", "role": "Engineer", "status": "APPLIED"}
                        """))
                .andExpect(status().isForbidden());
        assertThat(applications.count()).isZero();
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        MockHttpSession session = register("pukar@example.com", "correct-horse-1");
        mvc.perform(post("/api/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/applications").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void usersOnlySeeAndChangeTheirOwnApplications() throws Exception {
        MockHttpSession alice = register("alice@example.com", "alice-pass-1");
        MockHttpSession bob = register("bob@example.com", "bob-pass-12");

        MvcResult created = mvc.perform(post("/api/applications").session(alice).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"company": "Best Buy", "role": "Engineer", "status": "APPLIED"}
                                """))
                .andExpect(status().isCreated()).andReturn();
        String id = created.getResponse().getContentAsString().replaceAll("(?s).*\"id\"\\s*:\\s*(\\d+).*", "$1");

        mvc.perform(get("/api/applications").session(alice)).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/applications").session(bob)).andExpect(jsonPath("$", hasSize(0)));

        // Bob cannot read, edit or delete Alice's application; it looks like it does not exist.
        mvc.perform(get("/api/applications/" + id).session(bob)).andExpect(status().isNotFound());
        mvc.perform(put("/api/applications/" + id).session(bob).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"company": "Hacked", "role": "x", "status": "OFFER"}
                                """))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/applications/" + id).session(bob).with(csrf())).andExpect(status().isNotFound());

        mvc.perform(get("/api/applications/" + id).session(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.company").value("Best Buy"));
    }

    @Test
    void repeatedSignInAttemptsForOneEmailAreRateLimited() throws Exception {
        register("pukar@example.com", "correct-horse-1");
        double failuresBefore = meters.counter("auth.attempts", "outcome", "failure").count();
        String wrong = """
                {"email": "pukar@example.com", "password": "wrong-password-1"}""";
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(wrong))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(wrong))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.detail").value("Too many attempts. Try again in 60 seconds."));
        // even the right password is refused while limited, or the limit would not slow down guessing
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"email": "pukar@example.com", "password": "correct-horse-1"}"""))
                .andExpect(status().isTooManyRequests());
        // another account is not affected
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"email": "someone@example.com", "password": "whatever-123"}"""))
                .andExpect(status().isUnauthorized());

        assertThat(meters.counter("auth.attempts", "outcome", "failure").count() - failuresBefore).isEqualTo(6);
        assertThat(meters.counter("auth.attempts", "outcome", "rate_limited").count()).isGreaterThanOrEqualTo(2);
    }
}
