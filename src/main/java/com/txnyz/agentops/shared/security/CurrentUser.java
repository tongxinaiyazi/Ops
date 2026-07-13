package com.txnyz.agentops.shared.security;

import java.util.Set;

/**
 * The authenticated, server-verified identity exposed to application modules.
 */
public record CurrentUser(
        String id,
        String username,
        String displayName,
        String departmentId,
        Set<String> roles,
        Set<String> permissions,
        int tokenVersion) {

    public CurrentUser {
        roles = Set.copyOf(roles);
        permissions = Set.copyOf(permissions);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    public boolean hasPermission(String permission) {
        return permissions.contains(permission);
    }
}
