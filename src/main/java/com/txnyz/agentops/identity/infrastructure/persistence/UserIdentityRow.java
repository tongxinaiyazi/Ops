package com.txnyz.agentops.identity.infrastructure.persistence;

record UserIdentityRow(
        String id,
        String username,
        String displayName,
        String email,
        String passwordHash,
        String departmentId,
        String departmentName,
        String status,
        int tokenVersion) {
}
