package com.ems.user;

import com.ems.user.dto.UserDtos.PermissionResponse;
import com.ems.user.dto.UserDtos.RoleResponse;
import com.ems.user.dto.UserDtos.UpdateRolePermissionsRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class RoleController {

    private final RoleService roleService;

    public RoleController(RoleService roleService) {
        this.roleService = roleService;
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('PERM_role:read')")
    public List<RoleResponse> listRoles() {
        return roleService.listRoles();
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('PERM_role:read')")
    public List<PermissionResponse> listPermissions() {
        return roleService.listPermissions();
    }

    @PutMapping("/roles/{id}/permissions")
    @PreAuthorize("hasAuthority('PERM_role:manage')")
    public RoleResponse updatePermissions(@PathVariable Long id, @Valid @RequestBody UpdateRolePermissionsRequest request) {
        return roleService.updatePermissions(id, request.permissions());
    }
}
