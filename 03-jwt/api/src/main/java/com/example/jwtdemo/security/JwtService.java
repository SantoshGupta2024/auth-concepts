package com.example.jwtdemo.security;

import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.stereotype.Service;

import com.example.jwtdemo.config.AppProperties;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;

@Service
public class JwtService {

    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_TOKEN_TYPE = "token_type";
    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private final SecretKey key;
    private final AppProperties.Jwt props;

    public JwtService(AppProperties appProperties) {
        this.props = appProperties.jwt();
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(props.secret()));
    }

    public String createAccessToken(String username, Collection<String> roles) {
        return baseBuilder(username, TYPE_ACCESS, props.accessTtl().toSeconds())
                .claim(CLAIM_ROLES, List.copyOf(roles))
                .compact();
    }

    public String createRefreshToken(String username) {
        return baseBuilder(username, TYPE_REFRESH, props.refreshTtl().toSeconds()).compact();
    }

    public Claims parseAccessToken(String token) {
        return parse(token, TYPE_ACCESS);
    }

    public Claims parseRefreshToken(String token) {
        return parse(token, TYPE_REFRESH);
    }

    public long accessTtlSeconds() {
        return props.accessTtl().toSeconds();
    }

    private Claims parse(String token, String expectedType) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(props.issuer())
                .build()
                .parseSignedClaims(token)
                .getPayload();
        String actualType = claims.get(CLAIM_TOKEN_TYPE, String.class);
        if (!expectedType.equals(actualType)) {
            throw new UnsupportedJwtException("Expected token_type=" + expectedType + " but got " + actualType);
        }
        return claims;
    }

    private JwtBuilder baseBuilder(String username, String type, long ttlSeconds) {
        Instant now = Instant.now();
        return Jwts.builder()
                .header().type("JWT").and()
                .issuer(props.issuer())
                .subject(username)
                .id(UUID.randomUUID().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(ttlSeconds)))
                .claim(CLAIM_TOKEN_TYPE, type)
                .signWith(key, Jwts.SIG.HS256);
    }

    public static String describe(JwtException e) {
        if (e instanceof ExpiredJwtException expired) {
            return "Token expired at " + expired.getClaims().getExpiration().toInstant();
        }
        if (e instanceof SignatureException) {
            return "Signature invalid: header/payload were changed or the token was signed with a different key";
        }
        if (e instanceof MalformedJwtException) {
            return "Malformed token: " + e.getMessage();
        }
        if (e instanceof UnsupportedJwtException) {
            return "Unsupported token: " + e.getMessage();
        }
        return "Invalid token: " + e.getMessage();
    }
}
