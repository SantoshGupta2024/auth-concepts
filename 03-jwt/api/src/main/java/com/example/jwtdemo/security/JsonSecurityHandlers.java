package com.example.jwtdemo.security;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JsonSecurityHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final ObjectMapper mapper;

    public JsonSecurityHandlers(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        Object jwtError = request.getAttribute(JwtAuthenticationFilter.ERROR_ATTRIBUTE);
        String reason = jwtError != null ? jwtError.toString()
                : "No token provided (send header: Authorization: Bearer <jwt>)";
        response.setHeader("WWW-Authenticate", jwtError != null ? "Bearer error=\"invalid_token\"" : "Bearer");
        write(response, HttpServletResponse.SC_UNAUTHORIZED, "unauthorized", reason, request);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        String reason = ex instanceof CsrfException
                ? "CSRF check failed: " + ex.getMessage()
                        + " A cookie-authenticated state change must send the X-XSRF-TOKEN header."
                : "Authenticated, but your roles do not allow " + request.getRequestURI();
        write(response, HttpServletResponse.SC_FORBIDDEN, "forbidden", reason, request);
    }

    private void write(HttpServletResponse response, int status, String error, String reason,
            HttpServletRequest request) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status);
        body.put("error", error);
        body.put("reason", reason);
        body.put("path", request.getRequestURI());
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), body);
    }
}
