package ca.zishulin.ledger.transfer;

import ca.zishulin.ledger.ledger.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** No balances here: the sender must not learn the recipient's balance. */
public record TransactionResponse(UUID transactionId, TransactionType type, String fromAccountNumber,
                                  String toAccountNumber, BigDecimal amount, String currency,
                                  String description, Instant createdAt) {
}
