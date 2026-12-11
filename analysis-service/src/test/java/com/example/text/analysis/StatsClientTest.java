package com.example.text.analysis;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.RestClientTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/**
 * Contract of the outbound call (URL, method, JSON body, status mapping) without a running stats-service.
 * MockRestServiceServer replaces the HTTP layer, so timeouts are covered separately in {@link StatsClientTimeoutTest}.
 */
@RestClientTest(components = StatsClient.class, properties = "clients.stats-service.base-url=http://stats-service")
class StatsClientTest {

    @Autowired
    private StatsClient client;

    @Autowired
    private MockRestServiceServer server;

    @Test
    void postsTheWordCountAsJson() {
        server.expect(requestTo("http://stats-service/api/v1/stats/text-events"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"wordCount\": 42}", true))
                .andRespond(withNoContent());

        assertThatCode(() -> client.recordTextEvent(42)).doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void serverErrorBecomesStatsReportException() {
        server.expect(requestTo("http://stats-service/api/v1/stats/text-events"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.recordTextEvent(1)).isInstanceOf(StatsReportException.class);
    }

    @Test
    void clientErrorAlsoBecomesStatsReportException() {
        // A 400 would mean the two services disagree on the contract; still not the analysis caller's problem.
        server.expect(requestTo("http://stats-service/api/v1/stats/text-events"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> client.recordTextEvent(1)).isInstanceOf(StatsReportException.class);
    }

    @Test
    void connectionFailureBecomesStatsReportException() {
        server.expect(requestTo("http://stats-service/api/v1/stats/text-events"))
                .andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> client.recordTextEvent(1))
                .isInstanceOf(StatsReportException.class)
                .hasRootCauseMessage("Connection refused");
    }
}
