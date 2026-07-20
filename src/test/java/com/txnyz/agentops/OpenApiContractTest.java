package com.txnyz.agentops;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpenApiContractTest {

    @Test
    void versionedContractCoversEveryPublicApiPathAndCriticalProtocolHeader() throws IOException {
        String contract = Files.readString(Path.of("docs", "api", "openapi.yaml"));
        List<String> paths = List.of(
                "/api/v1/auth/login",
                "/api/v1/auth/refresh",
                "/api/v1/auth/logout",
                "/api/v1/auth/me",
                "/api/v1/users/assignees",
                "/api/v1/users/directory",
                "/api/v1/dashboard/summary",
                "/api/v1/service-catalog/items",
                "/api/v1/service-requests:",
                "/api/v1/service-requests/{id}:",
                "/api/v1/service-requests/{id}/approval",
                "/api/v1/service-requests/{id}/fulfillment/start",
                "/api/v1/service-requests/{id}/fulfillment/complete",
                "/api/v1/service-requests/{id}/cancel",
                "/api/v1/tickets:",
                "/api/v1/tickets/categories",
                "/api/v1/tickets/{id}:",
                "/api/v1/tickets/{id}/status",
                "/api/v1/tickets/{id}/assignee",
                "/api/v1/tickets/{id}/comments",
                "/api/v1/knowledge/documents:",
                "/api/v1/knowledge/documents/{id}/publish",
                "/api/v1/rag/search",
                "/api/v1/agent/conversations",
                "/api/v1/agent/conversations/{conversationId}/messages",
                "/api/v1/agent/runs:",
                "/api/v1/agent/runs/{runId}/events",
                "/api/v1/agent/action-proposals/{id}/confirm",
                "/api/v1/agent/action-proposals/{id}/reject",
                "/api/v1/audit/events");

        assertThat(contract).contains(paths.toArray(String[]::new));
        assertThat(contract).contains(
                "openapi: 3.1.0",
                "bearerAuth:",
                "Idempotency-Key",
                "Last-Event-ID",
                "text/event-stream",
                "application/problem+json",
                "enum: [ALL, REQUESTED_BY_ME, ASSIGNED_TO_ME, UNASSIGNED, SLA_RISK]",
                "workspaceMode:",
                "scopeLabel:",
                "unassignedTickets:",
                "assignedToMeTickets:",
                "waitingRequesterTickets:",
                "resolvedLast7Days:",
                "description: {type: string}",
                "targetMinutes:",
                "UserDirectoryPage:",
                "ServiceCatalogItem:",
                "ServiceRequestPage:",
                "enum: [MY, APPROVAL, FULFILLMENT]",
                "enum: [PENDING_APPROVAL, APPROVED, REJECTED, FULFILLING, COMPLETED, CANCELLED]",
                "enum: [CREATE_TICKET, SUBMIT_SERVICE_REQUEST]",
                "enum: [QUEUED, RUNNING, WAITING_CONFIRMATION, COMPLETED, FAILED, CANCELLED, TIMED_OUT]",
                "enum: [PENDING, CONFIRMED, REJECTED, EXPIRED, EXECUTED, FAILED]");
    }
}
