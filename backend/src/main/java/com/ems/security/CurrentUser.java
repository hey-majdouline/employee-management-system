package com.ems.security;

import com.ems.common.exception.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;

/**
 * Utilisateur connecté extrait du JWT (aucune requête base nécessaire).
 */
public record CurrentUser(Long id, String email, String roleCode, Long employeeId, List<String> permissions) {

    public static CurrentUser get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth instanceof JwtAuthenticationToken jwtAuth) || !auth.isAuthenticated()) {
            throw ApiException.unauthorized("Authentification requise");
        }
        return fromJwt(jwtAuth.getToken());
    }

    public static CurrentUser fromJwt(Jwt jwt) {
        Long id = Long.valueOf(jwt.getSubject());
        Long employeeId = jwt.getClaim("employeeId") == null ? null : ((Number) jwt.getClaim("employeeId")).longValue();
        List<String> perms = jwt.getClaimAsStringList("perms");
        return new CurrentUser(id, jwt.getClaimAsString("email"), jwt.getClaimAsString("role"), employeeId,
                perms == null ? List.of() : perms);
    }

    public boolean hasPermission(String permission) {
        return permissions.contains(permission);
    }

    public boolean hasRole(String role) {
        return role.equals(roleCode);
    }
}
