package com.txnyz.agentops.identity.infrastructure.persistence;

import java.time.Instant;

record UserDirectoryRow(
        String id,
        String username,
        String displayName,
        String email,
        String departmentId,
        String departmentName,
        String status,
        String rolesCsv,
        String permissionsCsv,
        Instant lastLoginAt,
        Instant createdAt) {
}
