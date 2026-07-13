package com.txnyz.agentops.identity.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface IdentityMapper {

    UserIdentityRow findByUsername(@Param("username") String username);

    UserIdentityRow findById(@Param("id") String id);

    List<String> findRoleCodes(@Param("userId") String userId);

    List<String> findPermissionCodes(@Param("userId") String userId);

    int updateLastLogin(@Param("userId") String userId, @Param("occurredAt") Instant occurredAt);

    List<com.txnyz.agentops.identity.application.IdentityRepository.AssignableUser> findAssignableUsers(
            @Param("departmentId") String departmentId,
            @Param("allDepartments") boolean allDepartments,
            @Param("limit") int limit);

    List<UserDirectoryRow> listDirectory(
            @Param("q") com.txnyz.agentops.identity.application.IdentityRepository.DirectoryQuery query);

    long countDirectory(
            @Param("q") com.txnyz.agentops.identity.application.IdentityRepository.DirectoryQuery query);
}
