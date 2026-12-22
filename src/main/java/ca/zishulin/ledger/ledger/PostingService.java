package ca.zishulin.ledger.ledger;

import ca.zishulin.ledger.account.Account;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The only code path that changes balances: every movement is one debit plus one credit. */
@Service
public class PostingService {
    private final LedgerTransactionRepository transactions;
    private final LedgerEntryRepository entries;

    public PostingService(LedgerTransactionRepository transactions, LedgerEntryRepository entries) {
        this.transactions = transactions;
        this.entries = entries;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public LedgerTransaction post(Account debitAccount, Account creditAccount, BigDecimal amount,
                                  TransactionType type, String description, UUID initiatedBy) {
        debitAccount.debit(amount);
        creditAccount.credit(amount);

        LedgerTransaction transaction = transactions.save(new LedgerTransaction(type, description, initiatedBy));
        entries.saveAll(List.of(
                new LedgerEntry(transaction, debitAccount.getId(), Direction.DEBIT, amount,
                        debitAccount.getBalance()),
                new LedgerEntry(transaction, creditAccount.getId(), Direction.CREDIT, amount,
                        creditAccount.getBalance())));
        // Both accounts are managed entities: the version-checked UPDATEs run at commit.
        return transaction;
    }
}
