package com.txnyz.agentops.ticket.application;

import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TicketRepository {

    Optional<Category> findCategory(String id);

    List<Category> listCategories();

    void insert(Ticket ticket, String source);

    Optional<Ticket> findById(String id);

    Optional<Ticket> findByIdForUpdate(String id);

    List<Ticket> list(TicketQuery query);

    long count(TicketQuery query);

    boolean updateStatus(
            String id,
            TicketStatus expectedStatus,
            TicketStatus targetStatus,
            long expectedVersion,
            Instant occurredAt);

    boolean assign(String id, String assigneeId, long expectedVersion, Instant occurredAt);

    void addActivity(Activity activity);

    List<Activity> listActivities(String ticketId);

    DashboardCounts dashboardCounts(
            TicketScope scope, String userId, String departmentId, Instant now, Instant resolvedSince);

    List<DailyTrend> dailyTrend(TicketScope scope, String userId, String departmentId, Instant from);

    record Category(
            String id,
            String code,
            String name,
            String description,
            TicketPriority defaultPriority,
            int targetMinutes) {

        public Category(
                String id, String code, String name, TicketPriority defaultPriority, int targetMinutes) {
            this(id, code, name, "", defaultPriority, targetMinutes);
        }
    }

    record Activity(
            String id,
            String ticketId,
            String actorId,
            String actorName,
            String type,
            TicketStatus fromStatus,
            TicketStatus toStatus,
            String body,
            Instant createdAt) {
    }

    record TicketQuery(
            TicketScope scope,
            String userId,
            String departmentId,
            TicketStatus status,
            String keyword,
            TicketQueue queue,
            Instant slaRiskAt,
            String sort,
            String direction,
            int offset,
            int limit) {

        public TicketQuery(
                TicketScope scope,
                String userId,
                String departmentId,
                TicketStatus status,
                String keyword,
                String sort,
                String direction,
                int offset,
                int limit) {
            this(scope, userId, departmentId, status, keyword, TicketQueue.ALL, Instant.MAX,
                    sort, direction, offset, limit);
        }
    }

    record DashboardCounts(
            long openTickets,
            long slaAtRiskTickets,
            long unassignedTickets,
            long assignedToMeTickets,
            long waitingRequesterTickets,
            long resolvedLast7Days) {

        public DashboardCounts(long openTickets, long slaAtRiskTickets) {
            this(openTickets, slaAtRiskTickets, 0, 0, 0, 0);
        }
    }

    record DailyTrend(String date, long created, long resolved) {
    }

    enum TicketScope {
        ALL,
        DEPARTMENT,
        OWN
    }
}
