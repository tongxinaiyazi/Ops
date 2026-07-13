package com.txnyz.agentops.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class RefreshSessionTest {

    private static final Instant ISSUED_AT = Instant.parse("2026-01-02T03:04:05Z");
    private static final Instant EXPIRES_AT = ISSUED_AT.plusSeconds(3600);

    @Test
    void anUnusedActiveSessionIsNeitherUsedNorRevoked() {
        RefreshSession session = session(null, null);

        assertThat(session.wasUsedOrRevoked()).isFalse();
    }

    @Test
    void replacementOrRevocationMakesTheSessionUnusable() {
        assertThat(session("replacement-session", null).wasUsedOrRevoked()).isTrue();
        assertThat(session(null, ISSUED_AT.plusSeconds(60)).wasUsedOrRevoked()).isTrue();
    }

    @Test
    void expiryBoundaryIsInclusive() {
        RefreshSession session = session(null, null);

        assertThat(session.isExpiredAt(EXPIRES_AT.minusMillis(1))).isFalse();
        assertThat(session.isExpiredAt(EXPIRES_AT)).isTrue();
        assertThat(session.isExpiredAt(EXPIRES_AT.plusMillis(1))).isTrue();
    }

    private static RefreshSession session(String replacedById, Instant revokedAt) {
        return new RefreshSession(
                "session-1",
                "user-1",
                "family-1",
                "token-hash",
                replacedById,
                ISSUED_AT,
                EXPIRES_AT,
                revokedAt,
                revokedAt == null ? null : "LOGOUT",
                0);
    }
}
