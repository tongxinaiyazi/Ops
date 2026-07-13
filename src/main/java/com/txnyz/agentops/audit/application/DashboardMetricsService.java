package com.txnyz.agentops.audit.application;

import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardMetricsService {

    private static final Duration AGENT_METRIC_WINDOW = Duration.ofDays(7);

    private final PublishedDocumentMetricsPort documentMetrics;
    private final AgentRunMetricsPort agentMetrics;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public DashboardMetricsService(
            PublishedDocumentMetricsPort documentMetrics,
            AgentRunMetricsPort agentMetrics,
            CurrentUserProvider currentUserProvider,
            Clock clock) {
        this.documentMetrics = documentMetrics;
        this.agentMetrics = agentMetrics;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DashboardMetrics current() {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        AgentRunMetricsPort.RunCounts runs =
                agentMetrics.countTerminalRuns(user, clock.instant().minus(AGENT_METRIC_WINDOW));
        double successRate = runs.terminalRuns() == 0
                ? 0.0
                : (double) runs.completedRuns() / runs.terminalRuns();
        return new DashboardMetrics(
                documentMetrics.countVisiblePublishedDocuments(user), successRate);
    }

    public record DashboardMetrics(long publishedDocuments, double agentSuccessRate) {
    }
}
