package com.pukarpuri.jobtracker.match;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Finds known skills (match/skills.txt) in a text, so a match can say which skills a posting asks for that the
 * resume does not show. Plain dictionary matching: explainable, and it does not guess.
 */
@Component
public class Skills {

    private record Skill(String name, List<Pattern> patterns) {
    }

    private final List<Skill> skills = new ArrayList<>();

    public Skills() {
        try {
            String file = new ClassPathResource("match/skills.txt").getContentAsString(StandardCharsets.UTF_8);
            for (String line : file.lines().map(String::strip).toList()) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] names = line.split("\\|");
                List<Pattern> patterns = new ArrayList<>();
                for (String alias : names) {
                    // a skill must stand alone: "Java" must not match inside "JavaScript", "Git" not inside "GitHub"
                    String regex = "(?<![A-Za-z0-9+#.])" + Pattern.quote(alias) + "(?![A-Za-z0-9+#])";
                    patterns.add(alias.length() <= 2 ? Pattern.compile(regex)
                            : Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
                }
                skills.add(new Skill(names[0], patterns));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Skill names found in the text, in the order of the skills file. */
    public Set<String> find(String text) {
        return skills.stream()
                .filter(s -> s.patterns().stream().anyMatch(p -> p.matcher(text).find()))
                .map(Skill::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
