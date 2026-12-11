package com.example.text.analysis;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/**
 * Analysis resource (PLAN.md D4). {@code POST} because the text travels in the body; {@code 200} rather than
 * {@code 201} because nothing is stored: the analysis is a computation, not a new resource.
 * Both representations (raw text, uploaded file) go through {@link TextInputReader}, so they share one
 * size limit, one decoding and one set of errors.
 */
@RestController
@RequestMapping("/api/v1/analyses")
public class AnalysisController {

    private final TextInputReader reader;
    private final TextAnalysisService analysisService;

    public AnalysisController(TextInputReader reader, TextAnalysisService analysisService) {
        this.reader = reader;
        this.analysisService = analysisService;
    }

    /**
     * Raw UTF-8 text in the body. Taken as a stream rather than a {@code String}: Spring would otherwise read the
     * whole body with no size limit and replace invalid UTF-8 silently. The servlet container owns this stream.
     */
    @PostMapping(consumes = MediaType.TEXT_PLAIN_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public AnalysisResponse analyzeText(InputStream body) {
        return analyze(reader.read(body));
    }

    /** A UTF-8 text file in the multipart part {@code file}. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public AnalysisResponse analyzeFile(@RequestPart("file") MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return analyze(reader.read(in));
        } catch (IOException e) {
            throw new UncheckedIOException("failed to read uploaded file", e);
        }
    }

    private AnalysisResponse analyze(String text) {
        return AnalysisResponse.from(analysisService.analyze(text));
    }
}
