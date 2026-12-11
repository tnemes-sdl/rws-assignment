package com.example.text.analysis;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP contract of the analysis resource: web layer only, with the real (pure, fast) {@link TextAnalyzer}.
 * The analysis rules themselves are covered in {@link TextAnalyzerTest}; here we check mapping, status codes,
 * media types and the JSON shape.
 */
@WebMvcTest(AnalysisController.class)
@Import(TextAnalyzer.class)
class AnalysisControllerTest {

    private static final String URL = "/api/v1/analyses";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void plainTextReturns200WithCountsTopWordsAndSentences() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content("The cat. The dog."))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.counts.words").value(4))
                .andExpect(jsonPath("$.counts.characters").value(17))
                .andExpect(jsonPath("$.counts.bytes").value(17))
                .andExpect(jsonPath("$.topWords[0].word").value("the"))
                .andExpect(jsonPath("$.topWords[0].count").value(2))
                .andExpect(jsonPath("$.topWords.length()").value(3))
                .andExpect(jsonPath("$.sentences[0]").value("The cat"))
                .andExpect(jsonPath("$.sentences[1]").value("The dog"))
                .andExpect(jsonPath("$.sentences.length()").value(2));
    }

    @Test
    void bodyWithoutCharsetIsDecodedAsUtf8() throws Exception {
        // "naïve 🍕" as UTF-8 bytes, Content-Type without charset: 7 code points, 11 bytes.
        mockMvc.perform(post(URL)
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("naïve 🍕".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.characters").value(7))
                .andExpect(jsonPath("$.counts.bytes").value(11))
                .andExpect(jsonPath("$.topWords[0].word").value("naïve"));
    }

    @Test
    void blankTextReturns400ProblemDetail() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content(" \n\t "))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail", containsString("must not be blank")));
    }

    @Test
    void emptyBodyReturns400ProblemDetail() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content(""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void jsonBodyReturns415ProblemDetail() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hello\"}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(415));
    }

    @Test
    void missingContentTypeReturns415() throws Exception {
        mockMvc.perform(post(URL).content("hello"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void unsupportedAcceptReturns406() throws Exception {
        mockMvc.perform(post(URL)
                        .contentType(MediaType.TEXT_PLAIN)
                        .accept(MediaType.APPLICATION_XML)
                        .content("hello"))
                .andExpect(status().isNotAcceptable());
    }

    @Test
    void getIsNotAllowedAndAdvertisesPost() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, "POST"));
    }
}
