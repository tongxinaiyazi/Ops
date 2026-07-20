package com.txnyz.agentops.servicerequest.api;

import com.txnyz.agentops.servicerequest.application.ServiceRequestService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/service-catalog")
public class ServiceCatalogController {

    private final ServiceRequestService serviceRequestService;

    public ServiceCatalogController(ServiceRequestService serviceRequestService) {
        this.serviceRequestService = serviceRequestService;
    }

    @GetMapping("/items")
    public List<ServiceRequestService.CatalogView> items() {
        return serviceRequestService.catalogViews();
    }
}
