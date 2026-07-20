package com.txnyz.agentops.agent.application;

import com.txnyz.agentops.agent.domain.AgentRunState;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AgentRepository {

    void insertConversation(Conversation conversation);

    Optional<Conversation> findConversation(String id);

    List<Conversation> listConversations(String ownerId, int offset, int limit);

    long countConversations(String ownerId);

    void insertMessage(Message message);

    List<Message> listMessages(String conversationId, int limit);

    List<Message> listMessagePage(String conversationId, int offset, int limit);

    long countMessages(String conversationId);

    void insertRun(AgentRun run);

    Optional<AgentRun> findRun(String id);

    void markRunStarted(String id, Instant startedAt);

    void markRunWaiting(String id, int iterations, int inputTokens, int outputTokens);

    void markRunCompleted(
            String id, int iterations, int inputTokens, int outputTokens, Instant completedAt);

    void markRunFailed(String id, String errorCode, int iterations, Instant completedAt);

    void appendEvent(String runId, String type, String payloadJson, Instant createdAt);

    List<RunEvent> listEvents(String runId, long afterId, int limit);

    void insertProposal(ActionProposal proposal);

    Optional<ActionProposal> findProposalForRun(String runId);

    Optional<ActionProposal> findProposalForUpdate(String id);

    boolean markProposalRejected(String id, long version, Instant decidedAt);

    boolean markProposalExpired(String id, long version, Instant decidedAt);

    boolean markProposalExecuted(String id, long version, String resourceId, Instant decidedAt);

    boolean claimRunIdempotency(
            String id, String principalId, String key, String requestHash, Instant expiresAt);

    Optional<RunIdempotency> findRunIdempotency(String principalId, String key);

    void completeRunIdempotency(String id, String runId);

    record Conversation(
            String id,
            String ownerId,
            String departmentId,
            String title,
            String status,
            Instant createdAt,
            Instant updatedAt,
            long version,
            AgentRunState lastRunStatus) {
    }

    record Message(
            String id,
            String conversationId,
            String runId,
            String role,
            String content,
            String citationsJson,
            Instant createdAt) {
    }

    record AgentRun(
            String id,
            String conversationId,
            String ownerId,
            AgentRunState state,
            String model,
            String promptVersion,
            String toolsetVersion,
            int toolIterations,
            Integer inputTokens,
            Integer outputTokens,
            String errorCode,
            Instant startedAt,
            Instant completedAt,
            long version,
            Instant createdAt) {
    }

    record RunEvent(long id, String runId, int sequenceNo, String type, String payloadJson, Instant createdAt) {
    }

    record ActionProposal(
            String id,
            String runId,
            String ownerId,
            String toolName,
            String toolVersion,
            String state,
            String normalizedArguments,
            String previewJson,
            String payloadHash,
            String executionIdempotencyKey,
            Instant expiresAt,
            Instant decidedAt,
            String executedResourceId,
            long version,
            Instant createdAt) {
    }

    record RunIdempotency(String id, String requestHash, String state, String resourceId) {
    }
}
