package com.example.text.analysis;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP contract of the analysis resource: web layer only, with the real (pure, fast) {@link TextAnalyzer}.
 * The analysis rules themselves are covered in {@link TextAnalyzerTest}; here we check mapping, status codes,
 * media types and the JSON shape. The outbound {@link StatsClient} is mocked: no stats-service is running.
 */
@WebMvcTest(AnalysisController.class)
@Import({TextAnalyzer.class, TextInputReader.class, TextAnalysisService.class})
class AnalysisControllerTest {

    private static final String URL = "/api/v1/analyses";
    /** The real configured limit (application.yml: analysis.max-text-size = 5MB, binary units). */
    private static final int LIMIT = 5 * 1024 * 1024;
    private static final byte[] INVALID_UTF8 = {(byte) 'a', (byte) 0xC3, (byte) 0x28};

    private static byte[] letters(int size) {
        byte[] bytes = new byte[size];
        Arrays.fill(bytes, (byte) 'a');
        return bytes;
    }

    private static MockMultipartFile textFile(byte[] content) {
        return new MockMultipartFile("file", "sample.txt", MediaType.TEXT_PLAIN_VALUE, content);
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StatsClient statsClient;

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

    // --- size limit and decoding, raw text ---

    @Test
    void rawTextAtExactlyTheLimitIsAccepted() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content(letters(LIMIT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.bytes").value(LIMIT));
    }

    @Test
    void rawTextOverTheLimitReturns413ProblemDetail() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content(letters(LIMIT + 1)))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("text exceeds the limit of " + LIMIT + " bytes"));
    }

    @Test
    void rawTextWithInvalidUtf8Returns400() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content(INVALID_UTF8))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("text is not valid UTF-8"));
    }

    // --- file upload ---

    @Test
    void uploadedFileReturnsTheSameAnalysisAsRawText() throws Exception {
        mockMvc.perform(multipart(URL).file(textFile("The cat. The dog.".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.counts.words").value(4))
                .andExpect(jsonPath("$.counts.characters").value(17))
                .andExpect(jsonPath("$.topWords[0].word").value("the"))
                .andExpect(jsonPath("$.sentences.length()").value(2));
    }

    @Test
    void uploadedFileWithByteOrderMarkIsNotCountedAsCharacter() throws Exception {
        byte[] withBom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, (byte) 'h', (byte) 'i'};

        mockMvc.perform(multipart(URL).file(textFile(withBom)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.characters").value(2))
                .andExpect(jsonPath("$.counts.bytes").value(2));
    }

    @Test
    void missingFilePartReturns400ProblemDetail() throws Exception {
        mockMvc.perform(multipart(URL).file(new MockMultipartFile("document", "a.txt", "text/plain", new byte[]{'x'})))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail", containsString("file")));
    }

    @Test
    void oversizedFileReturns413() throws Exception {
        mockMvc.perform(multipart(URL).file(textFile(letters(LIMIT + 1))))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void fileWithInvalidUtf8Returns400() throws Exception {
        mockMvc.perform(multipart(URL).file(textFile(INVALID_UTF8)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("text is not valid UTF-8"));
    }

    @Test
    void blankFileReturns400() throws Exception {
        mockMvc.perform(multipart(URL).file(textFile("  \n".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("text must not be blank"));
    }

    // --- reporting to stats-service (PLAN.md D3, D10) ---

    @Test
    void successfulAnalysisReportsItsWordCount() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content("The cat. The dog."))
                .andExpect(status().isOk());

        verify(statsClient).recordTextEvent(4);
    }

    @Test
    void uploadedFileIsReportedToo() throws Exception {
        mockMvc.perform(multipart(URL).file(textFile("one two".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isOk());

        verify(statsClient).recordTextEvent(2);
    }

    @Test
    void analysisStillReturns200WhenStatsServiceIsDown() throws Exception {
        willThrow(new StatsReportException("down", new ResourceAccessException("Connection refused")))
                .given(statsClient).recordTextEvent(anyInt());

        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content("The cat. The dog."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.words").value(4));
    }

    @Test
    void rejectedInputIsNotReported() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content("   "))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content(INVALID_UTF8))
                .andExpect(status().isBadRequest());

        verify(statsClient, never()).recordTextEvent(anyInt());
    }
}
