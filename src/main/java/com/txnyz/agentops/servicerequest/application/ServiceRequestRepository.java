package com.txnyz.agentops.servicerequest.application;

import com.txnyz.agentops.servicerequest.domain.ServiceCatalogItem;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ServiceRequestRepository {

    List<ServiceCatalogItem> listCatalogItems();

    Optional<ServiceCatalogItem> findCatalogItem(String id);

    void insert(ServiceRequest request);

    Optional<ServiceRequest> findById(String id);

    Optional<ServiceRequest> findByIdForUpdate(String id);

    List<ServiceRequest> list(Query query);

    long count(Query query);

    boolean decide(
            String id,
            ServiceRequestStatus expectedStatus,
            ServiceRequestStatus targetStatus,
            String approverId,
            String comment,
            long expectedVersion,
            Instant occurredAt);

    boolean startFulfillment(
            String id,
            String assigneeId,
            String ticketId,
            long expectedVersion,
            Instant occurredAt);

    boolean complete(String id, String comment, long expectedVersion, Instant occurredAt);

    boolean cancel(String id, ServiceRequestStatus expectedStatus, String comment, long expectedVersion, Instant occurredAt);

    void addActivity(Activity activity);

    List<Activity> listActivities(String serviceRequestId);

    record Query(
            ServiceRequestQueue queue,
            boolean allDepartments,
            String userId,
            String departmentId,
            ServiceRequestStatus status,
            String keyword,
            int offset,
            int limit) {
    }

    record Activity(
            String id,
            String serviceRequestId,
            String actorId,
            String actorName,
            String type,
            ServiceRequestStatus fromStatus,
            ServiceRequestStatus toStatus,
            String body,
            Instant createdAt) {
    }
}
