package com.ledgerpulse.infrastructure.persistence.specification;

import com.ledgerpulse.application.port.BatchFilter;
import com.ledgerpulse.domain.model.ReconciliationBatch;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class ReconciliationBatchSpecification {

    private ReconciliationBatchSpecification() {
    }

    public static Specification<ReconciliationBatch> from(BatchFilter filter) {
        return (root, query, cb) -> {
            if (filter == null) {
                return cb.conjunction();
            }
            List<Predicate> predicates = new ArrayList<>();
            if (filter.tenantId() != null && !filter.tenantId().isBlank()) {
                predicates.add(cb.equal(root.get("tenantId"), filter.tenantId()));
            }
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }
            if (filter.periodStart() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("periodStart"), filter.periodStart()));
            }
            if (filter.periodEnd() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("periodEnd"), filter.periodEnd()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
