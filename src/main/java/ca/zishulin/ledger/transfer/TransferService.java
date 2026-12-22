package ca.zishulin.ledger.transfer;

import ca.zishulin.ledger.account.Account;
import ca.zishulin.ledger.account.AccountRepository;
import ca.zishulin.ledger.account.AccountType;
import ca.zishulin.ledger.audit.AuditService;
import ca.zishulin.ledger.auth.CurrentUser;
import ca.zishulin.ledger.common.LedgerException;
import ca.zishulin.ledger.common.Money;
import ca.zishulin.ledger.idempotency.IdempotentExecutor;
import ca.zishulin.ledger.idempotency.RequestHasher;
import ca.zishulin.ledger.ledger.LedgerTransaction;
import ca.zishulin.ledger.ledger.PostingService;
import ca.zishulin.ledger.ledger.TransactionType;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

@Service
public class TransferService {
    private final AccountRepository accounts;
    private final PostingService posting;
    private final IdempotentExecutor executor;
    private final AuditService audit;
    private final MeterRegistry metrics;

    public TransferService(AccountRepository accounts, PostingService posting, IdempotentExecutor executor,
                           AuditService audit, MeterRegistry metrics) {
        this.accounts = accounts;
        this.posting = posting;
        this.executor = executor;
        this.audit = audit;
        this.metrics = metrics;
    }

    public IdempotentExecutor.Result transfer(CurrentUser user, String idempotencyKey, TransferRequest request) {
        String hash = RequestHasher.hash("TRANSFER", request.fromAccountNumber(), request.toAccountNumber(),
                canonical(request.amount()), request.description());
        return run(user, "TRANSFER", idempotencyKey, hash, () -> applyTransfer(user, request));
    }

    public IdempotentExecutor.Result deposit(CurrentUser admin, String idempotencyKey, DepositRequest request) {
        String hash = RequestHasher.hash("DEPOSIT", request.accountNumber(),
                canonical(request.amount()), request.description());
        return run(admin, "DEPOSIT", idempotencyKey, hash, () -> applyDeposit(admin, request));
    }

    private IdempotentExecutor.Result run(CurrentUser user, String action, String key, String hash,
                                          Supplier<TransactionResponse> work) {
        try {
            var result = executor.execute(user.id(), key, hash, work);
            count(action, result.replayed() ? "replayed" : "success");
            return result;
        } catch (LedgerException e) {
            count(action, "rejected");
            audit.failure(user.id().toString(), action, null, e.getMessage());
            throw e;
        }
    }

    private TransactionResponse applyTransfer(CurrentUser user, TransferRequest request) {
        if (request.fromAccountNumber().equals(request.toAccountNumber())) {
            throw LedgerException.unprocessable("Source and destination must differ");
        }
        Account from = customerAccount(request.fromAccountNumber());
        if (!from.isOwnedBy(user.id())) {
            throw LedgerException.notFound("Account not found");
        }
        Account to = customerAccount(request.toAccountNumber());
        if (!from.getCurrency().equals(to.getCurrency())) {
            throw LedgerException.unprocessable("Currency mismatch");
        }
        LedgerTransaction tx = posting.post(from, to, request.amount(), TransactionType.TRANSFER,
                request.description(), user.id());
        audit.success(user.id().toString(), "TRANSFER", tx.getId(), null);
        return response(tx, from, to, request.amount());
    }

    private TransactionResponse applyDeposit(CurrentUser admin, DepositRequest request) {
        Account to = customerAccount(request.accountNumber());
        Account cash = accounts.findByAccountNumber("SYS-CASH-" + to.getCurrency())
                .orElseThrow(() -> new IllegalStateException("Missing settlement account"));
        LedgerTransaction tx = posting.post(cash, to, request.amount(), TransactionType.DEPOSIT,
                request.description(), admin.id());
        audit.success(admin.id().toString(), "DEPOSIT", tx.getId(), null);
        return response(tx, cash, to, request.amount());
    }

    private Account customerAccount(String accountNumber) {
        return accounts.findByAccountNumber(accountNumber)
                .filter(a -> a.getType() == AccountType.CUSTOMER)
                .orElseThrow(() -> LedgerException.notFound("Account not found"));
    }

    private static TransactionResponse response(LedgerTransaction tx, Account from, Account to, BigDecimal amount) {
        return new TransactionResponse(tx.getId(), tx.getType(), from.getAccountNumber(), to.getAccountNumber(),
                Money.display(amount), to.getCurrency(), tx.getDescription(), tx.getCreatedAt());
    }

    /** 10, 10.0 and 10.00 are the same request. */
    private static String canonical(BigDecimal amount) {
        return amount.stripTrailingZeros().toPlainString();
    }

    private void count(String action, String outcome) {
        metrics.counter("ledger.transactions", "type", action, "outcome", outcome).increment();
    }
}
