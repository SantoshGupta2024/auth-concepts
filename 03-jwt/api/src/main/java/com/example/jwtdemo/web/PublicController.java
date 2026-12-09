package com.example.jwtdemo.web;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.jwtdemo.security.CsrfDemoSettings;
import com.example.jwtdemo.security.JwtService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.jsonwebtoken.JwtException;

@RestController
@RequestMapping("/api/public")
public class PublicController {

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final ObjectMapper mapper;
    private final JwtService jwtService;
    private final CsrfDemoSettings csrfSettings;

    public PublicController(ObjectMapper mapper, JwtService jwtService, CsrfDemoSettings csrfSettings) {
        this.mapper = mapper;
        this.jwtService = jwtService;
        this.csrfSettings = csrfSettings;
    }

    @GetMapping("/decode")
    public ResponseEntity<Map<String, Object>> decode(@RequestParam String token) {
        String[] parts = token.trim().split("\\.", -1);
        if (parts.length != 3) {
            return ResponseEntity.badRequest().body(Map.of("error", "A JWS has exactly 3 dot-separated parts, got "
                    + parts.length));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        try {
            body.put("header", readPart(parts[0]));
            Map<String, Object> payload = readPart(parts[1]);
            body.put("payload", payload);
            body.put("signature", parts[2]);
            addTimes(body, payload);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Not valid base64url JSON: " + e.getMessage()));
        }
        verify(body, token.trim());
        body.put("reminder", "Anyone can decode a JWT. Decoding is not verifying. Never paste production tokens into"
                + " third-party decoder websites.");
        return ResponseEntity.ok(body);
    }

    @GetMapping("/demo/csrf")
    public Map<String, Object> csrfState() {
        return Map.of("csrfProtectionForCookieMode", csrfSettings.isCookieModeProtection());
    }

    @PostMapping("/demo/csrf")
    public Map<String, Object> csrfToggle(@RequestParam boolean enabled) {
        csrfSettings.setCookieModeProtection(enabled);
        return csrfState();
    }

    private Map<String, Object> readPart(String part) throws Exception {
        byte[] json = Base64.getUrlDecoder().decode(part);
        return mapper.readValue(new String(json, StandardCharsets.UTF_8), MAP);
    }

    private void addTimes(Map<String, Object> body, Map<String, Object> payload) {
        if (payload.get("iat") instanceof Number iat) {
            body.put("issuedAt", Instant.ofEpochSecond(iat.longValue()).toString());
        }
        if (payload.get("exp") instanceof Number exp) {
            body.put("expiresAt", Instant.ofEpochSecond(exp.longValue()).toString());
            body.put("secondsUntilExpiry", exp.longValue() - Instant.now().getEpochSecond());
        }
    }

    private void verify(Map<String, Object> body, String token) {
        try {
            jwtService.parseAccessToken(token);
            body.put("verified", true);
            body.put("verification", "OK: signature matches this server's key, issuer ok, not expired");
        } catch (JwtException e) {
            body.put("verified", false);
            body.put("verification", JwtService.describe(e));
        }
    }
}
