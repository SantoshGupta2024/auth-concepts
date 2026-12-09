package com.example.jwtdemo.security;

import java.io.IOException;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String ERROR_ATTRIBUTE = "jwt.error";
    public static final String SOURCE_HEADER = "bearer-header";
    public static final String SOURCE_COOKIE = "cookie";

    private final JwtService jwtService;
    private final String cookieName;

    public JwtAuthenticationFilter(JwtService jwtService, String cookieName) {
        this.jwtService = jwtService;
        this.cookieName = cookieName;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        Cookie cookie = WebUtils.getCookie(request, cookieName);
        if (header != null && header.startsWith("Bearer ")) {
            authenticate(request, header.substring(7), SOURCE_HEADER);
        } else if (cookie != null) {
            authenticate(request, cookie.getValue(), SOURCE_COOKIE);
        }
        chain.doFilter(request, response);
    }

    private void authenticate(HttpServletRequest request, String token, String source) {
        try {
            Claims claims = jwtService.parseAccessToken(token);
            List<?> roles = claims.get(JwtService.CLAIM_ROLES, List.class);
            List<SimpleGrantedAuthority> authorities = roles == null ? List.of()
                    : roles.stream().map(r -> new SimpleGrantedAuthority(String.valueOf(r))).toList();
            UsernamePasswordAuthenticationToken auth =
                    UsernamePasswordAuthenticationToken.authenticated(claims.getSubject(), null, authorities);
            auth.setDetails(source);
            SecurityContextHolder.getContext().setAuthentication(auth);
        } catch (JwtException e) {
            logger.debug("JWT rejected (" + source + "): " + e.getMessage());
            request.setAttribute(ERROR_ATTRIBUTE, JwtService.describe(e));
        }
    }
}
