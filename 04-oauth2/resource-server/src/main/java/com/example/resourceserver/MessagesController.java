package com.example.resourceserver;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MessagesController {

    public record Message(String text, String author, String via, Instant createdAt) {
    }

    public record NewMessage(String text) {
    }

    private final List<Message> messages = new CopyOnWriteArrayList<>(List.of(
            new Message("Hello from the resource server", "system", "seed", Instant.now())));

    @GetMapping("/api/messages")
    public List<Message> list() {
        return messages;
    }

    @PostMapping("/api/messages")
    public Message add(@RequestBody NewMessage body, @AuthenticationPrincipal Jwt jwt) {
        Message message = new Message(body.text(), jwt.getSubject(), String.join(",", jwt.getAudience()), Instant.now());
        messages.add(message);
        return message;
    }

    @GetMapping("/api/whoami")
    public Map<String, Object> whoami(@AuthenticationPrincipal Jwt jwt) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("sub", jwt.getSubject());
        info.put("aud", jwt.getAudience());
        info.put("scope", jwt.getClaim("scope"));
        info.put("expiresAt", jwt.getExpiresAt());
        return info;
    }
}
