package com.example.text.analysis;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * HTTP client for stats-service (PLAN.md D2). The base URL and the connect/read timeouts come from configuration
 * ({@code clients.stats-service.base-url}, {@code spring.http.client.*}) via Spring Boot's {@link RestClient.Builder}.
 * This class only translates; whether a failure matters is decided by the caller ({@link TextAnalysisService}).
 */
@Component
public class StatsClient {

    /** Request body; mirrors stats-service's TextEventRequest. No shared library: each service owns its contract. */
    record TextEvent(int wordCount) {
    }

    private final RestClient restClient;

    public StatsClient(RestClient.Builder builder, @Value("${clients.stats-service.base-url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    /** @throws StatsReportException on any non-2xx status, timeout or connection failure */
    public void recordTextEvent(int wordCount) {
        try {
            restClient.post()
                    .uri("/api/v1/stats/text-events")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new TextEvent(wordCount))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            throw new StatsReportException("stats-service did not accept the text event", e);
        }
    }
}
