package com.txnyz.agentops.identity.infrastructure.persistence;

import com.txnyz.agentops.identity.domain.RefreshSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface RefreshSessionMapper {

    RefreshSession findByTokenHash(@Param("tokenHash") String tokenHash);

    int insert(
            @Param("session") RefreshSession session,
            @Param("ipHash") String ipHash,
            @Param("userAgentHash") String userAgentHash);

    int rotate(
            @Param("id") String id,
            @Param("expectedVersion") long expectedVersion,
            @Param("replacementId") String replacementId);

    int revoke(@Param("id") String id, @Param("reason") String reason);

    int revokeFamily(@Param("familyId") String familyId, @Param("reason") String reason);
}
