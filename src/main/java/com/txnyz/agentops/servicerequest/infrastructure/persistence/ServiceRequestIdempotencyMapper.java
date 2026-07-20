package com.txnyz.agentops.servicerequest.infrastructure.persistence;

import com.txnyz.agentops.servicerequest.application.ServiceRequestIdempotencyRepository;
import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface ServiceRequestIdempotencyMapper {

    int claim(
            @Param("id") String id,
            @Param("principalId") String principalId,
            @Param("key") String key,
            @Param("requestHash") String requestHash,
            @Param("expiresAt") Instant expiresAt);

    ServiceRequestIdempotencyRepository.Record find(
            @Param("principalId") String principalId,
            @Param("key") String key);

    int complete(@Param("id") String id, @Param("resourceId") String resourceId);
}
