package com.example.text.stats;

/** JSON contract of {@code GET /api/v1/stats}: (a) total words, (b) average per text, (c) same over the last 60 s. */
public record StatsResponse(long totalWords, long totalTexts, double averageWordsPerText, Window lastMinute) {

    public record Window(long texts, long words, double averageWordsPerText) {
    }

    static StatsResponse from(StatsService.Stats stats) {
        EventAggregate all = stats.allTime();
        EventAggregate recent = stats.lastMinute();
        return new StatsResponse(all.words(), all.texts(), all.averageWordsPerText(),
                new Window(recent.texts(), recent.words(), recent.averageWordsPerText()));
    }
}
