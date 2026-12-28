package com.serhat.bankingtransactionapi.service;

import com.serhat.bankingtransactionapi.dto.AccountResponse;
import com.serhat.bankingtransactionapi.dto.CreateAccountRequest;
import com.serhat.bankingtransactionapi.dto.DepositRequest;
import com.serhat.bankingtransactionapi.dto.TransactionResponse;
import com.serhat.bankingtransactionapi.dto.TransferRequest;
import com.serhat.bankingtransactionapi.dto.WithdrawRequest;
import com.serhat.bankingtransactionapi.entity.Account;
import com.serhat.bankingtransactionapi.entity.AccountTransaction;
import com.serhat.bankingtransactionapi.entity.IdempotencyRecord;
import com.serhat.bankingtransactionapi.entity.TransactionType;
import com.serhat.bankingtransactionapi.entity.User;
import com.serhat.bankingtransactionapi.exception.AccountAccessDeniedException;
import com.serhat.bankingtransactionapi.exception.AccountNotFoundException;
import com.serhat.bankingtransactionapi.exception.BadRequestException;
import com.serhat.bankingtransactionapi.exception.DuplicateAccountNumberException;
import com.serhat.bankingtransactionapi.exception.DuplicateRequestException;
import com.serhat.bankingtransactionapi.exception.InsufficientBalanceException;
import com.serhat.bankingtransactionapi.repository.AccountRepository;
import com.serhat.bankingtransactionapi.repository.AccountTransactionRepository;
import com.serhat.bankingtransactionapi.repository.IdempotencyRecordRepository;
import com.serhat.bankingtransactionapi.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;

@Service
public class AccountService {

    private static final Logger logger = LoggerFactory.getLogger(AccountService.class);

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final AccountTransactionRepository accountTransactionRepository;

    public AccountService(AccountRepository accountRepository,
                          UserRepository userRepository,
                          IdempotencyRecordRepository idempotencyRecordRepository,
                          AccountTransactionRepository accountTransactionRepository) {
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.accountTransactionRepository = accountTransactionRepository;
    }

    public AccountResponse createAccount(CreateAccountRequest request, String username) {
        if (accountRepository.findByAccountNumber(request.getAccountNumber()).isPresent()) {
            logger.warn("Account creation failed. Duplicate account number: {}", request.getAccountNumber());

            throw new DuplicateAccountNumberException(
                    "Account number already exists: " + request.getAccountNumber()
            );
        }

        User owner = userRepository.findByUsername(username)
                .orElseThrow(() -> new BadRequestException("User not found: " + username));

        Account account = new Account();
        account.setOwner(owner);
        account.setAccountNumber(request.getAccountNumber());
        account.setOwnerName(request.getOwnerName());
        account.setBalance(request.getBalance());

        Account savedAccount = accountRepository.save(account);

        logger.info("Account created successfully. Account id: {}, account number: {}, owner: {}",
                savedAccount.getId(),
                savedAccount.getAccountNumber(),
                username
        );

        return toResponse(savedAccount);
    }

    public Page<AccountResponse> getMyAccounts(int page, int size, String username) {
        Pageable pageable = PageRequest.of(page, size);

        logger.info("Fetching accounts of user: {}. Page: {}, size: {}", username, page, size);

        return accountRepository.findAllByOwnerUsername(username, pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccountById(Long id, String username) {
        Account account = accountRepository.findById(id)
                .orElseThrow(() -> {
                    logger.warn("Account lookup failed. Account id not found: {}", id);
                    return new AccountNotFoundException("Account not found with id: " + id);
                });

        checkOwnership(account, username);

        logger.info("Account fetched successfully. Account id: {}", id);

        return toResponse(account);
    }

    @Transactional(readOnly = true)
    public Page<TransactionResponse> getTransactions(Long accountId, int page, int size, String username) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> {
                    logger.warn("Transaction history lookup failed. Account id not found: {}", accountId);
                    return new AccountNotFoundException("Account not found with id: " + accountId);
                });

        checkOwnership(account, username);

        Pageable pageable = PageRequest.of(page, size);

        logger.info("Fetching transaction history. Account id: {}, page: {}, size: {}", accountId, page, size);

        return accountTransactionRepository.findAllByAccountIdOrderByIdDesc(accountId, pageable)
                .map(this::toTransactionResponse);
    }

    @Transactional
    public AccountResponse deposit(DepositRequest request, String username) {
        Account account = accountRepository.findByIdForUpdate(request.getAccountId())
                .orElseThrow(() -> {
                    logger.warn("Deposit failed. Account id not found: {}", request.getAccountId());
                    return new AccountNotFoundException("Account not found with id: " + request.getAccountId());
                });

        checkOwnership(account, username);

        if (request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            logger.warn("Deposit failed. Invalid amount: {}", request.getAmount());
            throw new BadRequestException("Deposit amount must be greater than zero");
        }

        account.setBalance(account.getBalance().add(request.getAmount()));
        Account savedAccount = accountRepository.save(account);

        recordTransaction(account, TransactionType.DEPOSIT, request.getAmount(), null, username, null);

        logger.info("Deposit successful. Account id: {}, amount: {}, new balance: {}",
                savedAccount.getId(),
                request.getAmount(),
                savedAccount.getBalance()
        );

        return toResponse(savedAccount);
    }

    @Transactional
    public AccountResponse withdraw(WithdrawRequest request, String username) {
        Account account = accountRepository.findByIdForUpdate(request.getAccountId())
                .orElseThrow(() -> {
                    logger.warn("Withdraw failed. Account id not found: {}", request.getAccountId());
                    return new AccountNotFoundException("Account not found with id: " + request.getAccountId());
                });

        checkOwnership(account, username);

        if (request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            logger.warn("Withdraw failed. Invalid amount: {}", request.getAmount());
            throw new BadRequestException("Withdraw amount must be greater than zero");
        }

        if (account.getBalance().compareTo(request.getAmount()) < 0) {
            logger.warn("Withdraw failed. Insufficient balance. Account id: {}, balance: {}, requested amount: {}",
                    account.getId(),
                    account.getBalance(),
                    request.getAmount()
            );

            throw new InsufficientBalanceException("Insufficient balance");
        }

        account.setBalance(account.getBalance().subtract(request.getAmount()));
        Account savedAccount = accountRepository.save(account);

        recordTransaction(account, TransactionType.WITHDRAW, request.getAmount(), null, username, null);

        logger.info("Withdraw successful. Account id: {}, amount: {}, new balance: {}",
                savedAccount.getId(),
                request.getAmount(),
                savedAccount.getBalance()
        );

        return toResponse(savedAccount);
    }

    @Transactional
    public String transfer(TransferRequest request, String username, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BadRequestException("Idempotency-Key header is required");
        }

        // Same key used before by this user -> do not transfer again, return the first response
        Optional<IdempotencyRecord> existingRecord =
                idempotencyRecordRepository.findByUsernameAndIdempotencyKey(username, idempotencyKey);

        if (existingRecord.isPresent()) {
            logger.info("Duplicate transfer request ignored. User: {}, idempotency key: {}", username, idempotencyKey);
            return existingRecord.get().getResponse();
        }

        Long fromId = request.getFromAccountId();
        Long toId = request.getToAccountId();

        if (fromId.equals(toId)) {
            logger.warn("Transfer failed. Sender and receiver are the same account: {}", fromId);
            throw new BadRequestException("Cannot transfer to the same account");
        }

        // Claim the key before moving any money.
        // If the same request arrives at the same moment, the unique constraint stops the second one here.
        IdempotencyRecord idempotencyRecord = new IdempotencyRecord(idempotencyKey, username, "PROCESSING");
        try {
            idempotencyRecordRepository.saveAndFlush(idempotencyRecord);
        } catch (DataIntegrityViolationException e) {
            logger.warn("Concurrent duplicate transfer request. User: {}, idempotency key: {}", username, idempotencyKey);
            throw new DuplicateRequestException("A request with this Idempotency-Key is already being processed");
        }

        // Lock both accounts in ascending id order to prevent deadlocks
        Account fromAccount;
        Account toAccount;

        if (fromId < toId) {
            fromAccount = lockSenderAccount(fromId);
            toAccount = lockReceiverAccount(toId);
        } else {
            toAccount = lockReceiverAccount(toId);
            fromAccount = lockSenderAccount(fromId);
        }

        // Only the sender account must belong to the user; money can be sent to anyone's account
        checkOwnership(fromAccount, username);

        if (request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            logger.warn("Transfer failed. Invalid amount: {}", request.getAmount());
            throw new BadRequestException("Transfer amount must be greater than zero");
        }

        if (fromAccount.getBalance().compareTo(request.getAmount()) < 0) {
            logger.warn("Transfer failed. Insufficient balance. Sender account id: {}, balance: {}, requested amount: {}",
                    fromAccount.getId(),
                    fromAccount.getBalance(),
                    request.getAmount()
            );

            throw new InsufficientBalanceException("Insufficient balance");
        }

        fromAccount.setBalance(fromAccount.getBalance().subtract(request.getAmount()));
        toAccount.setBalance(toAccount.getBalance().add(request.getAmount()));

        accountRepository.save(fromAccount);
        accountRepository.save(toAccount);

        recordTransaction(fromAccount, TransactionType.TRANSFER_OUT, request.getAmount(), toAccount.getId(), username, idempotencyKey);
        recordTransaction(toAccount, TransactionType.TRANSFER_IN, request.getAmount(), fromAccount.getId(), username, idempotencyKey);

        String response = "Transfer successful";
        idempotencyRecord.setResponse(response);

        logger.info("Transfer successful. From account id: {}, to account id: {}, amount: {}, idempotency key: {}",
                fromAccount.getId(),
                toAccount.getId(),
                request.getAmount(),
                idempotencyKey
        );

        return response;
    }

    private void recordTransaction(Account account,
                                   TransactionType type,
                                   BigDecimal amount,
                                   Long counterpartyAccountId,
                                   String performedBy,
                                   String idempotencyKey) {
        AccountTransaction transaction = new AccountTransaction(
                account,
                type,
                amount,
                account.getBalance(),
                counterpartyAccountId,
                performedBy,
                idempotencyKey
        );

        accountTransactionRepository.save(transaction);
    }

    private Account lockSenderAccount(Long id) {
        return accountRepository.findByIdForUpdate(id)
                .orElseThrow(() -> {
                    logger.warn("Transfer failed. Sender account id not found: {}", id);
                    return new AccountNotFoundException("Sender account not found with id: " + id);
                });
    }

    private Account lockReceiverAccount(Long id) {
        return accountRepository.findByIdForUpdate(id)
                .orElseThrow(() -> {
                    logger.warn("Transfer failed. Receiver account id not found: {}", id);
                    return new AccountNotFoundException("Receiver account not found with id: " + id);
                });
    }

    private void checkOwnership(Account account, String username) {
        User owner = account.getOwner();

        if (owner == null || !owner.getUsername().equals(username)) {
            logger.warn("Access denied. User: {} tried to access account id: {}", username, account.getId());
            throw new AccountAccessDeniedException("You are not allowed to access this account");
        }
    }

    private TransactionResponse toTransactionResponse(AccountTransaction transaction) {
        return new TransactionResponse(
                transaction.getId(),
                transaction.getAccount().getId(),
                transaction.getType(),
                transaction.getAmount(),
                transaction.getBalanceAfter(),
                transaction.getCounterpartyAccountId(),
                transaction.getPerformedBy(),
                transaction.getCreatedAt()
        );
    }

    private AccountResponse toResponse(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getOwnerName(),
                account.getBalance(),
                account.getCreatedAt()
        );
    }
}