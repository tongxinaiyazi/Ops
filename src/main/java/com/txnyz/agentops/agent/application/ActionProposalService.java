package com.txnyz.agentops.agent.application;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.servicerequest.application.ServiceRequestService;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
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
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
public class ActionProposalService {

    private final AgentRepository repository;
    private final TicketService ticketService;
    private final ServiceRequestService serviceRequestService;
    private final CurrentUserProvider currentUserProvider;
    private final AgentToolService tools;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final AuditService auditService;
    private final Clock clock;

    public ActionProposalService(
            AgentRepository repository,
            TicketService ticketService,
            ServiceRequestService serviceRequestService,
            CurrentUserProvider currentUserProvider,
            AgentToolService tools,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate,
            AuditService auditService,
            Clock clock) {
        this.repository = repository;
        this.ticketService = ticketService;
        this.serviceRequestService = serviceRequestService;
        this.currentUserProvider = currentUserProvider;
        this.tools = tools;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
        this.auditService = auditService;
        this.clock = clock;
    }

    public AgentRepository.ActionProposal confirm(String id) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        ConfirmationResult result = transactionTemplate.execute(status -> confirmInTransaction(id, user));
        if (result == null) {
            throw new IllegalStateException("Proposal confirmation transaction returned no result");
        }
        if (result.expired()) {
            throw ApiException.gone("PROPOSAL_EXPIRED", "提案已过期，请重新生成");
        }
        return result.proposal();
    }

    private ConfirmationResult confirmInTransaction(String id, CurrentUser user) {
        AgentRepository.ActionProposal proposal = requireOwnedForUpdate(id, user);
        if ("EXECUTED".equals(proposal.state())) {
            return ConfirmationResult.confirmed(proposal);
        }
        if (!"PENDING".equals(proposal.state())) {
            throw ApiException.conflict("PROPOSAL_NOT_PENDING", "提案已处理");
        }
        if (!proposal.expiresAt().isAfter(clock.instant())) {
            if (!repository.markProposalExpired(id, proposal.version(), clock.instant())) {
                throw ApiException.conflict("PROPOSAL_VERSION_CONFLICT", "提案已被其他请求处理");
            }
            return ConfirmationResult.expiredResult();
        }
        ExecutionResult execution = execute(proposal);
        if (!repository.markProposalExecuted(
                id, proposal.version(), execution.resourceId(), clock.instant())) {
            throw ApiException.conflict("PROPOSAL_VERSION_CONFLICT", "提案已被其他请求处理");
        }
        AgentRepository.AgentRun run = repository.findRun(proposal.runId()).orElseThrow();
        repository.markRunCompleted(
                run.id(), run.toolIterations(), value(run.inputTokens()), value(run.outputTokens()), clock.instant());
        tools.emit(run.id(), "run.completed", java.util.Map.of(
                "runId", run.id(),
                "resourceType", execution.resourceType(),
                "resourceId", execution.resourceId()));
        auditService.recordSuccess(
                user, "AGENT", "AGENT_PROPOSAL_EXECUTED", "ACTION_PROPOSAL", id,
                execution.auditSummary());
        return ConfirmationResult.confirmed(repository.findProposalForUpdate(id).orElseThrow());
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
                "propose_service_request".equals(proposal.toolName())
                        ? "服务申请提案已由用户拒绝"
                        : "工单提案已由用户拒绝");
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

    private ExecutionResult execute(AgentRepository.ActionProposal proposal) {
        return switch (proposal.toolName()) {
            case "propose_create_ticket" -> executeTicketProposal(proposal);
            case "propose_service_request" -> executeServiceRequestProposal(proposal);
            default -> throw ApiException.conflict("PROPOSAL_TOOL_UNSUPPORTED", "提案工具版本不受支持");
        };
    }

    private ExecutionResult executeTicketProposal(AgentRepository.ActionProposal proposal) {
        AgentToolService.NormalizedTicketArguments arguments = parseTicketArguments(
                proposal.normalizedArguments());
        verifyPayload(proposal, tools.json(arguments));
        Ticket ticket = ticketService.create(
                new TicketService.CreateCommand(
                        arguments.title(), arguments.description(), arguments.categoryId(), arguments.priority()),
                proposal.executionIdempotencyKey(),
                "AGENT_PROPOSAL");
        return new ExecutionResult(ticket.id(), "TICKET", "工单提案已由用户确认并执行");
    }

    private ExecutionResult executeServiceRequestProposal(AgentRepository.ActionProposal proposal) {
        AgentToolService.NormalizedServiceRequestArguments arguments = parseServiceRequestArguments(
                proposal.normalizedArguments());
        verifyPayload(proposal, tools.json(arguments));
        ServiceRequest request = serviceRequestService.create(
                new ServiceRequestService.CreateCommand(
                        arguments.catalogItemId(), arguments.subject(), arguments.justification(), arguments.neededBy()),
                proposal.executionIdempotencyKey(),
                "AGENT_PROPOSAL");
        return new ExecutionResult(
                request.id(), "SERVICE_REQUEST", "服务申请提案已由用户确认并提交");
    }

    private static void verifyPayload(AgentRepository.ActionProposal proposal, String canonical) {
        if (!sha256(canonical).equals(proposal.payloadHash())) {
            throw ApiException.conflict("PROPOSAL_PAYLOAD_CHANGED", "提案内容校验失败");
        }
    }

    private AgentToolService.NormalizedTicketArguments parseTicketArguments(String json) {
        try {
            return objectMapper.readValue(json, AgentToolService.NormalizedTicketArguments.class);
        } catch (RuntimeException exception) {
            throw ApiException.conflict("PROPOSAL_PAYLOAD_INVALID", "提案内容无法解析");
        }
    }

    private AgentToolService.NormalizedServiceRequestArguments parseServiceRequestArguments(String json) {
        try {
            return objectMapper.readValue(
                    json, AgentToolService.NormalizedServiceRequestArguments.class);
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

    private record ExecutionResult(String resourceId, String resourceType, String auditSummary) {
    }

    private record ConfirmationResult(AgentRepository.ActionProposal proposal, boolean expired) {

        private static ConfirmationResult confirmed(AgentRepository.ActionProposal proposal) {
            return new ConfirmationResult(proposal, false);
        }

        private static ConfirmationResult expiredResult() {
            return new ConfirmationResult(null, true);
        }
    }
}
