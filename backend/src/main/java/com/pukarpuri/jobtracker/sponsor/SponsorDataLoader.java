package com.pukarpuri.jobtracker.sponsor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Loads the bundled sponsor file into the database once, the first time the app starts. */
@Component
public class SponsorDataLoader implements ApplicationRunner {

    static final String DATA_FILE = "sponsors/h1b_sponsors_fy2026q4.tsv";
    private static final Logger log = LoggerFactory.getLogger(SponsorDataLoader.class);

    private final SponsorRepository repository;

    public SponsorDataLoader(SponsorRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws IOException {
        if (repository.count() > 0) {
            return;
        }
        List<Sponsor> sponsors = read();
        repository.insertAll(sponsors);
        log.info("Loaded {} H-1B sponsors from {}", sponsors.size(), DATA_FILE);
    }

    static List<Sponsor> read() throws IOException {
        List<Sponsor> sponsors = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(DATA_FILE).getInputStream(), StandardCharsets.UTF_8))) {
            reader.readLine(); // header
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String[] f = line.split("\t", -1);
                sponsors.add(new Sponsor(f[0], f[1], Integer.parseInt(f[2]), Integer.parseInt(f[3]),
                        f[4].isEmpty() ? null : Integer.valueOf(f[4]), f[5].isEmpty() ? null : f[5]));
            }
        }
        return sponsors;
    }
}
