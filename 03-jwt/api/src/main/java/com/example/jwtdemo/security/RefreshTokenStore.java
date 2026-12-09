package com.example.jwtdemo.security;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

@Component
public class RefreshTokenStore {

    private final Map<String, String> activeByJti = new ConcurrentHashMap<>();

    public void save(String jti, String username) {
        activeByJti.put(jti, username);
    }

    public boolean consume(String jti) {
        return activeByJti.remove(jti) != null;
    }

    public void revoke(String jti) {
        activeByJti.remove(jti);
    }
}
