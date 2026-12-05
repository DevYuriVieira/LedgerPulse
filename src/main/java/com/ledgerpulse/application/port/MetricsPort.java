package com.ledgerpulse.application.port;

import com.ledgerpulse.domain.enums.DiscrepancyType;

public interface MetricsPort {

    void recordDuration(long durationMs);

    void incrementCompleted();

    void incrementFailed();

    void incrementDeduped();

    void incrementDlqRedriven(int count);

    void incrementDiscrepancy(DiscrepancyType type);
}
