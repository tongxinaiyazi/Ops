package com.txnyz.agentops.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import com.txnyz.agentops.identity.domain.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserDirectoryServiceTest {

    @Mock
    private IdentityRepository repository;
    @Mock
    private CurrentUserProvider currentUserProvider;
    @InjectMocks
    private UserDirectoryService service;

    @Test
    void administratorCanListAssignableEngineersAcrossDepartments() {
        CurrentUser admin = user(Set.of("ADMIN"), Set.of());
        IdentityRepository.AssignableUser engineer =
                new IdentityRepository.AssignableUser("engineer-1", "工程师", "department-2", "平台部");
        when(currentUserProvider.requireCurrentUser()).thenReturn(admin);
        when(repository.findAssignableUsers(admin.departmentId(), true, 100)).thenReturn(List.of(engineer));

        assertThat(service.assignableUsers()).containsExactly(engineer);
        verify(repository).findAssignableUsers(admin.departmentId(), true, 100);
    }

    @Test
    void departmentManagerIsRestrictedToTheirDepartment() {
        CurrentUser manager = user(Set.of("ENGINEER"), Set.of("TICKET_MANAGE"));
        when(currentUserProvider.requireCurrentUser()).thenReturn(manager);

        service.assignableUsers();

        verify(repository).findAssignableUsers(manager.departmentId(), false, 100);
    }

    @Test
    void leadEngineerCanListAssignableEngineersAcrossDepartments() {
        CurrentUser leadEngineer = user(
                Set.of("LEAD_ENGINEER"), Set.of("TICKET_MANAGE", "TICKET_MANAGE_ALL"));
        when(currentUserProvider.requireCurrentUser()).thenReturn(leadEngineer);

        service.assignableUsers();

        verify(repository).findAssignableUsers(leadEngineer.departmentId(), true, 100);
    }

    @Test
    void ordinaryEmployeeCannotEnumerateTheAssigneeDirectory() {
        when(currentUserProvider.requireCurrentUser())
                .thenReturn(user(Set.of("EMPLOYEE"), Set.of("TICKET_CREATE")));

        assertThatThrownBy(service::assignableUsers)
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("ASSIGNEE_DIRECTORY_FORBIDDEN");
                });
        verifyNoInteractions(repository);
    }

    @Test
    void administratorCanPageAndFilterTheFullUserDirectory() {
        CurrentUser admin = user(Set.of("ADMIN"), Set.of());
        IdentityRepository.DirectoryUser directoryUser = new IdentityRepository.DirectoryUser(
                "user-2", "engineer", "工程师", "engineer@example.test",
                "department-2", "平台部", UserStatus.ACTIVE,
                Set.of("ENGINEER"), Set.of("TICKET_MANAGE"),
                Instant.parse("2026-07-12T00:00:00Z"), Instant.parse("2026-01-01T00:00:00Z"));
        when(currentUserProvider.requireCurrentUser()).thenReturn(admin);
        IdentityRepository.DirectoryQuery query = new IdentityRepository.DirectoryQuery(
                "工程师", UserStatus.ACTIVE, "ENGINEER", 20, 20);
        when(repository.listDirectory(query)).thenReturn(List.of(directoryUser));
        when(repository.countDirectory(query)).thenReturn(1L);

        PageResponse<IdentityRepository.DirectoryUser> result =
                service.directory(1, 20, "  工程师  ", UserStatus.ACTIVE, " engineer ");

        assertThat(result.items()).containsExactly(directoryUser);
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.total()).isEqualTo(1);
        verify(repository).listDirectory(query);
        verify(repository).countDirectory(query);
    }

    @Test
    void systemAdministratorPermissionAlsoAllowsDirectoryRead() {
        CurrentUser systemAdmin = user(Set.of("EMPLOYEE"), Set.of("SYSTEM_ADMIN"));
        when(currentUserProvider.requireCurrentUser()).thenReturn(systemAdmin);
        IdentityRepository.DirectoryQuery query =
                new IdentityRepository.DirectoryQuery(null, null, null, 0, 100);
        when(repository.listDirectory(query)).thenReturn(List.of());
        when(repository.countDirectory(query)).thenReturn(0L);

        assertThat(service.directory(0, 100, null, null, null).items()).isEmpty();
    }

    @Test
    void nonAdministratorCannotReadOrProbeTheUserDirectory() {
        when(currentUserProvider.requireCurrentUser())
                .thenReturn(user(Set.of("ENGINEER"), Set.of("TICKET_MANAGE")));

        assertThatThrownBy(() -> service.directory(-1, 1000, null, null, "invalid-role"))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("USER_DIRECTORY_FORBIDDEN");
                });
        verifyNoInteractions(repository);
    }

    @Test
    void leadEngineerCannotReadTheAdministrativeUserDirectory() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(user(
                Set.of("LEAD_ENGINEER"), Set.of("TICKET_MANAGE", "TICKET_MANAGE_ALL")));

        assertThatThrownBy(() -> service.directory(0, 20, null, null, null))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("USER_DIRECTORY_FORBIDDEN");
                });
        verifyNoInteractions(repository);
    }

    @Test
    void administratorReceivesStableErrorsForInvalidDirectoryFilters() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(user(Set.of("ADMIN"), Set.of()));

        assertThatThrownBy(() -> service.directory(Integer.MAX_VALUE, 100, null, null, null))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("USER_DIRECTORY_PAGE_INVALID"));
        assertThatThrownBy(() -> service.directory(0, 20, null, null, "invalid-role!"))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("USER_DIRECTORY_ROLE_INVALID"));
        verifyNoInteractions(repository);
    }

    private static CurrentUser user(Set<String> roles, Set<String> permissions) {
        return new CurrentUser(
                "user-1", "user", "用户", "department-1", roles, permissions, 0);
    }
}
