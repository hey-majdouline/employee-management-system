package com.ems.user;

import com.ems.audit.AuditService;
import com.ems.common.exception.ApiException;
import com.ems.security.CurrentUser;
import com.ems.security.CustomUserDetailsService;
import com.ems.security.JwtService;
import com.ems.security.PasswordPolicy;
import com.ems.security.RefreshTokenService;
import com.ems.security.UserPrincipal;
import com.ems.user.dto.AuthDtos.ChangePasswordRequest;
import com.ems.user.dto.AuthDtos.LoginRequest;
import com.ems.user.dto.UserDtos.UserResponse;
import com.ems.user.entity.User;
import com.ems.user.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final CustomUserDetailsService userDetailsService;
    private final AuditService auditService;
    private final LoginAttemptService loginAttemptService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
                       RefreshTokenService refreshTokenService, CustomUserDetailsService userDetailsService,
                       AuditService auditService, LoginAttemptService loginAttemptService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.userDetailsService = userDetailsService;
        this.auditService = auditService;
        this.loginAttemptService = loginAttemptService;
    }

    public record AuthResult(String accessToken, long expiresIn, String refreshToken, UserResponse user) {
    }

    @Transactional
    public AuthResult login(LoginRequest request, String ip, String userAgent) {
        String email = request.email().trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        if (user == null) {
            auditService.logAs(email, null, "LOGIN_FAILED", "User", null, Map.of("reason", "bad_credentials"));
            throw ApiException.unauthorized("Identifiants invalides");
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now())) {
            auditService.logAs(email, user.getId(), "LOGIN_BLOCKED", "User", user.getId(), Map.of("reason", "locked"));
            throw ApiException.locked("Compte temporairement verrouillé suite à plusieurs échecs. Réessayez dans quelques minutes.");
        }
        if (!user.isEnabled()) {
            auditService.logAs(email, user.getId(), "LOGIN_FAILED", "User", user.getId(), Map.of("reason", "disabled"));
            throw ApiException.forbidden("Ce compte est désactivé. Contactez l'administrateur.");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            // Transaction séparée : l'échec doit être persisté même si la transaction du login est annulée par l'exception.
            int attempts = loginAttemptService.registerFailure(user.getId());
            auditService.logAs(email, user.getId(), "LOGIN_FAILED", "User", user.getId(),
                    Map.of("reason", "bad_password", "attempts", attempts));
            if (attempts >= LoginAttemptService.MAX_FAILED_ATTEMPTS) {
                throw ApiException.locked("Compte temporairement verrouillé suite à " + attempts
                        + " échecs. Réessayez dans quelques minutes.");
            }
            throw ApiException.unauthorized("Identifiants invalides");
        }
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);
        UserPrincipal principal = userDetailsService.loadById(user.getId());
        String accessToken = jwtService.generateAccessToken(principal);
        RefreshTokenService.Issued issued = refreshTokenService.issue(user, ip, userAgent);
        auditService.log("LOGIN_SUCCESS", "User", user.getId(), null, Map.of("email", user.getEmail()));
        return new AuthResult(accessToken, jwtService.accessTtl().toSeconds(), issued.rawToken(), toResponse(user));
    }

    @Transactional
    public AuthResult refresh(String rawRefreshToken, String ip, String userAgent) {
        RefreshTokenService.Issued issued = refreshTokenService.rotate(rawRefreshToken, ip, userAgent);
        UserPrincipal principal = userDetailsService.loadById(issued.user().getId());
        String accessToken = jwtService.generateAccessToken(principal);
        return new AuthResult(accessToken, jwtService.accessTtl().toSeconds(), issued.rawToken(), toResponse(issued.user()));
    }

    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
    }

    @Transactional
    public AuthResult changePassword(CurrentUser currentUser, ChangePasswordRequest request, String ip, String userAgent) {
        User user = userRepository.findById(currentUser.id())
                .orElseThrow(() -> ApiException.notFound("Utilisateur introuvable"));
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("Le mot de passe actuel est incorrect");
        }
        PasswordPolicy.validate(request.newPassword());
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("Le nouveau mot de passe doit être différent du mot de passe actuel");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.setPasswordChangedAt(Instant.now());
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user.getId());
        UserPrincipal principal = userDetailsService.loadById(user.getId());
        String accessToken = jwtService.generateAccessToken(principal);
        RefreshTokenService.Issued issued = refreshTokenService.issue(user, ip, userAgent);
        auditService.log("PASSWORD_CHANGED", "User", user.getId(), null, Map.of("email", user.getEmail()));
        return new AuthResult(accessToken, jwtService.accessTtl().toSeconds(), issued.rawToken(), toResponse(user));
    }

    @Transactional(readOnly = true)
    public com.ems.user.dto.AuthDtos.MeResponse me(CurrentUser currentUser) {
        User user = userRepository.findById(currentUser.id())
                .orElseThrow(() -> ApiException.unauthorized("Utilisateur introuvable"));
        List<String> permissions = user.getRole().getPermissions().stream().map(p -> p.getCode()).sorted().toList();
        return new com.ems.user.dto.AuthDtos.MeResponse(user.getId(), user.getEmail(), user.getRole().getCode(),
                user.getRole().getName(), user.isMustChangePassword(), currentUser.employeeId(), permissions);
    }

    public static UserResponse toResponse(User user) {
        boolean locked = user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now());
        return new UserResponse(user.getId(), user.getEmail(), user.getRole().getCode(), user.getRole().getName(),
                user.isEnabled(), user.isMustChangePassword(), locked, user.getLastLoginAt(), user.getCreatedAt());
    }
}
