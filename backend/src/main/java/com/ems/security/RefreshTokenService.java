package com.ems.security;

import com.ems.common.exception.ApiException;
import com.ems.config.AppProperties;
import com.ems.user.entity.RefreshToken;
import com.ems.user.entity.User;
import com.ems.user.repository.RefreshTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Refresh tokens opaques : seul leur hash SHA-256 est stocké en base.
 * Rotation à chaque rafraîchissement ; la réutilisation d'un token déjà tourné révoque toutes les sessions.
 */
@Service
public class RefreshTokenService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository repository;
    private final AppProperties props;

    public RefreshTokenService(RefreshTokenRepository repository, AppProperties props) {
        this.repository = repository;
        this.props = props;
    }

    public record Issued(User user, String rawToken) {
    }

    @Transactional
    public Issued issue(User user, String ip, String userAgent) {
        String raw = newRawToken();
        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setTokenHash(sha256(raw));
        token.setExpiresAt(Instant.now().plus(props.jwt().refreshTtl()));
        token.setIpAddress(truncate(ip, 45));
        token.setUserAgent(truncate(userAgent, 255));
        repository.save(token);
        return new Issued(user, raw);
    }

    @Transactional
    public Issued rotate(String rawToken, String ip, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            throw ApiException.unauthorized("Session absente, veuillez vous reconnecter");
        }
        RefreshToken existing = repository.findByTokenHash(sha256(rawToken))
                .orElseThrow(() -> ApiException.unauthorized("Session invalide, veuillez vous reconnecter"));
        if (existing.getRevokedAt() != null) {
            // Réutilisation suspecte (token déjà tourné ou révoqué) : on coupe toutes les sessions de l'utilisateur
            repository.revokeAllForUser(existing.getUser().getId(), Instant.now());
            throw ApiException.unauthorized("Session expirée ou réutilisée, veuillez vous reconnecter");
        }
        if (existing.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.unauthorized("Session expirée, veuillez vous reconnecter");
        }
        User user = existing.getUser();
        if (!user.isEnabled()) {
            throw ApiException.forbidden("Compte désactivé");
        }
        String raw = newRawToken();
        RefreshToken replacement = new RefreshToken();
        replacement.setUser(user);
        replacement.setTokenHash(sha256(raw));
        replacement.setExpiresAt(Instant.now().plus(props.jwt().refreshTtl()));
        replacement.setIpAddress(truncate(ip, 45));
        replacement.setUserAgent(truncate(userAgent, 255));
        repository.save(replacement);
        existing.setRevokedAt(Instant.now());
        existing.setReplacedBy(replacement.getId());
        repository.save(existing);
        return new Issued(user, raw);
    }

    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        repository.findByTokenHash(sha256(rawToken)).ifPresent(token -> {
            if (token.getRevokedAt() == null) {
                token.setRevokedAt(Instant.now());
                repository.save(token);
            }
        });
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        repository.revokeAllForUser(userId, Instant.now());
    }

    private String newRawToken() {
        byte[] bytes = new byte[48];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256(String value) {
        return sha256(value.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256(byte[] value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
