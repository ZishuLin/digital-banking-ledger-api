package ca.zishulin.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ca.zishulin.ledger.common.ConcurrencyConflictException;
import ca.zishulin.ledger.common.LedgerException;
import ca.zishulin.ledger.config.LedgerProperties;
import ca.zishulin.ledger.idempotency.IdempotencyRecord;
import ca.zishulin.ledger.idempotency.IdempotencyRepository;
import ca.zishulin.ledger.idempotency.IdempotentExecutor;
import ca.zishulin.ledger.ledger.TransactionType;
import ca.zishulin.ledger.transfer.TransactionResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;

class IdempotentExecutorTest {

    private final IdempotencyRepository repository = mock(IdempotencyRepository.class);
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    private final UUID user = UUID.randomUUID();
    private final TransactionResponse response = new TransactionResponse(UUID.randomUUID(),
            TransactionType.TRANSFER, "1", "2", new BigDecimal("5.00"), "CAD", null, Instant.EPOCH);
    private IdempotentExecutor executor;

    @BeforeEach
    void setUp() {
        var properties = new LedgerProperties(
                new LedgerProperties.Jwt("x".repeat(32), Duration.ofMinutes(5)),
                new LedgerProperties.Transfer(3), null);
        executor = new IdempotentExecutor(repository, mock(PlatformTransactionManager.class), json,
                new SimpleMeterRegistry(), properties);
        when(repository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    private IdempotencyRecord stored(String hash) throws Exception {
        var record = new IdempotencyRecord(user, "k", hash);
        record.complete(response.transactionId(), json.writeValueAsString(response));
        return record;
    }

    @Test
    void replaysStoredResponseWithoutRunningAgain() throws Exception {
        when(repository.findByUserIdAndIdemKey(user, "k")).thenReturn(Optional.of(stored("h")));

        var result = executor.execute(user, "k", "h", () -> {
            throw new AssertionError("must not run");
        });

        assertThat(result.replayed()).isTrue();
        assertThat(result.response().transactionId()).isEqualTo(response.transactionId());
    }

    @Test
    void rejectsSameKeyWithDifferentRequest() throws Exception {
        when(repository.findByUserIdAndIdemKey(user, "k")).thenReturn(Optional.of(stored("h")));

        assertThatThrownBy(() -> executor.execute(user, "k", "other", () -> response))
                .isInstanceOf(LedgerException.class)
                .hasMessageContaining("different request");
    }

    @Test
    void retriesAfterOptimisticLockConflict() {
        var calls = new AtomicInteger();
        Supplier<TransactionResponse> action = () -> {
            if (calls.incrementAndGet() < 3) {
                throw new OptimisticLockingFailureException("stale");
            }
            return response;
        };

        var result = executor.execute(user, "k", "h", action);

        assertThat(result.replayed()).isFalse();
        assertThat(calls).hasValue(3);
    }

    @Test
    void givesUpAfterMaxAttempts() {
        assertThatThrownBy(() -> executor.execute(user, "k", "h", () -> {
            throw new OptimisticLockingFailureException("stale");
        })).isInstanceOf(ConcurrencyConflictException.class);
        verify(repository, times(3)).saveAndFlush(any());
    }

    @Test
    void losingTheKeyRaceReturnsTheWinnersResponse() throws Exception {
        when(repository.findByUserIdAndIdemKey(user, "k"))
                .thenReturn(Optional.empty(), Optional.of(stored("h")));
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        assertThat(executor.execute(user, "k", "h", () -> response).replayed()).isTrue();
    }

    @Test
    void rejectsBlankKey() {
        assertThatThrownBy(() -> executor.execute(user, " ", "h", () -> response))
                .isInstanceOf(LedgerException.class);
    }
}
