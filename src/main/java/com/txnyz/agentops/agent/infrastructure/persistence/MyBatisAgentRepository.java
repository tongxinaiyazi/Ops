package com.txnyz.agentops.agent.infrastructure.persistence;

import com.txnyz.agentops.agent.application.AgentRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
class MyBatisAgentRepository implements AgentRepository {

    private final AgentMapper mapper;

    MyBatisAgentRepository(AgentMapper mapper) {
        this.mapper = mapper;
    }

    @Override public void insertConversation(Conversation conversation) { mapper.insertConversation(conversation); }
    @Override public Optional<Conversation> findConversation(String id) { return Optional.ofNullable(mapper.findConversation(id)); }
    @Override public List<Conversation> listConversations(String ownerId, int offset, int limit) { return mapper.listConversations(ownerId, offset, limit); }
    @Override public long countConversations(String ownerId) { return mapper.countConversations(ownerId); }
    @Override public void insertMessage(Message message) { mapper.insertMessage(message); }
    @Override public List<Message> listMessages(String conversationId, int limit) { return mapper.listMessages(conversationId, limit); }
    @Override public List<Message> listMessagePage(String conversationId, int offset, int limit) { return mapper.listMessagePage(conversationId, offset, limit); }
    @Override public long countMessages(String conversationId) { return mapper.countMessages(conversationId); }
    @Override public void insertRun(AgentRun run) { mapper.insertRun(run); }
    @Override public Optional<AgentRun> findRun(String id) { return Optional.ofNullable(mapper.findRun(id)); }
    @Override public void markRunStarted(String id, Instant startedAt) { mapper.markRunStarted(id, startedAt); }
    @Override public void markRunWaiting(String id, int iterations, int inputTokens, int outputTokens) { mapper.markRunWaiting(id, iterations, inputTokens, outputTokens); }
    @Override public void markRunCompleted(String id, int iterations, int inputTokens, int outputTokens, Instant completedAt) { mapper.markRunCompleted(id, iterations, inputTokens, outputTokens, completedAt); }
    @Override public void markRunFailed(String id, String errorCode, int iterations, Instant completedAt) { mapper.markRunFailed(id, errorCode, iterations, completedAt); }
    @Override public void appendEvent(String runId, String type, String payloadJson, Instant createdAt) { mapper.appendEvent(runId, type, payloadJson, createdAt); }
    @Override public List<RunEvent> listEvents(String runId, long afterId, int limit) { return mapper.listEvents(runId, afterId, limit); }
    @Override public void insertProposal(ActionProposal proposal) { mapper.insertProposal(proposal); }
    @Override public Optional<ActionProposal> findProposalForRun(String runId) { return Optional.ofNullable(mapper.findProposalForRun(runId)); }
    @Override public Optional<ActionProposal> findProposalForUpdate(String id) { return Optional.ofNullable(mapper.findProposalForUpdate(id)); }
    @Override public boolean markProposalRejected(String id, long version, Instant decidedAt) { return mapper.markProposalRejected(id, version, decidedAt) == 1; }
    @Override public boolean markProposalExpired(String id, long version, Instant decidedAt) { return mapper.markProposalExpired(id, version, decidedAt) == 1; }
    @Override public boolean markProposalExecuted(String id, long version, String resourceId, Instant decidedAt) { return mapper.markProposalExecuted(id, version, resourceId, decidedAt) == 1; }
    @Override public boolean claimRunIdempotency(String id, String principalId, String key, String requestHash, Instant expiresAt) { return mapper.claimRunIdempotency(id, principalId, key, requestHash, expiresAt) == 1; }
    @Override public Optional<RunIdempotency> findRunIdempotency(String principalId, String key) { return Optional.ofNullable(mapper.findRunIdempotency(principalId, key)); }
    @Override public void completeRunIdempotency(String id, String runId) { mapper.completeRunIdempotency(id, runId); }
}
