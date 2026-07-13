package com.txnyz.agentops.ticket.application;

import java.time.Instant;
import java.util.Optional;

public interface TicketIdempotencyRepository {

    boolean claim(String id, String principalId, String key, String requestHash, Instant expiresAt);

    Optional<Record> find(String principalId, String key);

    void complete(String id, String resourceId);

    record Record(String id, String requestHash, String state, String resourceId) {
    }
}
