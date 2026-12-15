package com.pukarpuri.jobtracker.match;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Turns text into a 384-number vector with all-MiniLM-L6-v2 (Apache-2.0, int8-quantized ONNX, 23 MB), run inside
 * this process with ONNX Runtime: no external API, so resumes never leave the server. Texts that point to the same
 * meaning get vectors pointing the same way, so cosine similarity measures how close two texts are.
 */
@Component
public class Embedder implements AutoCloseable {

    public static final int DIMENSIONS = 384;
    private static final int WINDOW = 126;        // the model was trained on 128 tokens, including [CLS] and [SEP]
    // shortcut: text past 32 windows (about 3,000 words) is ignored; enough for a resume or a job posting
    private static final int MAX_WINDOWS = 32;

    private final WordPieceTokenizer tokenizer;
    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession session;

    public Embedder() {
        try (var vocab = new ClassPathResource("model/vocab.txt").getInputStream()) {
            tokenizer = WordPieceTokenizer.load(vocab);
            var options = new OrtSession.SessionOptions();
            options.setIntraOpNumThreads(1);   // the free host has a fraction of a CPU; more threads only contend
            session = env.createSession(new ClassPathResource("model/model_quantized.onnx").getContentAsByteArray(), options);
        } catch (IOException e) {
            throw new UncheckedIOException("Embedding model files are missing from the classpath", e);
        } catch (OrtException e) {
            throw new IllegalStateException("Could not load the embedding model", e);
        }
    }

    /**
     * Long text is cut into 126-token windows; each window is embedded (mean of its token vectors), and the text's
     * vector is the average of its windows, scaled to length 1.
     */
    public float[] embed(String text) {
        List<long[]> windows = windows(tokenizer.tokenize(text));
        int batch = windows.size();
        int length = windows.stream().mapToInt(w -> w.length).max().orElseThrow();
        long[][] ids = new long[batch][length];
        long[][] mask = new long[batch][length];
        for (int b = 0; b < batch; b++) {
            System.arraycopy(windows.get(b), 0, ids[b], 0, windows.get(b).length);
            for (int t = 0; t < windows.get(b).length; t++) mask[b][t] = 1;
        }
        try (var idsTensor = OnnxTensor.createTensor(env, ids);
             var maskTensor = OnnxTensor.createTensor(env, mask);
             var typesTensor = OnnxTensor.createTensor(env, new long[batch][length]);
             var result = session.run(Map.of("input_ids", idsTensor, "attention_mask", maskTensor, "token_type_ids", typesTensor))) {
            float[][][] hidden = (float[][][]) result.get(0).getValue();
            float[] sum = new float[DIMENSIONS];
            for (int b = 0; b < batch; b++) {
                float[] pooled = new float[DIMENSIONS];
                for (int t = 0; t < windows.get(b).length; t++) {
                    for (int d = 0; d < DIMENSIONS; d++) pooled[d] += hidden[b][t][d];
                }
                normalize(pooled);
                for (int d = 0; d < DIMENSIONS; d++) sum[d] += pooled[d];
            }
            return normalize(sum);
        } catch (OrtException e) {
            throw new IllegalStateException("Embedding failed", e);
        }
    }

    /** Both vectors have length 1, so the dot product is the cosine: 1 same direction, 0 unrelated. */
    public static double cosine(float[] a, float[] b) {
        double dot = 0;
        for (int i = 0; i < a.length; i++) dot += a[i] * b[i];
        return dot;
    }

    private static List<long[]> windows(List<Integer> tokens) {
        List<long[]> windows = new ArrayList<>();
        for (int start = 0; windows.isEmpty() || (start < tokens.size() && windows.size() < MAX_WINDOWS); start += WINDOW) {
            List<Integer> part = tokens.subList(Math.min(start, tokens.size()), Math.min(start + WINDOW, tokens.size()));
            long[] window = new long[part.size() + 2];
            window[0] = WordPieceTokenizer.CLS;
            for (int i = 0; i < part.size(); i++) window[i + 1] = part.get(i);
            window[window.length - 1] = WordPieceTokenizer.SEP;
            windows.add(window);
        }
        return windows;
    }

    private static float[] normalize(float[] v) {
        double norm = 0;
        for (float x : v) norm += x * x;
        norm = Math.sqrt(norm);
        if (norm > 0) for (int i = 0; i < v.length; i++) v[i] /= (float) norm;
        return v;
    }

    @PreDestroy
    @Override
    public void close() throws OrtException {
        session.close();
    }
}
