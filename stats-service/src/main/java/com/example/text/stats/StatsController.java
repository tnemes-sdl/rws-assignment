package com.example.text.stats;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stats")
public class StatsController {

    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    /**
     * Internal endpoint for analysis-service. 204, not 201: events are not exposed as individual resources,
     * so there is no URL to put in a Location header.
     */
    @PostMapping(path = "/text-events", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void recordTextEvent(@Valid @RequestBody TextEventRequest request) {
        statsService.record(request.wordCount());
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public StatsResponse stats() {
        return StatsResponse.from(statsService.current());
    }
}
