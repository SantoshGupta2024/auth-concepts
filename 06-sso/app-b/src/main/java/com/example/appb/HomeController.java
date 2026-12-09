package com.example.appb;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;

import jakarta.servlet.http.HttpSession;

@Controller
public class HomeController {

    private static final List<String> SSO_CLAIMS = List.of("sub", "name", "aud", "auth_time", "iat", "sid");

    @ModelAttribute
    public void demoAttributes(Model model,
            @Value("${demo.app-name}") String appName,
            @Value("${demo.color}") String color,
            @Value("${demo.other-app-name}") String otherAppName,
            @Value("${demo.other-app-url}") String otherAppUrl) {
        model.addAttribute("appName", appName);
        model.addAttribute("color", color);
        model.addAttribute("otherAppName", otherAppName);
        model.addAttribute("otherAppUrl", otherAppUrl);
    }

    @GetMapping("/")
    public String index(@AuthenticationPrincipal OidcUser user, HttpSession session, Model model) {
        model.addAttribute("user", user);
        model.addAttribute("sessionId", shortId(session.getId()));
        if (user != null) {
            model.addAttribute("claims", ssoClaims(user));
        }
        return "index";
    }

    @GetMapping("/secure")
    public String secure() {
        return "redirect:/";
    }

    private Map<String, Object> ssoClaims(OidcUser user) {
        Map<String, Object> claims = new LinkedHashMap<>();
        for (String name : SSO_CLAIMS) {
            claims.put(name, user.getIdToken().getClaims().getOrDefault(name, "(absent)"));
        }
        return claims;
    }

    private String shortId(String id) {
        return id.length() > 8 ? id.substring(0, 8) + "..." : id;
    }
}
