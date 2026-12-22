package ca.zishulin.ledger;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ca.zishulin.ledger.account.Account;
import ca.zishulin.ledger.account.AccountRepository;
import ca.zishulin.ledger.account.AccountType;
import ca.zishulin.ledger.audit.AuditService;
import ca.zishulin.ledger.auth.CurrentUser;
import ca.zishulin.ledger.common.LedgerException;
import ca.zishulin.ledger.idempotency.IdempotentExecutor;
import ca.zishulin.ledger.ledger.PostingService;
import ca.zishulin.ledger.transfer.TransactionResponse;
import ca.zishulin.ledger.transfer.TransferRequest;
import ca.zishulin.ledger.transfer.TransferService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TransferServiceTest {

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final PostingService posting = mock(PostingService.class);
    private final IdempotentExecutor executor = mock(IdempotentExecutor.class);
    private final AuditService audit = mock(AuditService.class);
    private final CurrentUser alice = new CurrentUser(UUID.randomUUID(), false);
    private final TransferService service =
            new TransferService(accounts, posting, executor, audit, new SimpleMeterRegistry());

    @BeforeEach
    void runTheActionDirectly() {
        when(executor.execute(any(), anyString(), anyString(), any())).thenAnswer(i -> {
            Supplier<TransactionResponse> action = i.getArgument(3);
            return new IdempotentExecutor.Result(action.get(), false);
        });
    }

    private void given(String number, UUID owner, String currency) {
        when(accounts.findByAccountNumber(number))
                .thenReturn(Optional.of(new Account(number, owner, AccountType.CUSTOMER, currency)));
    }

    private void assertRejected(String from, String to, String message) {
        assertThatThrownBy(() -> service.transfer(alice, "k",
                new TransferRequest(from, to, BigDecimal.ONE, null)))
                .isInstanceOf(LedgerException.class)
                .hasMessage(message);
        verifyNoInteractions(posting);
        verify(audit).failure(eq(alice.id().toString()), eq("TRANSFER"), isNull(), eq(message));
    }

    @Test
    void rejectsTransferToSameAccount() {
        assertRejected("A", "A", "Source and destination must differ");
    }

    @Test
    void cannotSpendFromSomeoneElsesAccount() {
        given("A", UUID.randomUUID(), "CAD");
        assertRejected("A", "B", "Account not found");
    }

    @Test
    void rejectsCurrencyMismatch() {
        given("A", alice.id(), "CAD");
        given("B", UUID.randomUUID(), "USD");
        assertRejected("A", "B", "Currency mismatch");
    }
}
