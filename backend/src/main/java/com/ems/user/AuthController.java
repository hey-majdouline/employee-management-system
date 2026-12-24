package com.ems.user;

import com.ems.config.AppProperties;
import com.ems.security.CurrentUser;
import com.ems.user.AuthService.AuthResult;
import com.ems.user.dto.AuthDtos.ChangePasswordRequest;
import com.ems.user.dto.AuthDtos.LoginRequest;
import com.ems.user.dto.AuthDtos.LoginResponse;
import com.ems.user.dto.AuthDtos.MeResponse;
import com.ems.user.dto.AuthDtos.MessageResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final AppProperties props;

    public AuthController(AuthService authService, AppProperties props) {
        this.authService = authService;
        this.props = props;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse response) {
        AuthResult result = authService.login(request, clientIp(httpRequest), httpRequest.getHeader("User-Agent"));
        writeRefreshCookie(response, result.refreshToken());
        return new LoginResponse(result.accessToken(), result.expiresIn(), result.user());
    }

    @PostMapping("/refresh")
    public LoginResponse refresh(HttpServletRequest httpRequest, HttpServletResponse response) {
        AuthResult result = authService.refresh(readRefreshCookie(httpRequest), clientIp(httpRequest), httpRequest.getHeader("User-Agent"));
        writeRefreshCookie(response, result.refreshToken());
        return new LoginResponse(result.accessToken(), result.expiresIn(), result.user());
    }

    @PostMapping("/logout")
    public MessageResponse logout(HttpServletRequest httpRequest, HttpServletResponse response) {
        authService.logout(readRefreshCookie(httpRequest));
        clearRefreshCookie(response);
        return new MessageResponse("Déconnexion réussie");
    }

    @GetMapping("/me")
    public MeResponse me() {
        return authService.me(CurrentUser.get());
    }

    @PostMapping("/change-password")
    public LoginResponse changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                        HttpServletRequest httpRequest, HttpServletResponse response) {
        AuthResult result = authService.changePassword(CurrentUser.get(), request, clientIp(httpRequest), httpRequest.getHeader("User-Agent"));
        writeRefreshCookie(response, result.refreshToken());
        return new LoginResponse(result.accessToken(), result.expiresIn(), result.user());
    }

    private String readRefreshCookie(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (props.cookie().name().equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private void writeRefreshCookie(HttpServletResponse response, String value) {
        ResponseCookie cookie = ResponseCookie.from(props.cookie().name(), value)
                .httpOnly(true)
                .secure(props.cookie().secure())
                .sameSite(props.cookie().sameSite())
                .path("/api/v1/auth")
                .maxAge(props.jwt().refreshTtl())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(props.cookie().name(), "")
                .httpOnly(true)
                .secure(props.cookie().secure())
                .sameSite(props.cookie().sameSite())
                .path("/api/v1/auth")
                .maxAge(Duration.ZERO)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
