package com.ems.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public final class UserDtos {

    private UserDtos() {
    }

    public record UserResponse(Long id, String email, String roleCode, String roleName, boolean enabled,
                               boolean mustChangePassword, boolean locked, Instant lastLoginAt, Instant createdAt) {
    }

    public record CreateUserRequest(
            @NotBlank(message = "L'e-mail est obligatoire") @Email(message = "Format d'e-mail invalide") String email,
            @NotBlank(message = "Le rôle est obligatoire") String roleCode) {
    }

    public record UpdateUserRequest(
            @Email(message = "Format d'e-mail invalide") String email,
            String roleCode) {
    }

    public record UpdateStatusRequest(@NotNull(message = "Le statut est obligatoire") Boolean enabled) {
    }

    public record CreatedUserResponse(UserResponse user, String temporaryPassword, String message) {
    }

    public record ResetPasswordResponse(Long userId, String temporaryPassword, String message) {
    }

    public record PermissionResponse(Long id, String code, String description) {
    }

    public record RoleResponse(Long id, String code, String name, String description, List<String> permissions) {
    }

    public record UpdateRolePermissionsRequest(@NotNull(message = "La liste des permissions est obligatoire") Set<String> permissions) {
    }
}
