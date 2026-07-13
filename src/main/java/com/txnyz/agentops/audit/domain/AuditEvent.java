package com.txnyz.agentops.audit.domain;

import java.time.Instant;

public record AuditEvent(
        long id,
        String actorId,
        String actorName,
        String actorDepartmentId,
        AuditActorType actorType,
        String category,
        String action,
        String resourceType,
        String resourceId,
        AuditOutcome outcome,
        String errorCode,
        String traceId,
        String summary,
        Instant occurredAt) {
}
