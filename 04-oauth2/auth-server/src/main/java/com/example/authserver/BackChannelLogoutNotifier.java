package com.example.authserver;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.oidc.authentication.OidcLogoutAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.oidc.web.authentication.OidcLogoutAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Spring Authorization Server 1.4 implements RP-initiated logout but does not send
 * OIDC Back-Channel Logout tokens. This handler adds a minimal version: once the
 * auth-server session has been ended, POST a signed logout_token to every client that
 * registered a back-channel logout URI, then continue with the normal redirect.
 */
@Component
public class BackChannelLogoutNotifier implements AuthenticationSuccessHandler {

    private static final Logger LOG = LoggerFactory.getLogger(BackChannelLogoutNotifier.class);
    private static final String BACKCHANNEL_EVENT = "http://schemas.openid.net/event/backchannel-logout";

    private final AuthenticationSuccessHandler delegate = new OidcLogoutAuthenticationSuccessHandler();
    private final RegisteredClientRepository clients;
    private final JwtEncoder jwtEncoder;
    private final RestClient restClient = RestClient.create();

    public BackChannelLogoutNotifier(RegisteredClientRepository clients, JwtEncoder logoutTokenEncoder) {
        this.clients = clients;
        this.jwtEncoder = logoutTokenEncoder;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        boolean sessionEnded = authentication instanceof OidcLogoutAuthenticationToken logout
                && logout.isPrincipalAuthenticated();
        delegate.onAuthenticationSuccess(request, response, authentication);
        if (sessionEnded) {
            notifyClients(((OidcLogoutAuthenticationToken) authentication).getIdToken());
        }
    }

    private void notifyClients(OidcIdToken idToken) {
        for (String clientId : ClientsConfig.BACKCHANNEL_CLIENT_IDS) {
            RegisteredClient client = clients.findByClientId(clientId);
            String uri = client == null ? null : client.getClientSettings().getSetting(ClientsConfig.BACKCHANNEL_LOGOUT_URI);
            if (uri != null) {
                send(uri, logoutToken(clientId, idToken));
            }
        }
    }

    private String logoutToken(String clientId, OidcIdToken idToken) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(SecurityConfig.ISSUER)
                .audience(List.of(clientId))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(120))
                .id(UUID.randomUUID().toString())
                .subject(idToken.getSubject())
                .claim("events", Map.of(BACKCHANNEL_EVENT, Map.of()));
        String sid = idToken.getClaimAsString("sid");
        if (sid != null) {
            claims.claim("sid", sid);
        }
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    private void send(String uri, String logoutToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("logout_token", logoutToken);
        try {
            restClient.post().uri(uri).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().toBodilessEntity();
            LOG.info("Back-channel logout_token delivered to {}", uri);
        } catch (RuntimeException e) {
            LOG.warn("Back-channel logout to {} failed (is the app running?): {}", uri, e.getMessage());
        }
    }
}
