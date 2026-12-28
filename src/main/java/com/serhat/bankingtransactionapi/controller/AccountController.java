package com.serhat.bankingtransactionapi.controller;

import com.serhat.bankingtransactionapi.dto.AccountResponse;
import com.serhat.bankingtransactionapi.dto.CreateAccountRequest;
import com.serhat.bankingtransactionapi.dto.DepositRequest;
import com.serhat.bankingtransactionapi.dto.TransactionResponse;
import com.serhat.bankingtransactionapi.dto.TransferRequest;
import com.serhat.bankingtransactionapi.dto.WithdrawRequest;
import com.serhat.bankingtransactionapi.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @Operation(summary = "Create a new bank account")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse createAccount(@Valid @RequestBody CreateAccountRequest request,
                                         Authentication authentication) {
        return accountService.createAccount(request, authentication.getName());
    }

    @Operation(summary = "Get the logged-in user's accounts with pagination")
    @GetMapping
    public Page<AccountResponse> getMyAccounts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            Authentication authentication
    ) {
        return accountService.getMyAccounts(page, size, authentication.getName());
    }

    @Operation(summary = "Get account by id")
    @GetMapping("/{id}")
    public AccountResponse getAccountById(@PathVariable Long id, Authentication authentication) {
        return accountService.getAccountById(id, authentication.getName());
    }

    @Operation(summary = "Get transaction history of an account (newest first)")
    @GetMapping("/{id}/transactions")
    public Page<TransactionResponse> getTransactions(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication
    ) {
        return accountService.getTransactions(id, page, size, authentication.getName());
    }

    @Operation(summary = "Deposit money into account")
    @PostMapping("/deposit")
    public AccountResponse deposit(@Valid @RequestBody DepositRequest request,
                                   Authentication authentication) {
        return accountService.deposit(request, authentication.getName());
    }

    @Operation(summary = "Withdraw money from account")
    @PostMapping("/withdraw")
    public AccountResponse withdraw(@Valid @RequestBody WithdrawRequest request,
                                    Authentication authentication) {
        return accountService.withdraw(request, authentication.getName());
    }

    @Operation(summary = "Transfer money between accounts")
    @PostMapping("/transfer")
    public String transfer(@Valid @RequestBody TransferRequest request,
                           @RequestHeader("Idempotency-Key") String idempotencyKey,
                           Authentication authentication) {
        return accountService.transfer(request, authentication.getName(), idempotencyKey);
    }
}