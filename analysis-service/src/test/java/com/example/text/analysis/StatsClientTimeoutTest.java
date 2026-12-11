package com.example.text.analysis;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Proves the read timeout from configuration really reaches the HTTP client: a real local server accepts the
 * connection but never answers. Without the timeout the call would hang and the preemptive timeout would fail it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.http.client.read-timeout=300ms")
class StatsClientTimeoutTest {

    private static final CountDownLatch RELEASE = new CountDownLatch(1);
    private static final HttpServer SILENT_SERVER = startSilentServer();

    private static HttpServer startSilentServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                try {
                    RELEASE.await();   // hold the request open until the test class is done
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    exchange.close();
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void statsServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("clients.stats-service.base-url",
                () -> "http://localhost:" + SILENT_SERVER.getAddress().getPort());
    }

    @AfterAll
    static void stopServer() {
        RELEASE.countDown();
        SILENT_SERVER.stop(0);
    }

    @Autowired
    private StatsClient client;

    @Test
    void unresponsiveStatsServiceTimesOutInsteadOfHanging() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                assertThatThrownBy(() -> client.recordTextEvent(1)).isInstanceOf(StatsReportException.class));
    }
}
