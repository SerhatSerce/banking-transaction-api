package com.serhat.bankingtransactionapi;

import com.serhat.bankingtransactionapi.dto.AccountResponse;
import com.serhat.bankingtransactionapi.dto.CreateAccountRequest;
import com.serhat.bankingtransactionapi.dto.DepositRequest;
import com.serhat.bankingtransactionapi.dto.TransferRequest;
import com.serhat.bankingtransactionapi.dto.WithdrawRequest;
import com.serhat.bankingtransactionapi.entity.Account;
import com.serhat.bankingtransactionapi.entity.AccountTransaction;
import com.serhat.bankingtransactionapi.entity.IdempotencyRecord;
import com.serhat.bankingtransactionapi.entity.TransactionType;
import com.serhat.bankingtransactionapi.entity.User;
import com.serhat.bankingtransactionapi.exception.AccountAccessDeniedException;
import com.serhat.bankingtransactionapi.exception.DuplicateAccountNumberException;
import com.serhat.bankingtransactionapi.exception.DuplicateRequestException;
import com.serhat.bankingtransactionapi.exception.InsufficientBalanceException;
import com.serhat.bankingtransactionapi.repository.AccountRepository;
import com.serhat.bankingtransactionapi.repository.AccountTransactionRepository;
import com.serhat.bankingtransactionapi.repository.IdempotencyRecordRepository;
import com.serhat.bankingtransactionapi.repository.UserRepository;
import com.serhat.bankingtransactionapi.service.AccountService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountServiceTest {

    private static final String USERNAME = "serhat";
    private static final String OTHER_USERNAME = "ahmet";
    private static final String IDEMPOTENCY_KEY = "test-key-123";

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private IdempotencyRecordRepository idempotencyRecordRepository;

    @Mock
    private AccountTransactionRepository accountTransactionRepository;

    @InjectMocks
    private AccountService accountService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    private Account accountOwnedBy(String username, BigDecimal balance) {
        Account account = new Account();
        account.setOwner(new User(username, "password"));
        account.setBalance(balance);
        return account;
    }

    @Test
    void createAccount_ShouldCreateAccount_WhenAccountNumberIsUnique() {
        CreateAccountRequest request = new CreateAccountRequest();
        request.setAccountNumber("TR1001");
        request.setOwnerName("Serhat");
        request.setBalance(BigDecimal.valueOf(5000));

        Account savedAccount = new Account();
        savedAccount.setAccountNumber("TR1001");
        savedAccount.setOwnerName("Serhat");
        savedAccount.setBalance(BigDecimal.valueOf(5000));

        when(accountRepository.findByAccountNumber("TR1001")).thenReturn(Optional.empty());
        when(userRepository.findByUsername(USERNAME)).thenReturn(Optional.of(new User(USERNAME, "password")));
        when(accountRepository.save(any(Account.class))).thenReturn(savedAccount);

        AccountResponse response = accountService.createAccount(request, USERNAME);

        assertEquals("TR1001", response.getAccountNumber());
        assertEquals("Serhat", response.getOwnerName());
        assertEquals(BigDecimal.valueOf(5000), response.getBalance());

        verify(accountRepository).findByAccountNumber("TR1001");
        verify(accountRepository).save(any(Account.class));
    }

    @Test
    void createAccount_ShouldThrowException_WhenAccountNumberAlreadyExists() {
        CreateAccountRequest request = new CreateAccountRequest();
        request.setAccountNumber("TR1001");
        request.setOwnerName("Serhat");
        request.setBalance(BigDecimal.valueOf(5000));

        Account existingAccount = new Account();
        existingAccount.setAccountNumber("TR1001");

        when(accountRepository.findByAccountNumber("TR1001")).thenReturn(Optional.of(existingAccount));

        assertThrows(DuplicateAccountNumberException.class, () -> accountService.createAccount(request, USERNAME));

        verify(accountRepository).findByAccountNumber("TR1001");
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void deposit_ShouldIncreaseBalance_WhenAccountExists() {
        DepositRequest request = new DepositRequest();
        request.setAccountId(1L);
        request.setAmount(BigDecimal.valueOf(500));

        Account account = accountOwnedBy(USERNAME, BigDecimal.valueOf(1000));

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.deposit(request, USERNAME);

        assertEquals(BigDecimal.valueOf(1500), response.getBalance());

        verify(accountRepository).findByIdForUpdate(1L);
        verify(accountRepository).save(account);

        ArgumentCaptor<AccountTransaction> captor = ArgumentCaptor.forClass(AccountTransaction.class);
        verify(accountTransactionRepository).save(captor.capture());
        assertEquals(TransactionType.DEPOSIT, captor.getValue().getType());
        assertEquals(BigDecimal.valueOf(500), captor.getValue().getAmount());
        assertEquals(BigDecimal.valueOf(1500), captor.getValue().getBalanceAfter());
        assertEquals(USERNAME, captor.getValue().getPerformedBy());
    }

    @Test
    void withdraw_ShouldDecreaseBalance_WhenBalanceIsSufficient() {
        WithdrawRequest request = new WithdrawRequest();
        request.setAccountId(1L);
        request.setAmount(BigDecimal.valueOf(300));

        Account account = accountOwnedBy(USERNAME, BigDecimal.valueOf(1000));

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.withdraw(request, USERNAME);

        assertEquals(BigDecimal.valueOf(700), response.getBalance());

        verify(accountRepository).findByIdForUpdate(1L);
        verify(accountRepository).save(account);

        ArgumentCaptor<AccountTransaction> captor = ArgumentCaptor.forClass(AccountTransaction.class);
        verify(accountTransactionRepository).save(captor.capture());
        assertEquals(TransactionType.WITHDRAW, captor.getValue().getType());
        assertEquals(BigDecimal.valueOf(700), captor.getValue().getBalanceAfter());
    }

    @Test
    void withdraw_ShouldThrowException_WhenBalanceIsInsufficient() {
        WithdrawRequest request = new WithdrawRequest();
        request.setAccountId(1L);
        request.setAmount(BigDecimal.valueOf(1500));

        Account account = accountOwnedBy(USERNAME, BigDecimal.valueOf(1000));

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(account));

        assertThrows(InsufficientBalanceException.class, () -> accountService.withdraw(request, USERNAME));

        verify(accountRepository).findByIdForUpdate(1L);
        verify(accountRepository, never()).save(any(Account.class));
        verify(accountTransactionRepository, never()).save(any(AccountTransaction.class));
    }

    @Test
    void transfer_ShouldMoveMoneyBetweenAccounts_WhenBalanceIsSufficient() {
        TransferRequest request = new TransferRequest();
        request.setFromAccountId(1L);
        request.setToAccountId(2L);
        request.setAmount(BigDecimal.valueOf(400));

        Account fromAccount = accountOwnedBy(USERNAME, BigDecimal.valueOf(1000));
        Account toAccount = accountOwnedBy(OTHER_USERNAME, BigDecimal.valueOf(500));

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(fromAccount));
        when(accountRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(toAccount));

        String result = accountService.transfer(request, USERNAME, IDEMPOTENCY_KEY);

        assertEquals("Transfer successful", result);
        assertEquals(BigDecimal.valueOf(600), fromAccount.getBalance());
        assertEquals(BigDecimal.valueOf(900), toAccount.getBalance());

        verify(idempotencyRecordRepository).saveAndFlush(any(IdempotencyRecord.class));

        ArgumentCaptor<AccountTransaction> captor = ArgumentCaptor.forClass(AccountTransaction.class);
        verify(accountTransactionRepository, times(2)).save(captor.capture());

        AccountTransaction outRecord = captor.getAllValues().get(0);
        AccountTransaction inRecord = captor.getAllValues().get(1);

        assertEquals(TransactionType.TRANSFER_OUT, outRecord.getType());
        assertEquals(BigDecimal.valueOf(600), outRecord.getBalanceAfter());
        assertEquals(IDEMPOTENCY_KEY, outRecord.getIdempotencyKey());

        assertEquals(TransactionType.TRANSFER_IN, inRecord.getType());
        assertEquals(BigDecimal.valueOf(900), inRecord.getBalanceAfter());

        verify(accountRepository).findByIdForUpdate(1L);
        verify(accountRepository).findByIdForUpdate(2L);
        verify(accountRepository).save(fromAccount);
        verify(accountRepository).save(toAccount);
    }

    @Test
    void getMyAccounts_ShouldReturnOnlyLoggedInUsersAccounts() {
        Account account = accountOwnedBy(USERNAME, BigDecimal.valueOf(5000));
        account.setAccountNumber("TR1001");
        account.setOwnerName("Serhat");

        when(accountRepository.findAllByOwnerUsername(eq(USERNAME), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(account)));

        var response = accountService.getMyAccounts(0, 10, USERNAME);

        assertEquals(1, response.getTotalElements());
        assertEquals("TR1001", response.getContent().get(0).getAccountNumber());

        verify(accountRepository).findAllByOwnerUsername(eq(USERNAME), any(Pageable.class));
        verify(accountRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void withdraw_ShouldThrowAccessDenied_WhenAccountBelongsToAnotherUser() {
        WithdrawRequest request = new WithdrawRequest();
        request.setAccountId(1L);
        request.setAmount(BigDecimal.valueOf(100));

        Account otherUsersAccount = accountOwnedBy(OTHER_USERNAME, BigDecimal.valueOf(1000));

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(otherUsersAccount));

        assertThrows(AccountAccessDeniedException.class, () -> accountService.withdraw(request, USERNAME));

        assertEquals(BigDecimal.valueOf(1000), otherUsersAccount.getBalance());
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void transfer_ShouldThrowAccessDenied_WhenSenderAccountBelongsToAnotherUser() {
        TransferRequest request = new TransferRequest();
        request.setFromAccountId(1L);
        request.setToAccountId(2L);
        request.setAmount(BigDecimal.valueOf(400));

        Account otherUsersAccount = accountOwnedBy(OTHER_USERNAME, BigDecimal.valueOf(1000));
        Account myAccount = accountOwnedBy(USERNAME, BigDecimal.valueOf(500));

        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(otherUsersAccount));
        when(accountRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(myAccount));

        assertThrows(AccountAccessDeniedException.class, () -> accountService.transfer(request, USERNAME, IDEMPOTENCY_KEY));

        assertEquals(BigDecimal.valueOf(1000), otherUsersAccount.getBalance());
        assertEquals(BigDecimal.valueOf(500), myAccount.getBalance());
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void transfer_ShouldThrowException_WhenSenderAndReceiverAreSameAccount() {
        TransferRequest request = new TransferRequest();
        request.setFromAccountId(1L);
        request.setToAccountId(1L);
        request.setAmount(BigDecimal.valueOf(100));

        assertThrows(RuntimeException.class, () -> accountService.transfer(request, USERNAME, IDEMPOTENCY_KEY));

        verify(accountRepository, never()).findByIdForUpdate(any());
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void transfer_ShouldLockAccountsInAscendingIdOrder_ToPreventDeadlock() {
        TransferRequest request = new TransferRequest();
        request.setFromAccountId(2L);
        request.setToAccountId(1L);
        request.setAmount(BigDecimal.valueOf(100));

        Account fromAccount = accountOwnedBy(USERNAME, BigDecimal.valueOf(1000));
        Account toAccount = accountOwnedBy(OTHER_USERNAME, BigDecimal.valueOf(500));

        when(accountRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(fromAccount));
        when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(toAccount));

        accountService.transfer(request, USERNAME, IDEMPOTENCY_KEY);

        InOrder inOrder = inOrder(accountRepository);
        inOrder.verify(accountRepository).findByIdForUpdate(1L);
        inOrder.verify(accountRepository).findByIdForUpdate(2L);

        assertEquals(BigDecimal.valueOf(900), fromAccount.getBalance());
        assertEquals(BigDecimal.valueOf(600), toAccount.getBalance());
    }

    @Test
    void transfer_ShouldNotTransferAgain_WhenIdempotencyKeyWasAlreadyUsed() {
        TransferRequest request = new TransferRequest();
        request.setFromAccountId(1L);
        request.setToAccountId(2L);
        request.setAmount(BigDecimal.valueOf(400));

        IdempotencyRecord previousRecord =
                new IdempotencyRecord(IDEMPOTENCY_KEY, USERNAME, "Transfer successful");

        when(idempotencyRecordRepository.findByUsernameAndIdempotencyKey(USERNAME, IDEMPOTENCY_KEY))
                .thenReturn(Optional.of(previousRecord));

        String result = accountService.transfer(request, USERNAME, IDEMPOTENCY_KEY);

        assertEquals("Transfer successful", result);

        verify(accountRepository, never()).findByIdForUpdate(any());
        verify(accountRepository, never()).save(any(Account.class));
        verify(idempotencyRecordRepository, never()).saveAndFlush(any(IdempotencyRecord.class));
    }

    @Test
    void transfer_ShouldThrowDuplicateRequest_WhenSameKeyArrivesAtTheSameTime() {
        TransferRequest request = new TransferRequest();
        request.setFromAccountId(1L);
        request.setToAccountId(2L);
        request.setAmount(BigDecimal.valueOf(400));

        when(idempotencyRecordRepository.saveAndFlush(any(IdempotencyRecord.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThrows(DuplicateRequestException.class,
                () -> accountService.transfer(request, USERNAME, IDEMPOTENCY_KEY));

        verify(accountRepository, never()).findByIdForUpdate(any());
        verify(accountRepository, never()).save(any(Account.class));
    }

    @Test
    void transfer_ShouldThrowException_WhenIdempotencyKeyIsMissing() {
        TransferRequest request = new TransferRequest();
        request.setFromAccountId(1L);
        request.setToAccountId(2L);
        request.setAmount(BigDecimal.valueOf(400));

        assertThrows(RuntimeException.class, () -> accountService.transfer(request, USERNAME, " "));

        verify(accountRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void getTransactions_ShouldReturnHistory_WhenAccountBelongsToUser() {
        Account account = accountOwnedBy(USERNAME, BigDecimal.valueOf(1500));
        AccountTransaction deposit = new AccountTransaction(
                account, TransactionType.DEPOSIT, BigDecimal.valueOf(500), BigDecimal.valueOf(1500),
                null, USERNAME, null
        );

        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(accountTransactionRepository.findAllByAccountIdOrderByIdDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(deposit)));

        var response = accountService.getTransactions(1L, 0, 20, USERNAME);

        assertEquals(1, response.getTotalElements());
        assertEquals(TransactionType.DEPOSIT, response.getContent().get(0).getType());
        assertEquals(BigDecimal.valueOf(1500), response.getContent().get(0).getBalanceAfter());
    }

    @Test
    void getTransactions_ShouldThrowAccessDenied_WhenAccountBelongsToAnotherUser() {
        Account otherUsersAccount = accountOwnedBy(OTHER_USERNAME, BigDecimal.valueOf(1000));

        when(accountRepository.findById(1L)).thenReturn(Optional.of(otherUsersAccount));

        assertThrows(AccountAccessDeniedException.class,
                () -> accountService.getTransactions(1L, 0, 20, USERNAME));

        verify(accountTransactionRepository, never()).findAllByAccountIdOrderByIdDesc(any(), any(Pageable.class));
    }
}
