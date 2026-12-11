package com.example.text.stats;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * SQL access to {@code text_events} (schema.sql). One row per analysed text; statistics are aggregated by the
 * database (PLAN.md D6, D10). Timestamps are stored as UTC wall-clock time, so the JVM's default time zone can
 * never shift the 60-second window.
 */
@Repository
public class TextEventRepository {

    // COALESCE: SUM and AVG return NULL on an empty set.
    private static final String AGGREGATE =
            "SELECT COUNT(*), COALESCE(SUM(word_count), 0), COALESCE(AVG(word_count), 0) FROM text_events";

    private static final RowMapper<EventAggregate> TO_AGGREGATE =
            (rs, row) -> new EventAggregate(rs.getLong(1), rs.getLong(2), rs.getDouble(3));

    private final JdbcClient jdbc;

    public TextEventRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void save(int wordCount, Instant createdAt) {
        jdbc.sql("INSERT INTO text_events (word_count, created_at) VALUES (:wordCount, :createdAt)")
                .param("wordCount", wordCount)
                .param("createdAt", toUtc(createdAt))
                .update();
    }

    /** All time. A full table scan: fine for small volumes; README describes the rollup-table improvement. */
    public EventAggregate totals() {
        return jdbc.sql(AGGREGATE).query(TO_AGGREGATE).single();
    }

    /**
     * Events at or after {@code from}. Served by the (created_at, word_count) index as an index-only range scan,
     * so the cost depends on recent events, not on the table size.
     */
    public EventAggregate since(Instant from) {
        return jdbc.sql(AGGREGATE + " WHERE created_at >= :from")
                .param("from", toUtc(from))
                .query(TO_AGGREGATE)
                .single();
    }

    private static LocalDateTime toUtc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
