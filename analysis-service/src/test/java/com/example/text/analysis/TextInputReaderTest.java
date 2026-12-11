package com.example.text.analysis;

import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Plain unit tests with a tiny 10-byte limit so the boundaries are easy to see. */
class TextInputReaderTest {

    private final TextInputReader reader = new TextInputReader(DataSize.ofBytes(10));

    private static InputStream bytes(byte... b) {
        return new ByteArrayInputStream(b);
    }

    private static InputStream utf8(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void decodesValidUtf8() {
        assertThat(reader.read(utf8("ï 🍕"))).isEqualTo("ï 🍕");   // 2 + 1 + 4 = 7 bytes
    }

    @Test
    void acceptsExactlyTheLimit() {
        assertThat(reader.read(utf8("0123456789"))).isEqualTo("0123456789");
    }

    @Test
    void rejectsOneByteOverTheLimit() {
        assertThatThrownBy(() -> reader.read(utf8("0123456789X")))
                .isInstanceOf(TextTooLargeException.class)
                .hasMessage("text exceeds the limit of 10 bytes");
    }

    @Test
    void rejectsInvalidUtf8InsteadOfReplacingIt() {
        // 0xC3 starts a 2-byte sequence, 0x28 ('(') is not a valid continuation byte.
        assertThatThrownBy(() -> reader.read(bytes((byte) 'a', (byte) 0xC3, (byte) 0x28)))
                .isInstanceOf(InvalidTextException.class)
                .hasMessage("text is not valid UTF-8");
    }

    @Test
    void stripsLeadingByteOrderMark() {
        assertThat(reader.read(bytes((byte) 0xEF, (byte) 0xBB, (byte) 0xBF, (byte) 'h', (byte) 'i')))
                .isEqualTo("hi");
    }

    @Test
    void rejectsBlankText() {
        assertThatThrownBy(() -> reader.read(utf8(" \n\t")))
                .isInstanceOf(InvalidTextException.class)
                .hasMessage("text must not be blank");
    }

    @Test
    void rejectsEmptyInputAndBomOnly() {
        assertThatThrownBy(() -> reader.read(bytes())).isInstanceOf(InvalidTextException.class);
        assertThatThrownBy(() -> reader.read(bytes((byte) 0xEF, (byte) 0xBB, (byte) 0xBF)))
                .isInstanceOf(InvalidTextException.class);
    }

    @Test
    void readFailureIsNotSwallowed() {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("connection reset");
            }
        };

        assertThatThrownBy(() -> reader.read(broken))
                .isInstanceOf(UncheckedIOException.class)
                .hasRootCauseMessage("connection reset");
    }
}
