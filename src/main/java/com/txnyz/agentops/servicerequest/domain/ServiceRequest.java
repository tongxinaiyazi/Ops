package com.txnyz.agentops.servicerequest.domain;

import com.txnyz.agentops.shared.api.ApiException;
import java.time.Instant;
import java.time.LocalDate;

public record ServiceRequest(
        String id,
        String requestNo,
        String catalogItemId,
        String catalogItemCode,
        String catalogItemName,
        String catalogCategory,
        boolean approvalRequired,
        String ticketCategoryId,
        String subject,
        String justification,
        LocalDate neededBy,
        Instant targetDueAt,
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
        Instant completedAt,
        Instant cancelledAt,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    public void requireTransition(ServiceRequestStatus target) {
        if (!status.canTransitionTo(target)) {
            throw ApiException.unprocessable(
                    "SERVICE_REQUEST_TRANSITION_INVALID",
                    "服务申请不能从 " + status + " 迁移到 " + target);
        }
    }

    public boolean isRequester(String userId) {
        return requesterId.equals(userId);
    }

    public boolean belongsToDepartment(String departmentId) {
        return requesterDepartmentId.equals(departmentId);
    }
}
