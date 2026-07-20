package com.txnyz.agentops.agent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.agent.domain.AgentRunState;
import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class AgentServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-12T00:00:00Z");
    private static final CurrentUser USER = new CurrentUser(
            "user-1", "employee", "演示员工", "department-1",
            Set.of("EMPLOYEE"), Set.of("AGENT_USE"), 0);

    @Mock
    private AgentRepository repository;
    @Mock
    private AgentOrchestrator orchestrator;
    @Mock
    private CurrentUserProvider currentUserProvider;
    @Mock
    private ExecutorService executor;
    @Mock
    private AuditService auditService;

    private AgentService service;

    @BeforeEach
    void setUp() {
        service = new AgentService(
                repository,
                orchestrator,
                currentUserProvider,
                executor,
                auditService,
                Clock.fixed(NOW, ZoneOffset.UTC));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void authorizedUserCreatesAQueuedRunAndExecutionStartsOnlyAfterCommit() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(USER);
        when(orchestrator.available()).thenReturn(true);
        when(orchestrator.modelName()).thenReturn("step-3.7-flash");
        when(repository.claimRunIdempotency(
                        anyString(), eq(USER.id()), eq("key-1"), anyString(), eq(NOW.plusSeconds(86400))))
                .thenReturn(true);
        String message = "A".repeat(60);

        AgentService.StartResult result = service.start(null, "  " + message + "  ", "key-1");

        ArgumentCaptor<AgentRepository.Conversation> conversationCaptor =
                ArgumentCaptor.forClass(AgentRepository.Conversation.class);
        ArgumentCaptor<AgentRepository.AgentRun> runCaptor =
                ArgumentCaptor.forClass(AgentRepository.AgentRun.class);
        ArgumentCaptor<AgentRepository.Message> messageCaptor =
                ArgumentCaptor.forClass(AgentRepository.Message.class);
        verify(repository).insertConversation(conversationCaptor.capture());
        verify(repository).insertRun(runCaptor.capture());
        verify(repository).insertMessage(messageCaptor.capture());
        AgentRepository.Conversation conversation = conversationCaptor.getValue();
        AgentRepository.AgentRun run = runCaptor.getValue();
        assertThat(conversation.title()).hasSize(50);
        assertThat(run.conversationId()).isEqualTo(conversation.id());
        assertThat(run.ownerId()).isEqualTo(USER.id());
        assertThat(run.state()).isEqualTo(AgentRunState.QUEUED);
        assertThat(run.model()).isEqualTo("step-3.7-flash");
        assertThat(run.promptVersion()).isEqualTo("agent-system-v3");
        assertThat(run.toolsetVersion()).isEqualTo("service-desk-tools-v3");
        assertThat(messageCaptor.getValue().content()).isEqualTo(message);
        assertThat(result).isEqualTo(new AgentService.StartResult(
                run.id(), conversation.id(), AgentRunState.QUEUED));
        verify(repository).completeRunIdempotency(anyString(), eq(run.id()));
        verify(auditService).recordSuccess(
                USER, "AGENT", "AGENT_RUN_STARTED", "AGENT_RUN", run.id(), "受控 Agent 运行已创建");
        verify(executor, never()).submit(any(Runnable.class));

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
        ArgumentCaptor<Runnable> runnableCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(executor).submit(runnableCaptor.capture());
        runnableCaptor.getValue().run();
        verify(orchestrator).run(run, USER, message);
    }

    @Test
    void existingConversationMustBelongToTheCurrentUser() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(USER);
        when(orchestrator.available()).thenReturn(true);
        when(repository.claimRunIdempotency(anyString(), eq(USER.id()), eq("key-1"), anyString(), any()))
                .thenReturn(true);
        AgentRepository.Conversation foreign = conversation("conversation-1", "other-user");
        when(repository.findConversation(foreign.id())).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> service.start(foreign.id(), "请检查 VPN", "key-1"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(404);
                    assertThat(exception.code()).isEqualTo("CONVERSATION_NOT_FOUND");
                });
        verify(repository, never()).insertRun(any());
    }

    @Test
    void repeatedIdempotentRequestReturnsTheOriginalOwnedRun() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(USER);
        when(orchestrator.available()).thenReturn(true);
        String requestHash = sha256("null\n请检查 VPN");
        when(repository.claimRunIdempotency(
                        anyString(), eq(USER.id()), eq("key-1"), eq(requestHash), any()))
                .thenReturn(false);
        when(repository.findRunIdempotency(USER.id(), "key-1"))
                .thenReturn(Optional.of(new AgentRepository.RunIdempotency(
                        "claim-1", requestHash, "COMPLETED", "run-1")));
        AgentRepository.AgentRun run = run("run-1", USER.id());
        when(repository.findRun(run.id())).thenReturn(Optional.of(run));

        assertThat(service.start(null, "请检查 VPN", "key-1"))
                .isEqualTo(new AgentService.StartResult(run.id(), run.conversationId(), run.state()));
        verify(repository, never()).insertConversation(any());
        verify(repository, never()).insertRun(any());
    }

    @Test
    void reusingAnIdempotencyKeyForDifferentInputReturnsConflict() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(USER);
        when(orchestrator.available()).thenReturn(true);
        when(repository.claimRunIdempotency(anyString(), eq(USER.id()), eq("key-1"), anyString(), any()))
                .thenReturn(false);
        when(repository.findRunIdempotency(USER.id(), "key-1"))
                .thenReturn(Optional.of(new AgentRepository.RunIdempotency(
                        "claim-1", "different-hash", "COMPLETED", "run-1")));

        assertThatThrownBy(() -> service.start(null, "请检查 VPN", "key-1"))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void missingAgentPermissionAndMissingModelFailBeforeClaimingWork() {
        CurrentUser forbidden = new CurrentUser(
                USER.id(), USER.username(), USER.displayName(), USER.departmentId(),
                Set.of("EMPLOYEE"), Set.of(), 0);
        when(currentUserProvider.requireCurrentUser()).thenReturn(forbidden);

        assertThatThrownBy(() -> service.start(null, "VPN", "key"))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("AGENT_USE_FORBIDDEN"));
        verify(orchestrator, never()).available();

        when(currentUserProvider.requireCurrentUser()).thenReturn(USER);
        when(orchestrator.available()).thenReturn(false);
        assertThatThrownBy(() -> service.start(null, "VPN", "key"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(503);
                    assertThat(exception.code()).isEqualTo("AGENT_NOT_CONFIGURED");
                });
        verify(repository, never()).claimRunIdempotency(
                anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void conversationsRunsAndEventsRemainOwnerScoped() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(USER);
        AgentRepository.Conversation conversation = conversation("conversation-1", USER.id());
        when(repository.listConversations(USER.id(), 20, 10)).thenReturn(List.of(conversation));
        when(repository.countConversations(USER.id())).thenReturn(1L);
        PageResponse<AgentRepository.Conversation> page = service.conversations(2, 10);
        assertThat(page.items()).containsExactly(conversation);

        AgentRepository.AgentRun run = run("run-1", USER.id());
        when(repository.findRun(run.id())).thenReturn(Optional.of(run));
        AgentRepository.RunEvent event = new AgentRepository.RunEvent(
                5, run.id(), 1, "run.started", "{}", NOW);
        when(repository.listEvents(run.id(), 4, 100)).thenReturn(List.of(event));
        assertThat(service.events(run.id(), 4)).containsExactly(event);

        AgentRepository.AgentRun foreign = run("run-2", "other-user");
        when(repository.findRun(foreign.id())).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> service.run(foreign.id()))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("AGENT_RUN_NOT_FOUND"));
    }

    @Test
    void messagesAreOwnerScopedAndPaginated() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(USER);
        AgentRepository.Conversation conversation = conversation("conversation-1", USER.id());
        when(repository.findConversation(conversation.id())).thenReturn(Optional.of(conversation));
        AgentRepository.Message message = new AgentRepository.Message(
                "message-1", conversation.id(), "run-1", "ASSISTANT", "请重置 VPN 证书",
                "[]", NOW);
        when(repository.listMessagePage(conversation.id(), 20, 10)).thenReturn(List.of(message));
        when(repository.countMessages(conversation.id())).thenReturn(21L);

        PageResponse<AgentRepository.Message> page = service.messages(conversation.id(), 2, 10);

        assertThat(page.items()).containsExactly(message);
        assertThat(page.total()).isEqualTo(21);
        assertThat(page.totalPages()).isEqualTo(3);

        AgentRepository.Conversation foreign = conversation("conversation-2", "other-user");
        when(repository.findConversation(foreign.id())).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> service.messages(foreign.id(), 0, 10))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(404);
                    assertThat(exception.code()).isEqualTo("CONVERSATION_NOT_FOUND");
                });
        verify(repository, never()).listMessagePage(eq(foreign.id()),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void conversationAndRunReadsRequireAgentUsePermission() {
        CurrentUser forbidden = new CurrentUser(
                "user-2", "guest", "访客", "department-1", Set.of(), Set.of(), 0);
        when(currentUserProvider.requireCurrentUser()).thenReturn(forbidden);

        assertThatThrownBy(() -> service.conversations(0, 20))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("AGENT_USE_FORBIDDEN"));
        assertThatThrownBy(() -> service.run("run-1"))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("AGENT_USE_FORBIDDEN"));
        assertThatThrownBy(() -> service.messages("conversation-1", 0, 20))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("AGENT_USE_FORBIDDEN"));
        verify(repository, never()).listConversations(anyString(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
        verify(repository, never()).findConversation(anyString());
        verify(repository, never()).findRun(anyString());
    }

    private static AgentRepository.Conversation conversation(String id, String owner) {
        return new AgentRepository.Conversation(
                id, owner, USER.departmentId(), "VPN", "ACTIVE", NOW, NOW, 0, AgentRunState.QUEUED);
    }

    private static AgentRepository.AgentRun run(String id, String owner) {
        return new AgentRepository.AgentRun(
                id, "conversation-1", owner, AgentRunState.QUEUED, "step-3.7-flash",
                "agent-system-v2", "service-desk-tools-v2", 0,
                null, null, null, NOW, null, 0, NOW);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
