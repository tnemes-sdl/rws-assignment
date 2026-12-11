package com.example.text.stats;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP contract of the stats resource. The service is mocked: the statistics themselves are covered by
 * {@link StatsServiceTest}; here we check mapping, validation, status codes and the JSON shape.
 */
@WebMvcTest(StatsController.class)
class StatsControllerTest {

    private static final String EVENTS = "/api/v1/stats/text-events";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StatsService statsService;

    private org.springframework.test.web.servlet.ResultActions postEvent(String json) throws Exception {
        return mockMvc.perform(post(EVENTS).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void validEventIsRecordedAndReturns204() throws Exception {
        postEvent("{\"wordCount\": 42}")
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(statsService).record(42);
    }

    @Test
    void zeroWordsIsAValidEvent() throws Exception {
        postEvent("{\"wordCount\": 0}").andExpect(status().isNoContent());

        verify(statsService).record(0);
    }

    @Test
    void missingWordCountReturns400NamingTheField() throws Exception {
        postEvent("{}")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("wordCount: must not be null"));

        verify(statsService, never()).record(anyInt());
    }

    @Test
    void negativeWordCountReturns400() throws Exception {
        postEvent("{\"wordCount\": -1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("wordCount: must be greater than or equal to 0")));
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        postEvent("{\"wordCount\": ").andExpect(status().isBadRequest());
    }

    @Test
    void nonJsonBodyReturns415() throws Exception {
        mockMvc.perform(post(EVENTS).contentType(MediaType.TEXT_PLAIN).content("42"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void statsReturnTotalsAverageAndLastMinute() throws Exception {
        given(statsService.current()).willReturn(new StatsService.Stats(
                new EventAggregate(3, 106, 106 / 3.0),
                new EventAggregate(2, 6, 3.0)));

        mockMvc.perform(get("/api/v1/stats"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.totalWords").value(106))
                .andExpect(jsonPath("$.totalTexts").value(3))
                .andExpect(jsonPath("$.averageWordsPerText").value(106 / 3.0))
                .andExpect(jsonPath("$.lastMinute.texts").value(2))
                .andExpect(jsonPath("$.lastMinute.words").value(6))
                .andExpect(jsonPath("$.lastMinute.averageWordsPerText").value(3.0));
    }

    @Test
    void unreachableStoreReturns503WithoutLeakingDetails() throws Exception {
        given(statsService.current()).willThrow(new DataAccessResourceFailureException("jdbc:h2:file:/secret/path"));

        mockMvc.perform(get("/api/v1/stats"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("statistics store is unavailable"));
    }

    @Test
    void recordingFailureAlsoReturns503() throws Exception {
        willThrow(new DataAccessResourceFailureException("down")).given(statsService).record(5);

        postEvent("{\"wordCount\": 5}").andExpect(status().isServiceUnavailable());
    }
}
