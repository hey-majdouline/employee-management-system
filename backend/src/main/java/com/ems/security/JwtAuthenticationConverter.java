package com.ems.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Transforme le JWT en Authentication Spring Security :
 *  - rôle   -> ROLE_xxx
 *  - perms  -> PERM_xxx (utilisées par @PreAuthorize("hasAuthority('PERM_...')"))
 */
@Component
public class JwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Collection<GrantedAuthority> authorities = new ArrayList<>();
        String role = jwt.getClaimAsString("role");
        if (role != null) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        List<String> perms = jwt.getClaimAsStringList("perms");
        if (perms != null) {
            perms.forEach(p -> authorities.add(new SimpleGrantedAuthority("PERM_" + p)));
        }
        String email = jwt.getClaimAsString("email");
        return new JwtAuthenticationToken(jwt, authorities, email != null ? email : jwt.getSubject());
    }
}
