package ca.zishulin.ledger.common;

import org.springframework.http.HttpStatus;

public class ConcurrencyConflictException extends LedgerException {
    public ConcurrencyConflictException() {
        super(HttpStatus.CONFLICT, "The account is busy. Retry with the same Idempotency-Key.");
    }
}
