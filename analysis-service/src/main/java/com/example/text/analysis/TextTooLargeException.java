package com.example.text.analysis;

import org.springframework.util.unit.DataSize;

/** The submitted text exceeds the configured size limit. Mapped to 413. */
public class TextTooLargeException extends RuntimeException {

    public TextTooLargeException(DataSize limit) {
        super("text exceeds the limit of " + limit.toBytes() + " bytes");
    }
}
