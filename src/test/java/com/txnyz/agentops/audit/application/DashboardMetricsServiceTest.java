package com.txnyz.agentops.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DashboardMetricsServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-11T01:00:00Z");

    @Mock
    private PublishedDocumentMetricsPort documentMetrics;

    @Mock
    private AgentRunMetricsPort agentMetrics;

    @Mock
    private CurrentUserProvider currentUserProvider;

    @Test
    void calculatesSevenDayAgentSuccessRateFromTerminalRuns() {
        CurrentUser user = user();
        when(currentUserProvider.requireCurrentUser()).thenReturn(user);
        when(documentMetrics.countVisiblePublishedDocuments(user)).thenReturn(12L);
        when(agentMetrics.countTerminalRuns(user, NOW.minusSeconds(7 * 86_400L)))
                .thenReturn(new AgentRunMetricsPort.RunCounts(8, 10));
        DashboardMetricsService service = new DashboardMetricsService(
                documentMetrics, agentMetrics, currentUserProvider, Clock.fixed(NOW, ZoneOffset.UTC));

        DashboardMetricsService.DashboardMetrics metrics = service.current();

        assertThat(metrics.publishedDocuments()).isEqualTo(12);
        assertThat(metrics.agentSuccessRate()).isEqualTo(0.8);
        verify(agentMetrics).countTerminalRuns(user, NOW.minusSeconds(7 * 86_400L));
    }

    @Test
    void returnsZeroRateWhenThereAreNoTerminalRuns() {
        CurrentUser user = user();
        when(currentUserProvider.requireCurrentUser()).thenReturn(user);
        when(agentMetrics.countTerminalRuns(user, NOW.minusSeconds(7 * 86_400L)))
                .thenReturn(new AgentRunMetricsPort.RunCounts(0, 0));
        DashboardMetricsService service = new DashboardMetricsService(
                documentMetrics, agentMetrics, currentUserProvider, Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(service.current().agentSuccessRate()).isZero();
    }

    private static CurrentUser user() {
        return new CurrentUser(
                "user-1", "employee", "员工", "department-1",
                Set.of("EMPLOYEE"), Set.of("AGENT_USE", "KNOWLEDGE_READ"), 0);
    }
}
