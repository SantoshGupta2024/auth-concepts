package com.example.clientapp;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Controller
public class MessagesController {

    private static final String REGISTRATION_ID = "messaging-client";
    private static final ParameterizedTypeReference<List<Map<String, Object>>> MESSAGE_LIST =
            new ParameterizedTypeReference<>() {
            };

    private final OAuth2AuthorizedClientManager clientManager;
    private final OAuth2AuthorizedClientRepository authorizedClients;
    private final RestClient restClient = RestClient.create();
    private final String apiUrl;

    public MessagesController(OAuth2AuthorizedClientManager clientManager,
            OAuth2AuthorizedClientRepository authorizedClients,
            @Value("${messages.api-url}") String apiUrl) {
        this.clientManager = clientManager;
        this.authorizedClients = authorizedClients;
        this.apiUrl = apiUrl;
    }

    @GetMapping("/")
    public String index(HttpServletRequest request, Model model) {
        OAuth2AuthorizedClient client = authorizedClients.loadAuthorizedClient(REGISTRATION_ID, currentAuthentication(), request);
        model.addAttribute("authorized", client != null);
        return "index";
    }

    @GetMapping("/messages")
    public String messages(HttpServletRequest request, HttpServletResponse response, Model model) {
        String token = accessToken(request, response);
        try {
            List<Map<String, Object>> messages = restClient.get().uri(apiUrl)
                    .headers(h -> h.setBearerAuth(token))
                    .retrieve()
                    .body(MESSAGE_LIST);
            model.addAttribute("messages", messages);
        } catch (RestClientResponseException e) {
            addApiError(model, e);
        }
        return "messages";
    }

    @PostMapping("/messages")
    public String postMessage(@RequestParam String text, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        String token = accessToken(request, response);
        try {
            restClient.post().uri(apiUrl)
                    .headers(h -> h.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", text))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            addApiError(model, e);
            return "messages";
        }
        return "redirect:/messages";
    }

    @GetMapping("/token")
    public String token(HttpServletRequest request, HttpServletResponse response, Model model) {
        OAuth2AuthorizedClient client = authorize(request, response);
        String accessToken = client.getAccessToken().getTokenValue();
        model.addAttribute("raw", accessToken);
        model.addAttribute("header", JwtDebug.header(accessToken));
        model.addAttribute("payload", JwtDebug.payload(accessToken));
        model.addAttribute("scopes", client.getAccessToken().getScopes());
        model.addAttribute("expiresAt", client.getAccessToken().getExpiresAt());
        model.addAttribute("hasRefreshToken", client.getRefreshToken() != null);
        return "token";
    }

    @GetMapping("/authorized")
    public String authorizationError(@RequestParam(required = false) String error,
            @RequestParam(name = "error_description", required = false) String description,
            @RequestParam(required = false) String code, Model model) {
        model.addAttribute("error", error);
        model.addAttribute("strayCode", code != null);
        model.addAttribute("description", description);
        return "oauth-error";
    }

    private String accessToken(HttpServletRequest request, HttpServletResponse response) {
        return authorize(request, response).getAccessToken().getTokenValue();
    }

    private OAuth2AuthorizedClient authorize(HttpServletRequest request, HttpServletResponse response) {
        OAuth2AuthorizeRequest authorizeRequest = OAuth2AuthorizeRequest.withClientRegistrationId(REGISTRATION_ID)
                .principal(currentAuthentication())
                .attribute(HttpServletRequest.class.getName(), request)
                .attribute(HttpServletResponse.class.getName(), response)
                .build();
        return clientManager.authorize(authorizeRequest);
    }

    private Authentication currentAuthentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    private void addApiError(Model model, RestClientResponseException e) {
        model.addAttribute("apiStatus", e.getStatusCode().value());
        model.addAttribute("apiAuthenticate", e.getResponseHeaders() == null ? null
                : e.getResponseHeaders().getFirst("WWW-Authenticate"));
    }
}
