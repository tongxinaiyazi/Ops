package com.txnyz.agentops.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.identity.application.IdentityRepository;
import com.txnyz.agentops.identity.application.UserDirectoryService;
import com.txnyz.agentops.identity.domain.UserStatus;
import com.txnyz.agentops.shared.api.PageResponse;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserDirectoryControllerTest {

    @Mock
    private UserDirectoryService service;

    @Test
    void mapsDirectoryIdentityAndAuthorizationFieldsToThePublicContract() {
        Instant lastLogin = Instant.parse("2026-07-12T01:00:00Z");
        Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
        IdentityRepository.DirectoryUser user = new IdentityRepository.DirectoryUser(
                "user-1", "engineer", "服务台工程师", "engineer@example.test",
                "department-1", "信息技术部", UserStatus.ACTIVE,
                Set.of("ENGINEER"), Set.of("TICKET_MANAGE", "TICKET_READ_DEPARTMENT"),
                lastLogin, createdAt);
        when(service.directory(0, 20, "engineer", UserStatus.ACTIVE, "ENGINEER"))
                .thenReturn(PageResponse.of(List.of(user), 0, 20, 1));

        PageResponse<UserDirectoryController.UserDirectoryResponse> response =
                new UserDirectoryController(service)
                        .directory(0, 20, "engineer", UserStatus.ACTIVE, "ENGINEER");

        assertThat(response.total()).isEqualTo(1);
        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(user.id());
            assertThat(item.username()).isEqualTo("engineer");
            assertThat(item.status()).isEqualTo(UserStatus.ACTIVE);
            assertThat(item.roles()).containsExactly("ENGINEER");
            assertThat(item.permissions()).contains("TICKET_MANAGE", "TICKET_READ_DEPARTMENT");
            assertThat(item.lastLoginAt()).isEqualTo(lastLogin);
            assertThat(item.createdAt()).isEqualTo(createdAt);
        });
    }
}
