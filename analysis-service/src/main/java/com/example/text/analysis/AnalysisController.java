package com.example.text.analysis;

import jakarta.validation.constraints.NotBlank;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Analysis resource (PLAN.md D4). {@code POST} because the text travels in the body; {@code 200} rather than
 * {@code 201} because nothing is stored: the analysis is a computation, not a new resource.
 */
@RestController
@RequestMapping("/api/v1/analyses")
public class AnalysisController {

    private final TextAnalyzer analyzer;

    public AnalysisController(TextAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    /** Raw text in the body. Spring Boot decodes {@code text/plain} without a charset parameter as UTF-8. */
    @PostMapping(consumes = MediaType.TEXT_PLAIN_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public AnalysisResponse analyzeText(@RequestBody @NotBlank(message = "text must not be blank") String text) {
        return AnalysisResponse.from(analyzer.analyze(text));
    }
}
