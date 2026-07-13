package com.txnyz.agentops.ticket.api;

import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.ticket.application.TicketRepository;
import com.txnyz.agentops.ticket.application.TicketQueue;
import com.txnyz.agentops.ticket.application.TicketService;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/tickets")
public class TicketController {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{8,100}");

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @PostMapping
    public ResponseEntity<TicketDetailResponse> create(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateTicketRequest request) {
        if (!IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_INVALID", "Idempotency-Key 格式无效");
        }
        Ticket ticket = ticketService.create(
                new TicketService.CreateCommand(
                        request.title(), request.description(), request.categoryId(), request.priority()),
                idempotencyKey,
                "MANUAL");
        return ResponseEntity.created(URI.create("/api/v1/tickets/" + ticket.id()))
                .body(TicketDetailResponse.from(new TicketService.TicketDetail(ticket, List.of())));
    }

    @GetMapping
    public PageResponse<TicketSummaryResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) TicketStatus status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "ALL") TicketQueue queue,
            @RequestParam(defaultValue = "updatedAt") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("PAGE_INVALID", "分页参数无效");
        }
        PageResponse<Ticket> result = ticketService.list(page, size, status, keyword, queue, sort, direction);
        return PageResponse.of(
                result.items().stream().map(TicketSummaryResponse::from).toList(),
                result.page(), result.size(), result.total());
    }

    @GetMapping("/{id}")
    public TicketDetailResponse get(@PathVariable String id) {
        return TicketDetailResponse.from(ticketService.get(id));
    }

    @PatchMapping("/{id}/status")
    public TicketDetailResponse changeStatus(
            @PathVariable String id, @Valid @RequestBody ChangeStatusRequest request) {
        Ticket updated = ticketService.changeStatus(id, request.status(), request.version(), request.comment());
        return TicketDetailResponse.from(new TicketService.TicketDetail(
                updated, ticketService.get(id).activities()));
    }

    @PatchMapping("/{id}/assignee")
    public TicketDetailResponse assign(
            @PathVariable String id, @Valid @RequestBody AssignTicketRequest request) {
        Ticket updated = ticketService.assign(id, request.assigneeId(), request.version());
        return TicketDetailResponse.from(new TicketService.TicketDetail(
                updated, ticketService.get(id).activities()));
    }

    @PostMapping("/{id}/comments")
    public ResponseEntity<Void> comment(
            @PathVariable String id, @Valid @RequestBody AddCommentRequest request) {
        ticketService.comment(id, request.body());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/categories")
    public List<CategoryResponse> categories() {
        return ticketService.categories().stream().map(CategoryResponse::from).toList();
    }

    public record CreateTicketRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 10000) String description,
            @NotBlank String categoryId,
            TicketPriority priority) {
    }

    public record ChangeStatusRequest(@NotNull TicketStatus status, long version, @Size(max = 2000) String comment) {
    }

    public record AssignTicketRequest(@NotBlank String assigneeId, long version) {
    }

    public record AddCommentRequest(@NotBlank @Size(max = 5000) String body) {
    }

    public record CategoryResponse(
            String id,
            String code,
            String name,
            String description,
            TicketPriority defaultPriority,
            int targetMinutes) {
        static CategoryResponse from(TicketRepository.Category category) {
            return new CategoryResponse(
                    category.id(), category.code(), category.name(), category.description(),
                    category.defaultPriority(), category.targetMinutes());
        }
    }

    public record TicketSummaryResponse(
            String id,
            String code,
            String title,
            TicketStatus status,
            TicketPriority priority,
            String categoryName,
            String requesterName,
            String assigneeName,
            Instant slaDueAt,
            Instant updatedAt,
            long version) {
        static TicketSummaryResponse from(Ticket ticket) {
            return new TicketSummaryResponse(
                    ticket.id(), ticket.ticketNo(), ticket.title(), ticket.status(), ticket.priority(),
                    ticket.categoryName(), ticket.requesterName(), ticket.assigneeName(), ticket.slaDueAt(),
                    ticket.updatedAt(), ticket.version());
        }
    }

    public record ActivityResponse(
            String id, String type, String actorName, String summary, Instant occurredAt) {
        static ActivityResponse from(TicketRepository.Activity activity) {
            String summary = activity.body();
            if (summary == null && activity.toStatus() != null) {
                summary = "状态变更为 " + activity.toStatus();
            }
            return new ActivityResponse(
                    activity.id(), activity.type(), activity.actorName(), summary, activity.createdAt());
        }
    }

    public record TicketDetailResponse(
            String id,
            String code,
            String title,
            String description,
            TicketStatus status,
            TicketPriority priority,
            String categoryName,
            String requesterName,
            String requesterDepartmentName,
            String assigneeName,
            Instant slaDueAt,
            Instant createdAt,
            Instant updatedAt,
            Instant resolvedAt,
            long version,
            List<ActivityResponse> activities) {
        static TicketDetailResponse from(TicketService.TicketDetail detail) {
            Ticket ticket = detail.ticket();
            return new TicketDetailResponse(
                    ticket.id(), ticket.ticketNo(), ticket.title(), ticket.description(), ticket.status(),
                    ticket.priority(), ticket.categoryName(), ticket.requesterName(),
                    ticket.requesterDepartmentName(), ticket.assigneeName(), ticket.slaDueAt(),
                    ticket.createdAt(), ticket.updatedAt(), ticket.resolvedAt(), ticket.version(),
                    detail.activities().stream().map(ActivityResponse::from).toList());
        }
    }
}
