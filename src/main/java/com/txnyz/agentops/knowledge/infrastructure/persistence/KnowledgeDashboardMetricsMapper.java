package com.txnyz.agentops.knowledge.infrastructure.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface KnowledgeDashboardMetricsMapper {

    long countVisiblePublishedDocuments(
            @Param("userId") String userId,
            @Param("departmentId") String departmentId,
            @Param("admin") boolean admin);
}
