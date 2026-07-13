package com.txnyz.agentops.knowledge.domain;

import java.time.Instant;

public record KnowledgeDocument(
        String id,
        String title,
        String ownerId,
        String ownerName,
        String departmentId,
        DocumentVisibility visibility,
        String status,
        String activeVersionId,
        Integer activeVersion,
        Instant indexedAt,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
