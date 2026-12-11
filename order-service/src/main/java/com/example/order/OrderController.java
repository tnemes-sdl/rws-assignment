package com.example.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    record CreateOrder(@NotNull Long productId, @Min(1) @Max(1000) int quantity) {
    }

    private final OrderRepository repository;
    private final ProductClient productClient;

    public OrderController(OrderRepository repository, ProductClient productClient) {
        this.repository = repository;
        this.productClient = productClient;
    }

    /** No DB transaction is held open during the remote call. */
    @PostMapping
    public ResponseEntity<PurchaseOrder> create(@Valid @RequestBody CreateOrder request) {
        var product = productClient.findProduct(request.productId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Product " + request.productId() + " does not exist"));
        var total = product.price().multiply(BigDecimal.valueOf(request.quantity()));
        var saved = repository.save(new PurchaseOrder(product.id(), request.quantity(), total));
        var location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(saved.getId()).toUri();
        return ResponseEntity.created(location).body(saved);
    }

    @GetMapping("/{id}")
    public PurchaseOrder get(@PathVariable Long id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Order " + id + " not found"));
    }
}
