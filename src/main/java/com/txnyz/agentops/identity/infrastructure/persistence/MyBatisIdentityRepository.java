package com.txnyz.agentops.identity.infrastructure.persistence;

import com.txnyz.agentops.identity.application.IdentityRepository;
import com.txnyz.agentops.identity.domain.UserIdentity;
import com.txnyz.agentops.identity.domain.UserStatus;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

@Repository
class MyBatisIdentityRepository implements IdentityRepository {

    private final IdentityMapper mapper;

    MyBatisIdentityRepository(IdentityMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<UserIdentity> findByUsername(String username) {
        return map(mapper.findByUsername(username));
    }

    @Override
    public Optional<UserIdentity> findById(String id) {
        return map(mapper.findById(id));
    }

    @Override
    public void recordSuccessfulLogin(String userId, Instant occurredAt) {
        mapper.updateLastLogin(userId, occurredAt);
    }

    @Override
    public List<AssignableUser> findAssignableUsers(
            String departmentId, boolean allDepartments, int limit) {
        return mapper.findAssignableUsers(departmentId, allDepartments, limit);
    }

    @Override
    public List<DirectoryUser> listDirectory(DirectoryQuery query) {
        return mapper.listDirectory(query).stream().map(MyBatisIdentityRepository::mapDirectory).toList();
    }

    @Override
    public long countDirectory(DirectoryQuery query) {
        return mapper.countDirectory(query);
    }

    private Optional<UserIdentity> map(UserIdentityRow row) {
        if (row == null) {
            return Optional.empty();
        }
        return Optional.of(new UserIdentity(
                row.id(),
                row.username(),
                row.displayName(),
                row.email(),
                row.passwordHash(),
                row.departmentId(),
                row.departmentName(),
                UserStatus.valueOf(row.status()),
                row.tokenVersion(),
                new HashSet<>(mapper.findRoleCodes(row.id())),
                new HashSet<>(mapper.findPermissionCodes(row.id()))));
    }

    private static DirectoryUser mapDirectory(UserDirectoryRow row) {
        return new DirectoryUser(
                row.id(),
                row.username(),
                row.displayName(),
                row.email(),
                row.departmentId(),
                row.departmentName(),
                UserStatus.valueOf(row.status()),
                splitCodes(row.rolesCsv()),
                splitCodes(row.permissionsCsv()),
                row.lastLoginAt(),
                row.createdAt());
    }

    private static Set<String> splitCodes(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(value.split(","))
                .filter(code -> !code.isBlank())
                .collect(Collectors.toUnmodifiableSet());
    }
}
