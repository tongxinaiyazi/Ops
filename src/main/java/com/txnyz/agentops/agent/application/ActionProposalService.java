package com.txnyz.agentops.agent.application;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import com.txnyz.agentops.ticket.application.TicketService;
import com.txnyz.agentops.ticket.domain.Ticket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class ActionProposalService {

    private final AgentRepository repository;
    private final TicketService ticketService;
    private final CurrentUserProvider currentUserProvider;
    private final AgentToolService tools;
    private final ObjectMapper objectMapper;
    private final AuditService auditService;
    private final Clock clock;

    public ActionProposalService(
            AgentRepository repository,
            TicketService ticketService,
            CurrentUserProvider currentUserProvider,
            AgentToolService tools,
            ObjectMapper objectMapper,
            AuditService auditService,
            Clock clock) {
        this.repository = repository;
        this.ticketService = ticketService;
        this.currentUserProvider = currentUserProvider;
        this.tools = tools;
        this.objectMapper = objectMapper;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AgentRepository.ActionProposal confirm(String id) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        AgentRepository.ActionProposal proposal = requireOwnedForUpdate(id, user);
        if ("EXECUTED".equals(proposal.state())) {
            return proposal;
        }
        if (!"PENDING".equals(proposal.state())) {
            throw ApiException.conflict("PROPOSAL_NOT_PENDING", "提案已处理");
        }
        if (!proposal.expiresAt().isAfter(clock.instant())) {
            repository.markProposalExpired(id, proposal.version(), clock.instant());
            throw ApiException.gone("PROPOSAL_EXPIRED", "提案已过期，请重新生成");
        }
        AgentToolService.NormalizedTicketArguments arguments = parseArguments(proposal.normalizedArguments());
        String canonical = tools.json(arguments);
        if (!sha256(canonical).equals(proposal.payloadHash())) {
            throw ApiException.conflict("PROPOSAL_PAYLOAD_CHANGED", "提案内容校验失败");
        }
        Ticket ticket = ticketService.create(
                new TicketService.CreateCommand(
                        arguments.title(), arguments.description(), arguments.categoryId(), arguments.priority()),
                proposal.executionIdempotencyKey(),
                "AGENT_PROPOSAL");
        if (!repository.markProposalExecuted(id, proposal.version(), ticket.id(), clock.instant())) {
            throw ApiException.conflict("PROPOSAL_VERSION_CONFLICT", "提案已被其他请求处理");
        }
        AgentRepository.AgentRun run = repository.findRun(proposal.runId()).orElseThrow();
        repository.markRunCompleted(
                run.id(), run.toolIterations(), value(run.inputTokens()), value(run.outputTokens()), clock.instant());
        tools.emit(run.id(), "run.completed", java.util.Map.of("runId", run.id(), "ticketId", ticket.id()));
        auditService.recordSuccess(
                user, "AGENT", "AGENT_PROPOSAL_EXECUTED", "ACTION_PROPOSAL", id,
                "工单提案已由用户确认并执行");
        return repository.findProposalForUpdate(id).orElseThrow();
    }

    @Transactional
    public AgentRepository.ActionProposal reject(String id) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        AgentRepository.ActionProposal proposal = requireOwnedForUpdate(id, user);
        if ("REJECTED".equals(proposal.state())) {
            return proposal;
        }
        if (!"PENDING".equals(proposal.state())
                || !repository.markProposalRejected(id, proposal.version(), clock.instant())) {
            throw ApiException.conflict("PROPOSAL_NOT_PENDING", "提案已处理");
        }
        AgentRepository.AgentRun run = repository.findRun(proposal.runId()).orElseThrow();
        repository.markRunCompleted(
                run.id(), run.toolIterations(), value(run.inputTokens()), value(run.outputTokens()), clock.instant());
        tools.emit(run.id(), "run.completed", java.util.Map.of("runId", run.id(), "rejected", true));
        auditService.recordSuccess(
                user, "AGENT", "AGENT_PROPOSAL_REJECTED", "ACTION_PROPOSAL", id,
                "工单提案已由用户拒绝");
        return repository.findProposalForUpdate(id).orElseThrow();
    }

    private AgentRepository.ActionProposal requireOwnedForUpdate(String id, CurrentUser user) {
        AgentRepository.ActionProposal proposal = repository.findProposalForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("PROPOSAL_NOT_FOUND", "提案不存在"));
        if (!proposal.ownerId().equals(user.id())) {
            throw ApiException.notFound("PROPOSAL_NOT_FOUND", "提案不存在");
        }
        return proposal;
    }

    private AgentToolService.NormalizedTicketArguments parseArguments(String json) {
        try {
            return objectMapper.readValue(json, AgentToolService.NormalizedTicketArguments.class);
        } catch (RuntimeException exception) {
            throw ApiException.conflict("PROPOSAL_PAYLOAD_INVALID", "提案内容无法解析");
        }
    }

    private static int value(Integer value) {
        return value == null ? 0 : value;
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
