package com.pukarpuri.jobtracker.application;

import com.pukarpuri.jobtracker.TestUsers;
import com.pukarpuri.jobtracker.user.AppUserPrincipal;
import com.pukarpuri.jobtracker.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Measures the application list on a realistic tracker: 200 applications, a third at companies that match a
 * sponsor exactly, a third that only match by prefix ("Amazon" -> Amazon Web Services), a third with no filings.
 * Not part of the normal suite: run with  ./mvnw test -Dtest=ListPerformanceTest -Dperf=true
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "perf", matches = "true")
class ListPerformanceTest {

    @Autowired WebApplicationContext context;
    @Autowired JobApplicationRepository repository;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;

    @Test
    void measureListEndpoint() throws Exception {
        repository.deleteAll();
        users.deleteAll();
        AppUserPrincipal user = TestUsers.create(users, "perf@example.com");

        List<String> exact = jdbc.queryForList(
                "SELECT employer_name FROM h1b_sponsors ORDER BY total_filings DESC LIMIT 67", String.class);
        List<String> prefixOnly = jdbc.queryForList("""
                SELECT DISTINCT split_part(employer_key, ' ', 1) FROM h1b_sponsors s
                WHERE employer_key LIKE '% %'
                  AND NOT EXISTS (SELECT 1 FROM h1b_sponsors e WHERE e.employer_key = split_part(s.employer_key, ' ', 1))
                LIMIT 67""", String.class);
        List<String> companies = new ArrayList<>(exact);
        companies.addAll(prefixOnly);
        for (int i = 0; companies.size() < 200; i++) companies.add("Nonexistent Startup " + i);
        for (String c : companies) {
            repository.save(new JobApplication(user.id(), c, "Software Engineer", ApplicationStatus.APPLIED));
        }

        MockMvc mvc = TestUsers.mvcAs(context, user);
        for (int i = 0; i < 20; i++) mvc.perform(get("/api/applications")).andExpect(status().isOk()); // warm up
        int runs = 100;
        long[] us = new long[runs];
        for (int i = 0; i < runs; i++) {
            long t0 = System.nanoTime();
            mvc.perform(get("/api/applications")).andExpect(status().isOk());
            us[i] = (System.nanoTime() - t0) / 1_000;
        }
        Arrays.sort(us);
        System.out.printf("%nPERF list of %d applications: p50 %.1f ms, p95 %.1f ms, max %.1f ms%n",
                companies.size(), us[runs / 2] / 1000.0, us[runs * 95 / 100] / 1000.0, us[runs - 1] / 1000.0);

        System.out.println("PERF plan for one prefix lookup:");
        jdbc.queryForList("EXPLAIN ANALYZE SELECT * FROM h1b_sponsors "
                + "WHERE employer_key ~>=~ 'AMAZON ' AND employer_key ~<~ 'AMAZON!' "
                + "ORDER BY total_filings DESC, employer_key LIMIT 5", String.class)
                .forEach(line -> System.out.println("PERF   " + line));
    }
}
