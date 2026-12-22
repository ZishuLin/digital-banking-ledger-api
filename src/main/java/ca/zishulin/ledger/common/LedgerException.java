package ca.zishulin.ledger.common;

import org.springframework.http.HttpStatus;

/** Base class for expected business errors; the status is used by the global handler. */
public class LedgerException extends RuntimeException {
    private final HttpStatus status;

    public LedgerException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    public static LedgerException badRequest(String message) {
        return new LedgerException(HttpStatus.BAD_REQUEST, message);
    }

    public static LedgerException unauthorized(String message) {
        return new LedgerException(HttpStatus.UNAUTHORIZED, message);
    }

    public static LedgerException notFound(String message) {
        return new LedgerException(HttpStatus.NOT_FOUND, message);
    }

    public static LedgerException conflict(String message) {
        return new LedgerException(HttpStatus.CONFLICT, message);
    }

    public static LedgerException unprocessable(String message) {
        return new LedgerException(HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
