package com.txnyz.agentops.identity.application;

import com.txnyz.agentops.identity.domain.UserIdentity;
import com.txnyz.agentops.identity.domain.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface IdentityRepository {

    Optional<UserIdentity> findByUsername(String username);

    Optional<UserIdentity> findById(String id);

    void recordSuccessfulLogin(String userId, Instant occurredAt);

    List<AssignableUser> findAssignableUsers(String departmentId, boolean allDepartments, int limit);

    List<DirectoryUser> listDirectory(DirectoryQuery query);

    long countDirectory(DirectoryQuery query);

    record AssignableUser(String id, String displayName, String departmentId, String departmentName) {
    }

    record DirectoryQuery(
            String keyword, UserStatus status, String role, int offset, int limit) {
    }

    record DirectoryUser(
            String id,
            String username,
            String displayName,
            String email,
            String departmentId,
            String departmentName,
            UserStatus status,
            Set<String> roles,
            Set<String> permissions,
            Instant lastLoginAt,
            Instant createdAt) {

        public DirectoryUser {
            roles = Set.copyOf(roles);
            permissions = Set.copyOf(permissions);
        }
    }
}
