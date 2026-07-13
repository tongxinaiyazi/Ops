package com.txnyz.agentops.agent.infrastructure.persistence;

import com.txnyz.agentops.audit.application.AgentRunMetricsPort;
import com.txnyz.agentops.shared.security.CurrentUser;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
final class AgentDashboardMetricsAdapter implements AgentRunMetricsPort {

    private final AgentDashboardMetricsMapper mapper;

    AgentDashboardMetricsAdapter(AgentDashboardMetricsMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public RunCounts countTerminalRuns(CurrentUser user, Instant since) {
        return mapper.countTerminalRuns(user.id(), user.hasRole("ADMIN"), since);
    }
}
