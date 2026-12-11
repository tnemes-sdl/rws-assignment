package com.example.text.analysis;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * The single place where errors become RFC 9457 problem details (PLAN.md D5). Extending
 * {@link ResponseEntityExceptionHandler} keeps Spring's standard mapping (400 missing part, 404, 405, 406, 413
 * multipart limit, 415, ...); the handlers below add the application's own errors. Their messages are written by
 * us, so they are safe and useful to return to the caller.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(InvalidTextException.class)
    ProblemDetail handleInvalidText(InvalidTextException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(TextTooLargeException.class)
    ProblemDetail handleTextTooLarge(TextTooLargeException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.PAYLOAD_TOO_LARGE, ex.getMessage());
    }
}
