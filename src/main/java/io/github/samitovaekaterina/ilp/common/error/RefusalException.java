package io.github.samitovaekaterina.ilp.common.error;

import java.time.Duration;

/** A request the application refuses for a reason from the list of error names. */
public class RefusalException extends RuntimeException {

    private final ErrorCode errorCode;

    private final Duration retryAfter;

    public RefusalException(ErrorCode errorCode) {
        this(errorCode, null);
    }

    /** A refusal that passes with time: the answer tells the client how long to wait. */
    public RefusalException(ErrorCode errorCode, Duration retryAfter) {
        super(errorCode.getCode());
        this.errorCode = errorCode;
        this.retryAfter = retryAfter;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public Duration getRetryAfter() {
        return retryAfter;
    }
}
