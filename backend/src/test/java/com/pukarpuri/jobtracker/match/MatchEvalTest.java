package com.pukarpuri.jobtracker.match;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.stream.IntStream;

/**
 * Measures how well each scoring method ranks jobs for a resume, on a synthetic set of 12 resumes and 34 jobs in
 * 8 job families (src/test/resources/match-eval/eval.json). For every resume, all 34 jobs are ranked and compared
 * with the labels: same family = 2, adjacent family = 1, other = 0.
 * Run: ./mvnw test -Dtest=MatchEvalTest -Deval=true   (writes target/match-eval.md)
 */
@EnabledIfSystemProperty(named = "eval", matches = "true")
class MatchEvalTest {

    record Doc(String id, String family, String text) {
    }

    @Test
    void compareScoringMethods() throws Exception {
        JsonNode root = JsonMapper.builder().build().readTree(new ClassPathResource("match-eval/eval.json").getInputStream());
        List<Doc> resumes = new ArrayList<>(), jobs = new ArrayList<>();
        root.get("resumes").forEach(n -> resumes.add(new Doc(n.get("id").asString(), n.get("family").asString(), n.get("text").asString())));
        root.get("jobs").forEach(n -> jobs.add(new Doc(n.get("id").asString(), n.get("family").asString(),
                n.get("title").asString() + ". " + n.get("text").asString())));
        Set<String> adjacent = new HashSet<>();
        root.get("adjacent").forEach(p -> {
            adjacent.add(p.get(0).asString() + "|" + p.get(1).asString());
            adjacent.add(p.get(1).asString() + "|" + p.get(0).asString());
        });

        Skills skills = new Skills();
        Map<String, float[]> vectors = new HashMap<>();
        Map<String, Set<String>> found = new HashMap<>();
        long start = System.nanoTime();
        try (Embedder embedder = new Embedder()) {
            for (Doc d : resumes) vectors.put(d.id(), embedder.embed(d.text()));
            for (Doc d : jobs) vectors.put(d.id(), embedder.embed(d.text()));
        }
        double msPerDoc = (System.nanoTime() - start) / 1e6 / (resumes.size() + jobs.size());
        for (Doc d : resumes) found.put(d.id(), skills.find(d.text()));
        for (Doc d : jobs) found.put(d.id(), skills.find(d.text()));
        TfIdf tfidf = new TfIdf(IntStream.range(0, resumes.size() + jobs.size())
                .mapToObj(i -> i < resumes.size() ? resumes.get(i).text() : jobs.get(i - resumes.size()).text()).toList());

        BiFunction<Doc, Doc, Double> embedding = (r, j) -> Embedder.cosine(vectors.get(r.id()), vectors.get(j.id()));
        BiFunction<Doc, Doc, Double> coverage = (r, j) -> MatchService.coverage(found.get(r.id()), found.get(j.id()));
        Map<String, BiFunction<Doc, Doc, Double>> methods = new LinkedHashMap<>();
        methods.put("TF-IDF keywords (baseline)", (r, j) -> tfidf.cosine(r.text(), j.text()));
        methods.put("Skills coverage only", coverage);
        methods.put("Embeddings only", embedding);
        for (double w : new double[]{0.5, 0.6, 0.7, 0.8, 0.9}) {
            methods.put("Blend %.1f embeddings + %.1f skills".formatted(w, 1 - w),
                    (r, j) -> MatchService.blend(embedding.apply(r, j), found.get(r.id()), found.get(j.id()), w));
        }

        StringBuilder out = new StringBuilder("| method | NDCG@5 | P@5 | MRR |\n|---|---:|---:|---:|\n");
        for (var method : methods.entrySet()) {
            double ndcg = 0, precision = 0, mrr = 0;
            for (Doc r : resumes) {
                List<Doc> ranked = jobs.stream()
                        .sorted(Comparator.comparingDouble((Doc j) -> -method.getValue().apply(r, j)).thenComparing(Doc::id))
                        .toList();
                List<Integer> gains = ranked.stream().map(j -> relevance(r, j, adjacent)).toList();
                ndcg += ndcgAt5(gains);
                precision += gains.subList(0, 5).stream().filter(g -> g == 2).count() / 5.0;
                mrr += 1.0 / (gains.indexOf(2) + 1);
            }
            int n = resumes.size();
            out.append("| %s | %.3f | %.3f | %.3f |\n".formatted(method.getKey(), ndcg / n, precision / n, mrr / n));
        }
        // score ranges by label, used to set the Strong / Partial / Weak thresholds shown in the app
        out.append("\n| label | min | median | max |\n|---|---:|---:|---:|\n");
        for (int rel = 2; rel >= 0; rel--) {
            List<Double> scores = new ArrayList<>();
            for (Doc r : resumes) for (Doc j : jobs) if (relevance(r, j, adjacent) == rel) {
                scores.add(MatchService.blend(embedding.apply(r, j), found.get(r.id()), found.get(j.id()), MatchService.EMBEDDING_WEIGHT));
            }
            scores.sort(null);
            out.append("| %s | %.2f | %.2f | %.2f |\n".formatted(new String[]{"other family", "adjacent family", "same family"}[rel],
                    scores.getFirst(), scores.get(scores.size() / 2), scores.getLast()));
        }
        out.append("\n%d resumes x %d jobs; embedding took %.1f ms per text on this machine.\n"
                .formatted(resumes.size(), jobs.size(), msPerDoc));
        System.out.println(out);
        Files.writeString(Path.of("target/match-eval.md"), out);
    }

    private static int relevance(Doc resume, Doc job, Set<String> adjacent) {
        if (resume.family().equals(job.family())) return 2;
        return adjacent.contains(resume.family() + "|" + job.family()) ? 1 : 0;
    }

    /** Gain 2^rel - 1, discounted by log2(rank + 1), divided by the best possible ordering's score. */
    private static double ndcgAt5(List<Integer> gains) {
        List<Integer> ideal = gains.stream().sorted(Comparator.reverseOrder()).toList();
        return dcg(gains) / dcg(ideal);
    }

    private static double dcg(List<Integer> gains) {
        double sum = 0;
        for (int i = 0; i < 5; i++) sum += (Math.pow(2, gains.get(i)) - 1) / (Math.log(i + 2) / Math.log(2));
        return sum;
    }

    /** Classic keyword matching: word counts weighted by how rare the word is across all texts. */
    static final class TfIdf {
        private final Map<String, Double> idf = new HashMap<>();

        TfIdf(List<String> corpus) {
            Map<String, Integer> df = new HashMap<>();
            corpus.forEach(t -> new HashSet<>(words(t)).forEach(w -> df.merge(w, 1, Integer::sum)));
            df.forEach((w, n) -> idf.put(w, Math.log((1.0 + corpus.size()) / (1.0 + n)) + 1));
        }

        double cosine(String a, String b) {
            Map<String, Double> va = vector(a), vb = vector(b);
            double dot = 0;
            for (var e : va.entrySet()) dot += e.getValue() * vb.getOrDefault(e.getKey(), 0.0);
            return dot / (norm(va) * norm(vb));
        }

        private Map<String, Double> vector(String text) {
            Map<String, Double> v = new HashMap<>();
            words(text).forEach(w -> v.merge(w, idf.getOrDefault(w, 1.0), Double::sum));
            return v;
        }

        private static double norm(Map<String, Double> v) {
            return Math.sqrt(v.values().stream().mapToDouble(x -> x * x).sum());
        }

        private static final Set<String> STOP = Set.of("a", "an", "and", "the", "of", "to", "in", "on", "for", "with",
                "our", "you", "we", "will", "is", "are", "be", "or", "as", "at", "by", "from", "that", "this", "your", "it");

        private static List<String> words(String text) {
            return List.of(text.toLowerCase().split("[^a-z0-9+#]+")).stream()
                    .filter(w -> !w.isEmpty() && !STOP.contains(w)).toList();
        }
    }
}
