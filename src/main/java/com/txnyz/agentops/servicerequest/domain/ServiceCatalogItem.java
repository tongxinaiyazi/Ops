package com.txnyz.agentops.servicerequest.domain;

public record ServiceCatalogItem(
        String id,
        String code,
        String name,
        String description,
        String category,
        boolean approvalRequired,
        String ticketCategoryId,
        int targetHours,
        boolean enabled) {
}
