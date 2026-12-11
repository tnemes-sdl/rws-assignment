-- Runs on every start (spring.sql.init.mode=always), hence IF NOT EXISTS.
-- MySQL syntax; H2 runs it in MODE=MySQL. created_at is always set by the application (one clock for writes
-- and window queries); the DEFAULT only covers rows inserted by hand.
-- The (created_at, word_count) index covers the 60-second window query: an index-only range scan.
CREATE TABLE IF NOT EXISTS text_events (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    word_count  INT NOT NULL,
    created_at  TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX idx_created_at_word_count (created_at, word_count)
);
