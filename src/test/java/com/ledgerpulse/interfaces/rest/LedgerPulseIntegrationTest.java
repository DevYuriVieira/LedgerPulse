package com.ledgerpulse.interfaces.rest;

import com.ledgerpulse.application.port.BatchRepositoryPort;
import com.ledgerpulse.application.port.LedgerEntryRepositoryPort;
import com.ledgerpulse.domain.enums.BatchStatus;
import com.ledgerpulse.domain.model.ReconciliationBatch;
import com.ledgerpulse.infrastructure.aws.SqsReconciliationWorker;
import com.ledgerpulse.infrastructure.local.LocalMemoryQueueAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "ledgerpulse.aws.sqs.poll-enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("local")
class LedgerPulseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SqsReconciliationWorker worker;

    @Autowired
    private BatchRepositoryPort batchRepository;

    @Autowired
    private LedgerEntryRepositoryPort ledgerEntryRepository;

    @Autowired
    private LocalMemoryQueueAdapter queueAdapter;

    @BeforeEach
    void resetState() {
        queueAdapter.clearAll();
        batchRepository.deleteAll();
        ledgerEntryRepository.deleteAll();
    }

    @Test
    void fullClaimCheckUploadReconciliationIdempotencyAndReportDownload() throws Exception {
        mockMvc.perform(post("/api/v1/ledger-entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "acme",
                                  "externalReference": "TXN-100",
                                  "amountCents": 50000,
                                  "currency": "BRL",
                                  "entryDate": "2026-12-01",
                                  "channel": "PIX",
                                  "counterparty": "Acme Partner"
                                }
                                """))
                .andExpect(status().isCreated());

        MvcResult presignRes = mockMvc.perform(post("/api/v1/batches/presign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "acme",
                                  "periodStart": "2026-12-01",
                                  "periodEnd": "2026-12-04",
                                  "fileName": "dec-statement.csv"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode presignJson = objectMapper.readTree(presignRes.getResponse().getContentAsString());
        UUID batchId = UUID.fromString(presignJson.path("batchId").asString());
        String uploadUrl = presignJson.path("uploadUrl").asString();

        String csvPayload = """
                external_reference,amount_cents,currency,entry_date
                TXN-100,50000,BRL,2026-12-01
                TXN-200,15000,BRL,2026-12-02
                """;

        mockMvc.perform(put(URI.create(uploadUrl))
                        .contentType("text/csv")
                        .content(csvPayload.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk());

        drainQueue(3);

        ReconciliationBatch completed = batchRepository.findById(batchId).orElseThrow();
        assertThat(completed.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(completed.getMatchedCount()).isEqualTo(1);
        assertThat(completed.getDiscrepancyCount()).isEqualTo(1);

        MvcResult reportsRes = mockMvc.perform(get("/api/v1/batches/" + batchId + "/reports"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pdfUrl").isNotEmpty())
                .andExpect(jsonPath("$.reportPdfSha256").isNotEmpty())
                .andExpect(jsonPath("$.csvUrl").isNotEmpty())
                .andReturn();

        String pdfUrl = objectMapper.readTree(reportsRes.getResponse().getContentAsString()).path("pdfUrl").asString();
        byte[] pdfBytes = mockMvc.perform(get(URI.create(pdfUrl)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        MvcResult duplicatePresign = mockMvc.perform(post("/api/v1/batches/presign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "acme",
                                  "periodStart": "2026-12-01",
                                  "periodEnd": "2026-12-04",
                                  "fileName": "dec-statement-copy.csv"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode dupJson = objectMapper.readTree(duplicatePresign.getResponse().getContentAsString());
        UUID dupBatchId = UUID.fromString(dupJson.path("batchId").asString());
        mockMvc.perform(put(URI.create(dupJson.path("uploadUrl").asString()))
                        .contentType("text/csv")
                        .content(csvPayload.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk());

        drainQueue(3);

        ReconciliationBatch deduped = batchRepository.findById(dupBatchId).orElseThrow();
        assertThat(deduped.getStatus()).isEqualTo(BatchStatus.DEDUPLICATED);

        mockMvc.perform(get("/api/v1/batches")
                        .param("tenantId", "acme")
                        .param("status", "COMPLETED")
                        .param("periodStart", "2026-12-01")
                        .param("periodEnd", "2026-12-04"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(batchId.toString()));

        mockMvc.perform(get("/api/v1/batches")
                        .param("tenantId", "acme")
                        .param("status", "DEDUPLICATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(dupBatchId.toString()));
    }

    @Test
    void routesPoisonPillToDlqPersistsFailedStatusAndSupportsRedrive() throws Exception {
        MvcResult poisonRes = mockMvc.perform(post("/api/v1/batches/demo/poison-pill?tenantId=acme"))
                .andExpect(status().isAccepted())
                .andReturn();

        UUID poisonBatchId = UUID.fromString(
                objectMapper.readTree(poisonRes.getResponse().getContentAsString()).path("batchId").asString()
        );

        drainQueue(5);

        ReconciliationBatch failedBatch = batchRepository.findById(poisonBatchId).orElseThrow();
        assertThat(failedBatch.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(failedBatch.getErrorMessage()).contains("Invalid CSV header");

        mockMvc.perform(get("/api/v1/dlq"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(post("/api/v1/dlq/redrive?maxMessages=5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.redrivenCount").value(1));

        mockMvc.perform(get("/api/v1/dlq"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void returnsProblemDetail404And400ValidationErrors() throws Exception {
        mockMvc.perform(get("/api/v1/batches/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"));

        mockMvc.perform(post("/api/v1/ledger-entries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "acme",
                                  "externalReference": "TXN-NEG",
                                  "amountCents": -100,
                                  "currency": "USD",
                                  "entryDate": "2026-12-01",
                                  "channel": "ACH",
                                  "counterparty": "Acme Partner"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Error"));

        mockMvc.perform(get("/api/v1/dlq?maxMessages=0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid Request"));
    }

    @Test
    void demoReplayDeduplicatesImmediatelyOnFirstClick() throws Exception {
        MvcResult firstRes = mockMvc.perform(post("/api/v1/batches/demo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenantId":"acme-fintech","duplicatePrevious":false}
                                """))
                .andExpect(status().isAccepted())
                .andReturn();
        UUID firstId = UUID.fromString(objectMapper.readTree(firstRes.getResponse().getContentAsString()).path("batchId").asString());
        drainQueue(3);
        assertThat(batchRepository.findById(firstId).orElseThrow().getStatus()).isEqualTo(BatchStatus.COMPLETED);

        MvcResult replayRes = mockMvc.perform(post("/api/v1/batches/demo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenantId":"acme-fintech","duplicatePrevious":true}
                                """))
                .andExpect(status().isAccepted())
                .andReturn();
        UUID replayId = UUID.fromString(objectMapper.readTree(replayRes.getResponse().getContentAsString()).path("batchId").asString());
        drainQueue(3);
        assertThat(batchRepository.findById(replayId).orElseThrow().getStatus()).isEqualTo(BatchStatus.DEDUPLICATED);
    }

    private void drainQueue(int maxPolls) {
        for (int i = 0; i < maxPolls; i++) {
            var messages = queueAdapter.receiveMessages(5);
            if (messages.isEmpty()) {
                break;
            }
            for (var msg : messages) {
                worker.processMessage(msg);
            }
        }
    }
}
