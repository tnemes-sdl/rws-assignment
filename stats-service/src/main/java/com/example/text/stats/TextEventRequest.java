package com.example.text.stats;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Body of {@code POST /api/v1/stats/text-events}, sent by analysis-service after each analysis. Zero is valid:
 * a non-blank text can contain no words (e.g. only emoji).
 */
public record TextEventRequest(@NotNull @PositiveOrZero Integer wordCount) {
}
