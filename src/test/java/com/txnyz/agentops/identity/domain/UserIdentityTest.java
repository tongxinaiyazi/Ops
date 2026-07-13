package com.txnyz.agentops.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.txnyz.agentops.shared.security.CurrentUser;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UserIdentityTest {

    @Test
    void copiesAuthorizationSetsAndPreservesTheTokenVersion() {
        Set<String> roles = new HashSet<>(Set.of("EMPLOYEE"));
        Set<String> permissions = new HashSet<>(Set.of("AGENT_USE"));
        UserIdentity identity = identity(UserStatus.ACTIVE, roles, permissions);

        roles.add("ADMIN");
        permissions.add("SYSTEM_ADMIN");
        CurrentUser currentUser = identity.toCurrentUser();

        assertThat(identity.roles()).containsExactly("EMPLOYEE");
        assertThat(identity.permissions()).containsExactly("AGENT_USE");
        assertThat(currentUser.tokenVersion()).isEqualTo(7);
        assertThatThrownBy(() -> identity.roles().add("ADMIN"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void onlyActiveUsersAreActive() {
        assertThat(identity(UserStatus.ACTIVE, Set.of(), Set.of()).isActive()).isTrue();
        assertThat(identity(UserStatus.LOCKED, Set.of(), Set.of()).isActive()).isFalse();
        assertThat(identity(UserStatus.DISABLED, Set.of(), Set.of()).isActive()).isFalse();
    }

    private static UserIdentity identity(
            UserStatus status, Set<String> roles, Set<String> permissions) {
        return new UserIdentity(
                "user-1",
                "employee",
                "Employee",
                "employee@agentops.local",
                "password-hash",
                "department-1",
                "IT",
                status,
                7,
                roles,
                permissions);
    }
}
