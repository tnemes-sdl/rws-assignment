package com.example.order;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.RestClientTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Contract of the outbound call: URL, status mapping and payload, without a running product-service. */
@RestClientTest(components = ProductClient.class,
        properties = "clients.product-service.base-url=http://product-service")
class ProductClientTest {

    @Autowired
    private ProductClient client;

    @Autowired
    private MockRestServiceServer server;

    @Test
    void returnsProductOn200() {
        server.expect(requestTo("http://product-service/api/products/7"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id": 7, "name": "Keyboard", "price": 49.90}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.findProduct(7L))
                .hasValueSatisfying(p -> {
                    assertThat(p.id()).isEqualTo(7L);
                    assertThat(p.price()).isEqualByComparingTo(new BigDecimal("49.90"));
                });
        server.verify();
    }

    @Test
    void returnsEmptyOn404() {
        server.expect(requestTo("http://product-service/api/products/404"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.findProduct(404L)).isEmpty();
    }

    @Test
    void serverErrorBecomes503() {
        server.expect(requestTo("http://product-service/api/products/1"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.findProduct(1L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    void otherClientErrorBecomes503() {
        server.expect(requestTo("http://product-service/api/products/1"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.findProduct(1L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
