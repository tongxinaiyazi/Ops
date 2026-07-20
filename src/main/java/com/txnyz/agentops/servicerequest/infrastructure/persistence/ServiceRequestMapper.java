package com.txnyz.agentops.servicerequest.infrastructure.persistence;

import com.txnyz.agentops.servicerequest.application.ServiceRequestRepository;
import com.txnyz.agentops.servicerequest.domain.ServiceCatalogItem;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface ServiceRequestMapper {

    List<ServiceCatalogItem> listCatalogItems();

    ServiceCatalogItem findCatalogItem(@Param("id") String id);

    int insertRequest(@Param("request") ServiceRequest request);

    ServiceRequest findById(@Param("id") String id);

    ServiceRequest findByIdForUpdate(@Param("id") String id);

    List<ServiceRequest> list(@Param("q") ServiceRequestRepository.Query query);

    long count(@Param("q") ServiceRequestRepository.Query query);

    int decide(
            @Param("id") String id,
            @Param("expectedStatus") ServiceRequestStatus expectedStatus,
            @Param("targetStatus") ServiceRequestStatus targetStatus,
            @Param("approverId") String approverId,
            @Param("comment") String comment,
            @Param("expectedVersion") long expectedVersion,
            @Param("occurredAt") Instant occurredAt);

    int startFulfillment(
            @Param("id") String id,
            @Param("assigneeId") String assigneeId,
            @Param("ticketId") String ticketId,
            @Param("expectedVersion") long expectedVersion,
            @Param("occurredAt") Instant occurredAt);

    int complete(
            @Param("id") String id,
            @Param("comment") String comment,
            @Param("expectedVersion") long expectedVersion,
            @Param("occurredAt") Instant occurredAt);

    int cancel(
            @Param("id") String id,
            @Param("expectedStatus") ServiceRequestStatus expectedStatus,
            @Param("comment") String comment,
            @Param("expectedVersion") long expectedVersion,
            @Param("occurredAt") Instant occurredAt);

    int insertActivity(@Param("activity") ServiceRequestRepository.Activity activity);

    List<ServiceRequestRepository.Activity> listActivities(@Param("serviceRequestId") String serviceRequestId);
}
