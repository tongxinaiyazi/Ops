package com.txnyz.agentops.servicerequest.api;

import com.txnyz.agentops.servicerequest.application.ServiceRequestQueue;
import com.txnyz.agentops.servicerequest.application.ServiceRequestRepository;
import com.txnyz.agentops.servicerequest.application.ServiceRequestService;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import com.txnyz.agentops.shared.api.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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

@Validated
@RestController
@RequestMapping("/api/v1/service-requests")
public class ServiceRequestController {

    private final ServiceRequestService serviceRequestService;

    public ServiceRequestController(ServiceRequestService serviceRequestService) {
        this.serviceRequestService = serviceRequestService;
    }

    @PostMapping
    public ResponseEntity<ServiceRequestDetailResponse> create(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateServiceRequestRequest request) {
        ServiceRequest created = serviceRequestService.create(
                new ServiceRequestService.CreateCommand(
                        request.catalogItemId(), request.subject(), request.justification(), request.neededBy()),
                idempotencyKey,
                "MANUAL");
        return ResponseEntity.created(URI.create("/api/v1/service-requests/" + created.id()))
                .body(ServiceRequestDetailResponse.from(serviceRequestService.get(created.id())));
    }

    @GetMapping
    public PageResponse<ServiceRequestSummaryResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "MY") ServiceRequestQueue queue,
            @RequestParam(required = false) ServiceRequestStatus status,
            @RequestParam(required = false) String keyword) {
        PageResponse<ServiceRequest> result =
                serviceRequestService.list(page, size, queue, status, keyword);
        return PageResponse.of(
                result.items().stream().map(ServiceRequestSummaryResponse::from).toList(),
                result.page(), result.size(), result.total());
    }

    @GetMapping("/{id}")
    public ServiceRequestDetailResponse get(@PathVariable String id) {
        return ServiceRequestDetailResponse.from(serviceRequestService.get(id));
    }

    @PostMapping("/{id}/approval")
    public ServiceRequestDetailResponse decide(
            @PathVariable String id,
            @Valid @RequestBody ApprovalRequest request) {
        serviceRequestService.decide(id, request.decision(), request.version(), request.comment());
        return ServiceRequestDetailResponse.from(serviceRequestService.get(id));
    }

    @PostMapping("/{id}/fulfillment/start")
    public ServiceRequestDetailResponse startFulfillment(
            @PathVariable String id,
            @Valid @RequestBody VersionRequest request) {
        serviceRequestService.startFulfillment(id, request.version());
        return ServiceRequestDetailResponse.from(serviceRequestService.get(id));
    }

    @PostMapping("/{id}/fulfillment/complete")
    public ServiceRequestDetailResponse complete(
            @PathVariable String id,
            @Valid @RequestBody CommentedVersionRequest request) {
        serviceRequestService.complete(id, request.version(), request.comment());
        return ServiceRequestDetailResponse.from(serviceRequestService.get(id));
    }

    @PostMapping("/{id}/cancel")
    public ServiceRequestDetailResponse cancel(
            @PathVariable String id,
            @Valid @RequestBody CommentedVersionRequest request) {
        serviceRequestService.cancel(id, request.version(), request.comment());
        return ServiceRequestDetailResponse.from(serviceRequestService.get(id));
    }

    public record CreateServiceRequestRequest(
            @NotBlank @Size(max = 36) String catalogItemId,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 5000) String justification,
            LocalDate neededBy) {
    }

    public record ApprovalRequest(
            @NotNull ServiceRequestService.ApprovalDecision decision,
            @PositiveOrZero long version,
            @Size(max = 2000) String comment) {
    }

    public record VersionRequest(@PositiveOrZero long version) {
    }

    public record CommentedVersionRequest(
            @PositiveOrZero long version,
            @NotBlank @Size(max = 2000) String comment) {
    }

    public record ServiceRequestSummaryResponse(
            String id,
            String requestNo,
            String catalogItemCode,
            String catalogItemName,
            String catalogCategory,
            String subject,
            ServiceRequestStatus status,
            String source,
            String requesterName,
            String requesterDepartmentName,
            String approverName,
            String fulfillmentAssigneeName,
            String linkedTicketId,
            String linkedTicketNo,
            LocalDate neededBy,
            Instant targetDueAt,
            Instant updatedAt,
            long version) {

        static ServiceRequestSummaryResponse from(ServiceRequest request) {
            return new ServiceRequestSummaryResponse(
                    request.id(), request.requestNo(), request.catalogItemCode(), request.catalogItemName(),
                    request.catalogCategory(), request.subject(), request.status(), request.source(),
                    request.requesterName(), request.requesterDepartmentName(), request.approverName(),
                    request.fulfillmentAssigneeName(), request.linkedTicketId(), request.linkedTicketNo(),
                    request.neededBy(), request.targetDueAt(), request.updatedAt(), request.version());
        }
    }

    public record ActivityResponse(
            String id,
            String type,
            String actorName,
            ServiceRequestStatus fromStatus,
            ServiceRequestStatus toStatus,
            String summary,
            Instant occurredAt) {

        static ActivityResponse from(ServiceRequestRepository.Activity activity) {
            String summary = activity.body();
            if (summary == null && activity.toStatus() != null) {
                summary = "状态变更为 " + activity.toStatus();
            }
            return new ActivityResponse(
                    activity.id(), activity.type(), activity.actorName(), activity.fromStatus(),
                    activity.toStatus(), summary, activity.createdAt());
        }
    }

    public record ServiceRequestDetailResponse(
            String id,
            String requestNo,
            String catalogItemId,
            String catalogItemCode,
            String catalogItemName,
            String catalogCategory,
            boolean approvalRequired,
            String subject,
            String justification,
            ServiceRequestStatus status,
            String source,
            String requesterId,
            String requesterName,
            String requesterDepartmentId,
            String requesterDepartmentName,
            String approverId,
            String approverName,
            String decisionComment,
            Instant decidedAt,
            String fulfillmentAssigneeId,
            String fulfillmentAssigneeName,
            String linkedTicketId,
            String linkedTicketNo,
            String fulfillmentComment,
            LocalDate neededBy,
            Instant targetDueAt,
            Instant completedAt,
            Instant cancelledAt,
            Instant createdAt,
            Instant updatedAt,
            long version,
            List<ActivityResponse> activities) {

        static ServiceRequestDetailResponse from(ServiceRequestService.ServiceRequestDetail detail) {
            ServiceRequest request = detail.request();
            return new ServiceRequestDetailResponse(
                    request.id(), request.requestNo(), request.catalogItemId(), request.catalogItemCode(),
                    request.catalogItemName(), request.catalogCategory(), request.approvalRequired(),
                    request.subject(), request.justification(), request.status(), request.source(),
                    request.requesterId(), request.requesterName(), request.requesterDepartmentId(),
                    request.requesterDepartmentName(), request.approverId(), request.approverName(),
                    request.decisionComment(), request.decidedAt(), request.fulfillmentAssigneeId(),
                    request.fulfillmentAssigneeName(),
                    request.linkedTicketId(), request.linkedTicketNo(), request.fulfillmentComment(),
                    request.neededBy(), request.targetDueAt(), request.completedAt(), request.cancelledAt(),
                    request.createdAt(), request.updatedAt(), request.version(),
                    detail.activities().stream().map(ActivityResponse::from).toList());
        }
    }
}
