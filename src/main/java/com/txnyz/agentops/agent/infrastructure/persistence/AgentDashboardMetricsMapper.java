package com.txnyz.agentops.agent.infrastructure.persistence;

import com.txnyz.agentops.audit.application.AgentRunMetricsPort;
import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface AgentDashboardMetricsMapper {

    AgentRunMetricsPort.RunCounts countTerminalRuns(
            @Param("userId") String userId,
            @Param("admin") boolean admin,
            @Param("since") Instant since);
}
