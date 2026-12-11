package com.example.text.stats;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

/**
 * Statistics logic against the real SQL (H2 in MySQL mode, in memory), with a clock the test controls.
 * Not transactional: the concurrency test writes from other threads, so each test starts from an empty table instead.
 */
@JdbcTest(properties = "spring.datasource.url=jdbc:h2:mem:stats-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TextEventRepository.class, StatsService.class, StatsServiceTest.TestClock.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class StatsServiceTest {

    private static final Instant T0 = Instant.parse("2026-01-01T12:00:00Z");

    @TestConfiguration
    static class TestClock {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(T0);
        }
    }

    @Autowired
    private StatsService stats;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void emptyTableAndResetClock() {
        jdbc.sql("DELETE FROM text_events").update();
        clock.advance(Duration.between(clock.instant(), T0));
    }

    @Test
    void noTextsGivesZeros() {
        StatsService.Stats current = stats.current();

        assertThat(current.allTime()).isEqualTo(new EventAggregate(0, 0, 0.0));
        assertThat(current.lastMinute()).isEqualTo(new EventAggregate(0, 0, 0.0));
    }

    @Test
    void totalsAndAverageCoverAllTexts() {
        stats.record(1);
        stats.record(2);
        stats.record(0);

        // 3 / 3 = 1.0 would hide integer division; 1 and 2 alone must average 1.5.
        assertThat(stats.current().allTime()).isEqualTo(new EventAggregate(3, 3, 1.0));
        jdbc.sql("DELETE FROM text_events WHERE word_count = 0").update();
        assertThat(stats.current().allTime().averageWordsPerText()).isEqualTo(1.5);
    }

    @Test
    void eventExactly60SecondsOldIsInTheWindowOneMillisecondLaterItIsNot() {
        stats.record(10);

        clock.advance(Duration.ofSeconds(60));
        assertThat(stats.current().lastMinute()).isEqualTo(new EventAggregate(1, 10, 10.0));

        clock.advance(Duration.ofMillis(1));
        StatsService.Stats current = stats.current();
        assertThat(current.lastMinute()).isEqualTo(new EventAggregate(0, 0, 0.0));
        assertThat(current.allTime()).isEqualTo(new EventAggregate(1, 10, 10.0));
    }

    @Test
    void windowAverageUsesOnlyRecentTexts() {
        stats.record(100);                       // t0
        clock.advance(Duration.ofSeconds(30));
        stats.record(2);                         // t0 + 30 s
        stats.record(4);
        clock.advance(Duration.ofSeconds(31));   // now t0 + 61 s: the first event has left the window

        StatsService.Stats current = stats.current();

        assertThat(current.lastMinute()).isEqualTo(new EventAggregate(2, 6, 3.0));
        assertThat(current.allTime().texts()).isEqualTo(3);
        assertThat(current.allTime().averageWordsPerText()).isCloseTo(106 / 3.0, within(1e-9));
    }

    @Test
    void concurrentRecordsAreAllCounted() throws Exception {
        int threads = 8;
        int perThread = 50;
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            tasks.add(() -> {
                for (int i = 0; i < perThread; i++) {
                    stats.record(3);
                }
                return null;
            });
        }

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (Future<Void> done : pool.invokeAll(tasks)) {
                done.get();   // rethrows any failure from a worker thread
            }
        }

        assertThat(stats.current().allTime()).isEqualTo(new EventAggregate(400, 1200, 3.0));
    }

    @Test
    void negativeWordCountIsRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> stats.record(-1));
    }
}
