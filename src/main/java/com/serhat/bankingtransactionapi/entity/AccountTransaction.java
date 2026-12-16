package com.serhat.bankingtransactionapi.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Append-only audit record of a single money movement.
 * Rows are only inserted, never updated or deleted.
 */
@Entity
@Immutable
@Table(name = "account_transaction")
public class AccountTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false, updatable = false)
    private Account account;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TransactionType type;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private BigDecimal balanceAfter;

    @Column(updatable = false)
    private Long counterpartyAccountId;

    @Column(nullable = false, updatable = false)
    private String performedBy;

    @Column(updatable = false)
    private String idempotencyKey;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected AccountTransaction() {
    }

    public AccountTransaction(Account account,
                              TransactionType type,
                              BigDecimal amount,
                              BigDecimal balanceAfter,
                              Long counterpartyAccountId,
                              String performedBy,
                              String idempotencyKey) {
        this.account = account;
        this.type = type;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.counterpartyAccountId = counterpartyAccountId;
        this.performedBy = performedBy;
        this.idempotencyKey = idempotencyKey;
    }

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Account getAccount() {
        return account;
    }

    public TransactionType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public Long getCounterpartyAccountId() {
        return counterpartyAccountId;
    }

    public String getPerformedBy() {
        return performedBy;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}