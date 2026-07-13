package com.txnyz.agentops.knowledge.infrastructure.persistence;

import com.txnyz.agentops.audit.application.PublishedDocumentMetricsPort;
import com.txnyz.agentops.shared.security.CurrentUser;
import org.springframework.stereotype.Component;

@Component
final class KnowledgeDashboardMetricsAdapter implements PublishedDocumentMetricsPort {

    private final KnowledgeDashboardMetricsMapper mapper;

    KnowledgeDashboardMetricsAdapter(KnowledgeDashboardMetricsMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public long countVisiblePublishedDocuments(CurrentUser user) {
        return mapper.countVisiblePublishedDocuments(
                user.id(), user.departmentId(), user.hasRole("ADMIN"));
    }
}
