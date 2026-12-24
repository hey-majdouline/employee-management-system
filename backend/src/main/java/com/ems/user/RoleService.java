package com.ems.user;

import com.ems.audit.AuditService;
import com.ems.common.exception.ApiException;
import com.ems.user.dto.UserDtos.PermissionResponse;
import com.ems.user.dto.UserDtos.RoleResponse;
import com.ems.user.entity.Permission;
import com.ems.user.entity.Role;
import com.ems.user.repository.PermissionRepository;
import com.ems.user.repository.RoleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service
public class RoleService {

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final AuditService auditService;

    public RoleService(RoleRepository roleRepository, PermissionRepository permissionRepository, AuditService auditService) {
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> listRoles() {
        return roleRepository.findAllByOrderByIdAsc().stream().map(RoleService::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> listPermissions() {
        return permissionRepository.findAllByOrderByCodeAsc().stream()
                .map(p -> new PermissionResponse(p.getId(), p.getCode(), p.getDescription())).toList();
    }

    @Transactional
    public RoleResponse updatePermissions(Long roleId, Set<String> permissionCodes) {
        Role role = roleRepository.findById(roleId).orElseThrow(() -> ApiException.notFound("Rôle introuvable"));
        List<Permission> wanted = permissionRepository.findByCodeIn(List.copyOf(permissionCodes));
        if (wanted.size() != permissionCodes.size()) {
            throw ApiException.badRequest("Une ou plusieurs permissions sont inconnues");
        }
        TreeSet<String> oldCodes = new TreeSet<>(role.getPermissions().stream().map(Permission::getCode).toList());
        role.setPermissions(new HashSet<>(wanted));
        role.setUpdatedAt(java.time.Instant.now());
        roleRepository.save(role);
        TreeSet<String> newCodes = new TreeSet<>(permissionCodes);
        auditService.log("ROLE_PERMISSIONS_UPDATED", "Role", role.getId(),
                Map.of("role", role.getCode(), "permissions", oldCodes),
                Map.of("role", role.getCode(), "permissions", newCodes));
        return toDto(role);
    }

    private static RoleResponse toDto(Role role) {
        List<String> perms = role.getPermissions().stream().map(Permission::getCode).sorted().toList();
        return new RoleResponse(role.getId(), role.getCode(), role.getName(), role.getDescription(), perms);
    }
}
