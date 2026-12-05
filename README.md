# LedgerPulse

Cloud-native asynchronous financial reconciliation and statement reporting engine built with **Java 21**, **Spring Boot 4.2.0**, **AWS S3 Event Notifications**, **Amazon SQS + DLQ**, **PostgreSQL**, **OpenTelemetry**, and **Terraform IaC**.

## Architecture

```mermaid
flowchart LR
    Client[Client / Operator Console] -->|1. POST /api/v1/batches/presign| API[LedgerPulse Spring Boot 4.2.0]
    Client -->|2. PUT CSV directly| S3In[(S3 Input Bucket)]
    S3In -->|3. s3:ObjectCreated:*| SQS[[Amazon SQS]]
    SQS -->|maxReceiveCount = 3| DLQ[[Dead-Letter Queue]]
    SQS -->|4. Virtual Threads Worker| Worker[Streaming Reconciliation Engine]
    Worker -->|Idempotent SHA-256 + @Version| PG[(PostgreSQL 16)]
    Worker -->|5. Upload PDF + CSV| S3Out[(S3 Output Bucket)]
    Client -->|6. Presigned GET URL| S3Out
    API -.->|OTLP Traces + Prometheus| Obs[Jaeger / Prometheus]
```

## Key Engineering Pillars

- **Claim-Check + S3 Event Notification -> SQS:** Clients upload bank statements directly to S3 via Presigned PUT URLs, bypassing API memory/bandwidth. S3 emits `s3:ObjectCreated:*` directly to SQS (zero polling or Outbox table duplication).
- **Idempotent Consumer + Optimistic Locking:** Computes SHA-256 on the fly during `O(1)` streaming CSV ingestion and enforces `UNIQUE(tenant_id, file_sha256)` plus JPA `@Version` to deduplicate replayed statements safely.
- **Deterministic Fintech Reconciliation Engine:** Classifies every transaction into `MATCHED`, `AMOUNT_MISMATCH`, `MISSING_IN_LEDGER`, `MISSING_IN_STATEMENT`, and `DUPLICATE_IN_STATEMENT`, then generates downloadable **PDF (OpenPDF)** and **CSV** reports.
- **Resilience with SQS DLQ & Redrive:** Poison-pill statements fail after `maxReceiveCount = 3` and land in the Dead-Letter Queue, with live inspection (`GET /api/v1/dlq`) and controlled redrive (`POST /api/v1/dlq/redrive`).
- **Observability (Spring Boot 4 Native OpenTelemetry):** Uses `spring-boot-starter-opentelemetry`, Prometheus `/actuator/prometheus`, structured ECS JSON logs, and custom business metrics (`ledgerpulse.reconciliation.duration`, `ledgerpulse.discrepancies.total`, `ledgerpulse.idempotency.deduped`, `ledgerpulse.dlq.redriven`).
- **Production IaC & Keyless CI/CD:** Modular Terraform (`infra/terraform/`) provisioning S3, SQS/DLQ, RDS PostgreSQL 16, ECS Fargate with SQS-backlog autoscaling, IAM least-privilege roles, and **GitHub Actions OIDC** (zero static AWS keys).

## Quick Start

### Option A: Zero-Infra Local Mode (Instant Demo)

Runs with H2 (PostgreSQL mode) and an in-memory S3 Event Notification -> SQS/DLQ simulator:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Open:
- Operator Console: `http://localhost:8080`
- Swagger / OpenAPI: `http://localhost:8080/swagger-ui.html`
- Prometheus Metrics: `http://localhost:8080/actuator/prometheus`

### Option B: Full Cloud-Native Stack (PostgreSQL 16 + LocalStack S3/SQS + Jaeger)

```bash
docker compose up -d
AWS_ENDPOINT_URL=http://localhost:4566 AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test ./mvnw spring-boot:run
```

Jaeger UI: `http://localhost:16686`

## Core API Endpoints

| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/v1/batches/presign` | Create reconciliation batch & return S3 Presigned PUT URL |
| `GET` | `/api/v1/batches` | List reconciliation batches |
| `GET` | `/api/v1/batches/{batchId}/discrepancies` | Inspect discrepancies for a batch |
| `GET` | `/api/v1/batches/{batchId}/reports` | Generate S3 Presigned GET URLs for PDF & CSV reports |
| `POST` | `/api/v1/batches/demo` | Seed fintech ledger entries and run an end-to-end demo batch |
| `POST` | `/api/v1/batches/demo/poison-pill` | Trigger malformed CSV upload to demonstrate DLQ routing |
| `GET` | `/api/v1/dlq` | Peek Dead-Letter Queue messages |
| `POST` | `/api/v1/dlq/redrive` | Redrive DLQ messages back to main SQS queue |
| `POST` | `/api/v1/ledger-entries` | Record internal ledger entry |

## Testing

```bash
./mvnw verify
```
