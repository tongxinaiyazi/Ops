package com.txnyz.agentops.ticket.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.identity.application.IdentityRepository;
import com.txnyz.agentops.identity.domain.UserIdentity;
import com.txnyz.agentops.identity.domain.UserStatus;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-11T08:00:00Z");
    private static final CurrentUser MANAGER = new CurrentUser(
            "manager-1", "manager", "一线主管", "department-1",
            Set.of("ENGINEER"),
            Set.of("TICKET_CREATE", "TICKET_MANAGE", "TICKET_READ_DEPARTMENT"), 0);
    private static final CurrentUser LEAD_ENGINEER = new CurrentUser(
            "lead-1", "lead_engineer", "首席服务台工程师", "department-2",
            Set.of("LEAD_ENGINEER"),
            Set.of("TICKET_CREATE", "TICKET_MANAGE", "TICKET_MANAGE_ALL"), 0);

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
                tickets,
                idempotency,
                new TicketAccessPolicy(),
                currentUserProvider,
                auditService,
                identities,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void assignmentRejectsAUserWhoIsNotAnActiveEngineer() {
        managerWithLockedTicket();
        when(identities.findById("employee-1"))
                .thenReturn(Optional.of(identity(
                        "employee-1", "department-1", UserStatus.ACTIVE, Set.of("EMPLOYEE"))));

        assertThatThrownBy(() -> service.assign("ticket-1", "employee-1", 3))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    org.assertj.core.api.Assertions.assertThat(exception.status().value()).isEqualTo(400);
                    org.assertj.core.api.Assertions.assertThat(exception.code()).isEqualTo("ASSIGNEE_INVALID");
                });
        verify(tickets, never()).assign(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void nonAdministratorCannotAssignAcrossDepartmentBoundaries() {
        managerWithLockedTicket();
        when(identities.findById("engineer-2"))
                .thenReturn(Optional.of(identity(
                        "engineer-2", "department-2", UserStatus.ACTIVE, Set.of("ENGINEER"))));

        assertThatThrownBy(() -> service.assign("ticket-1", "engineer-2", 3))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    org.assertj.core.api.Assertions.assertThat(exception.status().value()).isEqualTo(403);
                    org.assertj.core.api.Assertions.assertThat(exception.code())
                            .isEqualTo("ASSIGNEE_DEPARTMENT_FORBIDDEN");
                });
        verify(tickets, never()).assign(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void activeEngineerInTheSameDepartmentCanBeAssignedWithOptimisticLocking() {
        managerWithLockedTicket();
        when(identities.findById("engineer-1"))
                .thenReturn(Optional.of(identity(
                        "engineer-1", "department-1", UserStatus.ACTIVE, Set.of("ENGINEER"))));
        when(tickets.assign("ticket-1", "engineer-1", 3, NOW)).thenReturn(true);
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket()));

        service.assign("ticket-1", "engineer-1", 3);

        verify(tickets).assign("ticket-1", "engineer-1", 3, NOW);
        verify(auditService).recordSuccess(
                MANAGER, "TICKET", "TICKET_ASSIGNED", "TICKET", "ticket-1", "工单已指派");
    }

    @Test
    void leadEngineerCanAssignCrossDepartmentTicketToAnyActiveServiceDeskEngineer() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(LEAD_ENGINEER);
        when(tickets.findByIdForUpdate("ticket-1")).thenReturn(Optional.of(ticket()));
        when(identities.findById("engineer-3"))
                .thenReturn(Optional.of(identity(
                        "engineer-3", "department-3", UserStatus.ACTIVE, Set.of("ENGINEER"))));
        when(tickets.assign("ticket-1", "engineer-3", 3, NOW)).thenReturn(true);
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket()));

        service.assign("ticket-1", "engineer-3", 3);

        verify(tickets).assign("ticket-1", "engineer-3", 3, NOW);
        verify(auditService).recordSuccess(
                LEAD_ENGINEER, "TICKET", "TICKET_ASSIGNED", "TICKET", "ticket-1", "工单已指派");
    }

    @Test
    void leadEngineerIsAValidAssigneeForDepartmentManagers() {
        managerWithLockedTicket();
        when(identities.findById("lead-2"))
                .thenReturn(Optional.of(identity(
                        "lead-2", "department-1", UserStatus.ACTIVE, Set.of("LEAD_ENGINEER"))));
        when(tickets.assign("ticket-1", "lead-2", 3, NOW)).thenReturn(true);
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket()));

        service.assign("ticket-1", "lead-2", 3);

        verify(tickets).assign("ticket-1", "lead-2", 3, NOW);
    }

    @Test
    void createPersistsIdempotencyTicketTimelineSlaAndAuditInOneUseCase() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        TicketService.CreateCommand command = new TicketService.CreateCommand(
                "  VPN 无法连接  ", "  客户端提示认证失败  ", "network", null);
        when(idempotency.claim(
                        anyString(), eq(MANAGER.id()), eq("create-key"), anyString(), eq(NOW.plusSeconds(86400))))
                .thenReturn(true);
        TicketRepository.Category category = new TicketRepository.Category(
                "network", "NETWORK", "网络与访问", TicketPriority.HIGH, 60);
        when(tickets.findCategory("network")).thenReturn(Optional.of(category));

        Ticket created = service.create(command, "create-key", "USER");

        ArgumentCaptor<Ticket> ticketCaptor = ArgumentCaptor.forClass(Ticket.class);
        verify(tickets).insert(ticketCaptor.capture(), eq("USER"));
        Ticket persisted = ticketCaptor.getValue();
        assertThat(created).isEqualTo(persisted);
        assertThat(persisted.title()).isEqualTo("VPN 无法连接");
        assertThat(persisted.description()).isEqualTo("客户端提示认证失败");
        assertThat(persisted.priority()).isEqualTo(TicketPriority.HIGH);
        assertThat(persisted.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(persisted.requesterId()).isEqualTo(MANAGER.id());
        assertThat(persisted.slaDueAt()).isEqualTo(NOW.plusSeconds(3600));
        assertThat(persisted.ticketNo()).startsWith("IT-20260711-");
        ArgumentCaptor<TicketRepository.Activity> activityCaptor =
                ArgumentCaptor.forClass(TicketRepository.Activity.class);
        verify(tickets).addActivity(activityCaptor.capture());
        assertThat(activityCaptor.getValue().type()).isEqualTo("CREATED");
        verify(idempotency).complete(anyString(), eq(persisted.id()));
        verify(auditService).recordSuccess(
                MANAGER, "TICKET", "TICKET_CREATED", "TICKET", persisted.id(), "工单已创建");
    }

    @Test
    void repeatedCreateReturnsOriginalResultAndKeyReuseWithDifferentRequestConflicts() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        TicketService.CreateCommand command = new TicketService.CreateCommand(
                "VPN 无法连接", "认证失败", "network", TicketPriority.HIGH);
        String requestHash = requestHash(command);
        when(idempotency.claim(anyString(), eq(MANAGER.id()), eq("same-key"), eq(requestHash), any()))
                .thenReturn(false);
        when(idempotency.find(MANAGER.id(), "same-key"))
                .thenReturn(Optional.of(new TicketIdempotencyRepository.Record(
                        "claim-1", requestHash, "COMPLETED", "ticket-1")));
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket()));

        assertThat(service.create(command, "same-key", "USER")).isEqualTo(ticket());
        verify(tickets, never()).insert(any(), anyString());

        when(idempotency.find(MANAGER.id(), "same-key"))
                .thenReturn(Optional.of(new TicketIdempotencyRepository.Record(
                        "claim-1", "different-hash", "COMPLETED", "ticket-1")));
        assertThatThrownBy(() -> service.create(command, "same-key", "USER"))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void listBuildsServerWhitelistedDepartmentQuery() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        when(tickets.list(any())).thenReturn(List.of(ticket()));
        when(tickets.count(any())).thenReturn(1L);

        PageResponse<Ticket> result = service.list(
                1, 20, TicketStatus.OPEN, "  VPN  ", "untrusted-column", "asc");

        assertThat(result.items()).containsExactly(ticket());
        ArgumentCaptor<TicketRepository.TicketQuery> queryCaptor =
                ArgumentCaptor.forClass(TicketRepository.TicketQuery.class);
        verify(tickets).list(queryCaptor.capture());
        TicketRepository.TicketQuery query = queryCaptor.getValue();
        assertThat(query.scope()).isEqualTo(TicketRepository.TicketScope.DEPARTMENT);
        assertThat(query.keyword()).isEqualTo("VPN");
        assertThat(query.sort()).isEqualTo("UPDATED_AT");
        assertThat(query.direction()).isEqualTo("ASC");
        assertThat(query.offset()).isEqualTo(20);
        assertThat(query.limit()).isEqualTo(20);
    }

    @Test
    void leadEngineerListsOperationalQueuesAcrossTheWholeOrganization() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(LEAD_ENGINEER);
        when(tickets.list(any())).thenReturn(List.of(ticket()));
        when(tickets.count(any())).thenReturn(1L);

        service.list(0, 20, null, null, TicketQueue.UNASSIGNED, "updatedAt", "desc");

        ArgumentCaptor<TicketRepository.TicketQuery> queryCaptor =
                ArgumentCaptor.forClass(TicketRepository.TicketQuery.class);
        verify(tickets).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().scope()).isEqualTo(TicketRepository.TicketScope.ALL);
        assertThat(queryCaptor.getValue().queue()).isEqualTo(TicketQueue.UNASSIGNED);
    }

    @Test
    void invisibleTicketIsReportedAsNotFoundToPreventIdentifierEnumeration() {
        CurrentUser employee = new CurrentUser(
                "employee-2", "employee", "员工", "department-2",
                Set.of("EMPLOYEE"), Set.of("TICKET_CREATE", "TICKET_READ_OWN"), 0);
        when(currentUserProvider.requireCurrentUser()).thenReturn(employee);
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket()));

        assertThatThrownBy(() -> service.get("ticket-1"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(404);
                    assertThat(exception.code()).isEqualTo("TICKET_NOT_FOUND");
                });
        verify(tickets, never()).listActivities(anyString());
    }

    @Test
    void invisibleTicketCannotBeMutatedThroughAProbedIdentifier() {
        CurrentUser outsider = new CurrentUser(
                "employee-2", "employee", "员工", "department-2",
                Set.of("EMPLOYEE"), Set.of("TICKET_READ_OWN"), 0);
        when(currentUserProvider.requireCurrentUser()).thenReturn(outsider);
        when(tickets.findByIdForUpdate("ticket-1")).thenReturn(Optional.of(ticket()));

        assertThatThrownBy(() -> service.changeStatus("ticket-1", TicketStatus.CANCELLED, 3, null))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(404);
                    assertThat(exception.code()).isEqualTo("TICKET_NOT_FOUND");
                });
        verify(tickets, never()).updateStatus(anyString(), any(), any(),
                org.mockito.ArgumentMatchers.anyLong(), any());
    }

    @Test
    void managerChangesStatusWithExpectedStateVersionTimelineAndAudit() {
        managerWithLockedTicket();
        when(tickets.updateStatus(
                        "ticket-1", TicketStatus.OPEN, TicketStatus.ASSIGNED, 3, NOW))
                .thenReturn(true);
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket()));

        service.changeStatus("ticket-1", TicketStatus.ASSIGNED, 3, "  已接单  ");

        ArgumentCaptor<TicketRepository.Activity> activityCaptor =
                ArgumentCaptor.forClass(TicketRepository.Activity.class);
        verify(tickets).addActivity(activityCaptor.capture());
        assertThat(activityCaptor.getValue().fromStatus()).isEqualTo(TicketStatus.OPEN);
        assertThat(activityCaptor.getValue().toStatus()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(activityCaptor.getValue().body()).isEqualTo("已接单");
        verify(auditService).recordSuccess(
                MANAGER, "TICKET", "TICKET_STATUS_CHANGED", "TICKET", "ticket-1",
                "工单状态已更新为 ASSIGNED");
    }

    @Test
    void requesterMayCancelOwnUntouchedOpenTicketButVersionConflictStopsOverwrite() {
        CurrentUser requester = new CurrentUser(
                "requester-1", "requester", "申请人", "department-1",
                Set.of("EMPLOYEE"), Set.of("TICKET_CREATE", "TICKET_READ_OWN"), 0);
        when(currentUserProvider.requireCurrentUser()).thenReturn(requester);
        when(tickets.findByIdForUpdate("ticket-1")).thenReturn(Optional.of(ticket()));

        assertThatThrownBy(() -> service.changeStatus("ticket-1", TicketStatus.CANCELLED, 2, null))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("TICKET_VERSION_CONFLICT"));
        verify(tickets, never()).updateStatus(
                anyString(), any(), any(), org.mockito.ArgumentMatchers.anyLong(), any());
    }

    @Test
    void visibleUserCanCommentAndDashboardUsesAuthorizationScope() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket()));
        service.comment("ticket-1", "  请补充日志  ");
        ArgumentCaptor<TicketRepository.Activity> activityCaptor =
                ArgumentCaptor.forClass(TicketRepository.Activity.class);
        verify(tickets).addActivity(activityCaptor.capture());
        assertThat(activityCaptor.getValue().body()).isEqualTo("请补充日志");

        when(tickets.dashboardCounts(
                        TicketRepository.TicketScope.DEPARTMENT,
                        MANAGER.id(), MANAGER.departmentId(), NOW, NOW.minusSeconds(7 * 86400L)))
                .thenReturn(new TicketRepository.DashboardCounts(4, 1, 2, 1, 1, 3));
        when(tickets.dailyTrend(
                        TicketRepository.TicketScope.DEPARTMENT,
                        MANAGER.id(), MANAGER.departmentId(), NOW.minusSeconds(6 * 86400L)))
                .thenReturn(List.of(new TicketRepository.DailyTrend("2026-07-11", 2, 1)));
        when(tickets.list(any())).thenReturn(List.of(ticket()));

        TicketService.Dashboard dashboard = service.dashboard();

        assertThat(dashboard.openTickets()).isEqualTo(4);
        assertThat(dashboard.slaAtRiskTickets()).isEqualTo(1);
        assertThat(dashboard.workspaceMode()).isEqualTo(TicketService.WorkspaceMode.ENGINEER);
        assertThat(dashboard.scopeLabel()).isEqualTo("本部门工单");
        assertThat(dashboard.unassignedTickets()).isEqualTo(2);
        assertThat(dashboard.assignedToMeTickets()).isEqualTo(1);
        assertThat(dashboard.waitingRequesterTickets()).isEqualTo(1);
        assertThat(dashboard.resolvedLast7Days()).isEqualTo(3);
        assertThat(dashboard.recentTickets()).containsExactly(ticket());
    }

    @Test
    void leadEngineerDashboardUsesDedicatedWorkspaceAndGlobalScope() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(LEAD_ENGINEER);
        when(tickets.dashboardCounts(
                        TicketRepository.TicketScope.ALL,
                        LEAD_ENGINEER.id(), LEAD_ENGINEER.departmentId(), NOW,
                        NOW.minusSeconds(7 * 86400L)))
                .thenReturn(new TicketRepository.DashboardCounts(10, 3, 4, 2, 1, 5));
        when(tickets.dailyTrend(
                        TicketRepository.TicketScope.ALL,
                        LEAD_ENGINEER.id(), LEAD_ENGINEER.departmentId(),
                        NOW.minusSeconds(6 * 86400L)))
                .thenReturn(List.of());
        when(tickets.list(any())).thenReturn(List.of(ticket()));

        TicketService.Dashboard dashboard = service.dashboard();

        assertThat(dashboard.workspaceMode()).isEqualTo(TicketService.WorkspaceMode.LEAD_ENGINEER);
        assertThat(dashboard.scopeLabel()).isEqualTo("全组织工单");
        ArgumentCaptor<TicketRepository.TicketQuery> queryCaptor =
                ArgumentCaptor.forClass(TicketRepository.TicketQuery.class);
        verify(tickets).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().scope()).isEqualTo(TicketRepository.TicketScope.ALL);
    }

    @Test
    void ticketCreationRequiresTheDedicatedPermissionBeforeClaimingIdempotency() {
        CurrentUser reader = new CurrentUser(
                "reader-1", "reader", "只读用户", "department-1",
                Set.of("EMPLOYEE"), Set.of("TICKET_READ_OWN"), 0);
        when(currentUserProvider.requireCurrentUser()).thenReturn(reader);

        assertThatThrownBy(() -> service.create(
                        new TicketService.CreateCommand("标题", "描述", "network", null),
                        "create-key", "MANUAL"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("TICKET_CREATE_FORBIDDEN");
                });
        verify(idempotency, never()).claim(anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void employeeCanReadRequestedQueueButCannotEnumerateOperationalQueues() {
        CurrentUser employee = new CurrentUser(
                "employee-1", "employee", "员工", "department-1",
                Set.of("EMPLOYEE"), Set.of("TICKET_READ_OWN"), 0);
        when(currentUserProvider.requireCurrentUser()).thenReturn(employee);
        when(tickets.list(any())).thenReturn(List.of());
        when(tickets.count(any())).thenReturn(0L);

        service.list(0, 20, null, null, TicketQueue.REQUESTED_BY_ME, "updatedAt", "desc");

        ArgumentCaptor<TicketRepository.TicketQuery> queryCaptor =
                ArgumentCaptor.forClass(TicketRepository.TicketQuery.class);
        verify(tickets).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().scope()).isEqualTo(TicketRepository.TicketScope.OWN);
        assertThat(queryCaptor.getValue().queue()).isEqualTo(TicketQueue.REQUESTED_BY_ME);

        assertThatThrownBy(() -> service.list(
                        0, 20, null, null, TicketQueue.UNASSIGNED, "updatedAt", "desc"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("TICKET_QUEUE_FORBIDDEN"));
    }

    @Test
    void agentTicketListHasAHardUpperBoundAndDetailReusesObjectAuthorization() {
        when(tickets.list(any())).thenReturn(List.of(ticket()));
        assertThat(service.listForAgent(MANAGER, 100)).containsExactly(ticket());
        ArgumentCaptor<TicketRepository.TicketQuery> queryCaptor =
                ArgumentCaptor.forClass(TicketRepository.TicketQuery.class);
        verify(tickets).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().limit()).isEqualTo(20);

        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket()));
        assertThat(service.getForAgent(MANAGER, "ticket-1")).isEqualTo(ticket());
    }

    private void managerWithLockedTicket() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        when(tickets.findByIdForUpdate("ticket-1")).thenReturn(Optional.of(ticket()));
    }

    private static Ticket ticket() {
        return new Ticket(
                "ticket-1",
                "IT-20260711-0001",
                "VPN 无法连接",
                "客户端提示认证失败",
                "network",
                "网络与访问",
                TicketPriority.HIGH,
                TicketStatus.OPEN,
                "requester-1",
                "申请人",
                "department-1",
                "研发部",
                null,
                null,
                NOW.plusSeconds(3600),
                null,
                NOW.minusSeconds(60),
                NOW.minusSeconds(60),
                3);
    }

    private static UserIdentity identity(
            String id, String departmentId, UserStatus status, Set<String> roles) {
        return new UserIdentity(
                id,
                id,
                "工程师",
                id + "@example.test",
                "password-hash",
                departmentId,
                "部门",
                status,
                0,
                roles,
                Set.of("TICKET_MANAGE"));
    }

    private static String requestHash(TicketService.CreateCommand command) {
        String canonical = command.title().strip() + '\n' + command.description().strip() + '\n'
                + command.categoryId() + '\n' + String.valueOf(command.priority());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
