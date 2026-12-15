package com.pukarpuri.jobtracker.match;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The BERT uncased tokenizer that all-MiniLM-L6-v2 was trained with: clean and lowercase the text, strip accents,
 * split on whitespace and punctuation, then split each word into the longest pieces found in the vocabulary
 * ("embeddings" becomes "em", "##bed", "##ding", "##s"). Written out (about 100 lines) instead of pulling in a
 * native tokenizer library; it returns word-piece ids only, without [CLS]/[SEP].
 */
final class WordPieceTokenizer {

    static final int CLS = 101, SEP = 102, UNK = 100;
    private static final int MAX_WORD_CHARS = 100;   // longer "words" become [UNK], as in the reference tokenizer

    private final Map<String, Integer> vocab;

    WordPieceTokenizer(Map<String, Integer> vocab) {
        this.vocab = vocab;
    }

    /** Reads vocab.txt: one token per line, the line number is its id. */
    static WordPieceTokenizer load(InputStream vocabTxt) throws IOException {
        Map<String, Integer> vocab = new HashMap<>();
        try (var reader = new BufferedReader(new InputStreamReader(vocabTxt, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                vocab.put(line, vocab.size());
            }
        }
        return new WordPieceTokenizer(vocab);
    }

    List<Integer> tokenize(String text) {
        List<Integer> ids = new ArrayList<>();
        for (String word : splitWords(normalize(text))) {
            addPieces(word, ids);
        }
        return ids;
    }

    /** Lowercase, drop accents (é to e), remove control characters, and put spaces around CJK characters. */
    private static String normalize(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            if (c == 0 || c == 0xFFFD || isControl(c)) continue;
            if (isWhitespace(c)) out.append(' ');
            else if (isCjk(c)) out.append(' ').appendCodePoint(c).append(' ');
            else out.appendCodePoint(c);
        }
        String decomposed = Normalizer.normalize(out.toString().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{Mn}+", "");
    }

    /** Whitespace separates words; every punctuation character is a word of its own. */
    private static List<String> splitWords(String text) {
        List<String> words = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            if (c == ' ' || isPunctuation(c)) {
                if (!current.isEmpty()) {
                    words.add(current.toString());
                    current.setLength(0);
                }
                if (c != ' ') words.add(new String(Character.toChars(c)));
            } else {
                current.appendCodePoint(c);
            }
        }
        if (!current.isEmpty()) words.add(current.toString());
        return words;
    }

    /** Greedy longest-match-first; a word with any piece missing from the vocabulary is one [UNK]. */
    private void addPieces(String word, List<Integer> ids) {
        if (word.codePointCount(0, word.length()) > MAX_WORD_CHARS) {
            ids.add(UNK);
            return;
        }
        List<Integer> pieces = new ArrayList<>();
        int start = 0;
        while (start < word.length()) {
            Integer id = null;
            int end = word.length();
            while (end > start) {
                id = vocab.get((start > 0 ? "##" : "") + word.substring(start, end));
                if (id != null) break;
                end = word.offsetByCodePoints(end, -1);
            }
            if (id == null) {
                ids.add(UNK);
                return;
            }
            pieces.add(id);
            start = end;
        }
        ids.addAll(pieces);
    }

    private static boolean isWhitespace(int c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || Character.getType(c) == Character.SPACE_SEPARATOR;
    }

    private static boolean isControl(int c) {
        if (c == '\t' || c == '\n' || c == '\r') return false;
        int type = Character.getType(c);
        return type == Character.CONTROL || type == Character.FORMAT
                || type == Character.PRIVATE_USE || type == Character.SURROGATE;
    }

    /** ASCII symbols count as punctuation too (for example $ and +), as in BERT. */
    private static boolean isPunctuation(int c) {
        if ((c >= 33 && c <= 47) || (c >= 58 && c <= 64) || (c >= 91 && c <= 96) || (c >= 123 && c <= 126)) return true;
        int type = Character.getType(c);
        return type == Character.CONNECTOR_PUNCTUATION || type == Character.DASH_PUNCTUATION
                || type == Character.START_PUNCTUATION || type == Character.END_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION || type == Character.FINAL_QUOTE_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION;
    }

    private static boolean isCjk(int c) {
        return (c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3400 && c <= 0x4DBF) || (c >= 0x20000 && c <= 0x2A6DF)
                || (c >= 0x2A700 && c <= 0x2B73F) || (c >= 0x2B740 && c <= 0x2B81F) || (c >= 0x2B820 && c <= 0x2CEAF)
                || (c >= 0xF900 && c <= 0xFAFF) || (c >= 0x2F800 && c <= 0x2FA1F);
    }
}
