package com.txnyz.agentops.audit.infrastructure.persistence;

import com.txnyz.agentops.audit.application.AuditRepository;
import com.txnyz.agentops.audit.domain.AuditEvent;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface AuditMapper {

    int insert(@Param("event") AuditEvent event);

    List<AuditEvent> list(@Param("q") AuditRepository.AuditQuery query);

    long count(@Param("q") AuditRepository.AuditQuery query);
}
