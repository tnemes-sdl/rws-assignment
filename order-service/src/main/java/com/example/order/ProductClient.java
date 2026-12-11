package com.example.order;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

/** HTTP client for product-service; the base URL comes from configuration. */
@Component
public class ProductClient {

    public record ProductView(Long id, String name, BigDecimal price) {
    }

    private final RestClient restClient;

    public ProductClient(RestClient.Builder builder,
                         @Value("${clients.product-service.base-url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    /** Empty on 404; any other failure (5xx, 4xx, timeout, connection refused) becomes 503. */
    public Optional<ProductView> findProduct(Long id) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/api/products/{id}", id)
                    .retrieve()
                    .body(ProductView.class));
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "product-service is unavailable", ex);
        }
    }
}
