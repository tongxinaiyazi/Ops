package com.txnyz.agentops.ticket.infrastructure.persistence;

import com.txnyz.agentops.ticket.application.TicketRepository;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
class MyBatisTicketRepository implements TicketRepository {

    private final TicketMapper mapper;

    MyBatisTicketRepository(TicketMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<Category> findCategory(String id) {
        return Optional.ofNullable(mapper.findCategory(id));
    }

    @Override
    public List<Category> listCategories() {
        return mapper.listCategories();
    }

    @Override
    public void insert(Ticket ticket, String source) {
        mapper.insertTicket(ticket, source);
    }

    @Override
    public Optional<Ticket> findById(String id) {
        return Optional.ofNullable(mapper.findById(id));
    }

    @Override
    public Optional<Ticket> findByIdForUpdate(String id) {
        return Optional.ofNullable(mapper.findByIdForUpdate(id));
    }

    @Override
    public List<Ticket> list(TicketQuery query) {
        return mapper.list(query);
    }

    @Override
    public long count(TicketQuery query) {
        return mapper.count(query);
    }

    @Override
    public boolean updateStatus(
            String id,
            TicketStatus expectedStatus,
            TicketStatus targetStatus,
            long expectedVersion,
            Instant occurredAt) {
        return mapper.updateStatus(id, expectedStatus, targetStatus, expectedVersion, occurredAt) == 1;
    }

    @Override
    public boolean assign(String id, String assigneeId, long expectedVersion, Instant occurredAt) {
        return mapper.assign(id, assigneeId, expectedVersion, occurredAt) == 1;
    }

    @Override
    public void addActivity(Activity activity) {
        mapper.insertActivity(activity);
    }

    @Override
    public List<Activity> listActivities(String ticketId) {
        return mapper.listActivities(ticketId);
    }

    @Override
    public DashboardCounts dashboardCounts(
            TicketScope scope, String userId, String departmentId, Instant now, Instant resolvedSince) {
        return mapper.dashboardCounts(scope, userId, departmentId, now, resolvedSince);
    }

    @Override
    public List<DailyTrend> dailyTrend(TicketScope scope, String userId, String departmentId, Instant from) {
        return mapper.dailyTrend(scope, userId, departmentId, from);
    }
}
