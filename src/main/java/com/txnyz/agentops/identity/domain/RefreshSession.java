package com.txnyz.agentops.identity.domain;

import java.time.Instant;

public record RefreshSession(
        String id,
        String userId,
        String familyId,
        String tokenHash,
        String replacedById,
        Instant issuedAt,
        Instant expiresAt,
        Instant revokedAt,
        String revokeReason,
        long version) {

    public boolean wasUsedOrRevoked() {
        return replacedById != null || revokedAt != null;
    }

    public boolean isExpiredAt(Instant now) {
        return !expiresAt.isAfter(now);
    }
}
