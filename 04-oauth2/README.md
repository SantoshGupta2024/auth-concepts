# 04 - OAuth 2.0 (authorization code + PKCE, client credentials, scopes)

Three Spring Boot 3.4.1 apps, all running on your machine:

| App | URL | Role in OAuth2 | Session cookie |
|-----|-----|----------------|----------------|
| `auth-server` | http://localhost:9000 | **Authorization server** (Spring Authorization Server 1.4). Also used by 05 and 06. | `AUTHSERVER_SESSION` |
| `resource-server` | http://localhost:8084 | **Resource server** - the Messages API. Stateless, only reads `Authorization: Bearer ...` | none |
| `client-app` | http://localhost:8085 | **Client** - Thymeleaf web app that calls the API on the user's behalf | `CLIENT_SESSION` |

Users: `alice` / `password`, `bob` / `password`.

Registered clients (in-memory, see `auth-server/.../ClientsConfig.java`):

| client_id | secret | grant types | scopes | notes |
|-----------|--------|-------------|--------|-------|
| `messaging-client` | `messaging-client-secret` | authorization_code, refresh_token | messages.read, messages.write | PKCE required, consent screen on, redirect `http://localhost:8085/authorized` |
| `machine-client` | `machine-client-secret` | client_credentials | messages.read, messages.write | no user involved |
| `short-lived-client` | `short-lived-client-secret` | client_credentials | messages.read | access token lives 30 s (for the "expired token" test) |
| `oidc-client`, `app-a`, `app-b` | `<id>-secret` | authorization_code | openid ... | used by 05 and 06 |

> Secrets are different per client on purpose: Spring's `InMemoryRegisteredClientRepository` refuses
> two clients with the same secret.

---

## 1. Concepts, simply

### OAuth2 is about *delegation*, not login

Your legacy app has one question: "who is this user?" - answered by a login form and a session.
OAuth2 answers a **different** question: **"may this app do X on this user's behalf at that API?"**

Real-life analogy: a hotel key card. The front desk (authorization server) checks your ID once and
gives a card (access token) to you. The card opens room 512 and the gym (scopes) until Sunday (expiry).
The door lock (resource server) never sees your passport - it only checks the card.

Notice what is missing: the client app in this demo **never learns who you are**. Open
`client-app` - there is no "Hello alice". It just holds a token. (The token *happens* to be a JWT
with `sub=alice`, but that is a contract between auth server and API, not something the client
should rely on.) "Log in with OAuth2" is therefore a misuse; identity needs OpenID Connect (folder 05).

### The four roles

| Role | In this demo | In plain words |
|------|--------------|----------------|
| Resource owner | alice / bob (a human in a browser) | Owns the data, gives permission |
| Client | `client-app` (8085), `machine-client` (curl) | Wants to call the API |
| Authorization server | `auth-server` (9000) | Authenticates the user, asks for consent, issues tokens |
| Resource server | `resource-server` (8084) | The API. Validates tokens, enforces scopes |

### Grant types (how a client obtains a token)

| Grant | When | Status |
|-------|------|--------|
| **Authorization code + PKCE** | A user is present (web app, SPA, mobile) | Use this. PKCE is mandatory in OAuth 2.1, even for confidential clients |
| **Client credentials** | Machine-to-machine, no user (batch job, service calling service) | Use this |
| Refresh token | Get a new access token without bothering the user | Use with auth code |
| ~~Implicit~~ | Old SPAs: token returned directly in the URL fragment | **Deprecated** - token leaks via browser history, Referer header, logs; no way to bind it to the client |
| ~~Resource owner password~~ | Client collects the user's password and sends it to the auth server | **Deprecated** - the client sees the password (the very thing OAuth2 exists to avoid), no MFA/SSO, trains users to type passwords into any app |

**Why the "code" step at all?** The browser is an untrusted courier. The auth server gives the browser
only a short-lived, one-time `code`. The client then swaps that code for tokens over a **back-channel**
(server-to-server POST to `/oauth2/token`, authenticated with the client secret). The token never travels
through the browser's address bar.

**PKCE (Proof Key for Code Exchange, "pixy")** - the client invents a random `code_verifier`, sends only its
SHA-256 hash (`code_challenge`) on the front-channel, and later proves possession by sending the
`code_verifier` on the back-channel. A stolen `code` is useless without the verifier.

**`state`** - a random value the client stores in its session before redirecting and expects back unchanged.
It ties the callback to *this* browser's request, stopping an attacker from making your browser complete
*their* authorization (CSRF on the redirect_uri / "login injection").

### Scopes and consent

A scope is a named permission (`messages.read`, `messages.write`). The client *asks* for scopes, the user
*approves* some or all on the consent screen, and the token carries what was *granted*. The API checks them:

```java
.requestMatchers(HttpMethod.GET,  "/api/messages").hasAuthority("SCOPE_messages.read")
.requestMatchers(HttpMethod.POST, "/api/messages").hasAuthority("SCOPE_messages.write")
```

Spring turns the JWT's `scope` claim into authorities prefixed with `SCOPE_`.
The auth server **remembers consent** per user + client, so you see the screen only the first time
(restart the auth server to reset - everything is in memory).

### Access token vs refresh token

| | Access token | Refresh token |
|--|--|--|
| Sent to | the API, on every call | only the auth server's `/oauth2/token` |
| Lifetime here | 5 minutes | 60 minutes |
| Format here | JWT (self-contained, API validates the signature locally using JWKS) | opaque random string |
| If stolen | usable until it expires (that is why it is short) | can mint new access tokens - keep it server-side only |

`client-app` keeps both inside its server-side `CLIENT_SESSION`; the browser never sees them.
`OAuth2AuthorizedClientManager` silently uses the refresh token when the access token has expired.

### How the API validates a JWT without calling the auth server

`resource-server/application.yml` points to `jwk-set-uri: http://localhost:9000/oauth2/jwks`. On first use
the API downloads the auth server's **public** key, then for every request it checks: signature, `exp`/`nbf`
(with 60 s clock-skew allowance), and `iss`. No database, no session, no call per request.

Consequence worth remembering: the auth server generates a new RSA key on every restart, so **tokens issued
before a restart are rejected** afterwards (and a JWT cannot be revoked before it expires - another reason to keep it short).

---

## 2. The full redirect flow (authorization code + PKCE)

```mermaid
sequenceDiagram
    autonumber
    actor U as Browser (alice)
    participant C as client-app :8085<br/>cookie CLIENT_SESSION
    participant AS as auth-server :9000<br/>cookie AUTHSERVER_SESSION
    participant API as resource-server :8084

    U->>C: GET /messages
    Note over C: no token in session.<br/>creates state + code_verifier,<br/>stores both in CLIENT_SESSION
    C-->>U: 302 Location: :9000/oauth2/authorize?response_type=code<br/>&client_id=messaging-client&scope=messages.read messages.write<br/>&state=S&redirect_uri=:8085/authorized<br/>&code_challenge=SHA256(verifier)&code_challenge_method=S256<br/>Set-Cookie: CLIENT_SESSION
    U->>AS: GET /oauth2/authorize?... 
    AS-->>U: 302 Location: /login  (request saved)<br/>Set-Cookie: AUTHSERVER_SESSION
    U->>AS: GET /login, then POST /login username+password+_csrf
    Note over AS: password checked HERE only.<br/>client never sees it
    AS-->>U: 302 Location: /oauth2/authorize?...&continue
    U->>AS: GET /oauth2/authorize?...
    AS-->>U: 200 consent page (checkbox per scope, hidden state)
    U->>AS: POST /oauth2/authorize client_id, state, scope=...
    AS-->>U: 302 Location: :8085/authorized?code=C&state=S
    U->>C: GET /authorized?code=C&state=S  (Cookie: CLIENT_SESSION)
    Note over C: state S == stored state? else ignore
    C->>AS: POST /oauth2/token (back-channel)<br/>Authorization: Basic messaging-client:secret<br/>grant_type=authorization_code&code=C&code_verifier=V
    Note over AS: SHA256(V) == code_challenge?<br/>code unused & not expired?
    AS-->>C: 200 {access_token (JWT), refresh_token, scope, expires_in}
    C-->>U: 302 Location: /messages?continue
    U->>C: GET /messages
    C->>API: GET /api/messages<br/>Authorization: Bearer eyJ...
    Note over API: verify signature with JWKS,<br/>exp, iss, scope=messages.read
    API-->>C: 200 [messages]
    C-->>U: 200 HTML
```

Client credentials is much shorter - no browser, no user, no redirect:

```mermaid
sequenceDiagram
    participant M as curl (machine-client)
    participant AS as auth-server :9000
    participant API as resource-server :8084
    M->>AS: POST /oauth2/token  Basic machine-client:machine-client-secret<br/>grant_type=client_credentials&scope=messages.read
    AS-->>M: {access_token, expires_in: 300}  (no refresh token, sub = client id)
    M->>API: GET /api/messages  Authorization: Bearer ...
    API-->>M: 200
```

---

## 3. How to run

Prerequisite: JDK 17 at `C:\path\to\jdk-17`. Each app is a separate Maven
project with its own wrapper. **Start order: auth-server first** (the 05/06 clients fetch its discovery
document at startup; the API and client-app here would start without it but cannot do anything useful).

### PowerShell (one window per app)

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
cd C:\dev\auth-concepts\04-oauth2\auth-server
.\mvnw.cmd spring-boot:run
```

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
cd C:\dev\auth-concepts\04-oauth2\resource-server
.\mvnw.cmd spring-boot:run
```

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
cd C:\dev\auth-concepts\04-oauth2\client-app
.\mvnw.cmd spring-boot:run
```

### Git Bash

```bash
export JAVA_HOME=/c/path/to/jdk-17
cd /c/dev/auth-concepts/04-oauth2/auth-server && ./mvnw spring-boot:run
# new terminal for each:
cd /c/dev/auth-concepts/04-oauth2/resource-server && ./mvnw spring-boot:run
cd /c/dev/auth-concepts/04-oauth2/client-app && ./mvnw spring-boot:run
```

Alternative: `./mvnw package -DskipTests` once, then `"$JAVA_HOME/bin/java" -jar target/<name>-0.0.1-SNAPSHOT.jar`.

Each app logs `Started ...Application` when ready. Stop with Ctrl+C.

> **PowerShell + curl:** in Windows PowerShell 5.1 `curl` is an alias for `Invoke-WebRequest`.
> Use `curl.exe` explicitly, or run the curl examples below from Git Bash (recommended).

### Why every app has its own session cookie name (the cookie gotcha)

Browsers scope cookies by **host, not port**. `localhost:9000`, `localhost:8085`, `localhost:8086` ... are the
same cookie host. If every app used the default `JSESSIONID`, logging in to the auth server would overwrite
the client's `JSESSIONID`, the client would lose its saved `state`/`code_verifier`, and the callback would fail
with `authorization_request_not_found`. So each app sets
`server.servlet.session.cookie.name` (`AUTHSERVER_SESSION`, `CLIENT_SESSION`, `OIDC_SESSION`, `APPA_SESSION`,
`APPB_SESSION`). In production the apps live on different hosts, so this happens naturally. (A typical legacy
Java/.NET setup has the *opposite* intent: it deliberately shares one cookie on the parent domain - see 06.)

---

## 4. Test scenarios

DevTools setup for every browser test: F12 -> **Network** tab -> tick **Preserve log** (otherwise each redirect
wipes the list) -> optionally filter by `Doc`. Click a 302 row -> **Headers** shows `Location` and
`Set-Cookie`. **Application -> Cookies -> http://localhost:...** shows the cookies by name.

Handy shell setup for the curl scenarios (Git Bash):

```bash
token() {  # token <client_id> "<scopes>"
  curl -s -u "$1:$1-secret" -d grant_type=client_credentials -d "scope=$2" \
       http://localhost:9000/oauth2/token | sed 's/.*"access_token":"\([^"]*\)".*/\1/'
}
jwtpayload() { echo "$1" | cut -d. -f2 | tr '_-' '/+' | base64 -d 2>/dev/null; echo; }
```

| ID | Goal | Steps | Expected | DevTools / hints |
|----|------|-------|----------|------------------|
| O1 | Auth code + PKCE end to end | Fresh browser window. Open http://localhost:8085 -> **Read messages**. Log in as alice/password. Tick both scopes -> Submit Consent. | You land on the Messages page listing the seed message. | Network: `messages` 302 -> `oauth2/authorize?...code_challenge=...&state=...` 302 -> `login` 200 -> POST `login` 302 -> `authorize?...&continue` 200 (consent) -> POST `authorize` 302 -> `authorized?code=...&state=...` 302 -> `messages?continue` 200. The `state` value in the first and last URL is identical. You will **not** see `code_verifier` or the token anywhere - they are back-channel. |
| O2 | See what the client holds | After O1 click **Token debug page** | Decoded JWT: `sub=alice`, `aud=messaging-client`, `scope=[messages.read, messages.write]`, `exp` = `iat`+300, "Refresh token present: true" | Copy the raw token for O6. Application tab: only `CLIENT_SESSION` and `AUTHSERVER_SESSION` exist - no token in cookies or localStorage. |
| O3 | Write with the right scope | On the home page type a message -> **Post message** | Message appears with author `alice`, client `messaging-client` | Network: POST `messages` 302 -> GET `messages` 200 |
| O4 | Consent deny -> error | Restart auth-server (forgets consents). New private window -> http://localhost:8085/messages -> log in -> click **Cancel** on the consent page | Client shows "Authorization was not granted", `error = access_denied` | The 302 from POST `authorize` goes to `/authorized?error=access_denied&state=...` - no `code`. Scripted: `scripts/auth-code-flow.sh alice DENY` |
| O5 | Token without needed scope -> 403 (browser) | Restart auth-server. New private window. Read messages as bob, **untick messages.write** on consent. Then post a message. | Read works (200). Post shows "API returned HTTP 403" with `WWW-Authenticate: Bearer error="insufficient_scope"` | Token debug page shows `scope=[messages.read]` only. Scripted: `scripts/auth-code-flow.sh bob "messages.read"` |
| O6 | API call with token -> 200 | `curl -i -H "Authorization: Bearer <token from O2>" http://localhost:8084/api/messages` | `200` + JSON list | Also try `/api/whoami` to see what the API extracted from the token |
| O7 | No token -> 401 | `curl -i http://localhost:8084/api/messages` | `401`, header `WWW-Authenticate: Bearer` | 401 = "who are you?" (authentication). 403 = "I know who you are, but no" (authorization) |
| O8 | Client credentials, then call API | `T=$(token machine-client "messages.read messages.write"); jwtpayload $T` then `curl -i -H "Authorization: Bearer $T" http://localhost:8084/api/messages` and `curl -i -H "Authorization: Bearer $T" -H "Content-Type: application/json" -d '{"text":"from a robot"}' http://localhost:8084/api/messages` | Token JSON has `"token_type":"Bearer","expires_in":300`, **no refresh_token**; payload `sub=machine-client` (no human). GET 200, POST 200 with `author=machine-client` | PowerShell: `curl.exe -s -u machine-client:machine-client-secret -d grant_type=client_credentials -d "scope=messages.read" http://localhost:9000/oauth2/token` |
| O9 | Token without needed scope -> 403 (curl) | `R=$(token machine-client messages.read)` then the POST from O8 with `$R` | `403`, `WWW-Authenticate: Bearer error="insufficient_scope"` | The client asked for less than it is allowed - least privilege |
| O10 | Bad client requests | `curl -s -u machine-client:wrong -d grant_type=client_credentials http://localhost:9000/oauth2/token` and `curl -s -u machine-client:machine-client-secret -d grant_type=client_credentials -d scope=admin http://localhost:9000/oauth2/token` | `401 {"error":"invalid_client"}` and `400 {"error":"invalid_scope"}` | |
| O11 | Inspect discovery + JWKS | `curl -s http://localhost:9000/.well-known/oauth-authorization-server` , `curl -s http://localhost:9000/.well-known/openid-configuration` , `curl -s http://localhost:9000/oauth2/jwks` | Metadata lists `authorization_endpoint`, `token_endpoint`, `jwks_uri`, `code_challenge_methods_supported:["S256"]`. JWKS holds one RSA public key (`kty`, `n`, `e`, `kid`) | Compare the `kid` in JWKS with the `kid` in any token header (decode part 1 of the JWT) |
| O12 | Tampered token -> 401 | Take a valid token `$T`, replace its middle part (payload) with your own JSON (e.g. `"sub":"admin"`), keep the original signature. Commands in the block below the table. | `401`, `error_description="... Signed JWT rejected: Invalid signature"` | Anyone can *read* a JWT; only the key holder can *sign* one |
| O13 | Expired token -> 401 | `E=$(token short-lived-client messages.read)`; call the API immediately (200), wait **~95 s**, call again | Second call `401`, `error_description="... Jwt expired at ..."` | Why 95 s and not 30 s? Spring's `JwtTimestampValidator` allows 60 s clock skew |
| O14 | Restart = new signing key | Get a token, restart auth-server, call the API with the old token | `401` (no matching key / invalid signature) | Keys are generated in memory at startup. Real servers persist and *rotate* keys, publishing old + new in JWKS for a while |
| O15 | `state` mismatch protection | In a browser: open http://localhost:8085/messages, stop at the login page. In **the same browser**, open `http://localhost:8085/authorized?code=stolen&state=attacker` | Client shows "A code arrived, but its state did not match ... ignored". No token request is made (check client-app log: no call to `/oauth2/token`) | Explanation: Spring stores the outbound authorization request (with `state`) in `CLIENT_SESSION` and only processes a callback whose `state` matches it. Without this, an attacker could send you a link carrying *their* code, and your session would end up connected to *their* account |
| O16 | Cookie gotcha, live | Application tab -> Cookies -> `http://localhost:8085`. Note both `AUTHSERVER_SESSION` and `CLIENT_SESSION` are listed under the 8085 origin too | Same host => browser sends both cookies to every port. Distinct names keep them apart | Experiment: set both apps' cookie name to `JSESSIONID`, restart, retry O1 -> `authorization_request_not_found` error |
| O17 | Refresh token (optional) | Do O1, wait > 5 min, click Read messages | Works without any redirect | client-app log (DEBUG) shows a `refresh_token` grant to `/oauth2/token`; Token debug page shows a new `iat`/`exp` |
| O18 | Local logout vs auth server session | Click **Forget token** on client home, then Read messages | Redirect to auth server, but **no password prompt** (AUTHSERVER_SESSION still valid), consent remembered -> straight back | First taste of SSO (folder 06) |

O12 commands (Git Bash):

```bash
T=$(token machine-client messages.read)
H=$(echo "$T" | cut -d. -f1)
S=$(echo "$T" | cut -d. -f3)
P=$(printf '{"sub":"admin","scope":["messages.read","messages.write"],"iss":"http://localhost:9000","exp":9999999999}' \
    | base64 -w0 | tr '+/' '-_' | tr -d '=')
curl -i -H "Authorization: Bearer $H.$P.$S" http://localhost:8084/api/messages
```

Scripted version of O1/O4/O5 (Git Bash, plays the browser with a curl cookie jar and prints every hop):

```bash
cd /c/dev/auth-concepts/04-oauth2/scripts
./auth-code-flow.sh alice "messages.read messages.write"
```

---

## 5. Common mistakes and interview Q&A

**Mistakes**

- Using OAuth2 access tokens as proof of login in the client ("the token has `sub`, so that is the user").
  The access token's audience is the API; use OIDC's ID token for identity (folder 05).
- Putting access/refresh tokens in `localStorage` - any XSS can steal them. Server-side session (as here) or
  the BFF pattern for SPAs.
- Skipping `state` or PKCE because "the library handles it" - and then building the authorize URL by hand.
- Long-lived JWT access tokens. They cannot be revoked; keep them minutes, use refresh tokens.
- Not validating `aud` in the API. Here `aud` = client id (Spring Authorization Server default); in production,
  give the API its own audience and validate it so a token minted for API X is not accepted by API Y.
- Registering wildcard / prefix redirect URIs. Exact match only, or the code can be sent to an attacker.
- Same cookie name for multiple apps on one host (see the cookie gotcha).
- Confusing 401 and 403.

**Interview Q&A**

- *OAuth2 vs OIDC?* OAuth2 = delegated authorization (access token for an API). OIDC = identity layer on top
  (ID token + userinfo + discovery) so the client knows who logged in.
- *Why is implicit deprecated?* Token in URL fragment: leaks via history/referrer/extensions, no client
  authentication, no refresh. Auth code + PKCE fixes all of that, even for SPAs.
- *What does PKCE protect against?* Authorization-code interception (malicious app registered for the same
  custom URI scheme, logs, proxies). The code is useless without the `code_verifier`.
- *state vs nonce vs PKCE?* `state`: CSRF on the redirect, checked by the client. `nonce`: binds the ID token to
  the request, checked by the client (OIDC). PKCE: binds the code to the client that started the flow, checked
  by the auth server.
- *JWT vs opaque access tokens?* JWT: API validates locally (fast, no network), but cannot be revoked early.
  Opaque: API calls the introspection endpoint (`/oauth2/introspect`) - revocable, but a network hop per call
  (or cache).
- *Client credentials: who is `sub`?* The client itself. There is no user, so no consent and no refresh token.
- *Where should a server-side web app keep tokens?* In the server-side session, never in the browser.
- *How does the resource server get the public key?* From `jwks_uri` (found via discovery), cached and
  re-fetched when it sees an unknown `kid` - that is how key rotation works without downtime.
