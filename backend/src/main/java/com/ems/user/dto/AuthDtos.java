package com.ems.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank(message = "L'e-mail est obligatoire") @Email(message = "Format d'e-mail invalide") String email,
            @NotBlank(message = "Le mot de passe est obligatoire") String password) {
    }

    public record LoginResponse(String accessToken, long expiresIn, UserDtos.UserResponse user) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Le mot de passe actuel est obligatoire") String currentPassword,
            @NotBlank(message = "Le nouveau mot de passe est obligatoire") String newPassword) {
    }

    public record MessageResponse(String message) {
    }

    public record MeResponse(Long id, String email, String roleCode, String roleName, boolean mustChangePassword,
                             Long employeeId, java.util.List<String> permissions) {
    }
}
