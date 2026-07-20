package com.txnyz.agentops.agent.application;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.agent.domain.AgentRunState;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class AgentService {

    private final AgentRepository repository;
    private final AgentOrchestrator orchestrator;
    private final CurrentUserProvider currentUserProvider;
    private final ExecutorService agentExecutor;
    private final AuditService auditService;
    private final Clock clock;

    public AgentService(
            AgentRepository repository,
            AgentOrchestrator orchestrator,
            CurrentUserProvider currentUserProvider,
            ExecutorService agentExecutor,
            AuditService auditService,
            Clock clock) {
        this.repository = repository;
        this.orchestrator = orchestrator;
        this.currentUserProvider = currentUserProvider;
        this.agentExecutor = agentExecutor;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public StartResult start(String conversationId, String message, String idempotencyKey) {
        CurrentUser user = requireAgentUser();
        if (!orchestrator.available()) {
            throw ApiException.serviceUnavailable("AGENT_NOT_CONFIGURED", "请先运行阶跃星辰 API Key 配置脚本");
        }
        String requestHash = sha256(String.valueOf(conversationId) + '\n' + message.strip());
        String claimId = UUID.randomUUID().toString();
        if (!repository.claimRunIdempotency(
                claimId, user.id(), idempotencyKey, requestHash, clock.instant().plusSeconds(86400))) {
            AgentRepository.RunIdempotency existing = repository.findRunIdempotency(user.id(), idempotencyKey)
                    .orElseThrow(() -> ApiException.conflict("IDEMPOTENCY_IN_PROGRESS", "相同 Agent 请求正在处理"));
            if (!existing.requestHash().equals(requestHash)) {
                throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED", "同一幂等键不能用于不同请求");
            }
            if (existing.resourceId() != null) {
                AgentRepository.AgentRun run = requireOwnedRun(existing.resourceId(), user);
                return new StartResult(run.id(), run.conversationId(), run.state());
            }
            throw ApiException.conflict("IDEMPOTENCY_IN_PROGRESS", "相同 Agent 请求正在处理");
        }

        Instant now = clock.instant();
        AgentRepository.Conversation conversation;
        if (conversationId == null || conversationId.isBlank()) {
            String id = UUID.randomUUID().toString();
            String title = message.strip().length() > 50 ? message.strip().substring(0, 50) : message.strip();
            conversation = new AgentRepository.Conversation(
                    id, user.id(), user.departmentId(), title, "ACTIVE", now, now, 0, null);
            repository.insertConversation(conversation);
        } else {
            conversation = repository.findConversation(conversationId)
                    .orElseThrow(() -> ApiException.notFound("CONVERSATION_NOT_FOUND", "会话不存在"));
            if (!conversation.ownerId().equals(user.id())) {
                throw ApiException.notFound("CONVERSATION_NOT_FOUND", "会话不存在");
            }
        }

        String runId = UUID.randomUUID().toString();
        AgentRepository.AgentRun run = new AgentRepository.AgentRun(
                runId, conversation.id(), user.id(), AgentRunState.QUEUED, orchestrator.modelName(),
                "agent-system-v3", "service-desk-tools-v3", 0, null, null, null,
                now, null, 0, now);
        repository.insertRun(run);
        repository.insertMessage(new AgentRepository.Message(
                UUID.randomUUID().toString(), conversation.id(), runId, "USER", message.strip(), null, now));
        repository.completeRunIdempotency(claimId, runId);
        auditService.recordSuccess(
                user, "AGENT", "AGENT_RUN_STARTED", "AGENT_RUN", runId,
                "受控 Agent 运行已创建");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                agentExecutor.submit(() -> orchestrator.run(run, user, message.strip()));
            }
        });
        return new StartResult(runId, conversation.id(), AgentRunState.QUEUED);
    }

    @Transactional(readOnly = true)
    public PageResponse<AgentRepository.Conversation> conversations(int page, int size) {
        CurrentUser user = requireAgentUser();
        return PageResponse.of(
                repository.listConversations(user.id(), page * size, size),
                page, size, repository.countConversations(user.id()));
    }

    @Transactional(readOnly = true)
    public PageResponse<AgentRepository.Message> messages(String conversationId, int page, int size) {
        CurrentUser user = requireAgentUser();
        AgentRepository.Conversation conversation = repository.findConversation(conversationId)
                .orElseThrow(() -> ApiException.notFound("CONVERSATION_NOT_FOUND", "会话不存在"));
        if (!conversation.ownerId().equals(user.id())) {
            throw ApiException.notFound("CONVERSATION_NOT_FOUND", "会话不存在");
        }
        return PageResponse.of(
                repository.listMessagePage(conversationId, page * size, size),
                page, size, repository.countMessages(conversationId));
    }

    @Transactional(readOnly = true)
    public AgentRepository.AgentRun run(String id) {
        return requireOwnedRun(id, requireAgentUser());
    }

    @Transactional(readOnly = true)
    public List<AgentRepository.RunEvent> events(String runId, long afterId) {
        run(runId);
        return repository.listEvents(runId, afterId, 100);
    }

    private CurrentUser requireAgentUser() {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        if (!user.hasRole("ADMIN") && !user.hasPermission("AGENT_USE")) {
            throw ApiException.forbidden("AGENT_USE_FORBIDDEN", "没有 Agent 使用权限");
        }
        return user;
    }

    private AgentRepository.AgentRun requireOwnedRun(String id, CurrentUser user) {
        AgentRepository.AgentRun run = repository.findRun(id)
                .orElseThrow(() -> ApiException.notFound("AGENT_RUN_NOT_FOUND", "Agent 运行不存在"));
        if (!run.ownerId().equals(user.id()) && !user.hasRole("ADMIN")) {
            throw ApiException.notFound("AGENT_RUN_NOT_FOUND", "Agent 运行不存在");
        }
        return run;
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public record StartResult(String runId, String conversationId, AgentRunState status) {
    }
}
