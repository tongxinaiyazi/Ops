package com.txnyz.agentops.servicerequest.application;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.servicerequest.domain.ServiceCatalogItem;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import com.txnyz.agentops.ticket.application.TicketService;
import com.txnyz.agentops.ticket.domain.Ticket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServiceRequestService {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{8,100}");
    private static final DateTimeFormatter REQUEST_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final ServiceRequestRepository requests;
    private final ServiceRequestIdempotencyRepository idempotency;
    private final ServiceRequestAccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;
    private final TicketService ticketService;
    private final AuditService auditService;
    private final Clock clock;

    public ServiceRequestService(
            ServiceRequestRepository requests,
            ServiceRequestIdempotencyRepository idempotency,
            ServiceRequestAccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider,
            TicketService ticketService,
            AuditService auditService,
            Clock clock) {
        this.requests = requests;
        this.idempotency = idempotency;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
        this.ticketService = ticketService;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CatalogView> catalogViews() {
        return catalogViewsFor(currentUserProvider.requireCurrentUser());
    }

    @Transactional(readOnly = true)
    public List<CatalogView> catalogViewsForAgent(CurrentUser user) {
        return catalogViewsFor(user);
    }

    private List<CatalogView> catalogViewsFor(CurrentUser user) {
        accessPolicy.requireCatalog(user);
        return requests.listCatalogItems().stream().map(CatalogView::from).toList();
    }

    @Transactional
    public ServiceRequest create(CreateCommand command, String idempotencyKey) {
        return create(command, idempotencyKey, "MANUAL");
    }

    @Transactional
    public ServiceRequest create(CreateCommand command, String idempotencyKey, String source) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        accessPolicy.requireCreate(user);
        CreateCommand normalizedCommand = validateAndNormalizeCreate(command, idempotencyKey, source);
        String requestHash = requestHash(normalizedCommand, source);
        String claimId = UUID.randomUUID().toString();
        boolean claimed = idempotency.claim(
                claimId, user.id(), idempotencyKey, requestHash, clock.instant().plusSeconds(86400));
        if (!claimed) {
            ServiceRequestIdempotencyRepository.Record existing = idempotency.find(user.id(), idempotencyKey)
                    .orElseThrow(() -> ApiException.conflict(
                            "IDEMPOTENCY_CONFLICT", "幂等请求正在处理"));
            if (!existing.requestHash().equals(requestHash)) {
                throw ApiException.conflict(
                        "IDEMPOTENCY_KEY_REUSED", "同一幂等键不能用于不同请求");
            }
            if ("COMPLETED".equals(existing.state()) && existing.resourceId() != null) {
                return requests.findById(existing.resourceId())
                        .orElseThrow(() -> ApiException.conflict(
                                "IDEMPOTENCY_RESULT_MISSING", "原请求结果不可用"));
            }
            throw ApiException.conflict("IDEMPOTENCY_IN_PROGRESS", "相同请求正在处理");
        }

        ServiceCatalogItem item = requests.findCatalogItem(normalizedCommand.catalogItemId())
                .orElseThrow(() -> ApiException.badRequest(
                        "SERVICE_CATALOG_ITEM_INVALID", "服务目录项无效"));
        Instant now = clock.instant();
        String requestId = UUID.randomUUID().toString();
        ServiceRequestStatus initialStatus = item.approvalRequired()
                ? ServiceRequestStatus.PENDING_APPROVAL
                : ServiceRequestStatus.APPROVED;
        ServiceRequest request = new ServiceRequest(
                requestId,
                "SR-" + REQUEST_DATE.format(now) + '-'
                        + requestId.substring(0, 8).toUpperCase(Locale.ROOT),
                item.id(),
                item.code(),
                item.name(),
                item.category(),
                item.approvalRequired(),
                item.ticketCategoryId(),
                normalizedCommand.subject(),
                normalizedCommand.justification(),
                normalizedCommand.neededBy(),
                now.plusSeconds(item.targetHours() * 3600L),
                initialStatus,
                source,
                user.id(),
                user.displayName(),
                user.departmentId(),
                "",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                now,
                now,
                0);
        requests.insert(request);
        requests.addActivity(new ServiceRequestRepository.Activity(
                UUID.randomUUID().toString(), request.id(), user.id(), user.displayName(),
                "CREATED", null, initialStatus,
                item.approvalRequired() ? "服务申请已提交，等待部门审批" : "服务申请已提交，进入履约队列",
                now));
        idempotency.complete(claimId, request.id());
        auditService.recordSuccess(
                user, "SERVICE_REQUEST", "SERVICE_REQUEST_CREATED", "SERVICE_REQUEST", request.id(),
                "服务申请已提交");
        return requests.findById(request.id()).orElse(request);
    }

    @Transactional(readOnly = true)
    public PageResponse<ServiceRequest> list(
            int page,
            int size,
            ServiceRequestQueue queue,
            ServiceRequestStatus status,
            String keyword) {
        if (page < 0 || size < 1 || size > 100 || page > Integer.MAX_VALUE / size) {
            throw ApiException.badRequest("SERVICE_REQUEST_PAGE_INVALID", "分页参数无效");
        }
        CurrentUser user = currentUserProvider.requireCurrentUser();
        ServiceRequestQueue effectiveQueue = queue == null ? ServiceRequestQueue.MY : queue;
        accessPolicy.requireQueue(user, effectiveQueue);
        ServiceRequestRepository.Query query = new ServiceRequestRepository.Query(
                effectiveQueue,
                accessPolicy.allDepartments(user, effectiveQueue),
                user.id(),
                user.departmentId(),
                status,
                normalizeOptional(keyword, 100),
                page * size,
                size);
        return PageResponse.of(requests.list(query), page, size, requests.count(query));
    }

    @Transactional(readOnly = true)
    public List<ServiceRequest> listForAgent(CurrentUser user, int limit) {
        accessPolicy.requireReadOwn(user);
        ServiceRequestRepository.Query query = new ServiceRequestRepository.Query(
                ServiceRequestQueue.MY,
                false,
                user.id(),
                user.departmentId(),
                null,
                null,
                0,
                Math.min(Math.max(limit, 1), 20));
        return requests.list(query);
    }

    @Transactional(readOnly = true)
    public ServiceRequestDetail get(String id) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        ServiceRequest request = requests.findById(id)
                .orElseThrow(() -> ApiException.notFound(
                        "SERVICE_REQUEST_NOT_FOUND", "服务申请不存在"));
        accessPolicy.requireVisible(user, request);
        return new ServiceRequestDetail(request, requests.listActivities(id));
    }

    @Transactional
    public ServiceRequest decide(String id, ApprovalDecision decision, long version, String comment) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        ServiceRequest current = requests.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound(
                        "SERVICE_REQUEST_NOT_FOUND", "服务申请不存在"));
        accessPolicy.requireDepartmentApproval(user, current);
        ServiceRequestStatus target = switch (decision) {
            case APPROVE -> ServiceRequestStatus.APPROVED;
            case REJECT -> ServiceRequestStatus.REJECTED;
        };
        String normalizedComment = normalizeOptional(comment, 2000);
        if (decision == ApprovalDecision.REJECT && normalizedComment == null) {
            throw ApiException.badRequest(
                    "SERVICE_REQUEST_REJECTION_COMMENT_REQUIRED", "驳回服务申请时必须填写原因");
        }
        current.requireTransition(target);
        requireVersion(current, version);
        Instant now = clock.instant();
        if (!requests.decide(
                id, current.status(), target, user.id(), normalizedComment, version, now)) {
            throw versionConflict();
        }
        requests.addActivity(activity(
                current, user, decision == ApprovalDecision.APPROVE ? "APPROVED" : "REJECTED",
                current.status(), target, normalizedComment, now));
        auditService.recordSuccess(
                user, "SERVICE_REQUEST",
                decision == ApprovalDecision.APPROVE
                        ? "SERVICE_REQUEST_APPROVED" : "SERVICE_REQUEST_REJECTED",
                "SERVICE_REQUEST", id,
                decision == ApprovalDecision.APPROVE ? "服务申请已批准" : "服务申请已驳回");
        return requests.findById(id).orElseThrow();
    }

    @Transactional
    public ServiceRequest startFulfillment(String id, long version) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        ServiceRequest current = requests.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound(
                        "SERVICE_REQUEST_NOT_FOUND", "服务申请不存在"));
        accessPolicy.requireDepartmentFulfillment(user, current);
        current.requireTransition(ServiceRequestStatus.FULFILLING);
        requireVersion(current, version);
        Ticket ticket = ticketService.createForServiceRequest(new TicketService.ServiceRequestTicketCommand(
                current.id(), current.requestNo(), current.requesterId(), current.requesterName(),
                current.requesterDepartmentId(), current.subject(), current.justification(),
                current.ticketCategoryId(), current.targetDueAt()));
        Instant now = clock.instant();
        if (!requests.startFulfillment(id, user.id(), ticket.id(), version, now)) {
            throw versionConflict();
        }
        requests.addActivity(activity(
                current, user, "FULFILLMENT_STARTED", current.status(),
                ServiceRequestStatus.FULFILLING,
                "履约工单 " + ticket.ticketNo() + " 已创建并指派", now));
        auditService.recordSuccess(
                user, "SERVICE_REQUEST", "SERVICE_REQUEST_FULFILLMENT_STARTED",
                "SERVICE_REQUEST", id, "服务申请已进入履约阶段");
        return requests.findById(id).orElseThrow();
    }

    @Transactional
    public ServiceRequest complete(String id, long version, String comment) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        ServiceRequest current = requests.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound(
                        "SERVICE_REQUEST_NOT_FOUND", "服务申请不存在"));
        accessPolicy.requireCompletion(user, current);
        current.requireTransition(ServiceRequestStatus.COMPLETED);
        requireVersion(current, version);
        String normalizedComment = requireText(comment, 2000, "SERVICE_REQUEST_COMPLETION_COMMENT_REQUIRED",
                "完成服务申请时必须填写履约说明");
        Instant now = clock.instant();
        if (!requests.complete(id, normalizedComment, version, now)) {
            throw versionConflict();
        }
        requests.addActivity(activity(
                current, user, "COMPLETED", current.status(), ServiceRequestStatus.COMPLETED,
                normalizedComment, now));
        auditService.recordSuccess(
                user, "SERVICE_REQUEST", "SERVICE_REQUEST_COMPLETED", "SERVICE_REQUEST", id,
                "服务申请履约完成");
        return requests.findById(id).orElseThrow();
    }

    @Transactional
    public ServiceRequest cancel(String id, long version, String comment) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        ServiceRequest current = requests.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound(
                        "SERVICE_REQUEST_NOT_FOUND", "服务申请不存在"));
        accessPolicy.requireReadOwn(user);
        if (!current.isRequester(user.id())) {
            throw ApiException.notFound("SERVICE_REQUEST_NOT_FOUND", "服务申请不存在");
        }
        current.requireTransition(ServiceRequestStatus.CANCELLED);
        requireVersion(current, version);
        String normalizedComment = requireText(comment, 2000, "SERVICE_REQUEST_CANCEL_COMMENT_REQUIRED",
                "取消服务申请时必须填写原因");
        Instant now = clock.instant();
        if (!requests.cancel(id, current.status(), normalizedComment, version, now)) {
            throw versionConflict();
        }
        requests.addActivity(activity(
                current, user, "CANCELLED", current.status(), ServiceRequestStatus.CANCELLED,
                normalizedComment, now));
        auditService.recordSuccess(
                user, "SERVICE_REQUEST", "SERVICE_REQUEST_CANCELLED", "SERVICE_REQUEST", id,
                "服务申请已取消");
        return requests.findById(id).orElseThrow();
    }

    private CreateCommand validateAndNormalizeCreate(
            CreateCommand command, String idempotencyKey, String source) {
        if (command == null) {
            throw ApiException.badRequest("SERVICE_REQUEST_INVALID", "服务申请内容不能为空");
        }
        String catalogItemId = requireText(
                command.catalogItemId(), 36, "SERVICE_CATALOG_ITEM_INVALID", "服务目录项不能为空");
        String subject = requireText(
                command.subject(), 200, "SERVICE_REQUEST_SUBJECT_INVALID", "申请主题不能为空");
        String justification = requireText(
                command.justification(), 5000, "SERVICE_REQUEST_JUSTIFICATION_INVALID", "申请说明不能为空");
        if (idempotencyKey == null || !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_INVALID", "Idempotency-Key 格式无效");
        }
        if (!"MANUAL".equals(source) && !"AGENT_PROPOSAL".equals(source)) {
            throw ApiException.badRequest("SERVICE_REQUEST_SOURCE_INVALID", "服务申请来源无效");
        }
        if (command.neededBy() != null
                && !command.neededBy().isAfter(LocalDate.now(clock))) {
            throw ApiException.badRequest("SERVICE_REQUEST_NEEDED_BY_INVALID", "期望完成时间必须晚于当前时间");
        }
        return new CreateCommand(catalogItemId, subject, justification, command.neededBy());
    }

    private static void requireVersion(ServiceRequest current, long expectedVersion) {
        if (current.version() != expectedVersion) {
            throw versionConflict();
        }
    }

    private static ApiException versionConflict() {
        return ApiException.conflict(
                "SERVICE_REQUEST_VERSION_CONFLICT", "服务申请已被其他人修改，请刷新后重试");
    }

    private static ServiceRequestRepository.Activity activity(
            ServiceRequest current,
            CurrentUser actor,
            String type,
            ServiceRequestStatus from,
            ServiceRequestStatus to,
            String body,
            Instant occurredAt) {
        return new ServiceRequestRepository.Activity(
                UUID.randomUUID().toString(), current.id(), actor.id(), actor.displayName(),
                type, from, to, body, occurredAt);
    }

    private static String requestHash(CreateCommand command, String source) {
        String canonical = command.catalogItemId().strip() + '\n'
                + command.subject().strip() + '\n'
                + command.justification().strip() + '\n'
                + String.valueOf(command.neededBy()) + '\n'
                + source;
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String requireText(String value, int maxLength, String code, String message) {
        String normalized = normalizeOptional(value, maxLength);
        if (normalized == null || value.strip().length() > maxLength) {
            throw ApiException.badRequest(code, message);
        }
        return normalized;
    }

    private static String normalizeOptional(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.strip();
        return normalized.substring(0, Math.min(normalized.length(), maxLength));
    }

    public record CreateCommand(
            String catalogItemId,
            String subject,
            String justification,
            LocalDate neededBy) {
    }

    public record CatalogView(
            String id,
            String code,
            String name,
            String description,
            String category,
            boolean approvalRequired,
            String ticketCategoryId,
            int targetHours,
            boolean enabled) {

        static CatalogView from(ServiceCatalogItem item) {
            return new CatalogView(
                    item.id(), item.code(), item.name(), item.description(), item.category(),
                    item.approvalRequired(), item.ticketCategoryId(), item.targetHours(), item.enabled());
        }
    }

    public record ServiceRequestDetail(
            ServiceRequest request, List<ServiceRequestRepository.Activity> activities) {
    }

    public enum ApprovalDecision {
        APPROVE,
        REJECT
    }
}
