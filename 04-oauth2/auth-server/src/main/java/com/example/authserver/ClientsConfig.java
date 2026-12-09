package com.example.authserver;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;

@Configuration
public class ClientsConfig {

    public static final String BACKCHANNEL_LOGOUT_URI = "settings.client.backchannel-logout-uri";
    public static final List<String> BACKCHANNEL_CLIENT_IDS = List.of("app-a", "app-b");

    @Bean
    RegisteredClientRepository registeredClientRepository() {
        return new InMemoryRegisteredClientRepository(
                messagingClient(),
                machineClient(),
                shortLivedClient(),
                oidcClient(),
                ssoApp("app-a", 8087),
                ssoApp("app-b", 8088));
    }

    private RegisteredClient messagingClient() {
        return base("messaging-client")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .redirectUri("http://localhost:8085/authorized")
                .scope("messages.read")
                .scope("messages.write")
                .clientSettings(ClientSettings.builder()
                        .requireAuthorizationConsent(true)
                        .requireProofKey(true)
                        .build())
                .build();
    }

    private RegisteredClient machineClient() {
        return base("machine-client")
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .scope("messages.read")
                .scope("messages.write")
                .build();
    }

    private RegisteredClient shortLivedClient() {
        return base("short-lived-client")
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .scope("messages.read")
                .tokenSettings(TokenSettings.builder().accessTokenTimeToLive(Duration.ofSeconds(30)).build())
                .build();
    }

    private RegisteredClient oidcClient() {
        return base("oidc-client")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .redirectUri("http://localhost:8086/login/oauth2/code/oidc-client")
                .postLogoutRedirectUri("http://localhost:8086/")
                .scope(OidcScopes.OPENID)
                .scope(OidcScopes.PROFILE)
                .scope(OidcScopes.EMAIL)
                .scope("messages.read")
                .clientSettings(ClientSettings.builder().requireProofKey(true).build())
                .build();
    }

    private RegisteredClient ssoApp(String clientId, int port) {
        String baseUrl = "http://localhost:" + port;
        return base(clientId)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(baseUrl + "/login/oauth2/code/" + clientId)
                .postLogoutRedirectUri(baseUrl + "/")
                .scope(OidcScopes.OPENID)
                .scope(OidcScopes.PROFILE)
                .clientSettings(ClientSettings.builder()
                        .requireProofKey(true)
                        .setting(BACKCHANNEL_LOGOUT_URI, baseUrl + "/logout/connect/back-channel/" + clientId)
                        .build())
                .build();
    }

    private RegisteredClient.Builder base(String clientId) {
        return RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(clientId)
                .clientSecret("{noop}" + clientId + "-secret")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
    }
}
