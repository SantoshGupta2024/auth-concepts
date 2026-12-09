package com.example.jwtdemo.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.jwtdemo.config.AppProperties;
import com.example.jwtdemo.security.CsrfDemoSettings;
import com.example.jwtdemo.security.JwtService;
import com.example.jwtdemo.security.RefreshTokenStore;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record LoginRequest(String username, String password) {
    }

    public record RefreshRequest(String refreshToken) {
    }

    private final AuthenticationManager authenticationManager;
    private final UserDetailsService userDetailsService;
    private final JwtService jwtService;
    private final RefreshTokenStore refreshTokenStore;
    private final CsrfDemoSettings csrfSettings;
    private final AppProperties props;

    public AuthController(AuthenticationManager authenticationManager, UserDetailsService userDetailsService,
            JwtService jwtService, RefreshTokenStore refreshTokenStore, CsrfDemoSettings csrfSettings,
            AppProperties props) {
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.jwtService = jwtService;
        this.refreshTokenStore = refreshTokenStore;
        this.csrfSettings = csrfSettings;
        this.props = props;
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody LoginRequest request) {
        Authentication auth = authenticate(request);
        if (auth == null) {
            return error(HttpStatus.UNAUTHORIZED, "Bad username or password");
        }
        return ResponseEntity.ok(issueTokens(auth.getName(), roles(auth.getAuthorities())));
    }

    @PostMapping("/refresh")
    public ResponseEntity<Map<String, Object>> refresh(@RequestBody RefreshRequest request) {
        Claims claims;
        try {
            claims = jwtService.parseRefreshToken(request.refreshToken());
        } catch (JwtException | IllegalArgumentException e) {
            return error(HttpStatus.UNAUTHORIZED, "Refresh token rejected: " + e.getMessage());
        }
        if (!refreshTokenStore.consume(claims.getId())) {
            return error(HttpStatus.UNAUTHORIZED, "Refresh token revoked or already used (rotation)");
        }
        UserDetails user = userDetailsService.loadUserByUsername(claims.getSubject());
        return ResponseEntity.ok(issueTokens(user.getUsername(), roles(user.getAuthorities())));
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(@RequestBody(required = false) RefreshRequest request) {
        if (request != null && request.refreshToken() != null) {
            try {
                refreshTokenStore.revoke(jwtService.parseRefreshToken(request.refreshToken()).getId());
            } catch (JwtException e) {
                return Map.of("message", "Refresh token was already invalid: " + e.getMessage());
            }
        }
        return Map.of("message", "Refresh token revoked. Any access token already issued stays valid until its exp:"
                + " the server keeps no session to delete.");
    }

    @PostMapping("/login-cookie")
    public ResponseEntity<Map<String, Object>> loginCookie(@RequestBody LoginRequest request) {
        Authentication auth = authenticate(request);
        if (auth == null) {
            return error(HttpStatus.UNAUTHORIZED, "Bad username or password");
        }
        String token = jwtService.createAccessToken(auth.getName(), roles(auth.getAuthorities()));
        ResponseCookie cookie = accessCookie(token, jwtService.accessTtlSeconds());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", "JWT stored in HttpOnly cookie '" + props.cookie().name() + "'. The browser now sends it"
                + " automatically, including on requests triggered by other sites.");
        body.put("csrfProtectionForCookieMode", csrfSettings.isCookieModeProtection());
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie.toString()).body(body);
    }

    @PostMapping("/logout-cookie")
    public ResponseEntity<Map<String, Object>> logoutCookie() {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, accessCookie("", 0).toString())
                .body(Map.of("message", "Cookie cleared in this browser (the JWT itself is still valid until exp)."));
    }

    @GetMapping("/csrf")
    public Map<String, Object> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken(),
                "cookieName", "XSRF-TOKEN",
                "csrfProtectionForCookieMode", csrfSettings.isCookieModeProtection());
    }

    private Authentication authenticate(LoginRequest request) {
        try {
            return authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password()));
        } catch (AuthenticationException e) {
            return null;
        }
    }

    private Map<String, Object> issueTokens(String username, List<String> roles) {
        String refreshToken = jwtService.createRefreshToken(username);
        refreshTokenStore.save(jwtService.parseRefreshToken(refreshToken).getId(), username);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tokenType", "Bearer");
        body.put("accessToken", jwtService.createAccessToken(username, roles));
        body.put("expiresIn", jwtService.accessTtlSeconds());
        body.put("refreshToken", refreshToken);
        return body;
    }

    private ResponseCookie accessCookie(String value, long maxAgeSeconds) {
        return ResponseCookie.from(props.cookie().name(), value)
                .httpOnly(true)
                .secure(false)
                .sameSite(props.cookie().sameSite())
                .path("/")
                .maxAge(maxAgeSeconds)
                .build();
    }

    private static List<String> roles(java.util.Collection<? extends GrantedAuthority> authorities) {
        return authorities.stream().map(GrantedAuthority::getAuthority).toList();
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String reason) {
        return ResponseEntity.status(status).body(Map.of("status", status.value(), "error", reason));
    }
}
