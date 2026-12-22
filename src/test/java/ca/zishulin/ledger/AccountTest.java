package ca.zishulin.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ca.zishulin.ledger.account.Account;
import ca.zishulin.ledger.account.AccountType;
import ca.zishulin.ledger.common.LedgerException;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountTest {

    private static Account account(AccountType type) {
        return new Account("1", UUID.randomUUID(), type, "CAD");
    }

    @Test
    void creditThenDebitKeepsExactBalance() {
        Account a = account(AccountType.CUSTOMER);
        a.credit(new BigDecimal("0.30"));
        a.debit(new BigDecimal("0.10"));
        a.debit(new BigDecimal("0.20"));
        assertThat(a.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void customerCannotOverdraw() {
        Account a = account(AccountType.CUSTOMER);
        assertThatThrownBy(() -> a.debit(BigDecimal.ONE))
                .isInstanceOf(LedgerException.class)
                .hasMessage("Insufficient funds");
        assertThat(a.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void systemAccountMayGoNegative() {
        Account a = account(AccountType.SYSTEM);
        a.debit(BigDecimal.TEN);
        assertThat(a.getBalance()).isEqualByComparingTo("-10");
    }

    @Test
    void rejectsNonPositiveAmounts() {
        Account a = account(AccountType.CUSTOMER);
        assertThatThrownBy(() -> a.credit(BigDecimal.ZERO)).isInstanceOf(LedgerException.class);
        assertThatThrownBy(() -> a.debit(new BigDecimal("-1"))).isInstanceOf(LedgerException.class);
    }
}
