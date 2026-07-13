package com.txnyz.agentops.audit.infrastructure.persistence;

import com.txnyz.agentops.audit.application.AuditRepository;
import com.txnyz.agentops.audit.domain.AuditEvent;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
class MyBatisAuditRepository implements AuditRepository {

    private final AuditMapper mapper;

    MyBatisAuditRepository(AuditMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void insert(AuditEvent event) {
        if (mapper.insert(event) != 1) {
            throw new IllegalStateException("Audit event was not persisted");
        }
    }

    @Override
    public List<AuditEvent> list(AuditQuery query) {
        return mapper.list(query);
    }

    @Override
    public long count(AuditQuery query) {
        return mapper.count(query);
    }
}
