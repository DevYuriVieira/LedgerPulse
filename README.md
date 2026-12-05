# LedgerPulse

[![Java 21](https://img.shields.io/badge/Java-21%20LTS-0f172a?logo=openjdk&logoColor=white)](https://adoptium.net/)
[![Spring Boot 4.2.0](https://img.shields.io/badge/Spring%20Boot-4.2.0-2da44e?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![AWS S3 + SQS](https://img.shields.io/badge/AWS-S3%20%2B%20SQS%20%2B%20ECS%20Fargate-d29922?logo=amazonwebservices&logoColor=white)](https://aws.amazon.com/)
[![Terraform IaC](https://img.shields.io/badge/IaC-Terraform%20%2B%20OIDC-6cb6ff?logo=terraform&logoColor=white)](https://www.terraform.io/)
[![Tests](https://img.shields.io/badge/Tests-32%2F32%20Passing%20(ArchUnit)-2da44e)](#testing--architecture-guardrails)

Cloud-native asynchronous financial reconciliation and statement reporting engine built with **Java 21**, **Spring Boot 4.2.0**, **Clean Architecture (Hexagonal)**, **AWS S3 Event Notifications**, **Amazon SQS + DLQ**, **PostgreSQL 16**, **OpenTelemetry**, and **Terraform IaC**.

![LedgerPulse Operator Console](docs/screenshots/desktop-console.png)

---

## Why LedgerPulse?

Financial platforms reconciling thousands of PIX, TED, Boleto, and card settlement rows face four recurring production bottlenecks:
1. **API memory saturation** when large bank statement CSVs are uploaded directly through REST endpoints.
2. **Duplicate statement processing** caused by upstream retries or re-uploaded bank files.
3. **Silent poison-pill failures** that block queues or lose malformed files without operator visibility.
4. **Tight coupling** between domain logic and cloud SDKs, making local development and testing slow.

**LedgerPulse** addresses all four in a single, lean **Java 21 + Spring Boot 4.2.0** service using the **Claim-Check pattern (`Presigned PUT -> S3 Event Notification -> SQS`)**, **O(1) streaming CSV ingestion with on-the-fly SHA-256 idempotency**, **SQS Dead-Letter Queue + Redrive**, and **ArchUnit-enforced Clean Architecture**.

---

## Architecture

```mermaid
flowchart LR
    Client[Client / Operator Console] -->|1. POST /api/v1/batches/presign| API[LedgerPulse API - Spring Boot 4.2.0]
    Client -->|2. PUT CSV via Presigned URL| S3In[(Amazon S3 Input Bucket)]
    S3In -->|3. s3:ObjectCreated:*| SQS[[Amazon SQS]]
    SQS -->|maxReceiveCount = 3| DLQ[[Dead-Letter Queue]]
    SQS -->|4. Virtual Threads Worker| Worker[Streaming Reconciliation Engine]
    Worker -->|Idempotent SHA-256 + @Version| PG[(PostgreSQL 16)]
    Worker -->|5. Upload PDF + CSV| S3Out[(Amazon S3 Output Bucket)]
    Client -->|6. Presigned GET URL| S3Out
    API -.->|OTLP Traces + Prometheus| Obs[Jaeger / Prometheus]
```

---

## Technical Pillars

| Pillar | Implementation |
| :--- | :--- |
| **Runtime & Framework** | **Java 21 LTS** (Virtual Threads enabled) + **Spring Boot 4.2.0** (Spring Framework 7.1, Hibernate 7.4, Jackson 3, modular starters) |
| **Architecture** | **Clean Architecture / Hexagonal** (`domain`, `application/port`, `infrastructure`, `interfaces/rest`) verified by **ArchUnit** |
| **Cloud-Native Ingestion** | **Claim-Check** via S3 Presigned PUT URLs + native **S3 Event Notification -> SQS** (zero Outbox table duplication) |
| **Idempotency & Concurrency** | On-the-fly **SHA-256** digest during O(1) CSV streaming + `UNIQUE(tenant_id, file_sha256)` + JPA `@Version` optimistic locking |
| **Reconciliation Engine** | Classifies `MATCHED`, `AMOUNT_MISMATCH`, `MISSING_IN_LEDGER`, `MISSING_IN_STATEMENT`, and `DUPLICATE_IN_STATEMENT` |
| **Reporting** | Automated **PDF (OpenPDF)** and **CSV** discrepancy reports uploaded to S3 and served via time-limited **Presigned GET URLs** |
| **Resilience** | **SQS Dead-Letter Queue** (`maxReceiveCount = 3`) with live inspection (`GET /api/v1/dlq`) and controlled redrive (`POST /api/v1/dlq/redrive`) |
| **Dynamic Queries** | **JPA Specification** filtering on `GET /api/v1/batches` (`tenantId`, `status`, `periodStart`, `periodEnd`) behind `BatchRepositoryPort` |
| **Observability** | Native `spring-boot-starter-opentelemetry`, Prometheus `/actuator/prometheus`, structured ECS JSON logs, custom business metrics |
| **IaC & Keyless CI/CD** | Modular **Terraform** (`s3`, `sqs`, `rds`, `ecs` with SQS-backlog autoscaling, `iam` least-privilege) + **GitHub Actions OIDC** |

---

## Clean Architecture Layout

```text
src/main/java/com/ledgerpulse/
├── domain/                       # Pure business core (zero Spring / AWS / OpenPDF imports)
│   ├── engine/                   # CsvStatementParser (O(1) streaming + SHA-256), ReconciliationEngine
│   ├── enums/                    # BatchStatus, DiscrepancyType
│   ├── exception/                # ResourceNotFoundException, InvalidBatchStateException
│   └── model/                    # LedgerEntry, ReconciliationBatch, ReconciliationDiscrepancy
├── application/                  # Use cases & hexagonal outbound ports
│   ├── port/                     # StoragePort, QueuePort, ReportGeneratorPort, MetricsPort, *RepositoryPort, BatchFilter
│   ├── ReconciliationService     # Presign, idempotent S3 processing, report links, dynamic batch queries
│   ├── LedgerEntryService        # Internal ledger operations
│   ├── DlqOperationsService      # Queue stats, DLQ peek, DLQ redrive
│   ├── DemoScenarioService       # Interactive fintech demo & poison-pill triggers
│   └── S3EventParser             # Native AWS s3:ObjectCreated:* event decoder
├── infrastructure/               # Concrete adapters
│   ├── aws/                      # AWS SDK v2 S3/SQS adapters & SqsReconciliationWorker
│   ├── config/                   # ApplicationConfig (Clock, OpenAPI, engine wiring), LedgerPulseProperties
│   ├── local/                    # Zero-infra in-memory S3/SQS/DLQ simulator for local profile
│   ├── observability/            # MicrometerMetricsAdapter
│   ├── persistence/              # Spring Data JPA repositories & ReconciliationBatchSpecification
│   └── report/                   # OpenPdfReportGeneratorAdapter (PDF + CSV)
└── interfaces/rest/              # HTTP boundary (immutable DTOs + RFC 7807 ProblemDetail)
    ├── dto/                      # BatchResponse, DiscrepancyResponse, LedgerEntryResponse
    ├── handler/                  # GlobalExceptionHandler
    └── *Controller               # BatchController, LedgerEntryController, DlqController, DemoController
```

---

## Core API Endpoints

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/batches/presign` | Create reconciliation batch and return an S3 Presigned PUT URL |
| `GET` | `/api/v1/batches` | List batches with dynamic filters (`tenantId`, `status`, `periodStart`, `periodEnd`) |
| `GET` | `/api/v1/batches/{batchId}` | Fetch batch metadata, checksum, metrics and status |
| `GET` | `/api/v1/batches/{batchId}/discrepancies` | Inspect classified discrepancies for a batch |
| `GET` | `/api/v1/batches/{batchId}/reports` | Generate S3 Presigned GET URLs for PDF and CSV reports |
| `POST` | `/api/v1/batches/demo` | Seed fintech ledger entries and trigger an end-to-end S3 -> SQS batch |
| `POST` | `/api/v1/batches/demo/poison-pill` | Upload malformed CSV to demonstrate SQS retries and DLQ routing |
| `GET` | `/api/v1/queue/stats` | Inspect approximate message counts in main SQS queue and DLQ |
| `GET` | `/api/v1/dlq` | Peek failed messages in the Dead-Letter Queue |
| `POST` | `/api/v1/dlq/redrive` | Redrive DLQ messages back to the main SQS queue |
| `POST` | `/api/v1/ledger-entries` | Record an internal ledger entry |

---

## Quick Start

### Option A: Zero-Infra Local Mode (Instant Demo)

Runs with H2 (PostgreSQL compatibility mode) and an in-memory S3 Event Notification -> SQS/DLQ simulator:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Access:
- Operator Console: `http://localhost:8080`
- Swagger / OpenAPI: `http://localhost:8080/swagger-ui.html`
- Prometheus Metrics: `http://localhost:8080/actuator/prometheus`

### Option B: Full Cloud-Native Stack (PostgreSQL 16 + LocalStack S3/SQS + Jaeger)

```bash
docker compose up -d
AWS_ENDPOINT_URL=http://localhost:4566 AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test ./mvnw spring-boot:run
```

LocalStack automatically provisions both S3 buckets, the SQS main queue, DLQ (`maxReceiveCount = 3`), and the `s3:ObjectCreated:*` bucket notification via [init-aws.sh](infra/localstack/init-aws.sh). Jaeger UI is available at `http://localhost:16686`.

---

## Infrastructure as Code & Keyless CI/CD

- **Terraform (`infra/terraform/`):** Modular AWS provisioning for private encrypted **S3** buckets with lifecycle rules and `aws_s3_bucket_notification`, **SQS + DLQ** with least-privilege bucket policy, encrypted **RDS PostgreSQL 16**, **ECS Fargate** with Application Auto Scaling driven by `AWS/SQS ApproximateNumberOfMessagesVisible`, and **IAM** least-privilege task roles + **GitHub Actions OIDC** identity provider (zero static AWS credentials).
- **CI/CD (`.github/workflows/ci.yml`):** Automated Maven build & verification (`./mvnw verify`), Terraform formatting/validation (`terraform fmt -check` + `terraform validate`), and keyless OIDC rollout to ECR/ECS Fargate on `main`.

---

## Testing & Architecture Guardrails

```bash
./mvnw test
```

The test suite runs **32 tests** across four layers:
- **Unit tests (JUnit 5 + Mockito):** `ReconciliationEngineTest` (parameterized CSV validation & discrepancy classification), `ReconciliationServiceTest` (idempotent SHA-256 deduplication, metrics, error handling), `SqsReconciliationWorkerTest`, `OpenPdfReportGeneratorAdapterTest`, and `S3EventParserTest`.
- **Integration tests (Spring Boot 4 + MockMvc):** `LedgerPulseIntegrationTest` covering Claim-Check Presigned PUT upload -> S3 Event Notification -> SQS worker -> PDF/CSV Presigned GET download -> SHA-256 deduplication -> JPA Specification dynamic filters -> poison-pill DLQ & redrive.
- **Architecture guardrails (ArchUnit):** `CleanArchitectureTest` mechanically enforces that `domain` never depends on outer layers or frameworks, `application` never depends on `infrastructure`/`interfaces`, and `interfaces.rest` never bypasses `application`.
