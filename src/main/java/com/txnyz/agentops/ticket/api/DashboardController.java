package com.txnyz.agentops.ticket.api;

import com.txnyz.agentops.audit.application.DashboardMetricsService;
import com.txnyz.agentops.ticket.application.TicketRepository;
import com.txnyz.agentops.ticket.application.TicketService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
public final class DashboardController {

    private final TicketService ticketService;
    private final DashboardMetricsService metricsService;

    public DashboardController(TicketService ticketService, DashboardMetricsService metricsService) {
        this.ticketService = ticketService;
        this.metricsService = metricsService;
    }

    @GetMapping("/summary")
    public DashboardResponse summary() {
        TicketService.Dashboard dashboard = ticketService.dashboard();
        DashboardMetricsService.DashboardMetrics metrics = metricsService.current();
        return new DashboardResponse(
                dashboard.workspaceMode(),
                dashboard.scopeLabel(),
                dashboard.openTickets(),
                dashboard.slaAtRiskTickets(),
                dashboard.unassignedTickets(),
                dashboard.assignedToMeTickets(),
                dashboard.waitingRequesterTickets(),
                dashboard.resolvedLast7Days(),
                metrics.publishedDocuments(),
                metrics.agentSuccessRate(),
                dashboard.dailyTrend().stream().map(DailyTrendResponse::from).toList(),
                dashboard.recentTickets().stream()
                        .map(TicketController.TicketSummaryResponse::from)
                        .toList());
    }

    public record DashboardResponse(
            TicketService.WorkspaceMode workspaceMode,
            String scopeLabel,
            long openTickets,
            long slaAtRiskTickets,
            long unassignedTickets,
            long assignedToMeTickets,
            long waitingRequesterTickets,
            long resolvedLast7Days,
            long publishedDocuments,
            double agentSuccessRate,
            List<DailyTrendResponse> dailyTrend,
            List<TicketController.TicketSummaryResponse> recentTickets) {
    }

    public record DailyTrendResponse(String date, long created, long resolved) {
        static DailyTrendResponse from(TicketRepository.DailyTrend trend) {
            return new DailyTrendResponse(trend.date(), trend.created(), trend.resolved());
        }
    }
}
