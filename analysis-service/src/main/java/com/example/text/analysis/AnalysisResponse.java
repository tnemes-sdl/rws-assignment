package com.example.text.analysis;

import java.util.List;

/**
 * JSON contract of {@code POST /api/v1/analyses}. Kept separate from {@link TextAnalysis} so the analyzer's
 * internal result can change without breaking callers.
 */
public record AnalysisResponse(Counts counts, List<WordFrequency> topWords, List<String> sentences) {

    public record Counts(long words, long characters, long bytes) {
    }

    public record WordFrequency(String word, long count) {
    }

    static AnalysisResponse from(TextAnalysis analysis) {
        return new AnalysisResponse(
                new Counts(analysis.wordCount(), analysis.characterCount(), analysis.byteCount()),
                analysis.topWords().stream().map(w -> new WordFrequency(w.word(), w.count())).toList(),
                analysis.sentences());
    }
}
