package ca.zishulin.ledger.account;

import ca.zishulin.ledger.common.Money;
import ca.zishulin.ledger.ledger.Direction;
import ca.zishulin.ledger.ledger.LedgerEntry;
import ca.zishulin.ledger.ledger.TransactionType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class AccountDtos {
    private AccountDtos() {
    }

    public record OpenAccountRequest(
            @NotNull @Pattern(regexp = "CAD|USD", message = "must be CAD or USD") String currency) {
    }

    public record AccountResponse(String accountNumber, String currency, BigDecimal balance, Instant createdAt) {
        public static AccountResponse from(Account a) {
            return new AccountResponse(a.getAccountNumber(), a.getCurrency(),
                    Money.display(a.getBalance()), a.getCreatedAt());
        }
    }

    public record EntryResponse(UUID transactionId, TransactionType type, Direction direction, BigDecimal amount,
                                BigDecimal balanceAfter, String description, Instant createdAt) {
        public static EntryResponse from(LedgerEntry e) {
            var t = e.getTransaction();
            return new EntryResponse(t.getId(), t.getType(), e.getDirection(), Money.display(e.getAmount()),
                    Money.display(e.getBalanceAfter()), t.getDescription(), e.getCreatedAt());
        }
    }
}
