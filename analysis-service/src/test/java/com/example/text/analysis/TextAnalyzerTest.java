package com.example.text.analysis;

import com.example.text.analysis.TextAnalysis.WordCount;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/** Plain unit tests, no Spring context: the analyzer has no dependencies. Rules are PLAN.md D7–D9. */
class TextAnalyzerTest {

    private final TextAnalyzer analyzer = new TextAnalyzer();

    @Nested
    class Counts {

        @Test
        void asciiTextHasEqualCharacterAndByteCounts() {
            TextAnalysis result = analyzer.analyze("Hello world.");

            assertThat(result.wordCount()).isEqualTo(2);
            assertThat(result.characterCount()).isEqualTo(12);
            assertThat(result.byteCount()).isEqualTo(12);
        }

        @Test
        void charactersAreCodePointsAndBytesAreUtf8() {
            // n a ï v e ␠ 🍕 = 7 code points; String.length() would say 8 (🍕 is a surrogate pair).
            // UTF-8: ï = 2 bytes, 🍕 = 4 bytes → 5 + 2 + 4 = 11. The emoji is not a word.
            TextAnalysis result = analyzer.analyze("naïve 🍕");

            assertThat(result.wordCount()).isEqualTo(1);
            assertThat(result.characterCount()).isEqualTo(7);
            assertThat(result.byteCount()).isEqualTo(11);
        }

        @Test
        void combiningAccentStaysInsideTheWordButCountsAsItsOwnCodePoint() {
            // "café" written as e + U+0301 (combining acute accent): one word, 5 code points, 6 bytes.
            TextAnalysis result = analyzer.analyze("café");

            assertThat(result.wordCount()).isEqualTo(1);
            assertThat(result.topWords()).containsExactly(new WordCount("café", 1));
            assertThat(result.characterCount()).isEqualTo(5);
            assertThat(result.byteCount()).isEqualTo(6);
        }

        @Test
        void emptyTextGivesZerosAndEmptyLists() {
            assertThat(analyzer.analyze("")).isEqualTo(new TextAnalysis(0, 0, 0, List.of(), List.of()));
        }

        @Test
        void whitespaceIsCountedAsCharactersButNotAsWords() {
            TextAnalysis result = analyzer.analyze(" \n\t");

            assertThat(result.wordCount()).isZero();
            assertThat(result.characterCount()).isEqualTo(3);
            assertThat(result.byteCount()).isEqualTo(3);
            assertThat(result.sentences()).isEmpty();
        }

        @Test
        void nullTextIsRejected() {
            assertThatNullPointerException().isThrownBy(() -> analyzer.analyze(null));
        }
    }

    @Nested
    class Words {

        @ParameterizedTest(name = "[{index}] \"{0}\" has {1} words")
        @CsvSource(delimiter = '|', textBlock = """
                Hello, world! Hello?               | 3
                don't well-known rock'n'roll       | 3
                don’t                              | 1
                'quoted' -dash- trailing- end'     | 4
                3.14 is pi                         | 4
                a--b                               | 2
                snake_case                         | 2
                🍕 🍕 !!! ...                       | 0
                """)
        void wordsAreRunsOfLettersAndDigitsWithInnerApostrophesAndHyphens(String text, long expected) {
            assertThat(analyzer.analyze(text).wordCount()).isEqualTo(expected);
        }

        @Test
        void tabsAndNewlinesSeparateWords() {
            assertThat(analyzer.analyze("  multiple   spaces\nand\ttabs ").wordCount()).isEqualTo(4);
        }

        @Test
        void languagesWithoutSpacesCountOneWordPerRun() {
            // Documents the known limitation (PLAN.md D7): Japanese needs a dictionary-based tokenizer.
            assertThat(analyzer.analyze("日本語のテキスト").wordCount()).isEqualTo(1);
            assertThat(analyzer.analyze("日本語 テキスト").wordCount()).isEqualTo(2);
        }
    }

    @Nested
    class TopWords {

        @Test
        void countingIsCaseInsensitiveAndReportsLowerCase() {
            assertThat(analyzer.analyze("The the THE cat.").topWords())
                    .containsExactly(new WordCount("the", 3), new WordCount("cat", 1));
        }

        @Test
        void tiesAreOrderedAlphabetically() {
            assertThat(analyzer.analyze("b a c b a c d").topWords()).containsExactly(
                    new WordCount("a", 2), new WordCount("b", 2), new WordCount("c", 2), new WordCount("d", 1));
        }

        @Test
        void keepsOnlyTheTenMostFrequent() {
            // a ×12, b ×11, … l ×1: k and l fall outside the top 10.
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                text.append(String.valueOf((char) ('a' + i)).concat(" ").repeat(12 - i));
            }

            List<WordCount> top = analyzer.analyze(text.toString()).topWords();

            assertThat(top).hasSize(TextAnalyzer.TOP_WORDS_LIMIT);
            assertThat(top.getFirst()).isEqualTo(new WordCount("a", 12));
            assertThat(top.getLast()).isEqualTo(new WordCount("j", 3));
        }

        @Test
        void tieAtTheCutOffIsDecidedAlphabetically() {
            // 11 words, all once: the alphabetically last ("k") is the one left out, whatever the input order.
            List<WordCount> top = analyzer.analyze("k j i h g f e d c b a").topWords();

            assertThat(top).extracting(WordCount::word)
                    .containsExactly("a", "b", "c", "d", "e", "f", "g", "h", "i", "j");
        }

        @Test
        void wordsWithApostrophesAreCountedWhole() {
            assertThat(analyzer.analyze("Don't don't stop").topWords())
                    .containsExactly(new WordCount("don't", 2), new WordCount("stop", 1));
        }
    }

    @Nested
    class Sentences {

        static Stream<Arguments> cases() {
            return Stream.of(
                    arguments("One. Two.  Three", List.of("One", "Two", "Three")),
                    arguments("Wait... what.", List.of("Wait", "what")),
                    arguments("No period", List.of("No period")),
                    arguments(".", List.of()),
                    arguments("", List.of()),
                    arguments("e.g. this", List.of("e", "g", "this")),
                    arguments("Line one\nstill one. Two.", List.of("Line one\nstill one", "Two")),
                    arguments("Really? Yes! Done.", List.of("Really? Yes! Done")));
        }

        @ParameterizedTest(name = "[{index}] \"{0}\" -> {1}")
        @MethodSource("cases")
        void splitOnlyOnPeriodTrimAndDropEmptyPieces(String text, List<String> expected) {
            assertThat(analyzer.analyze(text).sentences()).containsExactlyElementsOf(expected);
        }
    }
}
