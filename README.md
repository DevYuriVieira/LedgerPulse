# LedgerPulse

<div align="center">

[![Java 21](https://img.shields.io/badge/Java-21%20LTS-ED8B00?logo=openjdk&logoColor=white)](https://adoptium.net/)
[![Virtual Threads](https://img.shields.io/badge/Virtual%20Threads-Project%20Loom-437291?logo=openjdk&logoColor=white)](https://openjdk.org/projects/loom/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.0-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16%20Alpine-336791?logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Flyway](https://img.shields.io/badge/Flyway-V1--V2%20Migrations-CC0202?logo=flyway&logoColor=white)](https://flywaydb.org/)
[![AWS S3 + SQS](https://img.shields.io/badge/AWS-S3%20%2B%20SQS%20%2B%20DLQ-FF9900?logo=amazonwebservices&logoColor=white)](https://aws.amazon.com/)
[![Terraform](https://img.shields.io/badge/Terraform-AWS%20IaC-7B42BC?logo=terraform&logoColor=white)](https://www.terraform.io/)
[![OpenTelemetry](https://img.shields.io/badge/OpenTelemetry-OTLP%20Tracing-000000?logo=opentelemetry&logoColor=white)](https://opentelemetry.io/)
[![Prometheus](https://img.shields.io/badge/Prometheus-Micrometer-E6522C?logo=prometheus&logoColor=white)](https://prometheus.io/)
[![Docker](https://img.shields.io/badge/Docker-Compose%20%2B%20LocalStack-2496ED?logo=docker&logoColor=white)](https://www.docker.com/)
[![Tests](https://img.shields.io/badge/Tests-47%20Surefire%20%7C%200%20Warnings-brightgreen?logo=junit5&logoColor=white)](#en-16-testing)
[![JaCoCo](https://img.shields.io/badge/JaCoCo-92.84%25%20Lines%20%7C%2092.94%25%20Instr-brightgreen)](#en-16-testing)
[![ArchUnit](https://img.shields.io/badge/ArchUnit-10%20Rules%20Passing-success)](#en-4-clean-architecture)
[![LedgerPulse CI/CD](https://github.com/DevYuriVieira/LedgerPulse/actions/workflows/ci.yml/badge.svg)](https://github.com/DevYuriVieira/LedgerPulse/actions/workflows/ci.yml)

**Cloud-Native Asynchronous Financial Reconciliation & Statement Reporting Engine**<br>
*A single-deployable Java 21 / Spring Boot 4.2.0 fintech engine combining Claim-Check S3 presigned uploads, native S3 Event Notifications to Amazon SQS + DLQ, O(1) streaming CSV ingestion with on-the-fly SHA-256 idempotency, OpenPDF/CSV reporting, ArchUnit-enforced Clean Architecture, OpenTelemetry observability, and modular AWS Terraform IaC with keyless GitHub Actions OIDC.*

[🇺🇸 English](#-english) &nbsp;•&nbsp; [🇧🇷 Português](#-português)

</div>

---

## Visual Preview

<p align="center">
  <img src="docs/screenshots/desktop-console.png" alt="LedgerPulse Cloud-Native Financial Reconciliation Console" width="92%" />
</p>

---

<a name="-english"></a>
# 🇺🇸 English

## Executive Engineering Summary

| Engineering Area | Implementation in LedgerPulse |
|---|---|
| **Architecture** | Strict **Clean Architecture / Hexagonal (Ports & Adapters)** across `domain`, `application`, `infrastructure`, and `interfaces.rest`, mechanically enforced by **ArchUnit** (`CleanArchitectureTest`) |
| **Runtime & Platform** | **Java 21 LTS** with Project Loom **Virtual Threads** (`spring.threads.virtual.enabled=true`) + **Spring Boot 4.2.0** (Spring Framework 7.1, Hibernate 7.4, Jackson 3 `tools.jackson.*`, modular Boot 4 starters) |
| **Cloud-Native Ingestion (Claim-Check)** | Clients request a time-limited **S3 Presigned PUT URL** (`POST /api/v1/batches/presign`) and upload CSV bank statements directly to Amazon S3, keeping raw file payloads off the API heap and bandwidth |
| **Event-Driven Trigger (Zero Outbox)** | Native **Amazon S3 Event Notification (`s3:ObjectCreated:*`)** pushes object metadata directly to **Amazon SQS** (provisioned in Terraform `aws_s3_bucket_notification`, LocalStack `init-aws.sh`, and simulated in `local-memory` mode) |
| **Streaming Reconciliation Engine** | Single-pass `CsvStatementParser` streams S3 CSVs in **O(1) memory** via `DigestInputStream` + `BufferedReader`, validating schema (including UTF-8 BOM stripping) and computing **SHA-256** on the fly |
| **Discrepancy Classification** | `ReconciliationEngine` deterministically classifies transactions across `MATCHED`, `AMOUNT_MISMATCH` (amount or currency delta), `MISSING_IN_LEDGER`, `MISSING_IN_STATEMENT`, and `DUPLICATE_IN_STATEMENT` |
| **Idempotency & Concurrency Control** | **Idempotent Consumer** backed by `UNIQUE(tenant_id, file_sha256)`, JPA `@Version` optimistic locking, concurrent duplicate race recovery, and `Propagation.REQUIRES_NEW` durable `FAILED` recording (`BatchFailureRecorder`) |
| **Asynchronous Reporting** | `OpenPdfReportGeneratorAdapter` builds structured **PDF** reconciliation reports (with persisted `report_pdf_sha256` chain of custody) and escaped **CSV** discrepancy ledgers served via **Presigned GET URLs** |
| **Resilience & Dead-Letter Queue** | Amazon SQS `redrive_policy` (`maxReceiveCount = 3`) + linear retry visibility backoff isolates poison-pill CSVs in the **DLQ**, with live inspection (`GET /api/v1/dlq`), queue depth, and controlled replay (`POST /api/v1/dlq/redrive`) |
| **Data Persistence & Migrations** | **PostgreSQL 16** (plus H2 PostgreSQL compatibility mode for zero-infra local runs) with **Flyway (`V1`–`V2`)**, `ddl-auto: validate`, `open-in-view: false`, and JDBC batch inserts (`batch_size: 50`) |
| **Dynamic Query Filtering** | Clean `BatchFilter` contract in `application/port` translated to **Spring Data JPA `Specification`** (`ReconciliationBatchSpecification`) supporting `tenantId`, `status`, `periodStart`, and `periodEnd` |
| **Runtime Security & Error Handling** | `RuntimeGuardFilter` (constant-time `MessageDigest.isEqual` `X-Api-Key`, per-IP fixed-window rate limiting `429` + `Retry-After`, `nosniff`/`DENY` headers), conditional `DemoController`, and **RFC 7807 `ProblemDetail`** |
| **Observability & Tracing** | Native Boot 4 **`spring-boot-starter-opentelemetry`** (OTLP export to Jaeger), W3C `traceparent` capture from SQS message attributes, structured **ECS JSON console logs**, Actuator readiness/liveness probes, and **Micrometer/Prometheus** custom metrics |
| **Zero-Build Operator Console** | XSS-hardened (`escapeHtml`) institutional light-emerald HTML5/CSS/JS console (`#F6F5F0` / `#FFFFFF` / `#0B6E4F`) in USD served directly by Spring Boot (`src/main/resources/static/`) with sidebar navigation, live KPIs, match-rate bars, S3 Presigned PUT upload, DLQ redrive, and PDF/CSV downloads |
| **Infrastructure as Code (Terraform)** | Modular `infra/terraform/` provisioning encrypted **S3** buckets (with Presigned PUT CORS + lifecycle rules), **SQS + DLQ**, **ECR** immutable repository, **RDS PostgreSQL 16** (with scoped ECS security group ingress & SSM `SecureString` password), **ECS Fargate** autoscaling, and **IAM least-privilege + GitHub OIDC** |
| **Keyless CI/CD & Security** | `.github/workflows/ci.yml` running Maven `./mvnw verify` (`-Werror` + JaCoCo gate + Testcontainers), **Trivy** filesystem & OCI image scans, `.dockerignore` secret hygiene, `terraform fmt/validate`, immutable ECR builds, and **OIDC** ECS Fargate rollout |
| **Automated Testing & Quality Gates** | **47 Surefire tests** (`0` warnings with `-Xlint:all -Werror`), **`92.84%` line / `92.94%` instruction JaCoCo coverage** (gate `>= 80%`), **10 ArchUnit rules**, and **Testcontainers** (`PostgreSQL 16` + `LocalStack 4.0`) |

---

## Table of Contents

<details open>
<summary><b>Click to expand / collapse full table of contents</b></summary>

### Part I: Strategic Architecture & Domain Foundations
- [1. Overview](#en-1-overview)
- [2. Core Capabilities](#en-2-capabilities)
- [3. System Architecture](#en-3-system-architecture)
- [4. Clean Architecture & ArchUnit Guardrails](#en-4-clean-architecture)
- [5. Domain Model](#en-5-domain-model)
- [6. Business Rules & Financial Consistency](#en-6-business-rules)
- [7. PostgreSQL 16 Persistence & Flyway Schema](#en-7-persistence)

### Part II: Claim-Check Ingestion, SQS Resilience & Reporting
- [8. Claim-Check Pattern & S3 Event Notifications](#en-8-claim-check)
- [9. Idempotent Consumer, SHA-256 & Optimistic Locking](#en-9-idempotency)
- [10. SQS Retry Lifecycle, Dead-Letter Queue & Redrive](#en-10-dlq)
- [11. O(1) Streaming CSV Parser & PDF/CSV Report Engine](#en-11-reporting)
- [12. Failure Scenarios Matrix](#en-12-failures)

### Part III: API Surface, Observability & Operator Console
- [13. REST API Endpoints Inventory & cURL Examples](#en-13-api)
- [14. Dynamic JPA Specification Filtering & RFC 7807 ProblemDetail](#en-14-filters-errors)
- [15. Observability, OpenTelemetry, Micrometer & Operator Console](#en-15-observability)
- [16. Automated Testing Strategy](#en-16-testing)
- [17. Project Structure](#en-17-structure)

### Part IV: Infrastructure as Code, Operations, Decisions & SRE
- [18. Containerized Environment (Docker Compose & LocalStack)](#en-18-docker)
- [19. Terraform AWS Modules & Keyless GitHub Actions OIDC](#en-19-terraform)
- [20. Technology Stack](#en-20-stack)
- [21. Getting Started & Configuration Reference](#en-21-getting-started)
- [22. Architectural Decisions & Deliberate Scope](#en-22-decisions)
- [23. Operational SRE Runbooks](#en-23-runbooks)
- [24. Roadmap](#en-24-roadmap)
- [25. Author](#en-25-author)

</details>

---

<a id="en-1-overview"></a>
## 1. Overview

**LedgerPulse** is a cloud-native asynchronous financial reconciliation and statement reporting engine built with **Java 21** and **Spring Boot 4.2.0**, designed to reconcile external bank/acquirer settlement CSV statements against an internal PostgreSQL financial ledger at scale.

In production fintech and payment processing environments (ACH, Wire, FedNow, PIX, and card acquirer settlements), financial reconciliation pipelines routinely fail under four real-world failure modes:

1. **API Heap & Bandwidth Exhaustion on Large Uploads:** Routing multi-megabyte settlement files through synchronous REST endpoints (`multipart/form-data`) ties up servlet threads, inflates JVM heap allocations, and triggers gateway timeouts. LedgerPulse eliminates file-upload pressure using the **Claim-Check pattern**: clients obtain a short-lived **S3 Presigned PUT URL** and stream files directly into Amazon S3.
2. **Duplicate Statement Replays:** Bank SFTP bridges, webhook retries, and human operators frequently re-upload identical settlement files under different filenames. Without deterministic content deduplication, duplicate runs corrupt discrepancy counts and trigger false finance alerts. LedgerPulse computes a streaming **SHA-256** checksum during ingestion and enforces `UNIQUE(tenant_id, file_sha256)` plus JPA `@Version` optimistic locking to mark replays as `DEDUPLICATED` while reusing original PDF/CSV reports.
3. **Poison-Pill Blocking & Opaque Failures:** A single malformed bank export (corrupted header, non-numeric cents, invalid ISO date) can stall naive queue consumers indefinitely. LedgerPulse relies on **Amazon SQS `maxReceiveCount = 3`** to bound retries automatically, isolate unprocessable events in a **Dead-Letter Queue (DLQ)**, and expose operator endpoints for live inspection and controlled **DLQ Redrive**.
4. **Framework & Cloud SDK Lock-In:** Mixing AWS SDK v2 clients, OpenPDF rendering, and Spring Data repositories directly into business services turns simple domain tests into slow cloud-mocking exercises. LedgerPulse isolates its pure Java domain engine (`domain/`) and use cases (`application/`) behind outbound ports (`application/port/`), enforced mechanically on every build by **ArchUnit**.

---

<a id="en-2-capabilities"></a>
## 2. Core Capabilities

### Internal Financial Ledger (`LedgerEntryService` & `LedgerEntry`)
- Records internal transactions scoped by `(tenant_id, external_reference)` with exact integer minor units (`amount_cents` as `long` to avoid floating-point rounding drift), ISO-4217 3-letter `currency`, settlement `entry_date`, payment `channel` (`ACH`, `WIRE`, `CARD`, `FEDNOW`, `PIX`), and `counterparty`.
- Indexed by `(tenant_id, entry_date)` for fast period-bounded reconciliation lookups.

### Presigned Claim-Check Batch Lifecycle (`ReconciliationService` & `ReconciliationBatch`)
- Issues time-limited S3 Presigned PUT URLs (`15 min` default TTL) with filename sanitization and tenant-scoped S3 prefixes (`tenants/{tenantId}/batches/{batchId}/{fileName}`).
- Tracks explicit batch state transitions: `AWAITING_UPLOAD` -> `PROCESSING` -> `COMPLETED` | `DEDUPLICATED` | `FAILED`, guarded by JPA `@Version` optimistic locking.

### Deterministic Streaming Reconciliation Engine (`CsvStatementParser` & `ReconciliationEngine`)
- Parses external CSV statements line-by-line via `BufferedReader` wrapped in `DigestInputStream(SHA-256)` with UTF-8 BOM support and strict schema validation (`external_reference,amount_cents,currency,entry_date`).
- Classifies every transaction into exact reconciliation outcomes:
  - `MATCHED`: reference, `amount_cents`, and `currency` match identically.
  - `AMOUNT_MISMATCH`: reference exists in both ledger and statement, but amount or currency diverges (records exact `delta_cents`).
  - `MISSING_IN_LEDGER`: transaction settled in bank statement but absent from internal ledger.
  - `MISSING_IN_STATEMENT`: transaction recorded in internal ledger for the period but missing from bank statement.
  - `DUPLICATE_IN_STATEMENT`: same `external_reference` appears multiple times within the same bank file.

### Automated PDF & CSV Reporting (`OpenPdfReportGeneratorAdapter`)
- Generates an executive **PDF Reconciliation Report** (batch metadata, KPI grid, SHA-256 digest, matched volume, and discrepancy table) and an RFC-4180 escaped **CSV Discrepancy Export**.
- Uploads both artifacts to the private S3 output bucket and serves downloads exclusively via short-lived **Presigned GET URLs**.

### Queue Operations & Interactive Demo Harness (`DlqOperationsService` & `DemoScenarioService`)
- Exposes real-time queue depth (`GET /api/v1/queue/stats`), DLQ message peeking (`GET /api/v1/dlq`), and controlled redrive (`POST /api/v1/dlq/redrive`).
- Ships isolated demo endpoints (`DemoController`) to seed fintech ledger entries, exercise SHA-256 deduplication, and trigger malformed poison pills without polluting core production services.

---

<a id="en-3-system-architecture"></a>
## 3. System Architecture

LedgerPulse operates as a single cohesive Spring Boot 4.2.0 deployment (Java 21 Virtual Threads) that cleanly separates synchronous HTTP control-plane requests from asynchronous S3 -> SQS reconciliation processing:

```mermaid
flowchart TD
    subgraph ClientLayer ["1. Client & Operator Layer"]
        Client["REST Client / Operator Console (static/)"]
    end

    subgraph ApiLayer ["2. HTTP Interface Layer (interfaces.rest)"]
        BatchCtrl["BatchController / LedgerEntryController / DlqController"]
        ExHandler["GlobalExceptionHandler (RFC 7807 ProblemDetail)"]
        LocalCtrl["LocalStorageController (local profile only)"]
    end

    subgraph ApplicationLayer ["3. Application Use Cases & Outbound Ports"]
        ReconSvc["ReconciliationService (@Transactional)"]
        LedgerSvc["LedgerEntryService"]
        DlqSvc["DlqOperationsService"]
        EventParser["S3EventParser (ObjectCreated:* Decoder)"]
        Ports["Ports: StoragePort | QueuePort | ReportGeneratorPort | MetricsPort | *RepositoryPort"]
    end

    subgraph DomainCore ["4. Pure Java Domain Core (Zero Framework Dependencies)"]
        Parser["CsvStatementParser (O(1) Stream + SHA-256)"]
        Engine["ReconciliationEngine (5-State Classifier)"]
        Models["ReconciliationBatch (@Version) | LedgerEntry | ReconciliationDiscrepancy"]
    end

    subgraph CloudInfra ["5. AWS / LocalStack & Persistence Adapters"]
        S3In[("S3 Input Bucket\n(Presigned PUT + s3:ObjectCreated:*)")]
        SQS[["Amazon SQS Main Queue"]]
        DLQ[["Amazon SQS DLQ\n(maxReceiveCount = 3)"]]
        Worker["SqsReconciliationWorker\n(Virtual Threads Polling)"]
        PG[("PostgreSQL 16 + Flyway\nUNIQUE(tenant_id, file_sha256)")]
        S3Out[("S3 Output Bucket\n(PDF + CSV Reports)")]
        Obs["OpenTelemetry OTLP (Jaeger) + Prometheus (/actuator/prometheus)"]
    end

    Client -->|"1. POST /api/v1/batches/presign"| BatchCtrl
    BatchCtrl --> ReconSvc
    ReconSvc -->|"Save AWAITING_UPLOAD"| PG
    ReconSvc -->|"Generate Presigned PUT"| S3In
    Client -->|"2. Direct PUT CSV"| S3In
    S3In -->|"3. S3 Event Notification"| SQS
    SQS -->|"4. Poll & Parse"| Worker
    Worker --> EventParser
    Worker --> ReconSvc
    ReconSvc --> Parser --> Engine
    ReconSvc <-->|"Ledger + Discrepancies + Batch"| PG
    ReconSvc -->|"5. Upload PDF + CSV"| S3Out
    SQS -.->|"3 Failures (Poison Pill)"| DLQ
    DlqSvc -.->|"Inspect / Redrive"| DLQ
    Client -->|"6. Presigned GET URL"| S3Out
    ReconSvc -.-> Obs
```

---

<a id="en-4-clean-architecture"></a>
## 4. Clean Architecture & ArchUnit Guardrails

LedgerPulse enforces strict inward-pointing dependencies validated automatically on every test run via [`CleanArchitectureTest.java`](src/test/java/com/ledgerpulse/architecture/CleanArchitectureTest.java):

```text
      ┌──────────────────────────────────────────────────────────────┐
      │             com.ledgerpulse.interfaces.rest                  │
      │   Controllers, Immutable DTOs, RFC 7807 Exception Handler    │
      └──────────────────────────────┬───────────────────────────────┘
                                     │
      ┌──────────────────────────────▼───────────────────────────────┐
      │                com.ledgerpulse.application                   │
      │      Use Cases, S3EventParser & Outbound Port Interfaces     │
      └──────────────┬────────────────────────────────▲──────────────┘
                     │                                │ implements
                     │                 ┌──────────────┴──────────────┐
                     │                 │ com.ledgerpulse.infrastructure
                     │                 │ AWS S3/SQS, JPA+Spec,       │
                     │                 │ OpenPDF, Micrometer, Local  │
                     │                 └──────────────┬──────────────┘
                     ▼                                │
      ┌───────────────────────────────────────────────▼──────────────┐
      │                   com.ledgerpulse.domain                     │
      │  Pure Models, Enums, Exceptions, Streaming Engine (Zero FW)  │
      └──────────────────────────────────────────────────────────────┘
```

### Enforced ArchUnit Rules (10 Rules)
1. `domainMustNotDependOnOuterLayersOrFrameworks`: `..domain..` never references `..application..`, `..infrastructure..`, `..interfaces..`, `org.springframework..`, `software.amazon..`, or `com.lowagie..`.
2. `applicationMustNotDependOnInfrastructureOrInterfaces`: `..application..` never imports concrete adapters, controllers, AWS SDK v2, or OpenPDF.
3. `restLayerMustNotDependOnInfrastructure`: `..interfaces.rest..` never bypasses application services to touch repositories or AWS clients.
4. `topLevelSlicesMustBeFreeOfCycles`: top-level packages (`domain`, `application`, `infrastructure`, `interfaces`) are guaranteed cycle-free.
5. `noFieldInjectionWithAutowired`: strict constructor injection only (`0` `@Autowired` fields).
6. `domainEntitiesMustNotExposePublicSetters`: aggregate/entity mutations happen strictly through explicit domain methods.
7. `restControllersMustNotReturnJpaEntitiesDirectly`: `@Entity` classes never leak across HTTP endpoints.
8. `restControllersMustResideInRestOrLocalPackages`: HTTP controllers stay confined to `interfaces.rest` (or `infrastructure.local`).
9. `applicationMustNotDependOnServletApi`: `jakarta.servlet..` never leaks into `application`.
10. `outboundPortsMustBeInterfacesOrRecords`: `application.port` contains only pure contracts and value records.

### Zero-Boilerplate Hexagonal Persistence
Spring Data JPA interfaces in `infrastructure/persistence/` extend both `JpaRepository` and the corresponding `application/port/*RepositoryPort` interface (e.g., `SpringDataBatchRepository extends JpaRepository<ReconciliationBatch, UUID>, JpaSpecificationExecutor<ReconciliationBatch>, BatchRepositoryPort`). This keeps `application/` free of Spring Data imports without introducing unnecessary entity-to-entity boilerplate mappers.

---

<a id="en-5-domain-model"></a>
## 5. Domain Model

```mermaid
classDiagram
    class LedgerEntry {
        +UUID id
        +String tenantId
        +String externalReference
        +long amountCents
        +String currency
        +LocalDate entryDate
        +String channel
        +String counterparty
        +Instant createdAt
    }

    class ReconciliationBatch {
        +UUID id
        +String tenantId
        +LocalDate periodStart
        +LocalDate periodEnd
        +String fileName
        +String fileSha256
        +String inputS3Key
        +String reportPdfS3Key
        +String reportPdfSha256
        +String reportCsvS3Key
        +BatchStatus status
        +int totalRows
        +int matchedCount
        +int discrepancyCount
        +long matchedAmountCents
        +long deltaAmountCents
        +Long processingMs
        +String traceId
        +long version
        +isFinalized() boolean
        +markProcessing(traceId)
        +markCompleted(...)
        +markDeduplicated(...)
        +markFailed(errorMessage)
    }

    class ReconciliationDiscrepancy {
        +UUID id
        +UUID batchId
        +String externalReference
        +DiscrepancyType discrepancyType
        +Long ledgerAmountCents
        +Long statementAmountCents
        +long deltaCents
        +String currency
        +LocalDate entryDate
        +String details
    }

    class BatchStatus {
        <<enumeration>>
        AWAITING_UPLOAD
        PROCESSING
        COMPLETED
        DEDUPLICATED
        FAILED
    }

    class DiscrepancyType {
        <<enumeration>>
        AMOUNT_MISMATCH
        MISSING_IN_LEDGER
        MISSING_IN_STATEMENT
        DUPLICATE_IN_STATEMENT
    }

    ReconciliationBatch "1" *-- "0..*" ReconciliationDiscrepancy : records
    ReconciliationBatch --> BatchStatus
    ReconciliationDiscrepancy --> DiscrepancyType
    ReconciliationBatch ..> LedgerEntry : reconciles by tenant & period
```

---

<a id="en-6-business-rules"></a>
## 6. Business Rules & Financial Consistency

- **Exact Integer Money Representation:** All monetary amounts are persisted and computed in minor units (`amount_cents`, `matched_amount_cents`, `delta_amount_cents` as `BIGINT`/`long`), eliminating IEEE-754 floating-point drift across financial sums.
- **Period Range Validation:** `createPresignedBatch` rejects inverted ranges (`periodEnd < periodStart`) with HTTP `400 Bad Request` before persisting any batch or generating an S3 URL.
- **Deterministic Checksum Scope:** Deduplication is scoped per `(tenant_id, file_sha256)`, allowing distinct tenants to upload identical CSV templates independently while blocking duplicate statement processing within the same tenant.
- **Idempotent Discrepancy Replacement:** Before persisting discrepancies for a retried batch, `persistDiscrepancies` clears prior partial rows for `batchId` inside the same ACID transaction.
- **Report Readiness Guard:** `getReportLinks` enforces state integrity and raises `InvalidBatchStateException` (HTTP `400`) if reports are requested before a batch reaches `COMPLETED` or `DEDUPLICATED`.

---

<a id="en-7-persistence"></a>
## 7. PostgreSQL 16 Persistence & Flyway Schema

Schema lifecycle is strictly controlled by Flyway ([`V1__init_ledgerpulse.sql`](src/main/resources/db/migration/V1__init_ledgerpulse.sql) and [`V2__add_report_pdf_sha256.sql`](src/main/resources/db/migration/V2__add_report_pdf_sha256.sql)) with Hibernate running in `ddl-auto: validate` and `open-in-view: false`.

| Table | Purpose | Key Constraints & Indexes |
|---|---|---|
| `ledger_entries` | Internal financial transactions | `PK(id)`, `UNIQUE(tenant_id, external_reference)`, `IDX(tenant_id, entry_date)` |
| `reconciliation_batches` | Batch lifecycle, metrics, S3 keys, optimistic version | `PK(id)`, `UNIQUE(tenant_id, file_sha256)`, `IDX(tenant_id, created_at DESC)`, `IDX(input_s3_key)` |
| `reconciliation_discrepancies` | Classified mismatches per batch | `PK(id)`, `FK(batch_id) ON DELETE CASCADE`, `IDX(batch_id)` |

All timestamp columns use standard SQL `TIMESTAMP WITH TIME ZONE`, ensuring identical Flyway migration execution across both **PostgreSQL 16** (production / Docker Compose) and **H2 PostgreSQL Mode** (`local` profile / MockMvc tests).

---

<a id="en-8-claim-check"></a>
## 8. Claim-Check Pattern & S3 Event Notifications

1. **Presign Request:** Client calls `POST /api/v1/batches/presign` with `{ tenantId, periodStart, periodEnd, fileName }`. LedgerPulse creates a `ReconciliationBatch` (`AWAITING_UPLOAD`) and returns a signed `uploadUrl`.
2. **Direct S3 Upload:** Client executes `PUT <uploadUrl>` with `Content-Type: text/csv`. Payload bytes flow directly to Amazon S3 (`ledgerpulse-statements-in`).
3. **Native S3 -> SQS Trigger:** S3 fires `s3:ObjectCreated:*` (filtered to `.csv` in Terraform) directly into Amazon SQS.
4. **Event Parsing (`S3EventParser`):** `SqsReconciliationWorker` decodes URL-encoded S3 object keys (`Records[].s3.bucket.name`, `Records[].s3.object.key`), safely ignores `s3:TestEvent` probe messages, and supports manual trigger JSON payloads for operational replay.

---

<a id="en-9-idempotency"></a>
## 9. Idempotent Consumer, SHA-256 & Optimistic Locking

Amazon SQS Standard queues guarantee **at-least-once delivery**, meaning duplicate deliveries are normal in distributed systems. LedgerPulse enforces three layers of idempotency:

1. **Batch State Short-Circuit:** If a redelivered SQS event references a batch already in `COMPLETED` or `DEDUPLICATED`, `ReconciliationService.processS3Object` exits immediately without re-reading S3 or rewriting reports.
2. **Content-Addressable SHA-256 Deduplication:** During single-pass streaming ingestion, `CsvStatementParser.streamAndHash` computes the SHA-256 checksum of the S3 object stream and queries `findByTenantIdAndFileSha256`. If an earlier batch for that tenant already reconciled the exact byte content, the new batch transitions to `DEDUPLICATED`, inherits the original PDF/CSV report keys and `reportPdfSha256`, and increments `ledgerpulse.idempotency.deduped`.
3. **Optimistic Concurrency Control:** `ReconciliationBatch` declares `@Version long version`, preventing lost updates if two worker threads race on the same batch row.

---

<a id="en-10-dlq"></a>
## 10. SQS Retry Lifecycle, Dead-Letter Queue & Redrive

| Attempt | Worker Behavior | Queue Outcome |
|---|---|---|
| **Attempt 1..2** | Exception thrown (e.g., malformed CSV header or transient S3 error) -> batch marked `FAILED` via `REQUIRES_NEW` (`BatchFailureRecorder`), `ledgerpulse.batches.failed` incremented | `queuePort.failMessage(...)` applies linear visibility backoff (`5s..30s` in AWS / requeue in local) without deleting the message |
| **Attempt 3** | Failure reaches `maxReceiveCount = 3` | Amazon SQS `redrive_policy` atomically routes the message to `ledgerpulse-reconciliation-dlq` |
| **Operator Inspection** | `GET /api/v1/dlq` peeks failed payloads + `receiveCount` + `lastError` | Message remains safely parked in DLQ (`14-day` retention in Terraform) |
| **Controlled Replay** | `POST /api/v1/dlq/redrive?maxMessages=10` | Messages move back to main SQS queue and increment `ledgerpulse.dlq.redriven` |

---

<a id="en-11-reporting"></a>
## 11. O(1) Streaming CSV Parser & PDF/CSV Report Engine

- **O(1) Input Memory:** `CsvStatementParser.streamAndHash` wraps the S3 `InputStream` inside a `DigestInputStream` and reads one line at a time via `BufferedReader`, validating each row (`external_reference`, `amount_cents`, 3-letter `currency`, ISO `entry_date`) before passing a lightweight `StatementRow` record to the consumer callback.
- **Deterministic PDF Output (`OpenPdfReportGeneratorAdapter`):** Renders an A4 executive summary PDF using injectable `Clock` timestamps, KPI summary tiles, SHA-256 checksum, matched volume, and a color-coded discrepancy table.
- **RFC-4180 CSV Output with Formula Injection Neutralization:** Escapes embedded commas, double quotes, CR/LF, and neutralizes leading `=`, `+`, `-`, `@` spreadsheet formula prefixes so finance teams can open discrepancy ledgers safely in Excel or BI pipelines.

---

<a id="en-12-failures"></a>
## 12. Failure Scenarios Matrix

| Failure Scenario | System Behavior | Data & Queue Guarantee |
|---|---|---|
| **Malformed CSV uploaded to S3** | Parser throws `IllegalArgumentException`; batch marked `FAILED` with sanitized error message | Retried up to `3` times by SQS, then automatically isolated in DLQ |
| **Duplicate bank file uploaded under new filename** | SHA-256 matches prior tenant batch | Batch marked `DEDUPLICATED`; original PDF/CSV report links reused; zero duplicate discrepancies |
| **Duplicate SQS message delivery** | `batch.isFinalized()` short-circuits immediately | Message ACKed/deleted cleanly; zero redundant S3 reads or DB writes |
| **Unregistered S3 key uploaded manually** | `ResourceNotFoundException` thrown | Isolated in DLQ for operator audit after 3 attempts |
| **Client requests reports for `AWAITING_UPLOAD` or `FAILED` batch** | `InvalidBatchStateException` mapped by `GlobalExceptionHandler` | HTTP `400 Bad Request` RFC 7807 `ProblemDetail` |
| **Client queries unknown `batchId`** | `ResourceNotFoundException` mapped by `GlobalExceptionHandler` | HTTP `404 Not Found` RFC 7807 `ProblemDetail` |
| **Duplicate internal ledger entry `(tenant_id, external_reference)`** | PostgreSQL unique constraint triggers `DataIntegrityViolationException` | HTTP `409 Conflict` RFC 7807 `ProblemDetail` (zero SQL leak) |

---

<a id="en-13-api"></a>
## 13. REST API Endpoints Inventory & cURL Examples

| Method | Endpoint | Purpose | Status |
|---|---|---|---|
| `POST` | `/api/v1/ledger-entries` | Record an internal financial ledger entry | `201 Created` |
| `GET` | `/api/v1/ledger-entries?tenantId=...` | List internal ledger entries for a tenant | `200 OK` |
| `POST` | `/api/v1/batches/presign` | Create batch and generate S3 Presigned PUT URL | `201 Created` |
| `GET` | `/api/v1/batches` | List batches with dynamic JPA Specification filters (`tenantId`, `status`, `periodStart`, `periodEnd`) | `200 OK` |
| `GET` | `/api/v1/batches/{batchId}` | Retrieve single batch details and reconciliation summary | `200 OK` |
| `GET` | `/api/v1/batches/{batchId}/discrepancies` | List classified discrepancies for a batch | `200 OK` |
| `GET` | `/api/v1/batches/{batchId}/reports` | Generate S3 Presigned GET URLs for PDF & CSV reports | `200 OK` |
| `POST` | `/api/v1/batches/demo` | Seed fintech ledger entries and trigger end-to-end demo batch | `202 Accepted` |
| `POST` | `/api/v1/batches/demo/poison-pill` | Upload malformed CSV to demonstrate retries + DLQ routing | `202 Accepted` |
| `GET` | `/api/v1/queue/stats` | Approximate message depth in main SQS queue and DLQ | `200 OK` |
| `GET` | `/api/v1/dlq?maxMessages=10` | Peek messages sitting in the Dead-Letter Queue | `200 OK` |
| `POST` | `/api/v1/dlq/redrive?maxMessages=10` | Redrive DLQ messages back to the main SQS queue | `200 OK` |

### End-to-End Claim-Check Flow (cURL)

```bash
# 1. Record an internal ledger entry
curl -X POST http://localhost:8080/api/v1/ledger-entries \
  -H "Content-Type: application/json" \
  -d '{
    "tenantId": "acme-fintech",
    "externalReference": "TXN-ACH-9001",
    "amountCents": 149900,
    "currency": "USD",
    "entryDate": "2026-12-01",
    "channel": "ACH",
    "counterparty": "Acme Cloud Services"
  }'

# 2. Request S3 Presigned PUT URL
curl -X POST http://localhost:8080/api/v1/batches/presign \
  -H "Content-Type: application/json" \
  -d '{
    "tenantId": "acme-fintech",
    "periodStart": "2026-12-01",
    "periodEnd": "2026-12-04",
    "fileName": "dec-statement.csv"
  }'

# 3. Upload CSV directly to the returned uploadUrl (triggers S3 -> SQS automatically)
curl -X PUT "<uploadUrl>" \
  -H "Content-Type: text/csv" \
  --data-binary @dec-statement.csv

# 4. Filter reconciled batches dynamically
curl "http://localhost:8080/api/v1/batches?tenantId=acme-fintech&status=COMPLETED&periodStart=2026-12-01&periodEnd=2026-12-04"

# 5. Fetch Presigned GET links for PDF and CSV reports
curl "http://localhost:8080/api/v1/batches/<batchId>/reports"
```

---

<a id="en-14-filters-errors"></a>
## 14. Dynamic JPA Specification Filtering & RFC 7807 ProblemDetail

### Dynamic Filtering Without Leaking Spring Data
`BatchController` constructs a pure immutable `BatchFilter(tenantId, status, periodStart, periodEnd)` record defined in `application/port/`. `SpringDataBatchRepository` delegates to `ReconciliationBatchSpecification.from(filter)`, dynamically composing predicates (`equal`, `greaterThanOrEqualTo`, `lessThanOrEqualTo`) sorted by `createdAt DESC`.

### Standardized Error Contract (`GlobalExceptionHandler`)
Every business or validation error is translated into RFC 7807 `ProblemDetail` (`application/problem+json`) with zero raw SQL or stack-trace exposure:
- `400 Bad Request`: Bean Validation errors, inverted date ranges, or `InvalidBatchStateException`
- `404 Not Found`: `ResourceNotFoundException` (unknown batch or S3 object)
- `409 Conflict`: `DataIntegrityViolationException` (duplicate unique constraints)

---

<a id="en-15-observability"></a>
## 15. Observability, OpenTelemetry, Micrometer & Operator Console

### Distributed Tracing & Structured Logging
- Uses Spring Boot 4's native **`spring-boot-starter-opentelemetry`** exporting OTLP traces to Jaeger (`http://localhost:4318/v1/traces`).
- Captures W3C `traceparent` attributes from incoming SQS messages and persists `trace_id` on `reconciliation_batches` for correlation.
- Structured **ECS JSON console logging** (`logging.structured.format.console: ecs`) enabled by default for CloudWatch/ELK ingestion.

### Custom Micrometer / Prometheus Metrics (`/actuator/prometheus`)

| Metric Name | Type | Tags / Description |
|---|---|---|
| `ledgerpulse.reconciliation.duration` | Timer (Histogram) | End-to-end streaming reconciliation latency |
| `ledgerpulse.batches.completed` | Counter | Total reconciliation batches completed |
| `ledgerpulse.batches.failed` | Counter | Total reconciliation batches failed |
| `ledgerpulse.idempotency.deduped` | Counter | Total duplicate statements skipped by SHA-256 check |
| `ledgerpulse.discrepancies.total` | Counter | Financial discrepancies tagged by `type` (`AMOUNT_MISMATCH`, `MISSING_IN_LEDGER`, `MISSING_IN_STATEMENT`, `DUPLICATE_IN_STATEMENT`) |
| `ledgerpulse.dlq.redriven` | Counter | Total DLQ messages redriven back to main queue |

### Zero-Build Operations Console (`src/main/resources/static/`)
Served directly by Spring Boot at `/` with zero frontend build pipeline required. Features an institutional light-emerald layout (`#F6F5F0` / `#FFFFFF` / `#0B6E4F`) with fixed sidebar navigation, live SQS/DLQ depth counters, USD KPI cards, match-rate progress bars, direct browser upload via Presigned PUT, resilience scenario triggers (`Replay duplicate file`, `Send malformed file`, `Redrive all`), grouped Discrepancy Inspector, and PDF/CSV download links.

---

<a id="en-16-testing"></a>
## 16. Automated Testing Strategy

Running `./mvnw verify` compiles with `-Xlint:all,-serial,-processing -Werror` (**0 compiler warnings**), executes **47 Surefire tests**, and enforces the **JaCoCo coverage gate (`>= 80%` lines, observed `92.84%` lines / `92.94%` instructions)**:

| Test Suite | Framework | Count | Coverage Focus |
|---|---|---:|---|
| `ReconciliationEngineTest` | JUnit 5 (`@Nested`, `@ParameterizedTest`) | 8 | UTF-8 BOM, 5-state classification, formatted minor-unit details, currency mismatch, 6 malformed CSV edge cases |
| `ReconciliationServiceTest` | JUnit 5 + Mockito (`@Mock`, `ArgumentCaptor`, `Clock.fixed`) | 11 | Presign sanitization, tenantId traversal rejection, inverted date rejection, single-pass S3 reconciliation + PDF SHA-256, SHA-256 deduplication, concurrent race recovery, `REQUIRES_NEW` failure delegation |
| `SqsReconciliationWorkerTest` | JUnit 5 + Mockito | 5 | Polling toggle, W3C 32-char `traceparent` extraction + ACK, `s3:TestEvent` ignore, exception -> `failMessage` DLQ path |
| `RuntimeGuardFilterTest` | JUnit 5 + Spring Mock | 2 | Constant-time `X-Api-Key` (`401`/`200`), path-normalization bypass defense (`//api/v1/`, `..`), per-IP rate limiting (`429` + `Retry-After`), `nosniff`/`DENY` headers |
| `OpenPdfReportGeneratorAdapterTest` | JUnit 5 (`Clock.fixed`) | 3 | Valid `%PDF-` binary output, zero-discrepancy PDF, RFC-4180 CSV escaping + formula injection neutralization |
| `S3EventParserTest` | JUnit 5 (Jackson 3) | 3 | Native AWS S3 event URL decoding, manual trigger JSON, `s3:TestEvent` skip |
| `LedgerPulseIntegrationTest` | Spring Boot 4 + MockMvc + Flyway V1–V2 + H2 | 4 | Claim-Check Presigned PUT -> S3 Event -> SQS -> PDF SHA-256 -> dedup -> first-click demo replay -> JPA Specification filters -> Poison-Pill `FAILED` + DLQ Redrive -> `400`/`404` ProblemDetail |
| `AwsCloudIntegrationTest` | Testcontainers (`PostgreSQL 16` + `LocalStack 4.0`) | 1 | Real AWS S3 Presigned PUT -> native `s3:ObjectCreated:*` -> SQS -> Postgres 16 -> Presigned GET PDF (auto-runs when Docker is active / CI) |
| `CleanArchitectureTest` | ArchUnit 1.3.0 | 10 | Layer isolation, cycle-free slices, no `@Autowired` fields, no public entity setters, no `@Entity` return in REST |
| **Total** | | **47** | **0 Failures · `92.84%` Line Coverage** |

---

<a id="en-17-structure"></a>
## 17. Project Structure

```text
LedgerPulse/
├── .github/workflows/ci.yml                 # Maven verify, Terraform fmt/validate & keyless OIDC deploy
├── Dockerfile                               # Multi-stage Temurin 21 Alpine non-root container + healthcheck
├── docker-compose.yml                       # PostgreSQL 16 + LocalStack 4.0 (S3/SQS) + Jaeger OTLP
├── docs/screenshots/desktop-console.png     # Live operator console screenshot
├── infra/
│   ├── localstack/init-aws.sh               # LocalStack S3 buckets, SQS/DLQ & s3:ObjectCreated:* wiring
│   └── terraform/                           # Modular AWS IaC (versions, variables, main, outputs)
│       └── modules/
│           ├── s3/main.tf                   # Private encrypted buckets + lifecycle archiving
│           ├── sqs/main.tf                  # Main queue, 14-day DLQ, redrive & S3 queue policy
│           ├── rds/main.tf                  # Encrypted private PostgreSQL 16 RDS instance
│           ├── iam/main.tf                  # Least-privilege ECS task role + GitHub Actions OIDC
│           └── ecs/main.tf                  # ECS Fargate service + SQS queue-depth autoscaling
├── src/main/
│   ├── java/com/ledgerpulse/
│   │   ├── domain/                          # engine/, enums/, exception/, model/
│   │   ├── application/                     # port/ + use case services + S3EventParser
│   │   ├── infrastructure/                  # aws/, config/, local/, observability/, persistence/, report/, security/
│   │   └── interfaces/rest/                 # dto/, handler/, controllers
│   └── resources/
│       ├── application.yml                  # Production / AWS / Docker profile
│       ├── application-local.yml            # Zero-infra H2 + in-memory S3/SQS profile
│       ├── db/migration/                    # V1__init_ledgerpulse.sql, V2__add_report_pdf_sha256.sql
│       └── static/                          # index.html, styles.css, app.js
└── src/test/java/com/ledgerpulse/           # Unit (JUnit 5 + Mockito), Integration (MockMvc) & ArchUnit
```

---

<a id="en-18-docker"></a>
## 18. Containerized Environment (Docker Compose & LocalStack)

- **`Dockerfile`:** Multi-stage build compiling via Maven Wrapper on `eclipse-temurin:21-jdk-alpine` and packaging into a hardened non-root `eclipse-temurin:21-jre-alpine` runtime (`USER ledgerpulse`, `-XX:MaxRAMPercentage=75.0`, Actuator readiness `HEALTHCHECK`).
- **`docker-compose.yml`:** Provisions **PostgreSQL 16 Alpine** (`:5432`), **LocalStack 4.0** (`:4566` with S3 + SQS auto-bootstrapped via `infra/localstack/init-aws.sh`), and **Jaeger All-in-One** (`:16686` UI / `:4318` OTLP HTTP receiver).

---

<a id="en-19-terraform"></a>
## 19. Terraform AWS Modules & Keyless GitHub Actions OIDC

The `infra/terraform/` root composition connects five dedicated modules with zero cyclic dependencies (`aws_s3_bucket_notification` wired cleanly at the root connecting `module.s3` and `module.sqs`):

- **`modules/s3`:** Private `statements-in` and `reports-out` buckets with `block_public_acls`, `AES256` SSE, and `30d STANDARD_IA` / `365d` expiration lifecycle rules.
- **`modules/sqs`:** Encrypted SQS main queue (`VisibilityTimeout = 60s`, long polling `10s`, `maxReceiveCount = 3`) linked to a `14-day` DLQ with a least-privilege queue policy restricted to `s3.amazonaws.com` and `aws:SourceArn = input_bucket_arn`.
- **`modules/rds`:** Private encrypted PostgreSQL 16.4 (`db.t4g.micro`) inside private VPC subnets.
- **`modules/iam`:** Scoped ECS task role allowing only exact S3 object operations on input/output buckets and SQS actions on main/DLQ ARNs, plus a **GitHub Actions OIDC** federation provider (`token.actions.githubusercontent.com`) restricting `sts:AssumeRoleWithWebIdentity` exclusively to `repo:DevYuriVieira/LedgerPulse:ref:refs/heads/main`.
- **`modules/ecs`:** ECS Fargate cluster with Container Insights enabled, CloudWatch log group (`14d` retention), and **Target Tracking Auto Scaling** (`1..6` tasks) driven by `AWS/SQS ApproximateNumberOfMessagesVisible` (`target = 10`).

---

<a id="en-20-stack"></a>
## 20. Technology Stack

| Layer | Technology |
|---|---|
| **Language & Runtime** | Java 21 LTS (Virtual Threads) |
| **Framework** | Spring Boot `4.2.0` (Spring Framework `7.1.0`, Hibernate `7.4`, Jackson 3) |
| **Database & Migrations** | PostgreSQL `16`, Flyway, H2 (local profile) |
| **Cloud SDK & Emulation** | AWS SDK for Java v2 (`2.30.21`: S3, S3Presigner, SQS), LocalStack `4.0` |
| **Reporting & Docs** | OpenPDF `2.0.3`, Springdoc OpenAPI `3.2.1` |
| **Observability** | `spring-boot-starter-opentelemetry`, Micrometer Prometheus, Jaeger OTLP, ECS JSON Logging |
| **Testing & Architecture** | JUnit 5, Mockito, AssertJ, Spring Boot MockMvc, Testcontainers (`1.21.0`), ArchUnit `1.3.0` |
| **IaC & Delivery** | Terraform (`>= 1.8`, AWS provider `~> 5.75`), Docker multi-stage, GitHub Actions OIDC |

---

<a id="en-21-getting-started"></a>
## 21. Getting Started & Configuration Reference

### Option A: Zero-Infra Local Mode (Instant Run)

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

- **Operator Console:** `http://localhost:8080`
- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **Prometheus Metrics:** `http://localhost:8080/actuator/prometheus`

### Option B: Full Cloud-Native Stack (PostgreSQL 16 + LocalStack + Jaeger)

```bash
docker compose up -d
AWS_ENDPOINT_URL=http://localhost:4566 AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test ./mvnw spring-boot:run
```

- **Jaeger Tracing UI:** `http://localhost:16686`

### Key Environment Variables

| Variable | Default | Description |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/ledgerpulse` | PostgreSQL JDBC URL |
| `LEDGERPULSE_AWS_MODE` | `aws` (`local-memory` in `local`) | Switches between AWS SDK v2 and in-memory adapters |
| `AWS_REGION` | `us-east-1` | Target AWS region |
| `AWS_ENDPOINT_URL` | *(empty)* | Set to `http://localhost:4566` for LocalStack |
| `LEDGERPULSE_S3_INPUT_BUCKET` | `ledgerpulse-statements-in` | Bucket for incoming CSV statements |
| `LEDGERPULSE_S3_OUTPUT_BUCKET` | `ledgerpulse-reports-out` | Bucket for generated PDF/CSV reports |
| `LEDGERPULSE_SQS_QUEUE_URL` | `http://localhost:4566/.../ledgerpulse-reconciliation` | Main SQS reconciliation queue URL |
| `LEDGERPULSE_SQS_DLQ_URL` | `http://localhost:4566/.../ledgerpulse-reconciliation-dlq` | Dead-Letter Queue URL |
| `LEDGERPULSE_WORKER_ENABLED` | `true` | Enables/disables the SQS polling worker |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | `http://localhost:4318/v1/traces` | OpenTelemetry OTLP trace receiver |
| `LEDGERPULSE_LOG_FORMAT` | `ecs` | Structured console log format |

---

<a id="en-22-decisions"></a>
## 22. Architectural Decisions & Deliberate Scope

| Decision | Rationale |
|---|---|
| **S3 Event Notification -> SQS instead of Transactional Outbox** | Because clients upload CSV payloads directly to Amazon S3 via Presigned PUT (Claim-Check), S3 is the authoritative source of object creation. Wiring `s3:ObjectCreated:*` directly into SQS eliminates polling tables while `UNIQUE(tenant_id, file_sha256)` + `@Version` guarantees consumer idempotency. |
| **Single Deployable (API + Worker) instead of Artificial Microservices** | Keeps domain invariants, Flyway migrations, and Docker/ECS operations cohesive. In AWS ECS Fargate, API and Worker roles can still be scaled independently via `LEDGERPULSE_WORKER_ENABLED=false/true` using the exact same immutable container image. |
| **ECS Fargate over EKS / Kubernetes** | Delivers production-grade serverless container scaling driven directly by SQS backlog depth without paying Kubernetes control-plane complexity and operational overhead. |
| **Zero-Build Static Console over Separate SPA Repo** | Keeps the repository focused on backend and cloud engineering while still providing an instant visual demonstration of Claim-Check uploads, discrepancies, DLQ isolation, and PDF/CSV report generation. |

---

<a id="en-23-runbooks"></a>
## 23. Operational SRE Runbooks

### Runbook 1: DLQ Depth Alert (`approximateDlqMessages > 0`)
1. Query `GET /api/v1/dlq?maxMessages=10` to inspect failing S3 keys, `receiveCount`, and `lastError`.
2. Inspect the corresponding batch via `GET /api/v1/batches?status=FAILED`.
3. If the root cause was transient (e.g., RDS failover or temporary S3 throttling), execute `POST /api/v1/dlq/redrive?maxMessages=10` and monitor `ledgerpulse.dlq.redriven` + `ledgerpulse.batches.completed`.
4. If the root cause is a permanently malformed partner CSV, escalate to the partner operations team and request a corrected re-upload via a fresh Presigned PUT batch.

### Runbook 2: SQS Backlog Growth (`ApproximateNumberOfMessagesVisible > 10`)
1. Verify ECS Fargate target-tracking scaling activity (`min=1`, `max=6` tasks) in CloudWatch.
2. Inspect `ledgerpulse.reconciliation.duration` P95/P99 in Prometheus and traces in Jaeger (`trace_id` stored per batch) to isolate slow PostgreSQL date-range scans vs. S3 streaming throughput.

---

<a id="en-24-roadmap"></a>
## 24. Roadmap

- [x] Live Testcontainers (`PostgreSQL 16` + `LocalStack 4.0`) cloud integration suite (`AwsCloudIntegrationTest`) running in CI alongside the fast `local` MockMvc suite.
- [ ] Support pluggable statement parsers (OFX / CNAB 240 / ISO 20022 `camt.053`) behind a `StatementParser` strategy interface.
- [ ] Add webhook callback delivery for downstream finance ERPs upon `COMPLETED` / `FAILED` batch transitions.

---

<a id="en-25-author"></a>
## 25. Author

**Author:** Yuri Vieira<br>
**GitHub:** [https://github.com/DevYuriVieira](https://github.com/DevYuriVieira)<br>
**Copyright:** © 2026 Yuri Vieira. All Rights Reserved.

---

<a name="-português"></a>
# 🇧🇷 Português

## Resumo Executivo de Engenharia

| Área de Engenharia | Implementação no LedgerPulse |
|---|---|
| **Arquitetura** | **Clean Architecture / Hexagonal (Ports & Adapters)** estrita entre `domain`, `application`, `infrastructure` e `interfaces.rest`, validada mecanicamente via **ArchUnit** (`CleanArchitectureTest`) |
| **Runtime & Plataforma** | **Java 21 LTS** com **Virtual Threads** do Project Loom (`spring.threads.virtual.enabled=true`) + **Spring Boot 4.2.0** (Spring Framework 7.1, Hibernate 7.4, Jackson 3 `tools.jackson.*`, starters modularizados) |
| **Ingestão Cloud-Native (Claim-Check)** | Clientes solicitam uma **S3 Presigned PUT URL** com TTL curto (`POST /api/v1/batches/presign`) e enviam extratos CSV diretamente ao Amazon S3, sem trafegar arquivos pesados na heap da API |
| **Disparo Orientado a Eventos (Sem Outbox)** | **Amazon S3 Event Notification (`s3:ObjectCreated:*`)** nativa envia o evento diretamente para a **Amazon SQS** (provisionado no Terraform `aws_s3_bucket_notification`, no LocalStack `init-aws.sh` e simulado no modo `local-memory`) |
| **Motor de Conciliação em Streaming** | `CsvStatementParser` lê arquivos CSV em **memória O(1)** via `DigestInputStream` + `BufferedReader`, validando o cabeçalho (incluindo remoção de BOM UTF-8) e calculando **SHA-256** em tempo real |
| **Classificação de Divergências** | `ReconciliationEngine` classifica deterministicamente transações em `MATCHED`, `AMOUNT_MISMATCH` (divergência de valor ou moeda), `MISSING_IN_LEDGER`, `MISSING_IN_STATEMENT` e `DUPLICATE_IN_STATEMENT` |
| **Idempotência & Concorrência** | **Idempotent Consumer** respaldado por `UNIQUE(tenant_id, file_sha256)`, concorrência otimista via JPA `@Version`, recuperação de race conditions e gravação durável de falhas em `REQUIRES_NEW` (`BatchFailureRecorder`) |
| **Relatórios Assíncronos** | `OpenPdfReportGeneratorAdapter` gera relatórios executivos em **PDF** (com cadeia de custódia `report_pdf_sha256`) e planilhas **CSV** escapadas com proteção contra Formula Injection, gravados no S3 e baixados via **Presigned GET URLs** |
| **Resiliência & Dead-Letter Queue** | `redrive_policy` da SQS (`maxReceiveCount = 3`) + backoff linear (`5s..30s`) isola automaticamente CSVs corrompidos na **DLQ**, com inspeção ao vivo (`GET /api/v1/dlq`), métricas de fila (`GET /api/v1/queue/stats`) e reprocessamento controlado (`POST /api/v1/dlq/redrive`) |
| **Persistência & Migrations** | **PostgreSQL 16** (mais H2 em modo PostgreSQL para demo local zero-infra) com **Flyway (`V1`–`V2`)**, `ddl-auto: validate`, `open-in-view: false` e JDBC batching (`batch_size: 50`) |
| **Filtros Dinâmicos** | Contrato puro `BatchFilter` em `application/port` traduzido para **Spring Data JPA `Specification`** (`ReconciliationBatchSpecification`) filtrando por `tenantId`, `status`, `periodStart` e `periodEnd` |
| **Segurança & Erros** | `RuntimeGuardFilter` (`X-Api-Key` em tempo constante + proteção contra bypass de normalização de path, rate limiting por IP `429` + `Retry-After`, headers `nosniff`/`DENY`), `DemoController` condicional e **RFC 7807 `ProblemDetail`** |
| **Observabilidade & Tracing** | Starter nativo do Boot 4 **`spring-boot-starter-opentelemetry`** (exportação OTLP para Jaeger), extração de `traceId` W3C (`traceparent`) da SQS, logs JSON estruturados no padrão **ECS**, probes de liveness/readiness e métricas **Micrometer/Prometheus** |
| **Console Operacional Zero-Build** | Console web em paleta clara institucional esmeralda (`#F6F5F0` / `#FFFFFF` / `#0B6E4F`) formatado em **USD**, servido pelo próprio Spring Boot (`src/main/resources/static/`) com sidebar fixa, KPIs ao vivo, barras de match rate, upload via Presigned PUT, DLQ redrive e download de PDF/CSV |
| **Infraestrutura como Código (Terraform)** | Módulos em `infra/terraform/` provisionando buckets **S3** privados criptografados (com CORS + lifecycle), **SQS + DLQ** com policy least-privilege, **ECR** imutável, **RDS PostgreSQL 16** (com SG escopado + senha via SSM `SecureString`), **ECS Fargate** com autoscaling por fila SQS e **IAM least-privilege + GitHub OIDC** |
| **CI/CD sem Chaves & Segurança** | `.github/workflows/ci.yml` executando `./mvnw verify`, scans **Trivy** (filesystem + imagem OCI pré-push), `.dockerignore`, `terraform fmt/validate`, build de imagem imutável no ECR e rollout no ECS Fargate via **OIDC** |
| **Testes & Quality Gates** | **47 testes Surefire** (`0` warnings com `-Werror`), **`92.84%` linhas / `92.94%` instruções no JaCoCo** (gate `>= 80%`), **10 regras ArchUnit** e **Testcontainers** (`PostgreSQL 16` + `LocalStack 4.0`) |

---

## Sumário

<details open>
<summary><b>Clique para expandir / recolher o sumário completo</b></summary>

### Parte I: Arquitetura Estratégica e Fundamentos de Domínio
- [1. Visão Geral](#pt-1-visao-geral)
- [2. Capacidades do Domínio](#pt-2-capacidades)
- [3. Arquitetura do Sistema](#pt-3-arquitetura)
- [4. Clean Architecture e Guardrails com ArchUnit](#pt-4-clean-architecture)
- [5. Modelo de Domínio](#pt-5-modelo-dominio)
- [6. Regras de Negócio e Consistência Financeira](#pt-6-regras-negocio)
- [7. Persistência PostgreSQL 16 e Schema Flyway](#pt-7-persistencia)

### Parte II: Ingestão Claim-Check, Resiliência SQS e Relatórios
- [8. Padrão Claim-Check e S3 Event Notifications](#pt-8-claim-check)
- [9. Consumidor Idempotente, SHA-256 e Optimistic Locking](#pt-9-idempotencia)
- [10. Ciclo de Retries SQS, Dead-Letter Queue e Redrive](#pt-10-dlq)
- [11. Parser CSV em Streaming O(1) e Motor de Relatórios PDF/CSV](#pt-11-relatorios)
- [12. Matriz de Cenários de Falha](#pt-12-falhas)

### Parte III: Superfície de API, Observabilidade e Console Operacional
- [13. Inventário de Endpoints REST e Exemplos cURL](#pt-13-api)
- [14. Filtros Dinâmicos com JPA Specification e RFC 7807 ProblemDetail](#pt-14-filtros-erros)
- [15. Observabilidade, OpenTelemetry, Micrometer e Console Operacional](#pt-15-observability)
- [16. Estratégia de Testes Automatizados](#pt-16-testes)
- [17. Estrutura do Repositório](#pt-17-estrutura)

### Parte IV: Infraestrutura como Código, Operações, Decisões e SRE
- [18. Ambiente Containerizado (Docker Compose e LocalStack)](#pt-18-docker)
- [19. Módulos Terraform AWS e GitHub Actions OIDC](#pt-19-terraform)
- [20. Stack Tecnológica](#pt-20-stack)
- [21. Como Executar e Variáveis de Ambiente](#pt-21-como-executar)
- [22. Decisões Arquiteturais e Escopo Deliberado](#pt-22-decisoes)
- [23. Runbooks Operacionais de SRE](#pt-23-runbooks)
- [24. Roadmap](#pt-24-roadmap)
- [25. Autor](#pt-25-autor)

</details>

---

<a id="pt-1-visao-geral"></a>
## 1. Visão Geral

O **LedgerPulse** é um motor cloud-native de conciliação financeira assíncrona e geração de relatórios de extratos construído com **Java 21** e **Spring Boot 4.2.0**, projetado para conciliar extratos bancários e de adquirentes (CSV) contra um livro-razão interno em PostgreSQL.

Em ambientes reais de fintech e meios de pagamento (PIX, TED, Boleto e liquidação de cartões), pipelines de conciliação costumam quebrar em quatro cenários críticos:

1. **Saturação de Heap e Banda na API:** receber arquivos CSV de dezenas de megabytes diretamente em endpoints síncronos (`multipart/form-data`) prende threads HTTP, pressiona o Garbage Collector e estoura timeouts de gateway. O LedgerPulse elimina esse gargalo com o padrão **Claim-Check**: o cliente recebe uma **S3 Presigned PUT URL** de curta duração e sobe o arquivo diretamente para o Amazon S3.
2. **Reenvio Duplicado de Extratos:** pontes SFTP bancárias, retries de webhooks e operadores frequentemente reenviam o mesmo extrato sob nomes diferentes. O LedgerPulse calcula o hash **SHA-256** em streaming durante a leitura e aplica `UNIQUE(tenant_id, file_sha256)` + `@Version` para marcar reenvios como `DEDUPLICATED`, reutilizando os relatórios PDF/CSV originais sem duplicar divergências.
3. **Poison Pills e Falhas Silenciosas:** um único arquivo bancário malformado (cabeçalho inválido, centavos não numéricos, data fora do padrão ISO) pode travar consumidores ingênuos. O LedgerPulse usa `maxReceiveCount = 3` na **Amazon SQS** para limitar retries, isolar mensagens inválidas automaticamente na **Dead-Letter Queue (DLQ)** e disponibilizar endpoints de inspeção e **DLQ Redrive**.
4. **Acoplamento com SDKs de Nuvem:** misturar clientes AWS SDK v2, OpenPDF e repositórios Spring Data dentro da regra de negócio transforma testes simples em mocks frágeis. O LedgerPulse isola o domínio puro (`domain/`) e os casos de uso (`application/`) atrás de portas explícitas (`application/port/`), validadas a cada build pelo **ArchUnit**.

---

<a id="pt-2-capacidades"></a>
## 2. Capacidades do Domínio

- **Livro-Razão Interno (`LedgerEntryService` e `LedgerEntry`):** registra lançamentos isolados por `(tenant_id, external_reference)` em centavos inteiros (`long`, zero erro de arredondamento de ponto flutuante), moeda ISO-4217, data de liquidação, canal (`PIX`, `TED`, `CARD`, `BOLETO`) e contraparte.
- **Ciclo de Vida Claim-Check (`ReconciliationService` e `ReconciliationBatch`):** gera Presigned PUT URLs com sanitização de nome de arquivo e prefixo por tenant (`tenants/{tenantId}/batches/{batchId}/{fileName}`), controlando transições `AWAITING_UPLOAD` -> `PROCESSING` -> `COMPLETED` | `DEDUPLICATED` | `FAILED` sob `@Version`.
- **Motor Determinístico de Conciliação (`CsvStatementParser` e `ReconciliationEngine`):** leitura linha a linha em memória O(1) com suporte a BOM UTF-8, classificando cada lançamento em `MATCHED`, `AMOUNT_MISMATCH`, `MISSING_IN_LEDGER`, `MISSING_IN_STATEMENT` e `DUPLICATE_IN_STATEMENT`.
- **Relatórios PDF e CSV (`OpenPdfReportGeneratorAdapter`):** gera relatório executivo A4 em **PDF** (OpenPDF) e exportação **CSV** escapada (RFC 4180), gravados no bucket S3 de saída e distribuídos via **Presigned GET URLs**.
- **Operações de Fila e Cenários Interativos (`DlqOperationsService` e `DemoScenarioService`):** leitura de profundidade de fila, peek da DLQ, redrive controlado e endpoints isolados de demo sem poluir o serviço principal.

---

<a id="pt-3-arquitetura"></a>
## 3. Arquitetura do Sistema

O fluxo de dados separa o plano de controle HTTP síncrono (geração de URLs assinadas e consultas) do plano de dados assíncrono (upload direto no S3 -> notificação para SQS -> processamento em Virtual Threads -> gravação de relatórios no S3):

```mermaid
flowchart LR
    Client[Cliente / Console Operacional] -->|1. POST /api/v1/batches/presign| API[LedgerPulse API - Spring Boot 4.2.0]
    Client -->|2. PUT CSV via URL Assinada| S3In[(Amazon S3 Entrada)]
    S3In -->|3. s3:ObjectCreated:*| SQS[[Amazon SQS]]
    SQS -->|maxReceiveCount = 3| DLQ[[Dead-Letter Queue]]
    SQS -->|4. Worker Virtual Threads| Worker[Motor de Conciliação O(1)]
    Worker -->|Idempotência SHA-256 + @Version| PG[(PostgreSQL 16)]
    Worker -->|5. Upload PDF + CSV| S3Out[(Amazon S3 Saída)]
    Client -->|6. Presigned GET URL| S3Out
    API -.->|Traces OTLP + Prometheus| Obs[Jaeger / Prometheus]
```

---

<a id="pt-4-clean-architecture"></a>
## 4. Clean Architecture e Guardrails com ArchUnit

As dependências apontam estritamente para o centro do domínio, garantidas por [`CleanArchitectureTest.java`](src/test/java/com/ledgerpulse/architecture/CleanArchitectureTest.java):

- **`com.ledgerpulse.domain`:** modelos (`model/`), enums (`enums/`), exceções (`exception/`) e motor de conciliação (`engine/`). **Zero dependências** de Spring, AWS SDK ou OpenPDF.
- **`com.ledgerpulse.application`:** casos de uso (`ReconciliationService`, `LedgerEntryService`, `DlqOperationsService`, `DemoScenarioService`, `S3EventParser`) e portas de saída (`application/port/`). Não importa `infrastructure/` nem `interfaces/`.
- **`com.ledgerpulse.infrastructure`:** adaptadores AWS SDK v2 (`aws/`), simuladores em memória (`local/`), persistência Spring Data JPA + `Specification` (`persistence/`), gerador OpenPDF (`report/`), métricas Micrometer (`observability/`) e configuração (`config/`).
- **`com.ledgerpulse.interfaces.rest`:** controllers finos, DTOs imutáveis (`dto/`) e `GlobalExceptionHandler` (`handler/`). Proibido pelo ArchUnit de acessar `infrastructure/` diretamente.

---

<a id="pt-5-modelo-dominio"></a>
## 5. Modelo de Domínio

- **`LedgerEntry`:** lançamento contábil interno identificado por `(tenantId, externalReference)`, com `amountCents`, `currency`, `entryDate`, `channel` e `counterparty`.
- **`ReconciliationBatch`:** raiz de lote de conciliação com controle de estado (`BatchStatus`), `fileSha256`, chaves S3 de entrada/saída, totais financeiros (`matchedAmountCents`, `deltaAmountCents`), `processingMs`, `traceId` e controle otimista `@Version`.
- **`ReconciliationDiscrepancy`:** registro auditável de cada divergência vinculada ao lote (`DiscrepancyType`, valor no ledger, valor no extrato, `deltaCents` e detalhes).

---

<a id="pt-6-regras-negocio"></a>
## 6. Regras de Negócio e Consistência Financeira

- **Valores monetários em inteiros (`BIGINT` / `long`):** zero risco de imprecisão decimal em somatórios e cálculos de delta.
- **Validação de janela de datas:** períodos invertidos (`periodEnd < periodStart`) são rejeitados imediatamente com HTTP `400`.
- **Idempotência por tenant:** a unicidade `(tenant_id, file_sha256)` impede duplicação dentro do mesmo tenant sem interferir em outros clientes.
- **Guarda de disponibilidade de relatórios:** `getReportLinks` retorna HTTP `400` (`InvalidBatchStateException`) se o lote ainda não foi concluído ou deduplicado.

---

<a id="pt-7-persistencia"></a>
## 7. Persistência PostgreSQL 16 e Schema Flyway

As migrations [`V1__init_ledgerpulse.sql`](src/main/resources/db/migration/V1__init_ledgerpulse.sql) e [`V2__add_report_pdf_sha256.sql`](src/main/resources/db/migration/V2__add_report_pdf_sha256.sql) definem as três tabelas (`ledger_entries`, `reconciliation_batches` e `reconciliation_discrepancies`) com tipos SQL padrão (`TIMESTAMP WITH TIME ZONE`), garantindo execução idêntica tanto em **PostgreSQL 16** quanto em **H2 (modo PostgreSQL)** com `ddl-auto: validate` e `open-in-view: false`.

---

<a id="pt-8-claim-check"></a>
## 8. Padrão Claim-Check e S3 Event Notifications

1. `POST /api/v1/batches/presign` registra o lote (`AWAITING_UPLOAD`) e devolve uma **Presigned PUT URL** com validade de 15 minutos.
2. O cliente realiza `PUT` diretamente no S3 (`ledgerpulse-statements-in`).
3. O bucket S3 dispara `s3:ObjectCreated:*` diretamente para a SQS.
4. O `SqsReconciliationWorker` lê a mensagem, decodifica a chave URL-encoded via `S3EventParser` (ignorando `s3:TestEvent`) e aciona o `ReconciliationService`.

---

<a id="pt-9-idempotencia"></a>
## 9. Consumidor Idempotente, SHA-256 e Optimistic Locking

A entrega *at-least-once* da Amazon SQS é tratada em três camadas:
1. Short-circuit imediato se `batch.isFinalized()` (`COMPLETED` ou `DEDUPLICATED`).
2. Cálculo de `SHA-256` em streaming e checagem por `(tenant_id, file_sha256)`: arquivos repetidos são marcados como `DEDUPLICATED` reutilizando os relatórios PDF/CSV originais.
3. Coluna `@Version` em `reconciliation_batches` impedindo perda de atualização sob concorrência.

---

<a id="pt-10-dlq"></a>
## 10. Ciclo de Retries SQS, Dead-Letter Queue e Redrive

- Falhas de parsing ou leitura marcam o lote como `FAILED`, incrementam `ledgerpulse.batches.failed` e devolvem a mensagem para retry na SQS.
- Ao atingir `maxReceiveCount = 3`, a SQS move automaticamente a mensagem para `ledgerpulse-reconciliation-dlq`.
- Operadores inspecionam falhas em `GET /api/v1/dlq` e reenviam mensagens corrigidas/transitórias via `POST /api/v1/dlq/redrive`.

---

<a id="pt-11-relatorios"></a>
## 11. Parser CSV em Streaming O(1) e Motor de Relatórios PDF/CSV

- `CsvStatementParser` processa cada linha sob demanda sobre `DigestInputStream`, validando colunas obrigatórias e computando o SHA-256 em passagem única.
- `OpenPdfReportGeneratorAdapter` gera o PDF executivo com timestamp determinístico via `Clock` injetável e o CSV de discrepâncias com escaping RFC 4180, gravando ambos no bucket privado de saída.

---

<a id="pt-12-falhas"></a>
## 12. Matriz de Cenários de Falha

| Cenário | Comportamento | Garantia |
|---|---|---|
| CSV malformado enviado ao S3 | `IllegalArgumentException` + lote `FAILED` | 3 tentativas na SQS -> isolamento automático na DLQ |
| Reenvio de extrato idêntico com outro nome | Detecção por `(tenant_id, file_sha256)` | Lote `DEDUPLICATED`, relatórios originais reutilizados |
| Entrega duplicada pela SQS | `batch.isFinalized()` encerra sem reprocessar | Mensagem removida da fila sem reescrita em banco/S3 |
| Consulta de lote inexistente | `ResourceNotFoundException` | HTTP `404 Not Found` em RFC 7807 `ProblemDetail` |
| Download de relatório de lote pendente/falho | `InvalidBatchStateException` | HTTP `400 Bad Request` em RFC 7807 `ProblemDetail` |
| Lançamento duplicado no livro-razão | Violação de constraint única | HTTP `409 Conflict` sanitizado (sem vazamento de SQL) |

---

<a id="pt-13-api"></a>
## 13. Inventário de Endpoints REST e Exemplos cURL

| Método | Endpoint | Finalidade |
|---|---|---|
| `POST` | `/api/v1/ledger-entries` | Registrar lançamento no livro-razão interno |
| `GET` | `/api/v1/ledger-entries?tenantId=...` | Listar lançamentos internos do tenant |
| `POST` | `/api/v1/batches/presign` | Criar lote e retornar Presigned PUT URL do S3 |
| `GET` | `/api/v1/batches` | Listar lotes com filtros dinâmicos (`tenantId`, `status`, `periodStart`, `periodEnd`) |
| `GET` | `/api/v1/batches/{batchId}` | Consultar detalhes e métricas de um lote |
| `GET` | `/api/v1/batches/{batchId}/discrepancies` | Listar divergências classificadas do lote |
| `GET` | `/api/v1/batches/{batchId}/reports` | Gerar Presigned GET URLs para PDF e CSV |
| `POST` | `/api/v1/batches/demo` | Popular dados fintech e disparar lote demo ponta a ponta |
| `POST` | `/api/v1/batches/demo/poison-pill` | Disparar CSV corrompido para demonstrar DLQ |
| `GET` | `/api/v1/queue/stats` | Consultar profundidade da fila principal e da DLQ |
| `GET` | `/api/v1/dlq` | Inspecionar mensagens estacionadas na DLQ |
| `POST` | `/api/v1/dlq/redrive` | Reprocessar mensagens da DLQ para a fila principal |

---

<a id="pt-14-filtros-erros"></a>
## 14. Filtros Dinâmicos com JPA Specification e RFC 7807 ProblemDetail

`GET /api/v1/batches` utiliza o record puro `BatchFilter` na camada de aplicação e o tradutor `ReconciliationBatchSpecification` na camada de infraestrutura (`JpaSpecificationExecutor`), mantendo o `application/` 100% desacoplado do Spring Data. Todos os erros retornam `ProblemDetail` RFC 7807 via `GlobalExceptionHandler`.

---

<a id="pt-15-observability"></a>
## 15. Observabilidade, OpenTelemetry, Micrometer e Console Operacional

- Tracing distribuído nativo via `spring-boot-starter-opentelemetry` (OTLP -> Jaeger), extraindo o `traceId` W3C de `traceparent` da SQS para `reconciliation_batches.trace_id`.
- Logs JSON estruturados no padrão ECS (`logging.structured.format.console: ecs`).
- Métricas customizadas expostas em `/actuator/prometheus`: `ledgerpulse.reconciliation.duration`, `ledgerpulse.batches.completed`, `ledgerpulse.batches.failed`, `ledgerpulse.idempotency.deduped`, `ledgerpulse.discrepancies.total` e `ledgerpulse.dlq.redriven`.
- Console operacional claro institucional (`#F6F5F0` / `#FFFFFF` / `#0B6E4F`) em USD servido diretamente em `/` (`src/main/resources/static/`) com sidebar fixa, KPIs, barras de match rate, upload via Presigned PUT, cenários de resiliência, inspetor de discrepâncias agrupado e downloads PDF/CSV.

---

<a id="pt-16-testes"></a>
## 16. Estratégia de Testes Automatizados

`./mvnw verify` compila com `-Werror` (zero warnings), valida o gate **JaCoCo (`>= 80%`, observado `92.84%` linhas / `92.94%` instruções)** e executa **47 testes automatizados**:
- **Unitários (JUnit 5 + Mockito):** `ReconciliationEngineTest` (8), `ReconciliationServiceTest` (11), `SqsReconciliationWorkerTest` (5), `RuntimeGuardFilterTest` (2), `OpenPdfReportGeneratorAdapterTest` (3) e `S3EventParserTest` (3).
- **Integração ponta a ponta:** `LedgerPulseIntegrationTest` (4 cenários completos com Flyway V1–V2, replay deduplicado no primeiro clique, `FAILED` persistido via `REQUIRES_NEW`, DLQ Redrive e ProblemDetail) + `AwsCloudIntegrationTest` (1 teste real com Testcontainers `PostgreSQL 16` + `LocalStack 4.0`).
- **Guardrails de Arquitetura (ArchUnit):** `CleanArchitectureTest` (10 regras cobrindo isolamento de camadas, ausência de ciclos, proibição de `@Autowired` em campos, proibição de setters públicos em entidades e proibição de retorno de `@Entity` nos controllers).

---

<a id="pt-17-estrutura"></a>
## 17. Estrutura do Repositório

Consulte a árvore completa na [seção 17 em inglês](#en-17-structure).

---

<a id="pt-18-docker"></a>
## 18. Ambiente Containerizado (Docker Compose e LocalStack)

- `Dockerfile` multi-stage (Temurin 21 Alpine, usuário não-root `ledgerpulse` e `HEALTHCHECK` no readiness probe).
- `docker-compose.yml` com PostgreSQL 16, LocalStack 4.0 (inicializado automaticamente por `infra/localstack/init-aws.sh` com buckets S3, SQS, DLQ e `s3:ObjectCreated:*`) e Jaeger OTLP.

---

<a id="pt-19-terraform"></a>
## 19. Módulos Terraform AWS e GitHub Actions OIDC

`infra/terraform/` provisiona 5 módulos desacoplados (`s3`, `sqs`, `rds`, `iam`, `ecs`):
- Buckets S3 privados com criptografia `AES256`, lifecycle de arquivamento e `aws_s3_bucket_notification`.
- Fila SQS + DLQ (retenção 14 dias, `maxReceiveCount = 3`) com policy restrita a `s3.amazonaws.com` e `aws:SourceArn`.
- RDS PostgreSQL 16 criptografado em sub-redes privadas.
- ECS Fargate com **Target Tracking Auto Scaling** (`1..6` tasks) guiado pela métrica `AWS/SQS ApproximateNumberOfMessagesVisible`.
- IAM least-privilege + provedor **GitHub Actions OIDC** (`sts:AssumeRoleWithWebIdentity` restrito à branch `main` do repositório, zero credenciais estáticas).

---

<a id="pt-20-stack"></a>
## 20. Stack Tecnológica

Java 21 LTS (Virtual Threads), Spring Boot `4.2.0` (Spring Framework `7.1.0`, Hibernate `7.4`, Jackson 3), PostgreSQL `16`, Flyway, AWS SDK v2 (`2.30.21`), OpenPDF `2.0.3`, Springdoc OpenAPI `3.2.1`, `spring-boot-starter-opentelemetry`, Micrometer Prometheus, JUnit 5, Mockito, Testcontainers `1.21.0`, ArchUnit `1.3.0`, Docker Compose, LocalStack `4.0`, Terraform e GitHub Actions OIDC.

---

<a id="pt-21-como-executar"></a>
## 21. Como Executar e Variáveis de Ambiente

### Modo Local Zero-Infra (instantâneo)
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```
Acesse o console em `http://localhost:8080`, Swagger em `http://localhost:8080/swagger-ui.html` e Prometheus em `http://localhost:8080/actuator/prometheus`.

### Stack Cloud-Native Completa (PostgreSQL 16 + LocalStack + Jaeger)
```bash
docker compose up -d
AWS_ENDPOINT_URL=http://localhost:4566 AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test ./mvnw spring-boot:run
```
Jaeger UI em `http://localhost:16686`. A tabela completa de variáveis de ambiente está na [seção 21 em inglês](#en-21-getting-started).

---

<a id="pt-22-decisoes"></a>
## 22. Decisões Arquiteturais e Escopo Deliberado

- **S3 Event Notification -> SQS no lugar de Transactional Outbox:** como o extrato vai direto para o S3 via Presigned PUT (Claim-Check), o próprio S3 é a fonte autoritativa do evento de criação de objeto, eliminando polling em tabela Outbox enquanto `UNIQUE(tenant_id, file_sha256)` + `@Version` assegura idempotência no consumidor.
- **Serviço Único (API + Worker) no lugar de microserviços artificiais:** mantém domínio, Flyway e imagem Docker coesos, permitindo escalar API e Workers separadamente no ECS Fargate via `LEDGERPULSE_WORKER_ENABLED=false/true`.
- **ECS Fargate em vez de EKS:** autoscaling nativo por profundidade de fila SQS sem sobrecarga operacional de control plane Kubernetes.

---

<a id="pt-23-runbooks"></a>
## 23. Runbooks Operacionais de SRE

- **Alerta de DLQ (`approximateDlqMessages > 0`):** inspecione `GET /api/v1/dlq` e `GET /api/v1/batches?status=FAILED`. Em falhas transitórias (failover de banco / throttling S3), execute `POST /api/v1/dlq/redrive`; em CSV permanentemente corrompido, acione o parceiro para reenvio via nova Presigned PUT URL.
- **Crescimento de Backlog SQS (`ApproximateNumberOfMessagesVisible > 10`):** valide o scaling do ECS Fargate (`1..6` tasks) no CloudWatch e correlacione `ledgerpulse.reconciliation.duration` no Prometheus com o `trace_id` do lote no Jaeger.

---

<a id="pt-24-roadmap"></a>
## 24. Roadmap

- [x] Suíte de integração cloud com Testcontainers (`PostgreSQL 16` + `LocalStack 4.0`) rodando no CI em paralelo à suíte rápida MockMvc.
- [ ] Suportar parsers plugáveis para extratos bancários OFX, CNAB 240 e ISO 20022 (`camt.053`).
- [ ] Disparo de webhooks assinados (HMAC) para ERPs financeiros na conclusão ou falha de lotes.

---

<a id="pt-25-autor"></a>
## 25. Autor

**Autor:** Yuri Vieira<br>
**GitHub:** [https://github.com/DevYuriVieira](https://github.com/DevYuriVieira)<br>
**Copyright:** © 2026 Yuri Vieira. Todos os Direitos Reservados (proibida cópia, modificação ou redistribuição sem autorização por escrito).
