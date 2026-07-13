package com.txnyz.agentops.ticket.infrastructure.persistence;

import com.txnyz.agentops.ticket.application.TicketRepository;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface TicketMapper {

    TicketRepository.Category findCategory(@Param("id") String id);

    List<TicketRepository.Category> listCategories();

    int insertTicket(@Param("ticket") Ticket ticket, @Param("source") String source);

    Ticket findById(@Param("id") String id);

    Ticket findByIdForUpdate(@Param("id") String id);

    List<Ticket> list(@Param("q") TicketRepository.TicketQuery query);

    long count(@Param("q") TicketRepository.TicketQuery query);

    int updateStatus(
            @Param("id") String id,
            @Param("expectedStatus") TicketStatus expectedStatus,
            @Param("targetStatus") TicketStatus targetStatus,
            @Param("expectedVersion") long expectedVersion,
            @Param("occurredAt") Instant occurredAt);

    int assign(
            @Param("id") String id,
            @Param("assigneeId") String assigneeId,
            @Param("expectedVersion") long expectedVersion,
            @Param("occurredAt") Instant occurredAt);

    int insertActivity(@Param("activity") TicketRepository.Activity activity);

    List<TicketRepository.Activity> listActivities(@Param("ticketId") String ticketId);

    TicketRepository.DashboardCounts dashboardCounts(
            @Param("scope") TicketRepository.TicketScope scope,
            @Param("userId") String userId,
            @Param("departmentId") String departmentId,
            @Param("now") Instant now,
            @Param("resolvedSince") Instant resolvedSince);

    List<TicketRepository.DailyTrend> dailyTrend(
            @Param("scope") TicketRepository.TicketScope scope,
            @Param("userId") String userId,
            @Param("departmentId") String departmentId,
            @Param("from") Instant from);
}
