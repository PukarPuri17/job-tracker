package com.pukarpuri.jobtracker.sponsor;

import com.pukarpuri.jobtracker.sponsor.SponsorLookup.MatchType;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SponsorService {

    static final String DATA_PERIOD = "FY2026 Q4";
    private static final int MAX_SIMILAR = 5;

    private final SponsorRepository repository;

    public SponsorService(SponsorRepository repository) {
        this.repository = repository;
    }

    public SponsorLookup lookup(String company) {
        String key = EmployerNames.key(company);
        if (key.isEmpty()) {
            return new SponsorLookup(company, MatchType.NONE, List.of(), DATA_PERIOD);
        }
        return repository.findByKey(key)
                .map(s -> new SponsorLookup(company, MatchType.EXACT, List.of(s), DATA_PERIOD))
                .orElseGet(() -> {
                    List<Sponsor> similar = repository.findByKeyPrefix(key, MAX_SIMILAR);
                    return new SponsorLookup(company, similar.isEmpty() ? MatchType.NONE : MatchType.SIMILAR,
                            similar, DATA_PERIOD);
                });
    }
}
