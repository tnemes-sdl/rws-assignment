package com.example.text.analysis;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;

/** Plain unit test: real analyzer, mocked HTTP client. Rules: PLAN.md D3 (best-effort) and D10 (what is counted). */
@ExtendWith(MockitoExtension.class)
class TextAnalysisServiceTest {

    @Mock
    private StatsClient statsClient;

    private TextAnalysisService service() {
        return new TextAnalysisService(new TextAnalyzer(), statsClient);
    }

    @Test
    void reportsTheWordCountOfTheAnalysedText() {
        TextAnalysis analysis = service().analyze("one two three");

        assertThat(analysis.wordCount()).isEqualTo(3);
        verify(statsClient).recordTextEvent(3);
    }

    @Test
    void textWithoutWordsIsStillReportedAsATextWithZeroWords() {
        service().analyze("🍕 !!!");

        verify(statsClient).recordTextEvent(0);
    }

    @Test
    void statsFailureDoesNotFailTheAnalysis() {
        willThrow(new StatsReportException("down", new ResourceAccessException("Connection refused")))
                .given(statsClient).recordTextEvent(2);

        TextAnalysis analysis = service().analyze("still works");

        assertThat(analysis.wordCount()).isEqualTo(2);
    }
}
