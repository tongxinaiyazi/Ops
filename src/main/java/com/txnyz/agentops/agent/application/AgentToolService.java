package com.txnyz.agentops.agent.application;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.rag.application.RagService;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.ticket.application.TicketService;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
public class AgentToolService {

    private final RagService ragService;
    private final TicketService ticketService;
    private final AgentRepository repository;
    private final AgentOpsProperties properties;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final AuditService auditService;
    private final Clock clock;

    public AgentToolService(
            RagService ragService,
            TicketService ticketService,
            AgentRepository repository,
            AgentOpsProperties properties,
            ObjectMapper objectMapper,
            TransactionTemplate transactionTemplate,
            AuditService auditService,
            Clock clock) {
        this.ragService = ragService;
        this.ticketService = ticketService;
        this.repository = repository;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
        this.auditService = auditService;
        this.clock = clock;
    }

    public ToolSet createTools(CurrentUser user, String runId) {
        AgentRunContext context = new AgentRunContext();
        ToolCallback search = FunctionToolCallback.builder(
                        "search_knowledge", (SearchKnowledgeArgs args) -> searchKnowledge(args, user, runId, context))
                .description("检索当前用户有权读取的已发布企业知识；事实性回答必须先使用此工具取得证据与引用。")
                .inputType(SearchKnowledgeArgs.class)
                .build();
        ToolCallback list = FunctionToolCallback.builder(
                        "list_my_tickets", (ListTicketsArgs args) -> listTickets(args, user))
                .description("仅当用户要求查询历史或最近工单时，列出当前用户可见的 IT 服务工单。")
                .inputType(ListTicketsArgs.class)
                .build();
        ToolCallback detail = FunctionToolCallback.builder(
                        "get_ticket_detail", (GetTicketArgs args) -> getTicket(args, user))
                .description("按明确的内部工单 ID 读取一个授权工单；没有已知 ID 时不得调用。")
                .inputType(GetTicketArgs.class)
                .build();
        ToolCallback propose = FunctionToolCallback.builder(
                        "propose_create_ticket", (ProposeTicketArgs args) -> proposeTicket(args, user, runId, context))
                .description("当用户要求生成、准备或拟定新工单时调用。只创建待人工确认的冻结提案，绝不直接创建工单。")
                .inputType(ProposeTicketArgs.class)
                .build();
        return new ToolSet(List.of(search, list, detail, propose), context);
    }

    public String ticketCategoryGuidance() {
        List<TicketService.CategoryView> categories = ticketService.categoryViews().stream()
                .limit(100)
                .toList();
        if (categories.isEmpty()) {
            return "当前没有可用工单分类，不能生成工单提案。";
        }
        StringBuilder guidance = new StringBuilder("可用工单分类白名单（必须使用其中的 id）：\n");
        categories.forEach(category -> guidance.append("- id=")
                .append(category.id())
                .append("; code=")
                .append(category.code())
                .append("; name=")
                .append(category.name())
                .append("; defaultPriority=")
                .append(category.defaultPriority())
                .append('\n'));
        return guidance.toString();
    }

    private SearchKnowledgeResult searchKnowledge(
            SearchKnowledgeArgs args, CurrentUser user, String runId, AgentRunContext context) {
        List<RagService.Evidence> evidence = ragService.search(args.query(), user);
        auditService.recordAgentSuccess(
                user, "AGENT", "AGENT_TOOL_SEARCH_KNOWLEDGE", "AGENT_RUN", runId,
                "Agent 已执行权限感知知识检索");
        for (RagService.Evidence item : evidence) {
            Citation citation = new Citation(
                    item.documentId(), item.documentTitle(), item.version(), item.location(),
                    abbreviate(item.content(), 220));
            context.citations.add(citation);
            emit(runId, "citation.added", citation);
        }
        return new SearchKnowledgeResult(
                !evidence.isEmpty(),
                evidence.stream().map(item -> new EvidenceResult(
                        item.documentTitle(), item.version(), item.location(), item.content(), item.score())).toList());
    }

    private List<TicketResult> listTickets(ListTicketsArgs args, CurrentUser user) {
        int limit = args.limit() == null ? 10 : args.limit();
        List<TicketResult> result =
                ticketService.listForAgent(user, limit).stream().map(TicketResult::from).toList();
        auditService.recordAgentSuccess(
                user, "AGENT", "AGENT_TOOL_LIST_TICKETS", "USER", user.id(),
                "Agent 已读取用户可见工单列表");
        return result;
    }

    private TicketResult getTicket(GetTicketArgs args, CurrentUser user) {
        TicketResult result = TicketResult.from(ticketService.getForAgent(user, args.ticketId()));
        auditService.recordAgentSuccess(
                user, "AGENT", "AGENT_TOOL_GET_TICKET", "TICKET", args.ticketId(),
                "Agent 已读取授权工单详情");
        return result;
    }

    private ProposalResult proposeTicket(
            ProposeTicketArgs args, CurrentUser user, String runId, AgentRunContext context) {
        if (context.proposal != null || repository.findProposalForRun(runId).isPresent()) {
            throw ApiException.conflict("PROPOSAL_ALREADY_EXISTS", "本轮已经存在待确认提案");
        }
        if (args.title() == null || args.title().isBlank() || args.title().length() > 200
                || args.description() == null || args.description().isBlank() || args.description().length() > 10000
                || args.categoryId() == null || args.categoryId().isBlank() || args.priority() == null) {
            throw ApiException.badRequest("PROPOSAL_ARGUMENTS_INVALID", "工单提案参数无效");
        }
        NormalizedTicketArguments normalized = new NormalizedTicketArguments(
                args.title().strip(), args.description().strip(), args.categoryId(), args.priority());
        String normalizedJson = json(normalized);
        String proposalId = UUID.randomUUID().toString();
        Instant now = clock.instant();
        AgentRepository.ActionProposal proposal = new AgentRepository.ActionProposal(
                proposalId,
                runId,
                user.id(),
                "propose_create_ticket",
                "v1",
                "PENDING",
                normalizedJson,
                normalizedJson,
                sha256(normalizedJson),
                "proposal-" + proposalId,
                now.plus(properties.agent().proposalTtl()),
                null,
                null,
                0,
                now);
        transactionTemplate.executeWithoutResult(status -> repository.insertProposal(proposal));
        auditService.recordAgentSuccess(
                user, "AGENT", "AGENT_PROPOSAL_CREATED", "ACTION_PROPOSAL", proposalId,
                "Agent 已生成待人工确认的工单提案");
        context.proposal = proposal;
        ProposalEvent event = new ProposalEvent(
                proposal.id(), proposal.runId(), "CREATE_TICKET", normalized,
                proposal.payloadHash(), proposal.expiresAt(), proposal.state());
        emit(runId, "proposal.created", event);
        emit(runId, "run.waiting_confirmation", Map.of("runId", runId));
        return new ProposalResult(proposalId, "PENDING", "已生成工单提案，必须由用户确认后才会创建工单");
    }

    public void emit(String runId, String type, Object payload) {
        repository.appendEvent(runId, type, json(payload), clock.instant());
    }

    public String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Unable to serialize sanitized agent payload", exception);
        }
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String abbreviate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    public record ToolSet(List<ToolCallback> callbacks, AgentRunContext context) {
    }

    public static final class AgentRunContext {
        private final List<Citation> citations = new ArrayList<>();
        private AgentRepository.ActionProposal proposal;

        public List<Citation> citations() {
            return List.copyOf(citations);
        }

        public boolean hasProposal() {
            return proposal != null;
        }
    }

    public record SearchKnowledgeArgs(String query) {
    }
    public record ListTicketsArgs(Integer limit) {
    }
    public record GetTicketArgs(String ticketId) {
    }
    public record ProposeTicketArgs(String title, String description, String categoryId, TicketPriority priority) {
    }
    public record NormalizedTicketArguments(String title, String description, String categoryId, TicketPriority priority) {
    }
    public record Citation(String documentId, String documentTitle, int version, String location, String excerpt) {
    }
    public record EvidenceResult(String documentTitle, int version, String location, String content, double score) {
    }
    public record SearchKnowledgeResult(boolean sufficientEvidence, List<EvidenceResult> evidence) {
    }
    public record ProposalResult(String proposalId, String status, String message) {
    }
    public record ProposalEvent(
            String id,
            String runId,
            String actionType,
            NormalizedTicketArguments payload,
            String payloadHash,
            Instant expiresAt,
            String status) {
    }
    public record TicketResult(
            String id, String code, String title, String status, String priority, String assigneeName) {
        static TicketResult from(Ticket ticket) {
            return new TicketResult(
                    ticket.id(), ticket.ticketNo(), ticket.title(), ticket.status().name(),
                    ticket.priority().name(), ticket.assigneeName());
        }
    }
}
