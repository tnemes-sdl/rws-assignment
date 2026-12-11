package com.example.text.analysis;

/** The submitted text cannot be analysed: blank, or not valid UTF-8. Mapped to 400. */
public class InvalidTextException extends RuntimeException {

    public InvalidTextException(String message) {
        super(message);
    }
}
