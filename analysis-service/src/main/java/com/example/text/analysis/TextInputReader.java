package com.example.text.analysis;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * Turns client bytes (raw body or uploaded file) into text the analyzer accepts (PLAN.md D10, D11).
 * Shared by both inputs so they behave the same: same size limit, same decoding, same errors.
 */
@Component
public class TextInputReader {

    private static final char BYTE_ORDER_MARK = '﻿';

    private final DataSize maxSize;

    public TextInputReader(@Value("${analysis.max-text-size}") DataSize maxSize) {
        this.maxSize = maxSize;
    }

    /** Reads at most the limit; the caller owns (and closes) the stream. */
    public String read(InputStream in) {
        String text = decodeUtf8(readAtMostLimit(in));
        if (!text.isEmpty() && text.charAt(0) == BYTE_ORDER_MARK) {
            // Editors such as Notepad prefix UTF-8 files with a BOM; it is not part of the text.
            text = text.substring(1);
        }
        if (text.isBlank()) {
            throw new InvalidTextException("text must not be blank");
        }
        return text;
    }

    private byte[] readAtMostLimit(InputStream in) {
        int limit = Math.toIntExact(maxSize.toBytes());
        try {
            // One byte past the limit is enough to know it was exceeded, without buffering
            // an arbitrarily large body in memory.
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) {
                throw new TextTooLargeException(maxSize);
            }
            return bytes;
        } catch (IOException e) {
            throw new UncheckedIOException("failed to read request body", e);
        }
    }

    /**
     * Strict decoding: invalid UTF-8 is rejected instead of being silently replaced with U+FFFD, which would
     * corrupt the counts without the caller noticing. A new decoder per call because decoders are not thread-safe.
     */
    private static String decodeUtf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new InvalidTextException("text is not valid UTF-8");
        }
    }
}
