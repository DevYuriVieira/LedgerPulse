package com.ledgerpulse.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(
        name = "ledger_entries",
        uniqueConstraints = @UniqueConstraint(name = "uq_ledger_tenant_ref", columnNames = {"tenant_id", "external_reference"})
)
public class LedgerEntry {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "external_reference", nullable = false, length = 128)
    private String externalReference;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    @Column(name = "channel", nullable = false, length = 32)
    private String channel;

    @Column(name = "counterparty", nullable = false, length = 160)
    private String counterparty;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LedgerEntry() {
    }

    public LedgerEntry(
            UUID id,
            String tenantId,
            String externalReference,
            long amountCents,
            String currency,
            LocalDate entryDate,
            String channel,
            String counterparty
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.externalReference = externalReference;
        this.amountCents = amountCents;
        this.currency = currency;
        this.entryDate = entryDate;
        this.channel = channel;
        this.counterparty = counterparty;
    }

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public String getExternalReference() {
        return externalReference;
    }

    public long getAmountCents() {
        return amountCents;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDate getEntryDate() {
        return entryDate;
    }

    public String getChannel() {
        return channel;
    }

    public String getCounterparty() {
        return counterparty;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
