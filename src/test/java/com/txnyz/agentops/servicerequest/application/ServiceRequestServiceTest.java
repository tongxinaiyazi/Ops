package com.txnyz.agentops.servicerequest.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.servicerequest.domain.ServiceCatalogItem;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import com.txnyz.agentops.ticket.application.TicketService;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServiceRequestServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-14T04:00:00Z");
    private static final LocalDate NEEDED_BY = LocalDate.parse("2026-07-20");
    private static final CurrentUser EMPLOYEE = user(
            "employee-1", "department-1", Set.of("EMPLOYEE"),
            Set.of("SERVICE_REQUEST_CREATE", "SERVICE_REQUEST_READ_OWN"));
    private static final CurrentUser APPROVER = user(
            "approver-1", "department-1", Set.of("APPROVER"),
            Set.of("SERVICE_REQUEST_CREATE", "SERVICE_REQUEST_READ_OWN", "SERVICE_REQUEST_APPROVE"));
    private static final CurrentUser ENGINEER = user(
            "engineer-1", "department-1", Set.of("ENGINEER"),
            Set.of("SERVICE_REQUEST_CREATE", "SERVICE_REQUEST_READ_OWN", "SERVICE_REQUEST_FULFILL"));
    private static final CurrentUser LEAD = user(
            "lead-1", "department-2", Set.of("LEAD_ENGINEER"),
            Set.of("SERVICE_REQUEST_READ_OWN", "SERVICE_REQUEST_FULFILL", "SERVICE_REQUEST_FULFILL_ALL"));

    @Mock
    private ServiceRequestRepository requests;
    @Mock
    private ServiceRequestIdempotencyRepository idempotency;
    @Mock
    private CurrentUserProvider currentUserProvider;
    @Mock
    private TicketService ticketService;
    @Mock
    private AuditService auditService;

    private ServiceRequestService service;

    @BeforeEach
    void setUp() {
        service = new ServiceRequestService(
                requests,
                idempotency,
                new ServiceRequestAccessPolicy(),
                currentUserProvider,
                ticketService,
                auditService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void catalogCanBeReadWithAnExplicitAgentPrincipalWithoutSecurityContext() {
        when(requests.listCatalogItems()).thenReturn(List.of(catalog(true)));

        assertThat(service.catalogViewsForAgent(EMPLOYEE))
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.code()).isEqualTo("SOFTWARE_LICENSE");
                    assertThat(item.enabled()).isTrue();
                });

        CurrentUser unauthorized = user("reader", "department-1", Set.of(), Set.of());
        assertThatThrownBy(() -> service.catalogViewsForAgent(unauthorized))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("SERVICE_CATALOG_READ_FORBIDDEN"));
    }

    @Test
    void createPersistsApprovalStateIdempotencyTimelineAndAudit() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE);
        ServiceRequestService.CreateCommand command = command();
        when(idempotency.claim(
                        anyString(), eq(EMPLOYEE.id()), eq("request-key-0001"), anyString(),
                        eq(NOW.plusSeconds(86400))))
                .thenReturn(true);
        when(requests.findCatalogItem("catalog-1")).thenReturn(Optional.of(catalog(true)));

        ServiceRequest created = service.create(command, "request-key-0001", "MANUAL");

        ArgumentCaptor<ServiceRequest> requestCaptor = ArgumentCaptor.forClass(ServiceRequest.class);
        verify(requests).insert(requestCaptor.capture());
        ServiceRequest persisted = requestCaptor.getValue();
        assertThat(created).isEqualTo(persisted);
        assertThat(persisted.requestNo()).startsWith("SR-20260714-");
        assertThat(persisted.status()).isEqualTo(ServiceRequestStatus.PENDING_APPROVAL);
        assertThat(persisted.source()).isEqualTo("MANUAL");
        assertThat(persisted.requesterId()).isEqualTo(EMPLOYEE.id());
        assertThat(persisted.neededBy()).isEqualTo(NEEDED_BY);
        assertThat(persisted.targetDueAt()).isEqualTo(NOW.plusSeconds(24 * 3600));
        ArgumentCaptor<ServiceRequestRepository.Activity> activityCaptor =
                ArgumentCaptor.forClass(ServiceRequestRepository.Activity.class);
        verify(requests).addActivity(activityCaptor.capture());
        assertThat(activityCaptor.getValue().toStatus()).isEqualTo(ServiceRequestStatus.PENDING_APPROVAL);
        verify(idempotency).complete(anyString(), eq(persisted.id()));
        verify(auditService).recordSuccess(
                EMPLOYEE, "SERVICE_REQUEST", "SERVICE_REQUEST_CREATED",
                "SERVICE_REQUEST", persisted.id(), "服务申请已提交");
    }

    @Test
    void nonApprovalCatalogStartsApprovedAndAgentSourceIsPersisted() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE);
        when(idempotency.claim(anyString(), anyString(), anyString(), anyString(), any())).thenReturn(true);
        when(requests.findCatalogItem("catalog-1")).thenReturn(Optional.of(catalog(false)));

        ServiceRequest created = service.create(command(), "agent-key-0001", "AGENT_PROPOSAL");

        assertThat(created.status()).isEqualTo(ServiceRequestStatus.APPROVED);
        assertThat(created.source()).isEqualTo("AGENT_PROPOSAL");
    }

    @Test
    void createUsesTheSameNormalizedValuesForHashLookupAndPersistence() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE);
        when(idempotency.claim(anyString(), anyString(), anyString(), anyString(), any())).thenReturn(true);
        when(requests.findCatalogItem("catalog-1")).thenReturn(Optional.of(catalog(true)));
        ServiceRequestService.CreateCommand command = new ServiceRequestService.CreateCommand(
                "  catalog-1  ", "  IDE 授权  ", "  项目开发需要  ", NEEDED_BY);

        ServiceRequest created = service.create(command, "normalized-key-0001");

        verify(requests).findCatalogItem("catalog-1");
        assertThat(created.subject()).isEqualTo("IDE 授权");
        assertThat(created.justification()).isEqualTo("项目开发需要");
    }

    @Test
    void repeatedCreateReturnsOriginalAndDifferentPayloadConflicts() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE);
        ServiceRequestService.CreateCommand command = command();
        String hash = requestHash(command, "MANUAL");
        ServiceRequest existing = request(ServiceRequestStatus.PENDING_APPROVAL, 0, EMPLOYEE.id(), "department-1", null);
        when(idempotency.claim(anyString(), eq(EMPLOYEE.id()), eq("same-key-0001"), eq(hash), any()))
                .thenReturn(false);
        when(idempotency.find(EMPLOYEE.id(), "same-key-0001"))
                .thenReturn(Optional.of(new ServiceRequestIdempotencyRepository.Record(
                        "claim-1", hash, "COMPLETED", existing.id())));
        when(requests.findById(existing.id())).thenReturn(Optional.of(existing));

        assertThat(service.create(command, "same-key-0001")).isEqualTo(existing);

        when(idempotency.find(EMPLOYEE.id(), "same-key-0001"))
                .thenReturn(Optional.of(new ServiceRequestIdempotencyRepository.Record(
                        "claim-1", "f".repeat(64), "COMPLETED", existing.id())));
        assertThatThrownBy(() -> service.create(command, "same-key-0001"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void createValidatesPermissionSourceDateAndCatalogBeforeWriting() {
        CurrentUser unauthorized = user("reader", "department-1", Set.of(), Set.of("SERVICE_REQUEST_READ_OWN"));
        when(currentUserProvider.requireCurrentUser()).thenReturn(unauthorized);
        assertThatThrownBy(() -> service.create(command(), "request-key-0002"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_CREATE_FORBIDDEN"));
        verify(idempotency, never()).claim(anyString(), anyString(), anyString(), anyString(), any());

        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE);
        assertThatThrownBy(() -> service.create(command(), "request-key-0002", "MODEL_DIRECT"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_SOURCE_INVALID"));
        ServiceRequestService.CreateCommand expired = new ServiceRequestService.CreateCommand(
                "catalog-1", "IDE 授权", "项目开发需要", LocalDate.parse("2026-07-14"));
        assertThatThrownBy(() -> service.create(expired, "request-key-0003"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_NEEDED_BY_INVALID"));
    }

    @Test
    void queuesApplyOwnerDepartmentAndGlobalScopes() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(APPROVER, LEAD);
        when(requests.list(any())).thenReturn(List.of());
        when(requests.count(any())).thenReturn(0L);

        service.list(0, 20, ServiceRequestQueue.APPROVAL, null, "  license  ");
        ArgumentCaptor<ServiceRequestRepository.Query> queryCaptor =
                ArgumentCaptor.forClass(ServiceRequestRepository.Query.class);
        verify(requests).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().allDepartments()).isFalse();
        assertThat(queryCaptor.getValue().departmentId()).isEqualTo("department-1");
        assertThat(queryCaptor.getValue().keyword()).isEqualTo("license");

        service.list(0, 20, ServiceRequestQueue.FULFILLMENT, null, null);
        verify(requests, org.mockito.Mockito.times(2)).list(queryCaptor.capture());
        assertThat(queryCaptor.getAllValues().getLast().allDepartments()).isTrue();
    }

    @Test
    void listRejectsAnOffsetThatCannotBeRepresented() {
        assertThatThrownBy(() -> service.list(
                        Integer.MAX_VALUE, 2, ServiceRequestQueue.MY, null, null))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_PAGE_INVALID"));

        verify(currentUserProvider, never()).requireCurrentUser();
        verify(requests, never()).list(any());
    }

    @Test
    void agentListIsAlwaysOwnerScopedAndHasAHardLimit() {
        when(requests.list(any())).thenReturn(List.of());

        service.listForAgent(EMPLOYEE, 100);

        ArgumentCaptor<ServiceRequestRepository.Query> queryCaptor =
                ArgumentCaptor.forClass(ServiceRequestRepository.Query.class);
        verify(requests).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().queue()).isEqualTo(ServiceRequestQueue.MY);
        assertThat(queryCaptor.getValue().userId()).isEqualTo(EMPLOYEE.id());
        assertThat(queryCaptor.getValue().limit()).isEqualTo(20);
    }

    @Test
    void detailHidesCrossDepartmentRequestFromAnEmployee() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE);
        when(requests.findById("request-1"))
                .thenReturn(Optional.of(request(
                        ServiceRequestStatus.PENDING_APPROVAL, 0, "someone-else", "department-2", null)));

        assertThatThrownBy(() -> service.get("request-1"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(404);
                    assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_NOT_FOUND");
                });
    }

    @Test
    void approverCanApproveOnlyDepartmentRequestWithOptimisticLocking() {
        ServiceRequest pending = request(
                ServiceRequestStatus.PENDING_APPROVAL, 2, EMPLOYEE.id(), "department-1", null);
        when(currentUserProvider.requireCurrentUser()).thenReturn(APPROVER);
        when(requests.findByIdForUpdate(pending.id())).thenReturn(Optional.of(pending));
        when(requests.decide(
                        pending.id(), ServiceRequestStatus.PENDING_APPROVAL, ServiceRequestStatus.APPROVED,
                        APPROVER.id(), "预算已确认", 2, NOW))
                .thenReturn(true);
        ServiceRequest approved = request(
                ServiceRequestStatus.APPROVED, 3, EMPLOYEE.id(), "department-1", null);
        when(requests.findById(pending.id())).thenReturn(Optional.of(approved));

        assertThat(service.decide(
                        pending.id(), ServiceRequestService.ApprovalDecision.APPROVE, 2, "  预算已确认  "))
                .isEqualTo(approved);
        verify(auditService).recordSuccess(
                APPROVER, "SERVICE_REQUEST", "SERVICE_REQUEST_APPROVED",
                "SERVICE_REQUEST", pending.id(), "服务申请已批准");
    }

    @Test
    void approverCannotApproveOwnRequestEvenWithAdministrativeAuthority() {
        CurrentUser administrator = user(
                "admin-1", "department-1", Set.of("ADMIN"),
                Set.of("SERVICE_REQUEST_APPROVE"));
        ServiceRequest own = request(
                ServiceRequestStatus.PENDING_APPROVAL, 0, administrator.id(), "department-1", null);
        when(currentUserProvider.requireCurrentUser()).thenReturn(administrator);
        when(requests.findByIdForUpdate(own.id())).thenReturn(Optional.of(own));

        assertThatThrownBy(() -> service.decide(
                        own.id(), ServiceRequestService.ApprovalDecision.APPROVE, 0, null))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_SELF_APPROVAL_FORBIDDEN");
                });
        verify(requests, never()).decide(anyString(), any(), any(), anyString(), any(), anyLong(), any());
    }

    @Test
    void rejectionRequiresAReasonAndVersionConflictPreventsUpdate() {
        ServiceRequest pending = request(
                ServiceRequestStatus.PENDING_APPROVAL, 2, EMPLOYEE.id(), "department-1", null);
        when(currentUserProvider.requireCurrentUser()).thenReturn(APPROVER);
        when(requests.findByIdForUpdate(pending.id())).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.decide(
                        pending.id(), ServiceRequestService.ApprovalDecision.REJECT, 2, " "))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_REJECTION_COMMENT_REQUIRED"));
        assertThatThrownBy(() -> service.decide(
                        pending.id(), ServiceRequestService.ApprovalDecision.APPROVE, 1, null))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_VERSION_CONFLICT"));
        verify(requests, never()).decide(anyString(), any(), any(), anyString(), any(), eq(2L), any());
    }

    @Test
    void engineerStartsFulfillmentThroughTicketApplicationPort() {
        ServiceRequest approved = request(
                ServiceRequestStatus.APPROVED, 3, EMPLOYEE.id(), "department-1", null);
        Ticket ticket = ticket();
        when(currentUserProvider.requireCurrentUser()).thenReturn(ENGINEER);
        when(requests.findByIdForUpdate(approved.id())).thenReturn(Optional.of(approved));
        when(ticketService.createForServiceRequest(any())).thenReturn(ticket);
        when(requests.startFulfillment(approved.id(), ENGINEER.id(), ticket.id(), 3, NOW)).thenReturn(true);
        ServiceRequest fulfilling = request(
                ServiceRequestStatus.FULFILLING, 4, EMPLOYEE.id(), "department-1", ENGINEER.id());
        when(requests.findById(approved.id())).thenReturn(Optional.of(fulfilling));

        assertThat(service.startFulfillment(approved.id(), 3)).isEqualTo(fulfilling);

        ArgumentCaptor<TicketService.ServiceRequestTicketCommand> ticketCommand =
                ArgumentCaptor.forClass(TicketService.ServiceRequestTicketCommand.class);
        verify(ticketService).createForServiceRequest(ticketCommand.capture());
        assertThat(ticketCommand.getValue().requesterId()).isEqualTo(EMPLOYEE.id());
        assertThat(ticketCommand.getValue().categoryId()).isEqualTo("ticket-category-1");
        verify(auditService).recordSuccess(
                ENGINEER, "SERVICE_REQUEST", "SERVICE_REQUEST_FULFILLMENT_STARTED",
                "SERVICE_REQUEST", approved.id(), "服务申请已进入履约阶段");
    }

    @Test
    void onlyAssignedEngineerOrGlobalFulfillerCanComplete() {
        ServiceRequest fulfilling = request(
                ServiceRequestStatus.FULFILLING, 4, EMPLOYEE.id(), "department-1", "engineer-2");
        when(currentUserProvider.requireCurrentUser()).thenReturn(ENGINEER, LEAD);
        when(requests.findByIdForUpdate(fulfilling.id())).thenReturn(Optional.of(fulfilling));

        assertThatThrownBy(() -> service.complete(fulfilling.id(), 4, "已交付"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_ASSIGNEE_REQUIRED"));

        when(requests.complete(fulfilling.id(), "已交付并确认", 4, NOW)).thenReturn(true);
        ServiceRequest completed = request(
                ServiceRequestStatus.COMPLETED, 5, EMPLOYEE.id(), "department-1", "engineer-2");
        when(requests.findById(fulfilling.id())).thenReturn(Optional.of(completed));
        assertThat(service.complete(fulfilling.id(), 4, " 已交付并确认 ")).isEqualTo(completed);
    }

    @Test
    void requesterCanCancelBeforeFulfillmentButNotAfterItStarts() {
        ServiceRequest approved = request(
                ServiceRequestStatus.APPROVED, 1, EMPLOYEE.id(), "department-1", null);
        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE);
        when(requests.findByIdForUpdate(approved.id())).thenReturn(Optional.of(approved));
        when(requests.cancel(
                        approved.id(), ServiceRequestStatus.APPROVED, "不再需要", 1, NOW))
                .thenReturn(true);
        ServiceRequest cancelled = request(
                ServiceRequestStatus.CANCELLED, 2, EMPLOYEE.id(), "department-1", null);
        when(requests.findById(approved.id())).thenReturn(Optional.of(cancelled));

        assertThat(service.cancel(approved.id(), 1, " 不再需要 ")).isEqualTo(cancelled);

        ServiceRequest fulfilling = request(
                ServiceRequestStatus.FULFILLING, 2, EMPLOYEE.id(), "department-1", ENGINEER.id());
        when(requests.findByIdForUpdate(approved.id())).thenReturn(Optional.of(fulfilling));
        assertThatThrownBy(() -> service.cancel(approved.id(), 2, "中止"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("SERVICE_REQUEST_TRANSITION_INVALID"));
    }

    private static ServiceRequestService.CreateCommand command() {
        return new ServiceRequestService.CreateCommand(
                "catalog-1", "IDE 专业版授权", "项目开发需要专业版调试工具", NEEDED_BY);
    }

    private static ServiceCatalogItem catalog(boolean approvalRequired) {
        return new ServiceCatalogItem(
                "catalog-1", "SOFTWARE_LICENSE", "软件许可证申请", "申请企业软件授权",
                "软件与账号", approvalRequired, "ticket-category-1", 24, true);
    }

    private static ServiceRequest request(
            ServiceRequestStatus status,
            long version,
            String requesterId,
            String departmentId,
            String assigneeId) {
        return new ServiceRequest(
                "request-1", "SR-20260714-0001", "catalog-1", "SOFTWARE_LICENSE",
                "软件许可证申请", "软件与账号", true, "ticket-category-1",
                "IDE 专业版授权", "项目开发需要专业版调试工具", NEEDED_BY,
                NOW.plusSeconds(86400), status, "MANUAL", requesterId, "申请人", departmentId,
                "总部信息技术部", null, null, null, null, assigneeId,
                assigneeId == null ? null : "履约工程师", null, null, null, null, null,
                NOW.minusSeconds(60), NOW.minusSeconds(60), version);
    }

    private static Ticket ticket() {
        return new Ticket(
                "ticket-1", "IT-20260714-0001", "IDE 专业版授权", "履约说明",
                "ticket-category-1", "软件服务", TicketPriority.MEDIUM, TicketStatus.ASSIGNED,
                EMPLOYEE.id(), EMPLOYEE.displayName(), EMPLOYEE.departmentId(), "总部信息技术部",
                ENGINEER.id(), ENGINEER.displayName(), NOW.plusSeconds(86400), null, NOW, NOW, 0);
    }

    private static CurrentUser user(
            String id, String departmentId, Set<String> roles, Set<String> permissions) {
        return new CurrentUser(id, id, id, departmentId, roles, permissions, 0);
    }

    private static String requestHash(ServiceRequestService.CreateCommand command, String source) {
        String canonical = command.catalogItemId().strip() + '\n'
                + command.subject().strip() + '\n'
                + command.justification().strip() + '\n'
                + String.valueOf(command.neededBy()) + '\n'
                + source;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
