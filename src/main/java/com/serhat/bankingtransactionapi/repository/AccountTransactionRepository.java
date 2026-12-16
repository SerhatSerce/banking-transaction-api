package com.serhat.bankingtransactionapi.repository;

import com.serhat.bankingtransactionapi.entity.AccountTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountTransactionRepository extends JpaRepository<AccountTransaction, Long> {

    Page<AccountTransaction> findAllByAccountIdOrderByIdDesc(Long accountId, Pageable pageable);
}