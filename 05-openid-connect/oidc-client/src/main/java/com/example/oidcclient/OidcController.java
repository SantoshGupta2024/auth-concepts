package com.example.oidcclient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Controller
public class OidcController {

    private static final List<String> KEY_CLAIMS = List.of(
            "iss", "sub", "aud", "azp", "exp", "iat", "auth_time", "nonce", "sid",
            "name", "preferred_username", "email", "email_verified");
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_MAP =
            new ParameterizedTypeReference<>() {
            };

    private final RestClient restClient = RestClient.create();
    private final String issuer;

    public OidcController(@Value("${oidc.issuer}") String issuer) {
        this.issuer = issuer;
    }

    @GetMapping("/")
    public String index(@AuthenticationPrincipal OidcUser user, Model model) {
        model.addAttribute("user", user);
        return "index";
    }

    @GetMapping("/profile")
    public String profile(@AuthenticationPrincipal OidcUser user,
            @RegisteredOAuth2AuthorizedClient("oidc-client") OAuth2AuthorizedClient client, Model model) {
        String idToken = user.getIdToken().getTokenValue();
        String accessToken = client.getAccessToken().getTokenValue();
        model.addAttribute("user", user);
        model.addAttribute("keyClaims", keyClaims(user));
        model.addAttribute("idHeader", JwtDebug.header(idToken));
        model.addAttribute("idPayload", JwtDebug.payload(idToken));
        model.addAttribute("atHeader", JwtDebug.header(accessToken));
        model.addAttribute("atPayload", JwtDebug.payload(accessToken));
        model.addAttribute("accessTokenRaw", accessToken);
        model.addAttribute("userInfoFromLogin", user.getUserInfo() == null ? "(not fetched)" : JwtDebug.pretty(user.getUserInfo().getClaims()));
        return "profile";
    }

    @GetMapping("/userinfo")
    public String userinfo(@RegisteredOAuth2AuthorizedClient("oidc-client") OAuth2AuthorizedClient client, Model model) {
        String accessToken = client.getAccessToken().getTokenValue();
        model.addAttribute("accessTokenRaw", accessToken);
        model.addAttribute("issuer", issuer);
        try {
            Map<String, Object> claims = restClient.get().uri(issuer + "/userinfo")
                    .headers(h -> h.setBearerAuth(accessToken))
                    .retrieve()
                    .body(JSON_MAP);
            model.addAttribute("result", JwtDebug.pretty(claims));
        } catch (RestClientResponseException e) {
            model.addAttribute("result", "HTTP " + e.getStatusCode().value() + " " + e.getResponseBodyAsString());
        }
        return "userinfo";
    }

    @GetMapping("/discovery")
    public String discovery(Model model) {
        Map<String, Object> config = restClient.get().uri(issuer + "/.well-known/openid-configuration")
                .retrieve().body(JSON_MAP);
        Map<String, Object> jwks = restClient.get().uri(String.valueOf(config.get("jwks_uri")))
                .retrieve().body(JSON_MAP);
        model.addAttribute("issuer", issuer);
        model.addAttribute("config", JwtDebug.pretty(config));
        model.addAttribute("jwks", JwtDebug.pretty(jwks));
        return "discovery";
    }

    private Map<String, Object> keyClaims(OidcUser user) {
        Map<String, Object> claims = new LinkedHashMap<>();
        for (String name : KEY_CLAIMS) {
            claims.put(name, user.getIdToken().getClaims().getOrDefault(name, "(absent)"));
        }
        return claims;
    }
}
