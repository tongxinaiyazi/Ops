package com.txnyz.agentops.identity.infrastructure.persistence;

import com.txnyz.agentops.identity.application.RefreshSessionRepository;
import com.txnyz.agentops.identity.domain.RefreshSession;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
class MyBatisRefreshSessionRepository implements RefreshSessionRepository {

    private final RefreshSessionMapper mapper;

    MyBatisRefreshSessionRepository(RefreshSessionMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<RefreshSession> findByTokenHash(String tokenHash) {
        return Optional.ofNullable(mapper.findByTokenHash(tokenHash));
    }

    @Override
    public void insert(RefreshSession session, String ipHash, String userAgentHash) {
        mapper.insert(session, ipHash, userAgentHash);
    }

    @Override
    public boolean rotate(String sessionId, long expectedVersion, String replacementId) {
        return mapper.rotate(sessionId, expectedVersion, replacementId) == 1;
    }

    @Override
    public void revoke(String sessionId, String reason) {
        mapper.revoke(sessionId, reason);
    }

    @Override
    public void revokeFamily(String familyId, String reason) {
        mapper.revokeFamily(familyId, reason);
    }
}
