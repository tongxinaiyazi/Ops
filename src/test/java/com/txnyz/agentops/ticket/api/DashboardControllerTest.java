package com.txnyz.agentops.ticket.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.DashboardMetricsService;
import com.txnyz.agentops.ticket.application.TicketRepository;
import com.txnyz.agentops.ticket.application.TicketService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DashboardControllerTest {

    @Mock
    private TicketService ticketService;
    @Mock
    private DashboardMetricsService metricsService;

    @Test
    void exposesWorkspaceIdentityAndOperationalQueueMetricsAlongsideLegacyFields() {
        TicketService.Dashboard dashboard = new TicketService.Dashboard(
                TicketService.WorkspaceMode.ENGINEER,
                "本部门工单",
                10,
                3,
                4,
                2,
                1,
                6,
                List.of(new TicketRepository.DailyTrend("2026-07-13", 2, 1)),
                List.of());
        when(ticketService.dashboard()).thenReturn(dashboard);
        when(metricsService.current())
                .thenReturn(new DashboardMetricsService.DashboardMetrics(8, 0.75));

        DashboardController.DashboardResponse response =
                new DashboardController(ticketService, metricsService).summary();

        assertThat(response.workspaceMode()).isEqualTo(TicketService.WorkspaceMode.ENGINEER);
        assertThat(response.scopeLabel()).isEqualTo("本部门工单");
        assertThat(response.openTickets()).isEqualTo(10);
        assertThat(response.slaAtRiskTickets()).isEqualTo(3);
        assertThat(response.unassignedTickets()).isEqualTo(4);
        assertThat(response.assignedToMeTickets()).isEqualTo(2);
        assertThat(response.waitingRequesterTickets()).isEqualTo(1);
        assertThat(response.resolvedLast7Days()).isEqualTo(6);
        assertThat(response.publishedDocuments()).isEqualTo(8);
        assertThat(response.agentSuccessRate()).isEqualTo(0.75);
    }
}
