package com.example.jwtdemo.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ApiController {

    public record TransferRequest(String to, BigDecimal amount) {
    }

    @GetMapping("/me")
    public Map<String, Object> me(Authentication auth) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", auth.getName());
        body.put("roles", auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList());
        body.put("authenticatedVia", auth.getDetails());
        body.put("note", "Built only from the verified JWT claims; no session and no user lookup.");
        return body;
    }

    @GetMapping("/admin/report")
    public Map<String, Object> adminReport(Authentication auth) {
        return Map.of(
                "report", "Quarterly compliance report",
                "generatedFor", auth.getName(),
                "rows", List.of(Map.of("region", "EMEA", "completed", 412), Map.of("region", "AMER", "completed", 538)));
    }

    @PostMapping(path = "/transfer", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> transferJson(@RequestBody TransferRequest request, Authentication auth) {
        return transfer(request.to(), request.amount(), auth);
    }

    @PostMapping(path = "/transfer", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public Map<String, Object> transferForm(@RequestParam String to, @RequestParam BigDecimal amount,
            Authentication auth) {
        return transfer(to, amount, auth);
    }

    private Map<String, Object> transfer(String to, BigDecimal amount, Authentication auth) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "TRANSFERRED");
        body.put("from", auth.getName());
        body.put("to", to);
        body.put("amount", amount);
        body.put("authenticatedVia", auth.getDetails());
        body.put("at", Instant.now().toString());
        return body;
    }
}
