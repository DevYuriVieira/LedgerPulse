package com.ledgerpulse.domain.model;

import com.ledgerpulse.domain.enums.DiscrepancyType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "reconciliation_discrepancies")
public class ReconciliationDiscrepancy {

    @Id
    private UUID id;

    @Column(name = "batch_id", nullable = false)
    private UUID batchId;

    @Column(name = "external_reference", nullable = false, length = 128)
    private String externalReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "discrepancy_type", nullable = false, length = 32)
    private DiscrepancyType discrepancyType;

    @Column(name = "ledger_amount_cents")
    private Long ledgerAmountCents;

    @Column(name = "statement_amount_cents")
    private Long statementAmountCents;

    @Column(name = "delta_cents", nullable = false)
    private long deltaCents;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "entry_date")
    private LocalDate entryDate;

    @Column(name = "details", nullable = false, length = 500)
    private String details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ReconciliationDiscrepancy() {
    }

    public ReconciliationDiscrepancy(
            UUID batchId,
            String externalReference,
            DiscrepancyType discrepancyType,
            Long ledgerAmountCents,
            Long statementAmountCents,
            long deltaCents,
            String currency,
            LocalDate entryDate,
            String details
    ) {
        this.batchId = batchId;
        this.externalReference = externalReference;
        this.discrepancyType = discrepancyType;
        this.ledgerAmountCents = ledgerAmountCents;
        this.statementAmountCents = statementAmountCents;
        this.deltaCents = deltaCents;
        this.currency = currency;
        this.entryDate = entryDate;
        this.details = details;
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

    public UUID getBatchId() {
        return batchId;
    }

    public String getExternalReference() {
        return externalReference;
    }

    public DiscrepancyType getDiscrepancyType() {
        return discrepancyType;
    }

    public Long getLedgerAmountCents() {
        return ledgerAmountCents;
    }

    public Long getStatementAmountCents() {
        return statementAmountCents;
    }

    public long getDeltaCents() {
        return deltaCents;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDate getEntryDate() {
        return entryDate;
    }

    public String getDetails() {
        return details;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
