package com.txnyz.agentops.ticket.infrastructure.persistence;

import com.txnyz.agentops.ticket.application.TicketIdempotencyRepository;
import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface TicketIdempotencyMapper {

    int claim(
            @Param("id") String id,
            @Param("principalId") String principalId,
            @Param("key") String key,
            @Param("requestHash") String requestHash,
            @Param("expiresAt") Instant expiresAt);

    TicketIdempotencyRepository.Record find(
            @Param("principalId") String principalId, @Param("key") String key);

    int complete(@Param("id") String id, @Param("resourceId") String resourceId);
}
