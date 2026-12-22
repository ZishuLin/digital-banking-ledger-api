package ca.zishulin.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import ca.zishulin.ledger.account.AccountRepository;
import ca.zishulin.ledger.account.AccountService;
import ca.zishulin.ledger.auth.CurrentUser;
import ca.zishulin.ledger.auth.Role;
import ca.zishulin.ledger.auth.User;
import ca.zishulin.ledger.auth.UserRepository;
import ca.zishulin.ledger.common.ConcurrencyConflictException;
import ca.zishulin.ledger.common.LedgerException;
import ca.zishulin.ledger.transfer.DepositRequest;
import ca.zishulin.ledger.transfer.TransferRequest;
import ca.zishulin.ledger.transfer.TransferService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class TransferConcurrencyIT extends AbstractIntegrationTest {

    private static final int THREADS = 10;

    @Autowired TransferService transfers;
    @Autowired AccountService accountService;
    @Autowired AccountRepository accounts;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate jdbc;

    private CurrentUser alice;
    private CurrentUser bob;
    private String a;
    private String b;

    @BeforeEach
    void setUp() {
        CurrentUser admin = new CurrentUser(
                users.findByUsername("admin").orElseThrow().getId(), true);
        alice = newCustomer();
        bob = newCustomer();
        a = accountService.open(alice, "CAD").accountNumber();
        b = accountService.open(bob, "CAD").accountNumber();
        transfers.deposit(admin, key(), new DepositRequest(a, new BigDecimal("50.00"), null));
        transfers.deposit(admin, key(), new DepositRequest(b, new BigDecimal("50.00"), null));
    }

    @Test
    void parallelSpendingNeverOverdrawsOrLosesUpdates() throws Exception {
        // 10 x 10.00 against a balance of 50.00: at most 5 can succeed.
        List<Boolean> results = inParallel(i ->
                attempt(() -> transfers.transfer(alice, key(), request(a, b, "10.00"))));

        long succeeded = results.stream().filter(r -> r).count();
        assertThat(succeeded).isBetween(1L, 5L);
        BigDecimal moved = BigDecimal.TEN.multiply(BigDecimal.valueOf(succeeded));
        assertThat(balance(a)).isEqualByComparingTo(new BigDecimal("50").subtract(moved));
        assertThat(balance(b)).isEqualByComparingTo(new BigDecimal("50").add(moved));
        assertLedgerConsistent();
    }

    @Test
    void sameKeySentInParallelDebitsOnce() throws Exception {
        String key = key();
        List<Boolean> results = inParallel(i ->
                attempt(() -> transfers.transfer(alice, key, request(a, b, "10.00"))));

        assertThat(results).containsOnly(true);
        assertThat(balance(a)).isEqualByComparingTo("40");
        assertLedgerConsistent();
    }

    @Test
    void opposingTransfersDoNotCorruptBalances() throws Exception {
        inParallel(i -> {
            boolean fromAlice = i % 2 == 0;
            return attempt(() -> transfers.transfer(fromAlice ? alice : bob, key(),
                    fromAlice ? request(a, b, "1.00") : request(b, a, "1.00")));
        });

        assertThat(balance(a).add(balance(b))).isEqualByComparingTo("100");
        assertLedgerConsistent();
    }

    /** True if the transfer applied or replayed; false for the two expected rejections. */
    private boolean attempt(Runnable transfer) {
        try {
            transfer.run();
            return true;
        } catch (ConcurrencyConflictException e) {
            return false;
        } catch (LedgerException e) {
            assertThat(e).hasMessage("Insufficient funds");
            return false;
        }
    }

    private <T> List<T> inParallel(IntFunction<T> task) throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(THREADS)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                int n = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.apply(n);
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get());
            }
            return results;
        }
    }

    private void assertLedgerConsistent() {
        assertThat(jdbc.queryForObject("SELECT SUM(balance) FROM accounts", BigDecimal.class))
                .isEqualByComparingTo("0");
        Integer mismatched = jdbc.queryForObject("""
                SELECT COUNT(*) FROM accounts a
                 WHERE a.balance <> COALESCE((
                       SELECT SUM(CASE WHEN e.direction = 'CREDIT' THEN e.amount ELSE -e.amount END)
                         FROM ledger_entries e WHERE e.account_id = a.id), 0)
                """, Integer.class);
        assertThat(mismatched).isZero();
    }

    private CurrentUser newCustomer() {
        User user = users.save(new User("c" + UUID.randomUUID().toString().substring(0, 12), "unused", Role.CUSTOMER));
        return new CurrentUser(user.getId(), false);
    }

    private BigDecimal balance(String number) {
        return accounts.findByAccountNumber(number).orElseThrow().getBalance();
    }

    private static TransferRequest request(String from, String to, String amount) {
        return new TransferRequest(from, to, new BigDecimal(amount), null);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }
}
