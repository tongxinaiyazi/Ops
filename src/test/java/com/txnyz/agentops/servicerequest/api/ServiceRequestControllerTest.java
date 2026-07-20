package com.txnyz.agentops.servicerequest.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.servicerequest.application.ServiceRequestQueue;
import com.txnyz.agentops.servicerequest.application.ServiceRequestRepository;
import com.txnyz.agentops.servicerequest.application.ServiceRequestService;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import com.txnyz.agentops.shared.api.PageResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServiceRequestControllerTest {

    private static final Instant NOW = Instant.parse("2026-07-14T04:00:00Z");

    @Mock
    private ServiceRequestService service;

    @Test
    void listMapsStableRoleAwareQueueContract() {
        ServiceRequest request = request();
        when(service.list(0, 20, ServiceRequestQueue.APPROVAL, null, null))
                .thenReturn(PageResponse.of(List.of(request), 0, 20, 1));

        PageResponse<ServiceRequestController.ServiceRequestSummaryResponse> response =
                new ServiceRequestController(service)
                        .list(0, 20, ServiceRequestQueue.APPROVAL, null, null);

        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.requestNo()).isEqualTo("SR-20260714-0001");
            assertThat(item.catalogItemCode()).isEqualTo("SOFTWARE_LICENSE");
            assertThat(item.status()).isEqualTo(ServiceRequestStatus.PENDING_APPROVAL);
            assertThat(item.neededBy()).isEqualTo(LocalDate.parse("2026-07-20"));
        });
    }

    @Test
    void detailExposesActorsLinkedTicketAndAppendOnlyActivities() {
        ServiceRequest request = request();
        ServiceRequestRepository.Activity activity = new ServiceRequestRepository.Activity(
                "activity-1", request.id(), request.requesterId(), request.requesterName(),
                "CREATED", null, ServiceRequestStatus.PENDING_APPROVAL, "等待部门审批", NOW);
        when(service.get(request.id()))
                .thenReturn(new ServiceRequestService.ServiceRequestDetail(request, List.of(activity)));

        ServiceRequestController.ServiceRequestDetailResponse response =
                new ServiceRequestController(service).get(request.id());

        assertThat(response.requesterId()).isEqualTo("employee-1");
        assertThat(response.requesterDepartmentId()).isEqualTo("department-1");
        assertThat(response.activities()).singleElement().satisfies(item -> {
            assertThat(item.type()).isEqualTo("CREATED");
            assertThat(item.summary()).isEqualTo("等待部门审批");
        });
    }

    @Test
    void workflowEndpointsDelegateVersionAndHumanComments() {
        ServiceRequest request = request();
        when(service.get(request.id()))
                .thenReturn(new ServiceRequestService.ServiceRequestDetail(request, List.of()));

        ServiceRequestController controller = new ServiceRequestController(service);
        controller.decide(request.id(), new ServiceRequestController.ApprovalRequest(
                ServiceRequestService.ApprovalDecision.APPROVE, 2, "预算已确认"));
        controller.startFulfillment(request.id(), new ServiceRequestController.VersionRequest(3));
        controller.complete(request.id(), new ServiceRequestController.CommentedVersionRequest(4, "已交付"));
        controller.cancel(request.id(), new ServiceRequestController.CommentedVersionRequest(2, "不再需要"));

        verify(service).decide(
                request.id(), ServiceRequestService.ApprovalDecision.APPROVE, 2, "预算已确认");
        verify(service).startFulfillment(request.id(), 3);
        verify(service).complete(request.id(), 4, "已交付");
        verify(service).cancel(request.id(), 2, "不再需要");
    }

    private static ServiceRequest request() {
        return new ServiceRequest(
                "request-1", "SR-20260714-0001", "catalog-1", "SOFTWARE_LICENSE",
                "软件许可证申请", "软件与账号", true, "ticket-category-1",
                "IDE 专业版授权", "项目开发需要专业版调试工具",
                LocalDate.parse("2026-07-20"), NOW.plusSeconds(86400),
                ServiceRequestStatus.PENDING_APPROVAL, "MANUAL", "employee-1", "演示员工",
                "department-1", "总部信息技术部", null, null, null, null,
                null, null, null, null, null, null, null,
                NOW, NOW, 2);
    }
}
