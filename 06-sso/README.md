# 06 - Single Sign-On (SSO) with OpenID Connect

Two independent apps, registered as two separate OIDC clients at the same auth server (from 04):

| App | URL | client_id / secret | Session cookie |
|-----|-----|--------------------|----------------|
| `../04-oauth2/auth-server` | http://localhost:9000 | (Identity Provider) | `AUTHSERVER_SESSION` |
| `app-a` (blue) | http://localhost:8087 | `app-a` / `app-a-secret` | `APPA_SESSION` |
| `app-b` (green) | http://localhost:8088 | `app-b` / `app-b-secret` | `APPB_SESSION` |

Both use scopes `openid profile`, PKCE, no consent screen, post-logout redirect to their own `/`, and a
**back-channel logout URI** `http://localhost:808x/logout/connect/back-channel/app-x`.
Users: `alice` / `password`, `bob` / `password`.

---

## 1. Concept, simply

**SSO = log in once, use many apps.** Each app still has its *own* local session; what is shared is a
**session at the Identity Provider (IdP)**.

1. You open App A. It has no session, so it redirects you to the IdP.
2. The IdP has no session either: you type your password. The IdP sets **its own cookie** (`AUTHSERVER_SESSION`)
   and sends you back to A with a code. A creates `APPA_SESSION`.
3. You open App B. It has no session, so it redirects you to the IdP - exactly like A did.
4. This time the browser **sends `AUTHSERVER_SESSION`** with that redirect. The IdP recognises you and
   immediately redirects back to B with a new code - **no password prompt**. B creates `APPB_SESSION`.

The whole trick is step 4: the "SSO" is nothing more than the IdP's own login cookie plus a redirect that is
so fast the user doesn't notice. The apps never share a cookie, a session or a database. They don't even
need to be on the same domain.

Proof inside the demo: both apps show their ID token claims. **`auth_time` and `sid` are identical** (one
password entry, one IdP session) while `aud` and `iat` differ (each app received its own ID token).

### Logout is the hard part

Logging in is pull-based (each app asks the IdP when it needs to). Logging **out** has to be push-based:
when you log out of A, B's local session is still alive and B does not know.

| Mechanism | How | In this demo |
|-----------|-----|--------------|
| Local logout | App kills its own session only | Each app's `/logout` does this first |
| **RP-initiated logout** | App redirects browser to IdP `end_session_endpoint` with `id_token_hint`; IdP ends **its** session | Yes (Spring `OidcClientInitiatedLogoutSuccessHandler` + Spring Authorization Server `/connect/logout`) |
| **Back-channel logout** | IdP POSTs a signed `logout_token` (JWT with `sid`/`sub` and a special `events` claim) server-to-server to every app's logout URI; the app kills the matching local sessions | **Yes, but partly custom**: Spring Security 6.4 *receives* logout tokens out of the box (`http.oidcLogout(o -> o.backChannel(...))`). Spring Authorization Server 1.4 does **not send** them, so `auth-server/.../BackChannelLogoutNotifier.java` (~100 lines) signs and POSTs them after `/connect/logout` succeeds |
| Front-channel logout | IdP's logout page renders hidden iframes to each app's logout URL, using the browser's cookies | **Not implemented** - neither Spring Authorization Server 1.4 nor Spring Security 6.4 support it, and modern browsers block third-party cookies in iframes, making it unreliable anyway |

So, honestly:

- **Logout from A** ends `APPA_SESSION` and the IdP session; the IdP then back-channel-notifies A and B; B kills
  the session whose `sid` matches. Next visit to B: not logged in.
- **Without back-channel logout** (try it with the 05 `oidc-client`, which does not enable it - scenario S7),
  the other app stays logged in until its own session times out. It will only notice when it next needs the
  IdP (e.g. token refresh or a new login), where the user is now asked for a password.
- Back-channel needs the IdP to *reach* the app's server. That works here (all on localhost); in real life the
  app must be reachable from the IdP network-wise.
- The notifier only targets clients with a registered back-channel URI (`app-a`, `app-b`) and sends the `sid`
  from the `id_token_hint`, so only sessions created under *that* IdP session are killed (another browser with
  the same user stays logged in - scenario S6).

---

## 2. Flow: login to A, SSO into B, logout from A

```mermaid
sequenceDiagram
    autonumber
    actor U as Browser
    participant A as app-a :8087<br/>APPA_SESSION
    participant B as app-b :8088<br/>APPB_SESSION
    participant IdP as auth-server :9000<br/>AUTHSERVER_SESSION

    U->>A: GET /secure
    A-->>U: 302 /oauth2/authorization/app-a -> 302 :9000/oauth2/authorize?client_id=app-a<br/>&scope=openid profile&state=Sa&nonce=Na&code_challenge=CCa<br/>Set-Cookie: APPA_SESSION
    U->>IdP: GET /oauth2/authorize (no IdP cookie)
    IdP-->>U: 302 /login   Set-Cookie: AUTHSERVER_SESSION
    U->>IdP: POST /login alice/password   (PASSWORD TYPED ONCE)
    IdP-->>U: 302 /oauth2/authorize?...&continue -> 302 :8087/login/oauth2/code/app-a?code=Ca&state=Sa
    U->>A: GET callback (Cookie: APPA_SESSION)
    A->>IdP: POST /oauth2/token code=Ca, code_verifier
    IdP-->>A: id_token{aud=app-a, sid=X, auth_time=T}
    A-->>U: logged in to A

    U->>B: GET /secure
    B-->>U: 302 ... 302 :9000/oauth2/authorize?client_id=app-b&state=Sb&nonce=Nb&code_challenge=CCb<br/>Set-Cookie: APPB_SESSION
    U->>IdP: GET /oauth2/authorize  (Cookie: AUTHSERVER_SESSION)
    Note over IdP: session exists -> no login page
    IdP-->>U: 302 :8088/login/oauth2/code/app-b?code=Cb&state=Sb
    U->>B: GET callback
    B->>IdP: POST /oauth2/token code=Cb, code_verifier
    IdP-->>B: id_token{aud=app-b, sid=X, auth_time=T}  (same sid, same auth_time)
    B-->>U: logged in to B - no password

    Note over U,IdP: Logout from A
    U->>A: POST /logout
    A-->>U: (APPA_SESSION invalidated) 302 :9000/connect/logout?id_token_hint=...&post_logout_redirect_uri=:8087/
    U->>IdP: GET /connect/logout
    Note over IdP: end AUTHSERVER_SESSION
    IdP->>A: POST /logout/connect/back-channel/app-a  logout_token{sid=X}
    IdP->>B: POST /logout/connect/back-channel/app-b  logout_token{sid=X}
    Note over B: find sessions with sid=X -> invalidate APPB_SESSION
    IdP-->>U: 302 :8087/
```

---

## 3. How to run

Start order: **auth-server first** (apps fetch discovery at startup), then app-a and app-b.

PowerShell (one window each):

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
cd C:\dev\auth-concepts\04-oauth2\auth-server
.\mvnw.cmd spring-boot:run
```

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
cd C:\dev\auth-concepts\06-sso\app-a
.\mvnw.cmd spring-boot:run
```

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
cd C:\dev\auth-concepts\06-sso\app-b
.\mvnw.cmd spring-boot:run
```

Git Bash:

```bash
export JAVA_HOME=/c/path/to/jdk-17
cd /c/dev/auth-concepts/04-oauth2/auth-server && ./mvnw spring-boot:run
# new terminals (export JAVA_HOME again in each):
cd /c/dev/auth-concepts/06-sso/app-a && ./mvnw spring-boot:run
cd /c/dev/auth-concepts/06-sso/app-b && ./mvnw spring-boot:run
```

Optional for S7: also start `05-openid-connect/oidc-client`.

### Cookie names matter even more here

Three apps on the host `localhost` = three apps writing cookies into **one** cookie jar (browsers ignore the
port). With the default `JSESSIONID` everywhere, logging in to B would overwrite A's session cookie and the
IdP's, and "SSO" would look like random logouts. Hence `APPA_SESSION`, `APPB_SESSION`, `AUTHSERVER_SESSION`.
The back-channel handler also needs to know the name: `OidcBackChannelLogoutHandler.setSessionCookieName(...)`
in `SecurityConfig` (its default is `JSESSIONID`).

---

## 4. Test scenarios

DevTools: F12 -> Network -> **Preserve log**, filter `Doc`; Application -> Cookies -> `http://localhost:8087`
(you will see all three cookies there, because cookies are per host).

| ID | Goal | Steps | Expected | DevTools / hints |
|----|------|-------|----------|------------------|
| S1 | First login at A | Private window -> http://localhost:8087 -> **Log in** -> alice/password | A shows "Logged in as Alice Anderson" and a claim table | Network: 302 chain via `:9000/oauth2/authorize` and `:9000/login`. New cookies: `APPA_SESSION`, `AUTHSERVER_SESSION` |
| S2 | SSO A -> B without re-login | Click **Open App B** | B (green) shows "Logged in as Alice Anderson" - **no login page** | Network: `:8088/secure` 302 -> `/oauth2/authorization/app-b` 302 -> `:9000/oauth2/authorize?client_id=app-b...` **302 straight to** `:8088/login/oauth2/code/app-b?code=...` (no `/login` row). The authorize request carried `Cookie: AUTHSERVER_SESSION` |
| S3 | Prove it was one login | Compare the claim tables of A and B | Same `sub`, `auth_time`, `sid`; different `aud` (`app-a` vs `app-b`) and `iat` | `auth_time` is the moment you typed the password in S1 |
| S4 | Incognito = new SSO session | Keep the S1 window. Open a **second** private/incognito window (or a different browser) -> http://localhost:8088 -> Log in | Password prompt appears (log in as bob to make it obvious). Each window has its own `AUTHSERVER_SESSION` | Different `sid` values. SSO is per browser cookie jar, not per user |
| S5 | Logout from A, effect on B | In the S1 window: on A click **Log out**, then open http://localhost:8088 | A: "Not logged in". B: "Not logged in" (back-channel). Logging in again to either asks for the password | Network: POST `logout` 302 -> `:9000/connect/logout?id_token_hint=...&post_logout_redirect_uri=http://localhost:8087/` 302 -> `:8087/`. The back-channel POSTs do **not** appear in DevTools (server-to-server) - look in the auth-server console: `Back-channel logout_token delivered to http://localhost:8088/...` |
| S6 | Back-channel is per IdP session | Window 1: alice in A and B. Window 2 (incognito): bob in B. Window 1: log out from A | Window 1: A and B logged out. Window 2: bob **still** logged in to B | The `logout_token` carries alice's `sid`; bob's B session has a different `sid` |
| S7 | Honest "no back-channel" behaviour | Start `05-openid-connect/oidc-client`. Same window: log in to http://localhost:8086 and http://localhost:8087 (second one is SSO). Log out from A | A and B logged out; **oidc-client (8086) still shows you as logged in** - its local `OIDC_SESSION` lives on because it does not implement back-channel logout. If you log out of 8086 too, or it needs the IdP again, the password is asked | This is what most real "SSO logout" bugs look like |
| S8 | Logout from B, effect on A | Log in to A and B again, log out from **B** | Symmetric: both logged out | |
| S9 | Look at a logout token | Temporarily set `logging.level.org.springframework.security=TRACE` in app-b, repeat S5 | app-b log shows the back-channel request and session invalidation | Logout token claims: `iss`, `aud=[app-b]`, `iat`, `exp`, `jti`, `sub`, `sid`, `events={"http://schemas.openid.net/event/backchannel-logout":{}}` and **no** `nonce` |
| S10 | Session timeout vs SSO | Log in to A only. Delete `APPA_SESSION` in DevTools (simulates A's session expiring). Reload A | Logged in again **silently** | The IdP session is still alive; "session expired" in an app is not the same as "logged out" |
| S11 | Scripted SSO (no browser) | Git Bash: `cd 06-sso/scripts`, then `./oidc-hops.sh /tmp/b1 http://localhost:8087/secure alice` and `./oidc-hops.sh /tmp/b1 http://localhost:8088/secure alice`, then `./oidc-hops.sh /tmp/b2 http://localhost:8088/secure bob` | First run shows `PASSWORD TYPED`, second does not (same jar = same browser), third does (new jar = incognito) | The cookie jar file *is* the browser |

---

## 5. SSO approaches compared

### (a) Central Identity Provider with OIDC or SAML (this demo)

Each app is a client (OIDC) / service provider (SAML) that trusts one IdP. Login happens only at the IdP;
apps receive a signed token/assertion and create their own session.

- Pros: standard protocols and libraries; apps can be on **any** domain; MFA, password policy, lockout in one
  place; apps never see passwords; signed tokens are verifiable offline; standard logout options; works across
  technology stacks (Java, .NET, SPA, mobile) with off-the-shelf libraries (Spring Security, ASP.NET Core
  OpenIdConnect middleware, MSAL...).
- Cons: an IdP to run (or buy: Entra ID, Okta, Keycloak, Ping); redirects add latency; logout across apps needs
  extra work (back-channel); learning curve; clock/key management.

### (b) Shared session cookie on a parent domain + session-lookup service (common in legacy Java <-> .NET estates)

How it works:

1. The app that performs login (say, Java) creates a global session record in a shared store and sets a cookie
   such as `GlobalSessionId=<random>` with `Domain=.parent-domain.com`, so the browser sends it to
   `java-app.parent-domain.com` **and** `dotnet-app.parent-domain.com`.
2. When the user opens the other app (.NET), it has no local session, reads the shared cookie, and calls a
   **session-lookup web service** (in your case a SOAP service) with the id: "who is this, is the session valid?"
3. The service answers with the user (and maybe roles); the app creates its local session. Logout = delete the
   shared record (and ideally the cookie), so the next lookup fails.

```text
Browser --cookie GlobalSessionId (Domain=.parent-domain.com)--> Java app  --SOAP: getSession(id)--> Session service --> shared DB
Browser --same cookie----------------------------------------> .NET app  --SOAP: getSession(id)--> Session service
```

- Pros: simple to understand; no redirects (instant); logout is naturally global (one shared record);
  works for legacy apps that cannot easily speak OIDC; full control.
- Cons: **all apps must share a parent domain** (cookies cannot cross `a.com` -> `b.com`); custom code in every
  app on every stack and every upgrade; no standard protocol, so no off-the-shelf libraries, no partner/SaaS
  integration, no standard MFA; the cookie is a bearer secret valid on every sub-domain (any compromised or
  careless sub-domain can read/steal it; needs `Secure`, `HttpOnly`, `SameSite`); the lookup service is a
  synchronous dependency on every request without a local session (latency, single point of failure);
  each app's security depends on the others; harder to audit.
- Fits when: a few in-house apps, same parent domain, no external partners. A common migration path is to keep
  the shared-cookie bridge while putting an OIDC IdP in front, so new apps use OIDC and old ones keep working.

### (c) SAML vs OIDC in one table

| | SAML 2.0 | OpenID Connect |
|--|--|--|
| Age / origin | 2005, enterprise web SSO | 2014, built on OAuth 2.0 |
| Token | XML **assertion**, XML-DSig signed | JSON **ID token** (JWT), JWS signed |
| Transport | Browser POSTs a (large) form to the SP (HTTP-POST binding) or redirect binding | Redirect with a short `code`, tokens fetched back-channel |
| Metadata | XML metadata file exchanged once | `/.well-known/openid-configuration` (discovery) |
| API access | Not designed for it | Built in: access token from the same flow (OAuth2) |
| Mobile / SPA | Awkward | Designed for it (auth code + PKCE) |
| Logout | Single Logout (SLO), front/back channel, notoriously fragile | RP-initiated, front-channel, back-channel |
| Where you meet it | Corporate IdPs (ADFS, Entra ID, Okta) to SaaS like Salesforce, Workday | Google/Microsoft/Apple sign-in, Keycloak, Entra ID, all new builds |
| Choose when | A partner/IdP only speaks SAML, or an existing SAML estate | Anything new, APIs, mobile, SPAs |

Both solve the same SSO problem with the same shape (central IdP, signed statement about the user, app
session per app). Many IdPs speak both.

---

## 6. Common mistakes and interview Q&A

**Mistakes**

- Thinking SSO means "apps share a session". In IdP-based SSO they share nothing but the IdP.
- Implementing logout as local logout only, then filing "logout doesn't work" bugs (S7, S10).
- Using `JSESSIONID` for several apps on the same host during development (cookie collisions).
- Long app sessions + short IdP session (or vice versa) without thinking: the shorter one is what the user sees.
- Assuming back-channel logout "just works": the IdP must support sending it, the app must expose a reachable
  endpoint and map `sid`/`sub` to local sessions (Spring's `OidcSessionRegistry` does this).
- Parent-domain cookies with `Domain=.company.com`: every sub-domain (including a forgotten test server) can
  read them.

**Interview Q&A**

- *How does SSO work without the apps sharing cookies?* The IdP has its own session cookie; each app redirects
  to the IdP, which answers instantly when its cookie is present.
- *Why are `auth_time` and `sid` the same in both apps?* One authentication event, one IdP session; each app
  just received a separate ID token about it.
- *Front-channel vs back-channel logout?* Front: the browser carries the logout (iframes) - no server
  reachability needed but breaks with third-party-cookie blocking. Back: IdP calls apps directly - reliable,
  but the IdP must reach the apps and apps must map `sid` to sessions.
- *What happens to app B when the IdP session ends without back-channel?* Nothing immediately; B's session
  lives until it expires or B goes back to the IdP.
- *Why does an incognito window need a new login?* Separate cookie jar -> no `AUTHSERVER_SESSION` -> new IdP
  session.
- *Shared-cookie SSO vs OIDC?* Shared cookie: same parent domain, custom lookup service, simple but proprietary.
  OIDC: standard, cross-domain, library support, MFA centralised, more moving parts.
