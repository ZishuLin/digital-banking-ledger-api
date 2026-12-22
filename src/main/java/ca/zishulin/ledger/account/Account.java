package ca.zishulin.ledger.account;

import ca.zishulin.ledger.common.LedgerException;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class Account {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String accountNumber;
    private UUID ownerId;
    @Enumerated(EnumType.STRING)
    private AccountType type;
    private String currency;
    private BigDecimal balance;
    @Version
    private Long version;
    private Instant createdAt;

    protected Account() {
    }

    public Account(String accountNumber, UUID ownerId, AccountType type, String currency) {
        this.accountNumber = accountNumber;
        this.ownerId = ownerId;
        this.type = type;
        this.currency = currency;
        this.balance = BigDecimal.ZERO;
        this.createdAt = Instant.now();
    }

    /** Money leaves this account. Only system settlement accounts may go negative. */
    public void debit(BigDecimal amount) {
        requirePositive(amount);
        if (type == AccountType.CUSTOMER && balance.compareTo(amount) < 0) {
            throw LedgerException.unprocessable("Insufficient funds");
        }
        balance = balance.subtract(amount);
    }

    public void credit(BigDecimal amount) {
        requirePositive(amount);
        balance = balance.add(amount);
    }

    private static void requirePositive(BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw LedgerException.badRequest("Amount must be positive");
        }
    }

    public boolean isOwnedBy(UUID userId) {
        return userId.equals(ownerId);
    }

    public UUID getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public AccountType getType() {
        return type;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
