package ca.zishulin.ledger.idempotency;

import ca.zishulin.ledger.common.ConcurrencyConflictException;
import ca.zishulin.ledger.common.LedgerException;
import ca.zishulin.ledger.config.LedgerProperties;
import ca.zishulin.ledger.transfer.TransactionResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a money movement exactly once per (user, Idempotency-Key) and retries optimistic-lock conflicts.
 *
 * <p>The key is claimed by inserting a row with a unique constraint in the SAME transaction as the
 * ledger entries, so the claim and the money movement commit or roll back together. This class is
 * deliberately not {@code @Transactional}: each retry needs a fresh transaction.
 */
@Component
public class IdempotentExecutor {

    public record Result(TransactionResponse response, boolean replayed) {
    }

    private final IdempotencyRepository repository;
    private final TransactionTemplate transaction;
    private final ObjectMapper json;
    private final MeterRegistry metrics;
    private final int maxAttempts;

    public IdempotentExecutor(IdempotencyRepository repository, PlatformTransactionManager transactionManager,
                              ObjectMapper json, MeterRegistry metrics, LedgerProperties properties) {
        this.repository = repository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.json = json;
        this.metrics = metrics;
        this.maxAttempts = properties.transfer().maxAttempts();
    }

    public Result execute(UUID userId, String key, String requestHash, Supplier<TransactionResponse> action) {
        if (key == null || key.isBlank() || key.length() > 100) {
            throw LedgerException.badRequest("Idempotency-Key must be 1-100 characters");
        }
        for (int attempt = 1; ; attempt++) {
            Optional<Result> replay = findReplay(userId, key, requestHash);
            if (replay.isPresent()) {
                return replay.get();
            }
            try {
                return transaction.execute(status -> runOnce(userId, key, requestHash, action));
            } catch (DataIntegrityViolationException e) {
                // A concurrent request with the same key committed first: return its result.
                return findReplay(userId, key, requestHash).orElseThrow(() -> e);
            } catch (ConcurrencyFailureException e) {
                // Covers optimistic-lock failures and database deadlocks.
                metrics.counter("ledger.transfer.conflicts").increment();
                if (attempt >= maxAttempts) {
                    throw new ConcurrencyConflictException();
                }
                backOff(attempt);
            }
        }
    }

    private Result runOnce(UUID userId, String key, String requestHash, Supplier<TransactionResponse> action) {
        IdempotencyRecord record = repository.saveAndFlush(new IdempotencyRecord(userId, key, requestHash));
        TransactionResponse response = action.get();
        record.complete(response.transactionId(), write(response));
        return new Result(response, false);
    }

    private Optional<Result> findReplay(UUID userId, String key, String requestHash) {
        return repository.findByUserIdAndIdemKey(userId, key).map(record -> {
            if (!record.getRequestHash().equals(requestHash)) {
                throw LedgerException.unprocessable("Idempotency-Key was already used with a different request");
            }
            return new Result(read(record.getResponseBody()), true);
        });
    }

    /** Exponential back-off with jitter so competing requests do not retry in lockstep. */
    private void backOff(int attempt) {
        long ceiling = 10L << Math.min(attempt, 6);
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(ceiling / 2, ceiling));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConcurrencyConflictException();
        }
    }

    private String write(TransactionResponse response) {
        try {
            return json.writeValueAsString(response);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private TransactionResponse read(String body) {
        try {
            return json.readValue(body, TransactionResponse.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
