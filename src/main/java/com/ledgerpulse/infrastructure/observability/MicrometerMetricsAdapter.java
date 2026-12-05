package com.ledgerpulse.infrastructure.observability;

import com.ledgerpulse.application.port.MetricsPort;
import com.ledgerpulse.domain.enums.DiscrepancyType;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class MicrometerMetricsAdapter implements MetricsPort {

    private final MeterRegistry registry;
    private final Timer reconciliationTimer;
    private final Counter batchesCompleted;
    private final Counter batchesFailed;
    private final Counter idempotencyDeduped;
    private final Counter dlqRedriven;

    public MicrometerMetricsAdapter(MeterRegistry registry) {
        this.registry = registry;
        this.reconciliationTimer = Timer.builder("ledgerpulse.reconciliation.duration")
                .description("End-to-end streaming reconciliation duration")
                .publishPercentileHistogram()
                .register(registry);
        this.batchesCompleted = Counter.builder("ledgerpulse.batches.completed")
                .description("Total reconciliation batches completed")
                .register(registry);
        this.batchesFailed = Counter.builder("ledgerpulse.batches.failed")
                .description("Total reconciliation batches failed")
                .register(registry);
        this.idempotencyDeduped = Counter.builder("ledgerpulse.idempotency.deduped")
                .description("Total duplicate statement batches skipped by SHA-256 idempotency check")
                .register(registry);
        this.dlqRedriven = Counter.builder("ledgerpulse.dlq.redriven")
                .description("Total DLQ messages redriven to the main reconciliation queue")
                .register(registry);
    }

    @Override
    public void recordDuration(long durationMs) {
        reconciliationTimer.record(Duration.ofMillis(Math.max(durationMs, 1)));
    }

    @Override
    public void incrementCompleted() {
        batchesCompleted.increment();
    }

    @Override
    public void incrementFailed() {
        batchesFailed.increment();
    }

    @Override
    public void incrementDeduped() {
        idempotencyDeduped.increment();
    }

    @Override
    public void incrementDlqRedriven(int count) {
        dlqRedriven.increment(count);
    }

    @Override
    public void incrementDiscrepancy(DiscrepancyType type) {
        Counter.builder("ledgerpulse.discrepancies.total")
                .tag("type", type.name())
                .description("Total financial discrepancies detected by type")
                .register(registry)
                .increment();
    }
}
