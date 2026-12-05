CREATE TABLE ledger_entries (
    id                 UUID PRIMARY KEY,
    tenant_id          VARCHAR(64)  NOT NULL,
    external_reference VARCHAR(128) NOT NULL,
    amount_cents       BIGINT       NOT NULL,
    currency           VARCHAR(3)   NOT NULL,
    entry_date         DATE         NOT NULL,
    channel            VARCHAR(32)  NOT NULL,
    counterparty       VARCHAR(160) NOT NULL,
    created_at         TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_ledger_tenant_ref UNIQUE (tenant_id, external_reference)
);

CREATE INDEX idx_ledger_tenant_date ON ledger_entries (tenant_id, entry_date);

CREATE TABLE reconciliation_batches (
    id                   UUID PRIMARY KEY,
    tenant_id            VARCHAR(64)  NOT NULL,
    period_start         DATE         NOT NULL,
    period_end           DATE         NOT NULL,
    file_name            VARCHAR(255) NOT NULL,
    file_sha256          VARCHAR(64),
    input_s3_key         VARCHAR(512) NOT NULL,
    report_pdf_s3_key    VARCHAR(512),
    report_csv_s3_key    VARCHAR(512),
    status               VARCHAR(32)  NOT NULL,
    total_rows           INT          NOT NULL DEFAULT 0,
    matched_count        INT          NOT NULL DEFAULT 0,
    discrepancy_count    INT          NOT NULL DEFAULT 0,
    matched_amount_cents BIGINT       NOT NULL DEFAULT 0,
    delta_amount_cents   BIGINT       NOT NULL DEFAULT 0,
    processing_ms        BIGINT,
    trace_id             VARCHAR(64),
    error_message        VARCHAR(1000),
    version              BIGINT       NOT NULL DEFAULT 0,
    created_at           TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at         TIMESTAMP WITH TIME ZONE
);

CREATE UNIQUE INDEX uq_batch_tenant_sha256
    ON reconciliation_batches (tenant_id, file_sha256);

CREATE INDEX idx_batch_tenant_created ON reconciliation_batches (tenant_id, created_at DESC);
CREATE INDEX idx_batch_input_s3_key ON reconciliation_batches (input_s3_key);

CREATE TABLE reconciliation_discrepancies (
    id                     UUID PRIMARY KEY,
    batch_id               UUID         NOT NULL REFERENCES reconciliation_batches (id) ON DELETE CASCADE,
    external_reference     VARCHAR(128) NOT NULL,
    discrepancy_type       VARCHAR(32)  NOT NULL,
    ledger_amount_cents    BIGINT,
    statement_amount_cents BIGINT,
    delta_cents            BIGINT       NOT NULL DEFAULT 0,
    currency               VARCHAR(3)   NOT NULL,
    entry_date             DATE,
    details                VARCHAR(500) NOT NULL,
    created_at             TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_discrepancy_batch ON reconciliation_discrepancies (batch_id);
