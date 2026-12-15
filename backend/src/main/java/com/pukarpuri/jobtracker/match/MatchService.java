package com.pukarpuri.jobtracker.match;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

/**
 * How well a resume fits a job posting: meaning (embedding similarity) blended with skills coverage (how many of
 * the skills the posting names also appear in the resume). The weight was chosen with the evaluation set
 * (MatchEvalTest, results in DESIGN.md).
 */
@Service
public class MatchService {

    static final double EMBEDDING_WEIGHT = 0.8;

    /**
     * Thresholds from the evaluation set's score ranges: same-family jobs had a median of 0.43, adjacent 0.26,
     * unrelated 0.16. The ranges overlap, so the label is a guide, not a verdict.
     */
    static final double STRONG = 0.45, PARTIAL = 0.30;

    public enum Fit { STRONG, PARTIAL, WEAK }

    /** score is the blended score x 100 (for sorting); missingSkills are skills the posting names that the resume lacks. */
    public record Match(Fit fit, int score, List<String> matchedSkills, List<String> missingSkills) {
    }

    private final Embedder embedder;
    private final Skills skills;

    public MatchService(Embedder embedder, Skills skills) {
        this.embedder = embedder;
        this.skills = skills;
    }

    public float[] embed(String text) {
        return embedder.embed(text);
    }

    public Match match(String resumeText, float[] resumeVector, String jobText, float[] jobVector) {
        Set<String> resumeSkills = skills.find(resumeText);
        Set<String> jobSkills = skills.find(jobText);
        double similarity = Embedder.cosine(resumeVector, jobVector);
        double blended = blend(similarity, resumeSkills, jobSkills, EMBEDDING_WEIGHT);
        Fit fit = blended >= STRONG ? Fit.STRONG : blended >= PARTIAL ? Fit.PARTIAL : Fit.WEAK;
        return new Match(fit, (int) Math.round(100 * Math.clamp(blended, 0.0, 1.0)),
                jobSkills.stream().filter(resumeSkills::contains).toList(),
                jobSkills.stream().filter(s -> !resumeSkills.contains(s)).toList());
    }

    /** A posting that names no known skill is judged on meaning alone, rather than scored as 0% coverage. */
    static double blend(double similarity, Set<String> resumeSkills, Set<String> jobSkills, double embeddingWeight) {
        if (jobSkills.isEmpty()) return similarity;
        return embeddingWeight * similarity + (1 - embeddingWeight) * coverage(resumeSkills, jobSkills);
    }

    static double coverage(Set<String> resumeSkills, Set<String> jobSkills) {
        if (jobSkills.isEmpty()) return 0;
        return jobSkills.stream().filter(resumeSkills::contains).count() / (double) jobSkills.size();
    }
}
