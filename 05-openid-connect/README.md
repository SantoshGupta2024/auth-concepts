# 05 - OpenID Connect (OIDC): login on top of OAuth2

One new app plus the auth server from 04:

| App | URL | Role | Session cookie |
|-----|-----|------|----------------|
| `../04-oauth2/auth-server` | http://localhost:9000 | **OpenID Provider (OP)** = OAuth2 authorization server + OIDC endpoints | `AUTHSERVER_SESSION` |
| `oidc-client` | http://localhost:8086 | **Relying Party (RP)** = the app that wants to know who you are | `OIDC_SESSION` |
| `../04-oauth2/resource-server` | http://localhost:8084 | (optional) API - the access token from this flow carries `messages.read` too | - |

Client registration: `oidc-client` / `oidc-client-secret`, scopes `openid profile email messages.read`,
redirect `http://localhost:8086/login/oauth2/code/oidc-client`, post-logout redirect `http://localhost:8086/`,
PKCE required, no consent screen. Users: `alice` / `password`, `bob` / `password`.

---

## 1. Concepts, simply

### OIDC = OAuth2 + "who is the user"

In 04 the client got an access token and still had **no idea who the user was**. OpenID Connect adds a thin
identity layer on the *same* authorization-code flow. Asking for scope **`openid`** switches it on, and the
token response then contains an extra token: the **ID token**.

| | ID token | Access token |
|--|--|--|
| Purpose | Authentication: "alice logged in at issuer X at time T, for client Y" | Authorization: "the bearer may do `messages.read`" |
| Who reads it | **The client** (validates it, then creates its own login session) | **The API** (resource server). Client treats it as opaque |
| Audience (`aud`) | The client id (`oidc-client`) | The API (here SAS puts the client id - see 04 notes) |
| Format | Always a signed JWT (spec requires it) | JWT or opaque, the client must not care |
| Sent to an API? | **Never** - it is not a credential for APIs | Yes, `Authorization: Bearer` |
| Typical claims | `iss sub aud exp iat auth_time nonce sid azp` + profile claims | `iss sub aud exp scope` |

Memory hook: **ID token is a receipt for the client, access token is a key for the API.**

### Key ID token claims (you will see them on http://localhost:8086/profile)

| Claim | Meaning |
|-------|---------|
| `iss` | Who issued it - must equal the configured issuer (`http://localhost:9000`) |
| `sub` | Stable user id at that issuer. `iss`+`sub` is the unique user key - not email |
| `aud` | Which client it is for. A client must reject ID tokens for other audiences |
| `azp` | Authorized party - the client the token was issued to |
| `exp` / `iat` | Expiry / issued-at of the ID token itself (30 min here) |
| `auth_time` | When the user **actually typed the password**. Key for SSO (06) and for "re-authenticate for sensitive actions" |
| `nonce` | Random value the client sent in the authorize request; must come back unchanged (replay protection) |
| `sid` | The OP's session id - used by logout (06) |
| `name`, `email`, ... | Profile claims, only if scopes `profile` / `email` were granted |

### nonce

The client generates a random `nonce`, stores it in its session, and sends it (Spring sends a SHA-256 hash of it)
on the authorize request. The OP copies it into the ID token. On callback, Spring compares. An ID token captured
from another login (replay or injection) carries a different nonce and is rejected.
Compare: `state` protects the **redirect** (CSRF), `nonce` protects the **ID token** (replay), PKCE protects
the **code** (interception).

### UserInfo endpoint

`GET /userinfo` with the **access token** returns profile claims for the scopes granted. Useful when the ID token
is kept small. Spring's `OidcUserService` calls it automatically during login (because `profile`/`email` scopes
were requested) and merges the result into the `OidcUser`.

### Discovery

`GET {issuer}/.well-known/openid-configuration` returns a JSON document listing every endpoint
(`authorization_endpoint`, `token_endpoint`, `userinfo_endpoint`, `jwks_uri`, `end_session_endpoint`) and
capabilities. That is why `oidc-client/application.yml` needs only:

```yaml
provider:
  spring:
    issuer-uri: http://localhost:9000
```

Spring fetches the discovery document **at startup** - so the auth server must be running first.

### RP-initiated logout

Local logout only kills `OIDC_SESSION`; the OP session (`AUTHSERVER_SESSION`) would immediately log you back in.
`OidcClientInitiatedLogoutSuccessHandler` therefore, after the local logout, redirects the browser to the OP's
`end_session_endpoint` (`/connect/logout`) with `id_token_hint` (proves which session/client) and
`post_logout_redirect_uri` (must be pre-registered). The OP ends its session and redirects back.

---

## 2. Flow with all parameters and cookies

```mermaid
sequenceDiagram
    autonumber
    actor U as Browser
    participant RP as oidc-client :8086<br/>cookie OIDC_SESSION
    participant OP as auth-server :9000<br/>cookie AUTHSERVER_SESSION

    Note over RP: at startup: GET /.well-known/openid-configuration
    U->>RP: GET /profile
    RP-->>U: 302 /oauth2/authorization/oidc-client
    U->>RP: GET /oauth2/authorization/oidc-client
    Note over RP: store state, nonce, code_verifier<br/>in OIDC_SESSION
    RP-->>U: 302 :9000/oauth2/authorize?response_type=code&client_id=oidc-client<br/>&scope=openid profile email messages.read&state=S<br/>&redirect_uri=:8086/login/oauth2/code/oidc-client<br/>&nonce=H(N)&code_challenge=CC&code_challenge_method=S256<br/>Set-Cookie: OIDC_SESSION
    U->>OP: GET /oauth2/authorize?...
    OP-->>U: 302 /login   Set-Cookie: AUTHSERVER_SESSION
    U->>OP: POST /login (alice / password / _csrf)
    OP-->>U: 302 /oauth2/authorize?...&continue
    U->>OP: GET /oauth2/authorize?...&continue
    Note over OP: openid scope -> register OP session (sid)
    OP-->>U: 302 :8086/login/oauth2/code/oidc-client?code=C&state=S
    U->>RP: GET /login/oauth2/code/oidc-client?code=C&state=S
    RP->>OP: POST /oauth2/token code=C, code_verifier=V (Basic auth)
    OP-->>RP: {access_token, refresh_token, id_token, scope}
    Note over RP: validate id_token: signature (JWKS), iss, aud, exp, nonce==H(N)
    RP->>OP: GET /userinfo  Authorization: Bearer access_token
    OP-->>RP: {sub, name, email, ...}
    Note over RP: new OIDC_SESSION id (session fixation protection),<br/>principal = OidcUser
    RP-->>U: 302 /profile?continue
    U->>RP: GET /profile -> 200 (claims, both tokens)

    Note over U,OP: Logout
    U->>RP: POST /logout (_csrf)
    Note over RP: invalidate OIDC_SESSION
    RP-->>U: 302 :9000/connect/logout?id_token_hint=ID&post_logout_redirect_uri=:8086/
    U->>OP: GET /connect/logout?...
    Note over OP: validate id_token_hint, end AUTHSERVER_SESSION
    OP-->>U: 302 http://localhost:8086/
```

---

## 3. How to run

Start order: **auth-server first**, then (optionally) resource-server, then oidc-client.

PowerShell (one window each):

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
cd C:\dev\auth-concepts\04-oauth2\auth-server
.\mvnw.cmd spring-boot:run
```

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
cd C:\dev\auth-concepts\05-openid-connect\oidc-client
.\mvnw.cmd spring-boot:run
```

Git Bash:

```bash
export JAVA_HOME=/c/path/to/jdk-17
cd /c/dev/auth-concepts/04-oauth2/auth-server && ./mvnw spring-boot:run
# second terminal (same JAVA_HOME export):
cd /c/dev/auth-concepts/05-openid-connect/oidc-client && ./mvnw spring-boot:run
```

If oidc-client fails at startup with `Unable to resolve Configuration with the provided Issuer`, the auth
server was not up yet - start it and retry.

Cookie note: oidc-client uses `OIDC_SESSION` because every app here is on host `localhost` and browsers do
not separate cookies by port (details in `../04-oauth2/README.md`).

Open http://localhost:8086.

---

## 4. Test scenarios

DevTools: F12 -> Network -> **Preserve log**, filter `Doc`. Application -> Cookies.

| ID | Goal | Steps | Expected | DevTools / hints |
|----|------|-------|----------|------------------|
| C1 | Discovery exploration | `curl -s http://localhost:9000/.well-known/openid-configuration` (or click "Explore" on http://localhost:8086, no login needed) | JSON with `issuer`, `authorization_endpoint`, `token_endpoint`, `userinfo_endpoint`, `jwks_uri`, `end_session_endpoint=http://localhost:9000/connect/logout`, `id_token_signing_alg_values_supported:["RS256"]` | `scopes_supported` lists only `openid`; the server still accepts any scope registered for the client |
| C2 | OIDC login, see `nonce` | Fresh private window -> http://localhost:8086 -> **Log in** -> alice/password | Profile page "Hello, Alice Anderson" | Network: the 302 to `:9000/oauth2/authorize` contains `scope=openid ...`, `state=`, `nonce=`, `code_challenge=`. No consent page (disabled for this client). Callback is `/login/oauth2/code/oidc-client?code=...&state=...` |
| C3 | ID token claims | On /profile read the claim table | `iss=http://localhost:9000`, `sub=alice`, `aud=[oidc-client]`, `azp=oidc-client`, `exp`=`iat`+30 min, `auth_time` ~ when you typed the password, `nonce` present, `sid` present, `name`, `email` | The `nonce` in the ID token equals the `nonce` query param you saw in C2's authorize URL |
| C4 | Access token vs ID token side by side | Same page, "Side by side" | ID token has `nonce`, `auth_time`, `sid`, `name`, `email` and **no** `scope`. Access token has `scope=[openid, profile, email, messages.read]` and **no** profile claims | Ask yourself for each claim: "would the API care?" / "would the client care?" |
| C5 | UserInfo via the app | Click **Call the UserInfo endpoint** | JSON: `sub`, `name`, `given_name`, `family_name`, `preferred_username`, `email`, `email_verified` | |
| C6 | UserInfo via curl with the access token | Copy the `curl` command printed on /profile (it contains the live access token) and run it in Git Bash | Same JSON as C5 | Without the header -> `401`. Note you could not have found either token in DevTools: both live only in the server-side `OIDC_SESSION`; this page shows them purely for learning |
| C7 | API with the OIDC access token | Copy the access token from the curl line, `curl -H "Authorization: Bearer <AT>" http://localhost:8084/api/messages` (resource-server running) | `200` - the same token works at the API because it carries `messages.read` | A POST would be `403` (no `messages.write` in this client's scopes) |
| C8 | Wrong scope set -> fewer claims | Stop oidc-client, change `scope: openid,profile,email,messages.read` to `scope: openid` in `application.yml`, restart, log in again | ID token has no `name`/`email`; `/userinfo` returns only `sub` | Restore the line afterwards |
| C9 | Without `openid` it is not OIDC | Quick check with the `token` helper from 04's README: `T=$(token machine-client messages.read)` then `curl -i -H "Authorization: Bearer $T" http://localhost:9000/userinfo` | `403` - the UserInfo endpoint only serves access tokens that were granted `openid` | Same idea if you drop `openid` from oidc-client's scopes (as in C8): no ID token is issued, Spring falls back to plain-OAuth2 "login" via `/userinfo`, which refuses - so login fails. This is exactly "OAuth2 is not login" |
| C10 | RP-initiated logout | On /profile click **Log out** | Back on http://localhost:8086 as "not logged in". Clicking Log in **asks for the password again** | Network: POST `logout` 302 -> `:9000/connect/logout?id_token_hint=eyJ...&post_logout_redirect_uri=http://localhost:8086/` 302 -> `:8086/`. Application tab: `AUTHSERVER_SESSION` value changed / gone |
| C11 | Local logout only (contrast) | Log in. In DevTools delete only the `OIDC_SESSION` cookie. Reload /profile | You are logged in again **without** a password prompt | The OP session survived. This is why RP-initiated logout exists - and the seed of SSO (06) |
| C12 | Tampered ID token is rejected | (Read-only exercise) Spring validates the ID token signature with the JWKS key and checks `iss`, `aud`, `exp`, `nonce` in `OidcIdTokenValidator` / `OidcAuthorizationCodeAuthenticationProvider` | - | Set `logging.level.org.springframework.security=TRACE` in oidc-client to watch the validation steps |
| C13 | state/nonce mismatch | Start a login (stop at the auth server login page). In the same browser open `http://localhost:8086/login/oauth2/code/oidc-client?code=x&state=y` | Login error page (`/login?error`) - `authorization_request_not_found` | State check happens before the code is ever exchanged |

---

## 5. Common mistakes and interview Q&A

**Mistakes**

- Sending the ID token to an API as a bearer token. APIs must accept access tokens only (audience!).
- Identifying users by `email` instead of `iss`+`sub`. Emails change and can be re-assigned.
- Not validating `aud` / `nonce` when hand-rolling OIDC. Libraries do it - do not bypass them.
- Treating the access token as readable by the client ("I'll take the name from the access token"). It can
  become opaque tomorrow.
- Local logout only and wondering why the user "can't log out" (C11).
- Fetching discovery at startup without the IdP running (Spring `issuer-uri` does exactly that).

**Interview Q&A**

- *What does OIDC add to OAuth2?* `openid` scope, ID token (JWT), UserInfo endpoint, discovery, standard claims,
  logout specs (RP-initiated, front-channel, back-channel), dynamic registration.
- *Who validates which token?* Client validates the ID token; resource server validates the access token.
- *What is `nonce` and how is it different from `state`?* `state` is checked against the redirect (CSRF),
  `nonce` is inside the signed ID token (replay/injection). With PKCE+state, nonce is still required by spec
  for flows returning an ID token from the authorization endpoint, and recommended for code flow.
- *`auth_time` vs `iat`?* `iat` = when this token was minted; `auth_time` = when the user really authenticated.
  With SSO many tokens share one `auth_time`.
- *How does a client know where the endpoints are?* Discovery (`/.well-known/openid-configuration`).
- *What is `id_token_hint` for in logout?* Tells the OP which session/client is logging out and lets it verify
  `post_logout_redirect_uri` belongs to that client.
- *OIDC vs SAML?* See `../06-sso/README.md`, section "SSO approaches compared".
