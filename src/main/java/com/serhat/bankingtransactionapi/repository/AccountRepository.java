package com.serhat.bankingtransactionapi.repository;

import com.serhat.bankingtransactionapi.entity.Account;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long> {
    Optional<Account> findByAccountNumber(String accountNumber);

    Page<Account> findAllByOwnerUsername(String username, Pageable pageable);
}