package com.example.text.analysis;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, stateless text analysis (PLAN.md D7–D9). Thread-safe: no fields are mutated after construction.
 *
 * <p>Known limitation: words are found between non-letter characters, so languages written without spaces
 * (Chinese, Japanese, Thai) are counted as one word per run of script. They need a dictionary-based
 * tokenizer, which is deliberately out of scope for now.
 */
@Service
public class TextAnalyzer {

    static final int TOP_WORDS_LIMIT = 10;

    /**
     * A word starts with a letter or digit and may contain combining marks ({@code \p{M}}, e.g. a decomposed
     * accent). Apostrophes (straight and typographic) and hyphens are kept only <em>between</em> letters/digits,
     * so {@code don't} and {@code well-known} are one word while {@code 'quoted'} becomes {@code quoted}.
     */
    private static final Pattern WORD = Pattern.compile(
            "[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}]*(?:['’-][\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N}]*)*");

    private static final Comparator<Map.Entry<String, Long>> BY_COUNT_DESC_THEN_WORD =
            Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey());

    public TextAnalysis analyze(String text) {
        Objects.requireNonNull(text, "text");

        // One pass over the text collects both the total and the frequencies.
        Map<String, Long> frequencies = new HashMap<>();
        long wordCount = 0;
        Matcher matcher = WORD.matcher(text);
        while (matcher.find()) {
            wordCount++;
            // Locale.ROOT: lower-casing must not depend on the server's default locale.
            frequencies.merge(matcher.group().toLowerCase(Locale.ROOT), 1L, Long::sum);
        }

        return new TextAnalysis(
                wordCount,
                text.codePointCount(0, text.length()),
                text.getBytes(StandardCharsets.UTF_8).length,
                topWords(frequencies),
                sentences(text));
    }

    private static List<TextAnalysis.WordCount> topWords(Map<String, Long> frequencies) {
        // Sorting all distinct words is O(d log d); fine for the 5 MB input limit. A bounded heap is the
        // optimisation if profiling ever shows this matters (README, Performance).
        return frequencies.entrySet().stream()
                .sorted(BY_COUNT_DESC_THEN_WORD)
                .limit(TOP_WORDS_LIMIT)
                .map(e -> new TextAnalysis.WordCount(e.getKey(), e.getValue()))
                .toList();
    }

    /** {@code .} is the only separator (D9): "e.g." and "3.14" split literally, "!" and "?" do not split. */
    private static List<String> sentences(String text) {
        return Arrays.stream(text.split("\\."))
                .map(String::strip)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
