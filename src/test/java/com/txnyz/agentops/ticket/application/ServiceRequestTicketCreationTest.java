package com.txnyz.agentops.ticket.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.identity.application.IdentityRepository;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServiceRequestTicketCreationTest {

    private static final Instant NOW = Instant.parse("2026-07-14T04:00:00Z");
    private static final CurrentUser ENGINEER = new CurrentUser(
            "engineer-1", "engineer", "服务台工程师", "department-1",
            Set.of("ENGINEER"), Set.of("TICKET_MANAGE"), 0);

    @Mock
    private TicketRepository tickets;
    @Mock
    private TicketIdempotencyRepository idempotency;
    @Mock
    private CurrentUserProvider currentUserProvider;
    @Mock
    private AuditService auditService;
    @Mock
    private IdentityRepository identities;

    private TicketService service;

    @BeforeEach
    void setUp() {
        service = new TicketService(
                tickets, idempotency, new TicketAccessPolicy(), currentUserProvider,
                auditService, identities, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createsAssignedTicketForOriginalRequesterWithServiceRequestSource() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(ENGINEER);
        when(tickets.findCategory("category-1")).thenReturn(Optional.of(new TicketRepository.Category(
                "category-1", "SOFTWARE", "软件服务", TicketPriority.MEDIUM, 480)));

        Ticket created = service.createForServiceRequest(command("department-1"));

        ArgumentCaptor<Ticket> ticketCaptor = ArgumentCaptor.forClass(Ticket.class);
        verify(tickets).insert(ticketCaptor.capture(), eq("SERVICE_REQUEST"));
        Ticket persisted = ticketCaptor.getValue();
        assertThat(created).isEqualTo(persisted);
        assertThat(persisted.status()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(persisted.requesterId()).isEqualTo("employee-1");
        assertThat(persisted.assigneeId()).isEqualTo(ENGINEER.id());
        assertThat(persisted.slaDueAt()).isEqualTo(NOW.plusSeconds(86400));
        assertThat(persisted.description()).contains("SR-20260714-0001", "业务开发需要");
        verify(auditService).recordSuccess(
                ENGINEER, "TICKET", "TICKET_CREATED_FROM_SERVICE_REQUEST",
                "TICKET", persisted.id(), "服务申请履约工单已创建");
    }

    @Test
    void departmentalEngineerCannotCreateCrossDepartmentFulfillmentTicket() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(ENGINEER);

        assertThatThrownBy(() -> service.createForServiceRequest(command("department-2")))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_TICKET_FORBIDDEN");
                });
        verify(tickets, never()).insert(any(), any());
    }

    private static TicketService.ServiceRequestTicketCommand command(String departmentId) {
        return new TicketService.ServiceRequestTicketCommand(
                "request-1", "SR-20260714-0001", "employee-1", "申请人", departmentId,
                "IDE 专业版授权", "业务开发需要", "category-1", NOW.plusSeconds(86400));
    }
}
