package com.example.authserver;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

@Configuration
public class UsersConfig {

    private static final Map<String, Map<String, Object>> PROFILES = Map.of(
            "alice", profile("Alice", "Anderson", "alice@example.com"),
            "bob", profile("Bob", "Brown", "bob@example.com"));

    @Bean
    UserDetailsService users() {
        return new InMemoryUserDetailsManager(
                User.withUsername("alice").password("{noop}password").roles("USER").build(),
                User.withUsername("bob").password("{noop}password").roles("USER").build());
    }

    public static Map<String, Object> claimsFor(String username, Set<String> scopes) {
        Map<String, Object> all = PROFILES.getOrDefault(username, Map.of());
        Map<String, Object> claims = new LinkedHashMap<>();
        if (scopes.contains("profile")) {
            copy(all, claims, "name", "given_name", "family_name", "preferred_username");
        }
        if (scopes.contains("email")) {
            copy(all, claims, "email", "email_verified");
        }
        return claims;
    }

    private static void copy(Map<String, Object> from, Map<String, Object> to, String... keys) {
        for (String key : keys) {
            if (from.containsKey(key)) {
                to.put(key, from.get(key));
            }
        }
    }

    private static Map<String, Object> profile(String given, String family, String email) {
        return Map.of(
                "name", given + " " + family,
                "given_name", given,
                "family_name", family,
                "preferred_username", given.toLowerCase(),
                "email", email,
                "email_verified", true);
    }
}
