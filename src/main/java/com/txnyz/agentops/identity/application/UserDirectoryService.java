package com.txnyz.agentops.identity.application;

import com.txnyz.agentops.identity.domain.UserStatus;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserDirectoryService {

    private static final int ASSIGNEE_LIMIT = 100;

    private final IdentityRepository repository;
    private final CurrentUserProvider currentUserProvider;

    public UserDirectoryService(
            IdentityRepository repository, CurrentUserProvider currentUserProvider) {
        this.repository = repository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional(readOnly = true)
    public List<IdentityRepository.AssignableUser> assignableUsers() {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        if (!user.hasRole("ADMIN")
                && !user.hasPermission("TICKET_MANAGE_ALL")
                && !user.hasPermission("TICKET_MANAGE")) {
            throw ApiException.forbidden("ASSIGNEE_DIRECTORY_FORBIDDEN", "没有权限读取可指派人员");
        }
        return repository.findAssignableUsers(
                user.departmentId(),
                user.hasRole("ADMIN") || user.hasPermission("TICKET_MANAGE_ALL"),
                ASSIGNEE_LIMIT);
    }

    @Transactional(readOnly = true)
    public PageResponse<IdentityRepository.DirectoryUser> directory(
            int page, int size, String keyword, UserStatus status, String role) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        if (!user.hasRole("ADMIN") && !user.hasPermission("SYSTEM_ADMIN")) {
            throw ApiException.forbidden("USER_DIRECTORY_FORBIDDEN", "没有权限读取用户目录");
        }
        if (page < 0 || size < 1 || size > 100 || page > Integer.MAX_VALUE / size) {
            throw ApiException.badRequest("USER_DIRECTORY_PAGE_INVALID", "分页参数无效");
        }
        String safeKeyword = normalize(keyword);
        String safeRole = normalizeRole(role);
        IdentityRepository.DirectoryQuery query = new IdentityRepository.DirectoryQuery(
                safeKeyword, status, safeRole, page * size, size);
        return PageResponse.of(
                repository.listDirectory(query), page, size, repository.countDirectory(query));
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String normalizeRole(String value) {
        String normalized = normalize(value);
        if (normalized == null) {
            return null;
        }
        String role = normalized.toUpperCase(Locale.ROOT);
        if (!role.matches("[A-Z][A-Z0-9_]{0,63}")) {
            throw ApiException.badRequest("USER_DIRECTORY_ROLE_INVALID", "角色筛选格式无效");
        }
        return role;
    }
}
