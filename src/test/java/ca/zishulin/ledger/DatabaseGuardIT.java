package ca.zishulin.ledger;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Proves the database itself rejects bad ledger writes, even if application code has a bug. */
class DatabaseGuardIT extends AbstractIntegrationTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transaction;

    @Test
    void unbalancedTransactionCannotCommit() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(s -> insertEntry("DEBIT")))
                .hasStackTraceContaining("unbalanced transaction");
    }

    @Test
    void entriesAreAppendOnly() {
        transaction.executeWithoutResult(s -> {
            UUID id = insertEntry("DEBIT");
            addEntry(id, "CREDIT");
        });
        assertThatThrownBy(() -> jdbc.update("DELETE FROM ledger_entries"))
                .hasStackTraceContaining("append-only");
    }

    /** Uses amount-neutral system entries so other tests' balance checks are unaffected. */
    private UUID insertEntry(String direction) {
        UUID id = UUID.randomUUID();
        UUID admin = jdbc.queryForObject("SELECT id FROM app_users WHERE username = 'admin'", UUID.class);
        jdbc.update("INSERT INTO ledger_transactions (id, type, initiated_by, created_at) "
                + "VALUES (?, 'DEPOSIT', ?, now())", id, admin);
        addEntry(id, direction);
        return id;
    }

    private void addEntry(UUID transactionId, String direction) {
        jdbc.update("INSERT INTO ledger_entries "
                + "(transaction_id, account_id, direction, amount, balance_after, created_at) "
                + "VALUES (?, '00000000-0000-0000-0000-000000000002', ?, 1, 0, now())", transactionId, direction);
    }
}
