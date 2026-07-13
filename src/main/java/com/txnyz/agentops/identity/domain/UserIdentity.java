package com.txnyz.agentops.identity.domain;

import com.txnyz.agentops.shared.security.CurrentUser;
import java.util.Set;

public record UserIdentity(
        String id,
        String username,
        String displayName,
        String email,
        String passwordHash,
        String departmentId,
        String departmentName,
        UserStatus status,
        int tokenVersion,
        Set<String> roles,
        Set<String> permissions) {

    public UserIdentity {
        roles = Set.copyOf(roles);
        permissions = Set.copyOf(permissions);
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public CurrentUser toCurrentUser() {
        return new CurrentUser(
                id, username, displayName, departmentId, roles, permissions, tokenVersion);
    }
}
