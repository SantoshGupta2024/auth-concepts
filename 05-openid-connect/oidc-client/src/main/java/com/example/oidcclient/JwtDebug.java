package com.example.oidcclient;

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

    public static String pretty(Object value) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private static String part(String jwt, int index) {
        String[] parts = jwt.split("\\.");
        if (parts.length < 2) {
            return "(not a JWT - opaque token)";
        }
        String json = new String(Base64.getUrlDecoder().decode(parts[index]), StandardCharsets.UTF_8);
        try {
            return pretty(MAPPER.readTree(json));
        } catch (Exception e) {
            return json;
        }
    }
}
