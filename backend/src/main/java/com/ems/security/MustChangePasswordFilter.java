package com.ems.security;

import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Map;

/**
 * Tant que le mot de passe temporaire n'a pas été changé, seules les routes /auth/** sont autorisées.
 */
@Component
public class MustChangePasswordFilter extends OncePerRequestFilter {

    private final ObjectMapper objectMapper;

    public MustChangePasswordFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String path = request.getRequestURI();
        if (auth instanceof JwtAuthenticationToken jwtAuth && path.startsWith("/api/v1/") && !path.startsWith("/api/v1/auth/")) {
            Boolean mustChange = jwtAuth.getToken().getClaim("mustChange");
            if (Boolean.TRUE.equals(mustChange)) {
                ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
                        "Vous devez changer votre mot de passe avant d'accéder à l'application");
                pd.setTitle("Changement de mot de passe requis");
                pd.setType(URI.create("https://ems.local/errors/password-change-required"));
                pd.setProperty("code", "PASSWORD_CHANGE_REQUIRED");
                response.setStatus(HttpStatus.FORBIDDEN.value());
                response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                objectMapper.writeValue(response.getOutputStream(), pd);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
