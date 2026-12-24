package com.ems.security;

import com.ems.config.AppProperties;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

/**
 * Émet et valide les access tokens JWT (HS256, courte durée de vie).
 * Les permissions sont embarquées dans le claim "perms" pour éviter un accès base à chaque requête.
 */
@Service
public class JwtService {

    public static final String ISSUER = "ems";

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final Duration accessTtl;

    public JwtService(AppProperties props) {
        byte[] secret = props.jwt().secret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("app.jwt.secret doit contenir au moins 32 octets");
        }
        SecretKey key = new SecretKeySpec(secret, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new com.nimbusds.jose.jwk.source.ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        this.accessTtl = props.jwt().accessTtl();
    }

    public JwtDecoder decoder() {
        return decoder;
    }

    public Duration accessTtl() {
        return accessTtl;
    }

    public String generateAccessToken(UserPrincipal principal) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .issuedAt(now)
                .expiresAt(now.plus(accessTtl))
                .subject(String.valueOf(principal.getId()))
                .claim("email", principal.getUsername())
                .claim("role", principal.getRoleCode())
                .claim("perms", principal.getPermissions())
                .claim("mustChange", principal.isMustChangePassword());
        if (principal.getEmployeeId() != null) {
            claims.claim("employeeId", principal.getEmployeeId());
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }
}
