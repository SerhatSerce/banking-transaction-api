package com.serhat.bankingtransactionapi;

import com.serhat.bankingtransactionapi.dto.TransferRequest;
import com.serhat.bankingtransactionapi.dto.WithdrawRequest;
import com.serhat.bankingtransactionapi.entity.Account;
import com.serhat.bankingtransactionapi.entity.User;
import com.serhat.bankingtransactionapi.exception.DuplicateRequestException;
import com.serhat.bankingtransactionapi.exception.InsufficientBalanceException;
import com.serhat.bankingtransactionapi.repository.AccountRepository;
import com.serhat.bankingtransactionapi.repository.AccountTransactionRepository;
import com.serhat.bankingtransactionapi.repository.IdempotencyRecordRepository;
import com.serhat.bankingtransactionapi.repository.UserRepository;
import com.serhat.bankingtransactionapi.service.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests against a real PostgreSQL running in Docker (Testcontainers).
 * These prove what mocks cannot: row locks, unique constraints and transactions
 * really work when many requests arrive at the same moment.
 */
@Testcontainers
@SpringBootTest(properties = "jwt.secret=integration-test-secret-key-that-is-long-enough-123456")
class AccountConcurrencyIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    private static final int THREADS = 10;

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AccountTransactionRepository accountTransactionRepository;

    @Autowired
    private IdempotencyRecordRepository idempotencyRecordRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute(
                "TRUNCATE account_transaction, idempotency_record, account, users RESTART IDENTITY CASCADE"
        );
    }

    private Account createAccount(String username, String accountNumber, int balance) {
        User user = userRepository.findByUsername(username)
                .orElseGet(() -> userRepository.save(new User(username, "password")));

        Account account = new Account(accountNumber, username, BigDecimal.valueOf(balance));
        account.setOwner(user);
        return accountRepository.save(account);
    }

    /** Starts all tasks at exactly the same moment and collects their results. */
    private <T> List<Future<T>> runConcurrently(List<Callable<T>> tasks) throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch startSignal = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();

        for (Callable<T> task : tasks) {
            futures.add(executor.submit(() -> {
                startSignal.await();
                return task.call();
            }));
        }

        startSignal.countDown();
        executor.shutdown();
        assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS), "Tasks did not finish (possible deadlock)");
        return futures;
    }

    private BigDecimal balanceOf(Long accountId) {
        return accountRepository.findById(accountId).orElseThrow().getBalance();
    }

    @Test
    void concurrentWithdrawals_ShouldNeverOverdrawAccount() throws Exception {
        Account account = createAccount("serhat", "TR-IT-01", 1000);

        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> {
                WithdrawRequest request = new WithdrawRequest();
                request.setAccountId(account.getId());
                request.setAmount(BigDecimal.valueOf(200));
                accountService.withdraw(request, "serhat");
                return "OK";
            });
        }

        int succeeded = 0;
        int rejected = 0;
        for (Future<String> future : runConcurrently(tasks)) {
            try {
                future.get();
                succeeded++;
            } catch (ExecutionException e) {
                assertInstanceOf(InsufficientBalanceException.class, e.getCause());
                rejected++;
            }
        }

        // 1000 / 200 = exactly 5 withdrawals can succeed
        assertEquals(5, succeeded);
        assertEquals(5, rejected);
        assertEquals(0, balanceOf(account.getId()).compareTo(BigDecimal.ZERO));
        assertEquals(5, accountTransactionRepository.count());
    }

    @Test
    void concurrentDuplicateTransfers_WithSameIdempotencyKey_ShouldMoveMoneyOnlyOnce() throws Exception {
        Account from = createAccount("serhat", "TR-IT-01", 1000);
        Account to = createAccount("ahmet", "TR-IT-02", 0);

        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> {
                TransferRequest request = new TransferRequest();
                request.setFromAccountId(from.getId());
                request.setToAccountId(to.getId());
                request.setAmount(BigDecimal.valueOf(100));
                return accountService.transfer(request, "serhat", "same-key-001");
            });
        }

        for (Future<String> future : runConcurrently(tasks)) {
            try {
                assertEquals("Transfer successful", future.get());
            } catch (ExecutionException e) {
                // a request that arrived while the first one was still running
                assertInstanceOf(DuplicateRequestException.class, e.getCause());
            }
        }

        assertEquals(0, balanceOf(from.getId()).compareTo(BigDecimal.valueOf(900)));
        assertEquals(0, balanceOf(to.getId()).compareTo(BigDecimal.valueOf(100)));
        assertEquals(1, idempotencyRecordRepository.count());
        assertEquals(2, accountTransactionRepository.count()); // TRANSFER_OUT + TRANSFER_IN
    }

    @Test
    void concurrentTransfersInOppositeDirections_ShouldNotDeadlock_AndKeepTotalMoney() throws Exception {
        Account a = createAccount("serhat", "TR-IT-01", 1000);
        Account b = createAccount("ahmet", "TR-IT-02", 1000);

        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            final int n = i;
            tasks.add(() -> {
                boolean aToB = n % 2 == 0;
                TransferRequest request = new TransferRequest();
                request.setFromAccountId(aToB ? a.getId() : b.getId());
                request.setToAccountId(aToB ? b.getId() : a.getId());
                request.setAmount(BigDecimal.valueOf(50));
                return accountService.transfer(request, aToB ? "serhat" : "ahmet", "key-" + n);
            });
        }

        for (Future<String> future : runConcurrently(tasks)) {
            assertEquals("Transfer successful", future.get());
        }

        // 5 transfers each way with the same amount -> both balances unchanged, no money created or lost
        assertEquals(0, balanceOf(a.getId()).compareTo(BigDecimal.valueOf(1000)));
        assertEquals(0, balanceOf(b.getId()).compareTo(BigDecimal.valueOf(1000)));
        assertEquals(20, accountTransactionRepository.count());
    }
}
