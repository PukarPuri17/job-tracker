package com.pukarpuri.jobtracker.match;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EmbedderTest {

    private static Embedder embedder;
    private static WordPieceTokenizer tokenizer;

    @BeforeAll
    static void load() throws Exception {
        embedder = new Embedder();
        try (var vocab = new ClassPathResource("model/vocab.txt").getInputStream()) {
            tokenizer = WordPieceTokenizer.load(vocab);
        }
    }

    @AfterAll
    static void close() throws Exception {
        embedder.close();
    }

    @Test
    void tokenizerLowercasesAndSplitsPunctuation() {
        // ids from the model's vocabulary: hello 7592, "," 1010, world 2088, "!" 999
        assertThat(tokenizer.tokenize("Hello,   WORLD!")).containsExactly(7592, 1010, 2088, 999);
    }

    @Test
    void tokenizerSplitsUnknownWordsIntoVocabularyPieces() {
        // "embeddings" is not in the vocabulary: em + ##bed + ##ding + ##s
        assertThat(tokenizer.tokenize("embeddings")).containsExactly(7861, 8270, 4667, 2015);
    }

    @Test
    void tokenizerStripsAccents() {
        assertThat(tokenizer.tokenize("café naïve")).isEqualTo(tokenizer.tokenize("cafe naive"));
    }

    @Test
    void embeddingMatchesTheReferenceImplementation() {
        // first 4 of 384 numbers from the Python onnxruntime reference for [CLS] hello world [SEP], mean-pooled
        float[] v = embedder.embed("hello world");
        assertThat(v).hasSize(Embedder.DIMENSIONS);
        assertThat(v[0]).isCloseTo(-0.03568f, within(1e-4f));
        assertThat(v[1]).isCloseTo(0.02068f, within(1e-4f));
        assertThat(v[2]).isCloseTo(0.00470f, within(1e-4f));
        assertThat(v[3]).isCloseTo(0.02654f, within(1e-4f));
        assertThat(Embedder.cosine(v, v)).isCloseTo(1.0, within(1e-5));
    }

    @Test
    void similarMeaningScoresHigherThanUnrelatedText() {
        float[] resume = embedder.embed("Built ETL pipelines in Python and Airflow that load data into Snowflake.");
        float[] close = embedder.embed("Data engineer to develop batch data pipelines and a cloud data warehouse.");
        float[] far = embedder.embed("Registered nurse for night shifts in the cardiac unit.");
        assertThat(Embedder.cosine(resume, close)).isGreaterThan(Embedder.cosine(resume, far) + 0.2);
    }

    @Test
    void textAfterTheFirstWindowStillCounts() {
        String filler = String.join(" ", Collections.nCopies(60, "Java Spring PostgreSQL"));   // over 126 tokens
        assertThat(tokenizer.tokenize(filler).size()).isGreaterThan(126);
        float[] nurse = embedder.embed("Registered nurse for night shifts in the cardiac unit.");
        float[] fillerOnly = embedder.embed(filler);
        float[] fillerThenNurse = embedder.embed(filler + " Registered nurse for night shifts in the cardiac unit.");
        assertThat(Embedder.cosine(fillerThenNurse, nurse)).isGreaterThan(Embedder.cosine(fillerOnly, nurse) + 0.1);
        assertThat(embedder.embed("")).hasSize(Embedder.DIMENSIONS);
    }
}
