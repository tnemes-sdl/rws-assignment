package com.example.text.analysis;

/** A text event could not be delivered to stats-service (error status, timeout, connection refused, ...). */
public class StatsReportException extends RuntimeException {

    public StatsReportException(String message, Throwable cause) {
        super(message, cause);
    }
}
