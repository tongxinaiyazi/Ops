package com.txnyz.agentops.identity.application;

import com.txnyz.agentops.identity.domain.RefreshSession;
import java.util.Optional;

public interface RefreshSessionRepository {

    Optional<RefreshSession> findByTokenHash(String tokenHash);

    void insert(RefreshSession session, String ipHash, String userAgentHash);

    boolean rotate(String sessionId, long expectedVersion, String replacementId);

    void revoke(String sessionId, String reason);

    void revokeFamily(String familyId, String reason);
}
