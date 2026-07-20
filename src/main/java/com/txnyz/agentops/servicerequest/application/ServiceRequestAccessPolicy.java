package com.txnyz.agentops.servicerequest.application;

import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.security.CurrentUser;
import org.springframework.stereotype.Component;

@Component
final class ServiceRequestAccessPolicy {

    void requireCatalog(CurrentUser user) {
        if (user.hasRole("ADMIN")
                || user.hasPermission("SERVICE_REQUEST_CREATE")
                || user.hasPermission("SERVICE_REQUEST_READ_OWN")
                || user.hasPermission("SERVICE_REQUEST_APPROVE")
                || user.hasPermission("SERVICE_REQUEST_FULFILL")
                || user.hasPermission("SERVICE_REQUEST_FULFILL_ALL")) {
            return;
        }
        throw ApiException.forbidden("SERVICE_CATALOG_READ_FORBIDDEN", "没有服务目录读取权限");
    }

    void requireCreate(CurrentUser user) {
        if (user.hasRole("ADMIN") || user.hasPermission("SERVICE_REQUEST_CREATE")) {
            return;
        }
        throw ApiException.forbidden("SERVICE_REQUEST_CREATE_FORBIDDEN", "没有权限提交服务申请");
    }

    void requireQueue(CurrentUser user, ServiceRequestQueue queue) {
        switch (queue) {
            case MY -> requireReadOwn(user);
            case APPROVAL -> requireApprove(user);
            case FULFILLMENT -> requireFulfill(user);
        }
    }

    void requireReadOwn(CurrentUser user) {
        if (user.hasRole("ADMIN") || user.hasPermission("SERVICE_REQUEST_READ_OWN")) {
            return;
        }
        throw ApiException.forbidden("SERVICE_REQUEST_READ_FORBIDDEN", "没有服务申请读取权限");
    }

    void requireApprove(CurrentUser user) {
        if (user.hasRole("ADMIN") || user.hasPermission("SERVICE_REQUEST_APPROVE")) {
            return;
        }
        throw ApiException.forbidden("SERVICE_REQUEST_APPROVE_FORBIDDEN", "没有服务申请审批权限");
    }

    void requireFulfill(CurrentUser user) {
        if (user.hasRole("ADMIN")
                || user.hasPermission("SERVICE_REQUEST_FULFILL_ALL")
                || user.hasPermission("SERVICE_REQUEST_FULFILL")) {
            return;
        }
        throw ApiException.forbidden("SERVICE_REQUEST_FULFILL_FORBIDDEN", "没有服务申请履约权限");
    }

    void requireVisible(CurrentUser user, ServiceRequest request) {
        if (request.isRequester(user.id())
                || user.hasRole("ADMIN")
                || user.hasPermission("SERVICE_REQUEST_FULFILL_ALL")
                || ((user.hasPermission("SERVICE_REQUEST_APPROVE")
                                || user.hasPermission("SERVICE_REQUEST_FULFILL"))
                        && request.belongsToDepartment(user.departmentId()))) {
            return;
        }
        throw ApiException.notFound("SERVICE_REQUEST_NOT_FOUND", "服务申请不存在");
    }

    void requireDepartmentApproval(CurrentUser user, ServiceRequest request) {
        requireApprove(user);
        if (request.isRequester(user.id())) {
            throw ApiException.forbidden(
                    "SERVICE_REQUEST_SELF_APPROVAL_FORBIDDEN", "服务申请不能由申请人本人审批");
        }
        if (user.hasRole("ADMIN") || request.belongsToDepartment(user.departmentId())) {
            return;
        }
        throw ApiException.notFound("SERVICE_REQUEST_NOT_FOUND", "服务申请不存在");
    }

    void requireDepartmentFulfillment(CurrentUser user, ServiceRequest request) {
        requireFulfill(user);
        if (user.hasRole("ADMIN")
                || user.hasPermission("SERVICE_REQUEST_FULFILL_ALL")
                || request.belongsToDepartment(user.departmentId())) {
            return;
        }
        throw ApiException.notFound("SERVICE_REQUEST_NOT_FOUND", "服务申请不存在");
    }

    void requireCompletion(CurrentUser user, ServiceRequest request) {
        requireDepartmentFulfillment(user, request);
        if (user.hasRole("ADMIN")
                || user.hasPermission("SERVICE_REQUEST_FULFILL_ALL")
                || user.id().equals(request.fulfillmentAssigneeId())) {
            return;
        }
        throw ApiException.forbidden("SERVICE_REQUEST_ASSIGNEE_REQUIRED", "只有当前履约工程师可以完成申请");
    }

    boolean allDepartments(CurrentUser user, ServiceRequestQueue queue) {
        if (user.hasRole("ADMIN")) {
            return true;
        }
        return queue == ServiceRequestQueue.FULFILLMENT
                && user.hasPermission("SERVICE_REQUEST_FULFILL_ALL");
    }
}
