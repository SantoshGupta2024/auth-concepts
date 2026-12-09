package com.example.clientapp;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.fasterxml.jackson.databind.ObjectMapper;

public final class JwtDebug {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JwtDebug() {
    }

    public static String header(String jwt) {
        return part(jwt, 0);
    }

    public static String payload(String jwt) {
        return part(jwt, 1);
    }

    private static String part(String jwt, int index) {
        String[] parts = jwt.split("\\.");
        if (parts.length < 2) {
            return "(not a JWT - opaque token)";
        }
        String json = new String(Base64.getUrlDecoder().decode(parts[index]), StandardCharsets.UTF_8);
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(MAPPER.readTree(json));
        } catch (Exception e) {
            return json;
        }
    }
}
