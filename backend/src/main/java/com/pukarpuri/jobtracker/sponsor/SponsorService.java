package com.pukarpuri.jobtracker.sponsor;

import com.pukarpuri.jobtracker.sponsor.SponsorLookup.MatchType;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class SponsorService {

    static final String DATA_PERIOD = "FY2026 Q4";
    private static final int MAX_SIMILAR = 5;

    private final SponsorRepository repository;

    public SponsorService(SponsorRepository repository) {
        this.repository = repository;
    }

    public SponsorLookup lookup(String company) {
        return lookupAll(List.of(company == null ? "" : company)).values().iterator().next();
    }

    /**
     * Looks up many companies in two queries in total (exact matches, then prefix matches for the misses),
     * instead of one or two per company: a list of 200 applications used to send about 330 queries.
     */
    public Map<String, SponsorLookup> lookupAll(Collection<String> companies) {
        Map<String, String> keyOf = new HashMap<>();
        for (String company : companies) {
            keyOf.put(company, EmployerNames.key(company));
        }
        Set<String> keys = new HashSet<>(keyOf.values());
        keys.remove("");
        Map<String, Sponsor> exact = repository.findByKeys(keys);
        Set<String> misses = new HashSet<>(keys);
        misses.removeAll(exact.keySet());
        Map<String, List<Sponsor>> similar = repository.findByKeyPrefixes(misses, MAX_SIMILAR);

        Map<String, SponsorLookup> result = new HashMap<>();
        keyOf.forEach((company, key) -> {
            Sponsor match = exact.get(key);
            List<Sponsor> close = similar.getOrDefault(key, List.of());
            result.put(company, match != null
                    ? new SponsorLookup(company, MatchType.EXACT, List.of(match), DATA_PERIOD)
                    : new SponsorLookup(company, close.isEmpty() ? MatchType.NONE : MatchType.SIMILAR, close,
                            DATA_PERIOD));
        });
        return result;
    }
}
