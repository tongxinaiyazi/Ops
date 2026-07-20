package com.txnyz.agentops.agent.api;

import com.txnyz.agentops.agent.application.ActionProposalService;
import com.txnyz.agentops.agent.application.AgentRepository;
import com.txnyz.agentops.agent.application.AgentService;
import com.txnyz.agentops.agent.domain.AgentRunState;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Validated
@RestController
@RequestMapping("/api/v1/agent")
public class AgentController {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{8,100}");
    private static final long SSE_TIMEOUT_MILLIS = 130_000L;

    private final AgentService agentService;
    private final ActionProposalService proposalService;
    private final AgentRepository repository;
    private final ExecutorService agentExecutor;
    private final ObjectMapper objectMapper;

    public AgentController(
            AgentService agentService,
            ActionProposalService proposalService,
            AgentRepository repository,
            ExecutorService agentExecutor,
            ObjectMapper objectMapper) {
        this.agentService = agentService;
        this.proposalService = proposalService;
        this.repository = repository;
        this.agentExecutor = agentExecutor;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/conversations")
    public PageResponse<ConversationResponse> conversations(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size) {
        validatePage(page, size);
        PageResponse<AgentRepository.Conversation> result = agentService.conversations(page, size);
        return PageResponse.of(
                result.items().stream().map(ConversationResponse::from).toList(),
                result.page(), result.size(), result.total());
    }

    @GetMapping("/conversations/{conversationId}/messages")
    public PageResponse<MessageResponse> messages(
            @PathVariable String conversationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        validatePage(page, size);
        PageResponse<AgentRepository.Message> result = agentService.messages(conversationId, page, size);
        return PageResponse.of(
                result.items().stream().map(message -> MessageResponse.from(message, objectMapper)).toList(),
                result.page(), result.size(), result.total());
    }

    @PostMapping("/runs")
    public ResponseEntity<RunCreatedResponse> startRun(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody StartRunRequest request) {
        validateIdempotencyKey(idempotencyKey);
        AgentService.StartResult result =
                agentService.start(request.conversationId(), request.message(), idempotencyKey);
        return ResponseEntity.accepted().body(new RunCreatedResponse(
                result.runId(), result.conversationId(), result.status()));
    }

    @GetMapping(value = "/runs/{runId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(
            @PathVariable String runId,
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventId) {
        agentService.run(runId);
        long cursor = parseLastEventId(lastEventId);
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MILLIS);
        agentExecutor.submit(() -> stream(runId, cursor, emitter));
        return emitter;
    }

    @PostMapping("/action-proposals/{id}/confirm")
    public ProposalResponse confirm(
            @PathVariable String id, @RequestHeader("Idempotency-Key") String idempotencyKey) {
        validateIdempotencyKey(idempotencyKey);
        return ProposalResponse.from(proposalService.confirm(id), objectMapper);
    }

    @PostMapping("/action-proposals/{id}/reject")
    public ProposalResponse reject(@PathVariable String id) {
        return ProposalResponse.from(proposalService.reject(id), objectMapper);
    }

    private void stream(String runId, long startCursor, SseEmitter emitter) {
        long cursor = startCursor;
        Instant deadline = Instant.now().plusMillis(SSE_TIMEOUT_MILLIS - 2_000);
        Instant nextHeartbeat = Instant.now().plusSeconds(15);
        try {
            while (Instant.now().isBefore(deadline)) {
                List<AgentRepository.RunEvent> events = repository.listEvents(runId, cursor, 100);
                for (AgentRepository.RunEvent event : events) {
                    JsonNode payload = objectMapper.readTree(event.payloadJson());
                    emitter.send(SseEmitter.event()
                            .id(Long.toString(event.id()))
                            .name(event.type())
                            .data(payload, MediaType.APPLICATION_JSON));
                    cursor = event.id();
                }
                AgentRepository.AgentRun run = repository.findRun(runId).orElse(null);
                if (run == null || (terminal(run.state()) && events.isEmpty())) {
                    emitter.complete();
                    return;
                }
                if (Instant.now().isAfter(nextHeartbeat)) {
                    emitter.send(SseEmitter.event().name("heartbeat").data(Map.of("runId", runId)));
                    nextHeartbeat = Instant.now().plusSeconds(15);
                }
                Thread.sleep(300);
            }
            emitter.complete();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            emitter.complete();
        } catch (IOException | RuntimeException exception) {
            emitter.completeWithError(exception);
        }
    }

    private static boolean terminal(AgentRunState state) {
        return state == AgentRunState.COMPLETED
                || state == AgentRunState.FAILED
                || state == AgentRunState.CANCELLED
                || state == AgentRunState.TIMED_OUT
                || state == AgentRunState.WAITING_CONFIRMATION;
    }

    private static long parseLastEventId(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Math.max(0, Long.parseLong(value));
        } catch (NumberFormatException exception) {
            throw ApiException.badRequest("LAST_EVENT_ID_INVALID", "Last-Event-ID 格式无效");
        }
    }

    private static void validateIdempotencyKey(String key) {
        if (!IDEMPOTENCY_KEY.matcher(key).matches()) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_INVALID", "Idempotency-Key 格式无效");
        }
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || page > Integer.MAX_VALUE / size) {
            throw ApiException.badRequest("PAGE_INVALID", "分页参数无效");
        }
    }

    public record StartRunRequest(String conversationId, @NotBlank @Size(max = 4000) String message) {
    }

    public record RunCreatedResponse(String runId, String conversationId, AgentRunState status) {
    }

    public record ConversationResponse(
            String id, String title, Instant updatedAt, AgentRunState lastRunStatus) {
        static ConversationResponse from(AgentRepository.Conversation conversation) {
            return new ConversationResponse(
                    conversation.id(), conversation.title(), conversation.updatedAt(), conversation.lastRunStatus());
        }
    }

    public record MessageResponse(
            String id,
            String runId,
            String role,
            String content,
            List<CitationResponse> citations,
            Instant createdAt) {

        static MessageResponse from(AgentRepository.Message message, ObjectMapper objectMapper) {
            return new MessageResponse(
                    message.id(), message.runId(), message.role(), message.content(),
                    parseCitations(message.citationsJson(), objectMapper), message.createdAt());
        }

        private static List<CitationResponse> parseCitations(String json, ObjectMapper objectMapper) {
            if (json == null || json.isBlank()) {
                return List.of();
            }
            try {
                return List.of(objectMapper.readValue(json, CitationResponse[].class));
            } catch (RuntimeException exception) {
                throw new IllegalStateException("Stored agent citations are invalid", exception);
            }
        }
    }

    public record CitationResponse(
            String documentId, String documentTitle, int version, String location, String excerpt) {
    }

    public record ProposalResponse(
            String id,
            String runId,
            String actionType,
            JsonNode payload,
            String payloadHash,
            Instant expiresAt,
            String status,
            String executedResourceId) {
        static ProposalResponse from(AgentRepository.ActionProposal proposal, ObjectMapper objectMapper) {
            return new ProposalResponse(
                    proposal.id(), proposal.runId(), actionType(proposal.toolName()),
                    objectMapper.readTree(proposal.previewJson()), proposal.payloadHash(),
                    proposal.expiresAt(), proposal.state(), proposal.executedResourceId());
        }

        private static String actionType(String toolName) {
            return switch (toolName) {
                case "propose_create_ticket" -> "CREATE_TICKET";
                case "propose_service_request" -> "SUBMIT_SERVICE_REQUEST";
                default -> throw new IllegalStateException("Stored action proposal tool is unsupported");
            };
        }
    }
}
