package com.txnyz.agentops.identity.api;

import com.txnyz.agentops.identity.application.IdentityRepository;
import com.txnyz.agentops.identity.application.UserDirectoryService;
import com.txnyz.agentops.identity.domain.UserStatus;
import com.txnyz.agentops.shared.api.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/users")
public class UserDirectoryController {

    private final UserDirectoryService service;

    public UserDirectoryController(UserDirectoryService service) {
        this.service = service;
    }

    @GetMapping("/assignees")
    public List<AssignableUserResponse> assignees() {
        return service.assignableUsers().stream().map(AssignableUserResponse::from).toList();
    }

    @GetMapping("/directory")
    public PageResponse<UserDirectoryResponse> directory(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) @Size(max = 100) String keyword,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]{0,63}") String role) {
        PageResponse<IdentityRepository.DirectoryUser> result =
                service.directory(page, size, keyword, status, role);
        return PageResponse.of(
                result.items().stream().map(UserDirectoryResponse::from).toList(),
                result.page(), result.size(), result.total());
    }

    public record AssignableUserResponse(
            String id, String displayName, String departmentId, String departmentName) {

        static AssignableUserResponse from(IdentityRepository.AssignableUser user) {
            return new AssignableUserResponse(
                    user.id(), user.displayName(), user.departmentId(), user.departmentName());
        }
    }

    public record UserDirectoryResponse(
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

        static UserDirectoryResponse from(IdentityRepository.DirectoryUser user) {
            return new UserDirectoryResponse(
                    user.id(), user.username(), user.displayName(), user.email(), user.departmentId(),
                    user.departmentName(), user.status(), user.roles(), user.permissions(),
                    user.lastLoginAt(), user.createdAt());
        }
    }
}
