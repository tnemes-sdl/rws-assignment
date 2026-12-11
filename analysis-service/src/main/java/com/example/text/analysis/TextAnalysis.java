package com.example.text.analysis;

import java.util.List;

/**
 * Result of analysing one text.
 *
 * @param wordCount      number of words (see {@link TextAnalyzer} for what counts as a word)
 * @param characterCount number of Unicode code points, whitespace included
 * @param byteCount      size of the text encoded as UTF-8
 * @param topWords       up to 10 most frequent words, most frequent first
 * @param sentences      the text split on {@code .}, trimmed, empty pieces dropped
 */
public record TextAnalysis(
        long wordCount,
        long characterCount,
        long byteCount,
        List<WordCount> topWords,
        List<String> sentences) {

    public record WordCount(String word, long count) {
    }
}
