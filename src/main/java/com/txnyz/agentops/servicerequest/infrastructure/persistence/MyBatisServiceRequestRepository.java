package com.txnyz.agentops.servicerequest.infrastructure.persistence;

import com.txnyz.agentops.servicerequest.application.ServiceRequestRepository;
import com.txnyz.agentops.servicerequest.domain.ServiceCatalogItem;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
class MyBatisServiceRequestRepository implements ServiceRequestRepository {

    private final ServiceRequestMapper mapper;

    MyBatisServiceRequestRepository(ServiceRequestMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<ServiceCatalogItem> listCatalogItems() {
        return mapper.listCatalogItems();
    }

    @Override
    public Optional<ServiceCatalogItem> findCatalogItem(String id) {
        return Optional.ofNullable(mapper.findCatalogItem(id));
    }

    @Override
    public void insert(ServiceRequest request) {
        mapper.insertRequest(request);
    }

    @Override
    public Optional<ServiceRequest> findById(String id) {
        return Optional.ofNullable(mapper.findById(id));
    }

    @Override
    public Optional<ServiceRequest> findByIdForUpdate(String id) {
        return Optional.ofNullable(mapper.findByIdForUpdate(id));
    }

    @Override
    public List<ServiceRequest> list(Query query) {
        return mapper.list(query);
    }

    @Override
    public long count(Query query) {
        return mapper.count(query);
    }

    @Override
    public boolean decide(
            String id,
            ServiceRequestStatus expectedStatus,
            ServiceRequestStatus targetStatus,
            String approverId,
            String comment,
            long expectedVersion,
            Instant occurredAt) {
        return mapper.decide(
                id, expectedStatus, targetStatus, approverId, comment, expectedVersion, occurredAt) == 1;
    }

    @Override
    public boolean startFulfillment(
            String id,
            String assigneeId,
            String ticketId,
            long expectedVersion,
            Instant occurredAt) {
        return mapper.startFulfillment(id, assigneeId, ticketId, expectedVersion, occurredAt) == 1;
    }

    @Override
    public boolean complete(String id, String comment, long expectedVersion, Instant occurredAt) {
        return mapper.complete(id, comment, expectedVersion, occurredAt) == 1;
    }

    @Override
    public boolean cancel(
            String id,
            ServiceRequestStatus expectedStatus,
            String comment,
            long expectedVersion,
            Instant occurredAt) {
        return mapper.cancel(id, expectedStatus, comment, expectedVersion, occurredAt) == 1;
    }

    @Override
    public void addActivity(Activity activity) {
        mapper.insertActivity(activity);
    }

    @Override
    public List<Activity> listActivities(String serviceRequestId) {
        return mapper.listActivities(serviceRequestId);
    }
}
