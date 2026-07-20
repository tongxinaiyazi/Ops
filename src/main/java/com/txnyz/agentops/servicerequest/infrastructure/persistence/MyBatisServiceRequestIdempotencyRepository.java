package com.txnyz.agentops.servicerequest.infrastructure.persistence;

import com.txnyz.agentops.servicerequest.application.ServiceRequestIdempotencyRepository;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
class MyBatisServiceRequestIdempotencyRepository implements ServiceRequestIdempotencyRepository {

    private final ServiceRequestIdempotencyMapper mapper;

    MyBatisServiceRequestIdempotencyRepository(ServiceRequestIdempotencyMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public boolean claim(String id, String principalId, String key, String requestHash, Instant expiresAt) {
        return mapper.claim(id, principalId, key, requestHash, expiresAt) == 1;
    }

    @Override
    public Optional<Record> find(String principalId, String key) {
        return Optional.ofNullable(mapper.find(principalId, key));
    }

    @Override
    public void complete(String id, String resourceId) {
        mapper.complete(id, resourceId);
    }
}
