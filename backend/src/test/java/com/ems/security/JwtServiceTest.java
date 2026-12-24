package com.ems.security;

import com.ems.config.AppProperties;
import com.ems.user.entity.Permission;
import com.ems.user.entity.Role;
import com.ems.user.entity.User;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("JwtService — émission et validation des access tokens HS256")
class JwtServiceTest {

    private static final String SECRET = "test-secret-key-for-jwt-service-at-least-32-bytes-long-2026";

    private static AppProperties props(String secret, Duration accessTtl) {
        return new AppProperties(
                "Africa/Tunis",
                "http://localhost:5173",
                new AppProperties.Storage("./data/storage"),
                new AppProperties.Jwt(secret, accessTtl, Duration.ofDays(7)),
                new AppProperties.Cookie("ems_refresh", false, "Strict"),
                new AppProperties.Cors(java.util.List.of("http://localhost:5173")),
                new AppProperties.Bootstrap("admin@ems.local", "Admin@123456", false),
                new AppProperties.Jobs(true, "0 30 23 * * *", "0 5 0 1 1 *"));
    }

    private static UserPrincipal principal(boolean mustChange, Long employeeId) {
        Permission readAll = new Permission();
        readAll.setCode("employee:read:all");
        Permission reviewHr = new Permission();
        reviewHr.setCode("leave:review:hr");

        Role role = new Role();
        role.setId(2L);
        role.setCode("HR_MANAGER");
        role.setName("Responsable RH");
        role.setPermissions(Set.of(readAll, reviewHr));

        User user = new User();
        user.setId(7L);
        user.setEmail("rh@ems.local");
        user.setPasswordHash("$2a$12$hash");
        user.setRole(role);
        user.setEnabled(true);
        user.setMustChangePassword(mustChange);

        return new UserPrincipal(user, employeeId);
    }

    @Test
    @DisplayName("émet un JWT avec les claims sub, email, role, perms, mustChange et employeeId")
    void generatesTokenWithExpectedClaims() {
        JwtService service = new JwtService(props(SECRET, Duration.ofMinutes(15)));
        String token = service.generateAccessToken(principal(false, 8L));

        assertThat(token).isNotBlank();
        Jwt jwt = service.decoder().decode(token);
        assertThat(jwt.getSubject()).isEqualTo("7");
        assertThat(jwt.<String>getClaim("email")).isEqualTo("rh@ems.local");
        assertThat(jwt.<String>getClaim("role")).isEqualTo("HR_MANAGER");
        assertThat(jwt.<java.util.List<String>>getClaim("perms"))
                .containsExactlyInAnyOrder("employee:read:all", "leave:review:hr");
        assertThat(jwt.<Boolean>getClaim("mustChange")).isFalse();
        assertThat(jwt.<Long>getClaim("employeeId")).isEqualTo(8L);
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("ems");
        assertThat(jwt.getExpiresAt()).isAfter(jwt.getIssuedAt());
        long ttlSeconds = Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()).getSeconds();
        assertThat(ttlSeconds).isEqualTo(15 * 60);
    }

    @Test
    @DisplayName("omet le claim employeeId pour un compte sans dossier employé (ADMIN)")
    void omitsEmployeeIdWhenAbsent() {
        JwtService service = new JwtService(props(SECRET, Duration.ofMinutes(5)));
        String token = service.generateAccessToken(principal(true, null));
        Jwt jwt = service.decoder().decode(token);
        assertThat(jwt.hasClaim("employeeId")).isFalse();
        assertThat(jwt.<Boolean>getClaim("mustChange")).isTrue();
    }

    @Test
    @DisplayName("refuse un token expiré")
    void rejectsExpiredToken() {
        JwtService service = new JwtService(props(SECRET, Duration.ofMinutes(15)));
        // Token signé avec le bon secret mais dont la fenêtre de validité est déjà écoulée.
        Instant now = Instant.now();
        JwtClaimsSet expiredClaims = JwtClaimsSet.builder()
                .issuer(JwtService.ISSUER)
                .issuedAt(now.minus(Duration.ofMinutes(30)))
                .expiresAt(now.minus(Duration.ofMinutes(5)))
                .subject("8")
                .build();
        SecretKey key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        String expired = encoder
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), expiredClaims))
                .getTokenValue();

        assertThatThrownBy(() -> service.decoder().decode(expired)).isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("refuse un secret trop court (< 32 octets)")
    void rejectsShortSecret() {
        assertThatThrownBy(() -> new JwtService(props("trop-court", Duration.ofMinutes(15))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 octets");
    }

    @Test
    @DisplayName("refuse un token signé avec un autre secret")
    void rejectsTokenSignedWithAnotherSecret() {
        JwtService issuer = new JwtService(props("another-secret-key-with-at-least-32-bytes-for-tests-2026", Duration.ofMinutes(15)));
        JwtService verifier = new JwtService(props(SECRET, Duration.ofMinutes(15)));
        String foreign = issuer.generateAccessToken(principal(false, 8L));
        assertThatThrownBy(() -> verifier.decoder().decode(foreign)).isInstanceOf(Exception.class);
    }
}
