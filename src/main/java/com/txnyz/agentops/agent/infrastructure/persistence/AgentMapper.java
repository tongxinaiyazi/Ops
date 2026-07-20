package com.txnyz.agentops.agent.infrastructure.persistence;

import com.txnyz.agentops.agent.application.AgentRepository;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface AgentMapper {

    int insertConversation(@Param("conversation") AgentRepository.Conversation conversation);

    AgentRepository.Conversation findConversation(@Param("id") String id);

    List<AgentRepository.Conversation> listConversations(
            @Param("ownerId") String ownerId, @Param("offset") int offset, @Param("limit") int limit);

    long countConversations(@Param("ownerId") String ownerId);

    int insertMessage(@Param("message") AgentRepository.Message message);

    List<AgentRepository.Message> listMessages(
            @Param("conversationId") String conversationId, @Param("limit") int limit);

    List<AgentRepository.Message> listMessagePage(
            @Param("conversationId") String conversationId,
            @Param("offset") int offset,
            @Param("limit") int limit);

    long countMessages(@Param("conversationId") String conversationId);

    int insertRun(@Param("run") AgentRepository.AgentRun run);

    AgentRepository.AgentRun findRun(@Param("id") String id);

    int markRunStarted(@Param("id") String id, @Param("startedAt") Instant startedAt);

    int markRunWaiting(
            @Param("id") String id,
            @Param("iterations") int iterations,
            @Param("inputTokens") int inputTokens,
            @Param("outputTokens") int outputTokens);

    int markRunCompleted(
            @Param("id") String id,
            @Param("iterations") int iterations,
            @Param("inputTokens") int inputTokens,
            @Param("outputTokens") int outputTokens,
            @Param("completedAt") Instant completedAt);

    int markRunFailed(
            @Param("id") String id,
            @Param("errorCode") String errorCode,
            @Param("iterations") int iterations,
            @Param("completedAt") Instant completedAt);

    int appendEvent(
            @Param("runId") String runId,
            @Param("type") String type,
            @Param("payloadJson") String payloadJson,
            @Param("createdAt") Instant createdAt);

    List<AgentRepository.RunEvent> listEvents(
            @Param("runId") String runId, @Param("afterId") long afterId, @Param("limit") int limit);

    int insertProposal(@Param("proposal") AgentRepository.ActionProposal proposal);

    AgentRepository.ActionProposal findProposalForRun(@Param("runId") String runId);

    AgentRepository.ActionProposal findProposalForUpdate(@Param("id") String id);

    int markProposalRejected(
            @Param("id") String id, @Param("version") long version, @Param("decidedAt") Instant decidedAt);

    int markProposalExpired(
            @Param("id") String id, @Param("version") long version, @Param("decidedAt") Instant decidedAt);

    int markProposalExecuted(
            @Param("id") String id,
            @Param("version") long version,
            @Param("resourceId") String resourceId,
            @Param("decidedAt") Instant decidedAt);

    int claimRunIdempotency(
            @Param("id") String id,
            @Param("principalId") String principalId,
            @Param("key") String key,
            @Param("requestHash") String requestHash,
            @Param("expiresAt") Instant expiresAt);

    AgentRepository.RunIdempotency findRunIdempotency(
            @Param("principalId") String principalId, @Param("key") String key);

    int completeRunIdempotency(@Param("id") String id, @Param("runId") String runId);
}
