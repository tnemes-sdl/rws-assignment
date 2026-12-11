package com.example.text.stats;

import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Records text events and computes the statistics (PLAN.md D10). Time comes from an injected {@link Clock}: it
 * stamps every event and defines "the last 60 seconds", so writes and reads agree on one clock, and tests can move
 * time instead of sleeping.
 */
@Service
public class StatsService {

    static final Duration WINDOW = Duration.ofSeconds(60);

    private final TextEventRepository repository;
    private final Clock clock;

    public StatsService(TextEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public void record(int wordCount) {
        if (wordCount < 0) {
            throw new IllegalArgumentException("wordCount must not be negative: " + wordCount);
        }
        // Millisecond precision to match TIMESTAMP(3), so the stored value equals the one we reason about.
        repository.save(wordCount, now());
    }

    public Stats current() {
        Instant now = now();
        return new Stats(repository.totals(), repository.since(now.minus(WINDOW)));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    /** All-time aggregate and the aggregate over the last 60 seconds (window start inclusive). */
    public record Stats(EventAggregate allTime, EventAggregate lastMinute) {
    }
}
