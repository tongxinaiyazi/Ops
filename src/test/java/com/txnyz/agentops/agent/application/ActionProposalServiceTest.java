package com.txnyz.agentops.agent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.servicerequest.application.ServiceRequestService;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import com.txnyz.agentops.ticket.application.TicketService;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class ActionProposalServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-11T08:00:00Z");
    private static final CurrentUser USER = new CurrentUser(
            "user-1", "employee", "演示员工", "department-1",
            Set.of("EMPLOYEE"), Set.of("AGENT_USE"), 0);

    @Mock
    private AgentRepository repository;
    @Mock
    private TicketService ticketService;
    @Mock
    private ServiceRequestService serviceRequestService;
    @Mock
    private CurrentUserProvider currentUserProvider;
    @Mock
    private AgentToolService tools;
    @Mock
    private ObjectMapper objectMapper;
    @Mock
    private AuditService auditService;

    private ActionProposalService service;
    private RecordingTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        transactionManager = new RecordingTransactionManager();
        service = new ActionProposalService(
                repository,
                ticketService,
                serviceRequestService,
                currentUserProvider,
                tools,
                objectMapper,
                new TransactionTemplate(transactionManager),
                auditService,
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(currentUserProvider.requireCurrentUser()).thenReturn(USER);
    }

    @Test
    void repeatedConfirmationReturnsTheFrozenExecutedResultWithoutRepeatingTheWrite() {
        AgentRepository.ActionProposal executed = proposal("EXECUTED", NOW.plusSeconds(60), "hash", 1);
        when(repository.findProposalForUpdate(executed.id())).thenReturn(Optional.of(executed));

        AgentRepository.ActionProposal result = service.confirm(executed.id());

        assertThat(result.executedResourceId()).isEqualTo("ticket-1");
        verify(ticketService, never()).create(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
        assertThat(transactionManager.commits).isEqualTo(1);
        assertThat(transactionManager.rollbacks).isZero();
    }

    @Test
    void expiredProposalIsPersistentlyExpiredAndCannotExecute() {
        AgentRepository.ActionProposal expired = proposal("PENDING", NOW.minusMillis(1), "hash", 0);
        when(repository.findProposalForUpdate(expired.id())).thenReturn(Optional.of(expired));
        when(repository.markProposalExpired(expired.id(), 0, NOW)).thenReturn(true);

        assertThatThrownBy(() -> service.confirm(expired.id()))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(410);
                    assertThat(exception.code()).isEqualTo("PROPOSAL_EXPIRED");
                });
        verify(repository).markProposalExpired(expired.id(), 0, NOW);
        verify(ticketService, never()).create(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
        assertThat(transactionManager.commits).isEqualTo(1);
        assertThat(transactionManager.rollbacks).isZero();
    }

    @Test
    void tamperedFrozenPayloadIsRejectedBeforeTheBusinessService() {
        AgentRepository.ActionProposal pending = proposal("PENDING", NOW.plusSeconds(60), "wrong-hash", 0);
        AgentToolService.NormalizedTicketArguments arguments = new AgentToolService.NormalizedTicketArguments(
                "VPN 认证失败", "MFA 失败", "network", TicketPriority.HIGH);
        when(repository.findProposalForUpdate(pending.id())).thenReturn(Optional.of(pending));
        when(objectMapper.readValue(
                        pending.normalizedArguments(), AgentToolService.NormalizedTicketArguments.class))
                .thenReturn(arguments);
        when(tools.json(arguments)).thenReturn("canonical-payload");

        assertThatThrownBy(() -> service.confirm(pending.id()))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("PROPOSAL_PAYLOAD_CHANGED"));
        verify(ticketService, never()).create(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
        assertThat(transactionManager.commits).isZero();
        assertThat(transactionManager.rollbacks).isEqualTo(1);
    }

    @Test
    void businessApiFailureRollsBackInsteadOfCommittingPartialIdempotencyState() {
        String canonical = "canonical-ticket";
        AgentRepository.ActionProposal pending = proposal(
                "PENDING", NOW.plusSeconds(60), sha256(canonical), 0);
        AgentToolService.NormalizedTicketArguments arguments = new AgentToolService.NormalizedTicketArguments(
                "VPN 认证失败", "MFA 失败", "network", TicketPriority.HIGH);
        when(repository.findProposalForUpdate(pending.id())).thenReturn(Optional.of(pending));
        when(objectMapper.readValue(
                        pending.normalizedArguments(), AgentToolService.NormalizedTicketArguments.class))
                .thenReturn(arguments);
        when(tools.json(arguments)).thenReturn(canonical);
        when(ticketService.create(any(), eq(pending.executionIdempotencyKey()), eq("AGENT_PROPOSAL")))
                .thenThrow(ApiException.badRequest("CATEGORY_INVALID", "工单分类无效"));

        assertThatThrownBy(() -> service.confirm(pending.id()))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("CATEGORY_INVALID"));

        verify(repository, never()).markProposalExecuted(
                eq(pending.id()), eq(pending.version()), any(), eq(NOW));
        assertThat(transactionManager.commits).isZero();
        assertThat(transactionManager.rollbacks).isEqualTo(1);
    }

    @Test
    void confirmedServiceRequestProposalExecutesTheOrdinaryIdempotentApplicationService() {
        String canonical = "canonical-service-request";
        AgentRepository.ActionProposal pending = serviceProposal(
                "PENDING", NOW.plusSeconds(60), sha256(canonical), 0, null);
        AgentRepository.ActionProposal executed = serviceProposal(
                "EXECUTED", NOW.plusSeconds(60), sha256(canonical), 1, "request-1");
        AgentToolService.NormalizedServiceRequestArguments arguments =
                new AgentToolService.NormalizedServiceRequestArguments(
                        "catalog-1", "IDE 专业版许可证", "项目开发需要",
                        LocalDate.parse("2026-07-20"));
        ServiceRequest request = serviceRequest();
        when(repository.findProposalForUpdate(pending.id())).thenReturn(Optional.of(pending), Optional.of(executed));
        when(objectMapper.readValue(
                        pending.normalizedArguments(),
                        AgentToolService.NormalizedServiceRequestArguments.class))
                .thenReturn(arguments);
        when(tools.json(arguments)).thenReturn(canonical);
        when(serviceRequestService.create(any(ServiceRequestService.CreateCommand.class),
                eq(pending.executionIdempotencyKey()), eq("AGENT_PROPOSAL")))
                .thenReturn(request);
        when(repository.markProposalExecuted(pending.id(), pending.version(), request.id(), NOW))
                .thenReturn(true);
        when(repository.findRun(pending.runId())).thenReturn(Optional.of(run()));

        AgentRepository.ActionProposal result = service.confirm(pending.id());

        assertThat(result.executedResourceId()).isEqualTo("request-1");
        verify(serviceRequestService).create(
                org.mockito.ArgumentMatchers.argThat(command ->
                        command.catalogItemId().equals("catalog-1")
                                && command.neededBy().equals(LocalDate.parse("2026-07-20"))),
                eq(pending.executionIdempotencyKey()), eq("AGENT_PROPOSAL"));
        verify(repository).markProposalExecuted(pending.id(), 0, "request-1", NOW);
        verify(auditService).recordSuccess(
                USER, "AGENT", "AGENT_PROPOSAL_EXECUTED", "ACTION_PROPOSAL", pending.id(),
                "服务申请提案已由用户确认并提交");
    }

    private static AgentRepository.ActionProposal proposal(
            String state, Instant expiresAt, String payloadHash, long version) {
        return new AgentRepository.ActionProposal(
                "proposal-1",
                "run-1",
                USER.id(),
                "propose_create_ticket",
                "v1",
                state,
                "{\"title\":\"VPN\"}",
                "{\"title\":\"VPN\"}",
                payloadHash,
                "proposal-proposal-1",
                expiresAt,
                state.equals("PENDING") ? null : NOW,
                state.equals("EXECUTED") ? "ticket-1" : null,
                version,
                NOW.minusSeconds(60));
    }

    private static AgentRepository.ActionProposal serviceProposal(
            String state, Instant expiresAt, String payloadHash, long version, String resourceId) {
        return new AgentRepository.ActionProposal(
                "proposal-service-1", "run-1", USER.id(), "propose_service_request", "v1",
                state, "{\"catalogItemId\":\"catalog-1\"}",
                "{\"catalogItemId\":\"catalog-1\"}", payloadHash,
                "proposal-service-1", expiresAt, state.equals("PENDING") ? null : NOW,
                resourceId, version, NOW.minusSeconds(60));
    }

    private static AgentRepository.AgentRun run() {
        return new AgentRepository.AgentRun(
                "run-1", "conversation-1", USER.id(),
                com.txnyz.agentops.agent.domain.AgentRunState.WAITING_CONFIRMATION,
                "fake", "agent-system-v3", "service-desk-tools-v3", 1,
                10, 5, null, NOW.minusSeconds(30), null, 0, NOW.minusSeconds(30));
    }

    private static ServiceRequest serviceRequest() {
        return new ServiceRequest(
                "request-1", "SR-20260711-0001", "catalog-1", "SOFTWARE_LICENSE",
                "软件许可证申请", "软件与账号", true, "category-1", "IDE 专业版许可证",
                "项目开发需要", LocalDate.parse("2026-07-20"), NOW.plusSeconds(86400),
                ServiceRequestStatus.PENDING_APPROVAL, "AGENT_PROPOSAL", USER.id(), USER.displayName(),
                USER.departmentId(), "研发部", null, null, null, null, null, null, null, null,
                null, null, null, NOW, NOW, 0);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static final class RecordingTransactionManager implements PlatformTransactionManager {

        private int commits;
        private int rollbacks;

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            commits++;
        }

        @Override
        public void rollback(TransactionStatus status) {
            rollbacks++;
        }
    }
}
