package com.txnyz.agentops.audit.application;

import com.txnyz.agentops.audit.domain.AuditEvent;
import com.txnyz.agentops.audit.domain.AuditOutcome;
import java.util.List;

public interface AuditRepository {

    void insert(AuditEvent event);

    List<AuditEvent> list(AuditQuery query);

    long count(AuditQuery query);

    record AuditQuery(
            AuditScope scope,
            String departmentId,
            AuditOutcome outcome,
            String category,
            String keyword,
            int offset,
            int limit) {
    }

    enum AuditScope {
        ALL,
        DEPARTMENT
    }
}
