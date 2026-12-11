package com.example.text.analysis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Service;

/**
 * Use case "analyse a text": compute the analysis, then report its word count to stats-service.
 * Reporting is best-effort (PLAN.md D3): the caller asked for an analysis, and stats are secondary, so a
 * stats-service outage is logged but never fails the request. Only successful analyses are reported (D10).
 */
@Service
public class TextAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(TextAnalysisService.class);

    private final TextAnalyzer analyzer;
    private final StatsClient statsClient;

    public TextAnalysisService(TextAnalyzer analyzer, StatsClient statsClient) {
        this.analyzer = analyzer;
        this.statsClient = statsClient;
    }

    public TextAnalysis analyze(String text) {
        TextAnalysis analysis = analyzer.analyze(text);
        try {
            // Safe narrowing: the 5 MB input limit caps a text at about 2.6 million words.
            statsClient.recordTextEvent(Math.toIntExact(analysis.wordCount()));
        } catch (StatsReportException e) {
            // Warn without the stack trace (during an outage this happens on every request), but name the root
            // cause, e.g. java.net.ConnectException. toString(): SLF4J treats a trailing Throwable argument as
            // "log this exception" and would print the full stack trace instead of filling the placeholder.
            log.warn("Stats not updated (best-effort): {} ({})", e.getMessage(),
                    NestedExceptionUtils.getMostSpecificCause(e).toString());
        }
        return analysis;
    }
}
