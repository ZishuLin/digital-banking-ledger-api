package ca.zishulin.ledger.account;

import ca.zishulin.ledger.audit.AuditService;
import ca.zishulin.ledger.auth.CurrentUser;
import ca.zishulin.ledger.common.LedgerException;
import ca.zishulin.ledger.common.PageResponse;
import ca.zishulin.ledger.ledger.Direction;
import ca.zishulin.ledger.ledger.LedgerEntry;
import ca.zishulin.ledger.ledger.LedgerEntryRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AccountRepository accounts;
    private final LedgerEntryRepository entries;
    private final AuditService audit;

    public AccountService(AccountRepository accounts, LedgerEntryRepository entries, AuditService audit) {
        this.accounts = accounts;
        this.entries = entries;
        this.audit = audit;
    }

    @Transactional
    public AccountDtos.AccountResponse open(CurrentUser user, String currency) {
        String number = String.format("%012d", RANDOM.nextLong(1_000_000_000_000L));
        Account account = accounts.save(new Account(number, user.id(), AccountType.CUSTOMER, currency));
        audit.success(user.id().toString(), "OPEN_ACCOUNT", account.getId(), currency);
        return AccountDtos.AccountResponse.from(account);
    }

    @Transactional(readOnly = true)
    public List<AccountDtos.AccountResponse> listOwn(CurrentUser user) {
        return accounts.findByOwnerIdOrderByCreatedAt(user.id()).stream()
                .map(AccountDtos.AccountResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountDtos.AccountResponse get(CurrentUser user, String accountNumber) {
        return AccountDtos.AccountResponse.from(visible(user, accountNumber));
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountDtos.EntryResponse> history(CurrentUser user, String accountNumber,
            Direction direction, Instant from, Instant to, int page, int size) {
        Account account = visible(user, accountNumber);
        Specification<LedgerEntry> spec = (root, query, cb) -> cb.equal(root.get("accountId"), account.getId());
        if (direction != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("direction"), direction));
        }
        if (from != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from));
        }
        if (to != null) {
            spec = spec.and((root, query, cb) -> cb.lessThan(root.<Instant>get("createdAt"), to));
        }
        var sort = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        return PageResponse.of(entries.findAll(spec, PageRequest.of(page, size, sort)),
                AccountDtos.EntryResponse::from);
    }

    /** Someone else's account answers 404, not 403, so account numbers cannot be probed. */
    private Account visible(CurrentUser user, String accountNumber) {
        return accounts.findByAccountNumber(accountNumber)
                .filter(a -> user.admin() || a.isOwnedBy(user.id()))
                .orElseThrow(() -> LedgerException.notFound("Account not found"));
    }
}
