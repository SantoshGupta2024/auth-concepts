# Auth Concepts: Session Cookie, CSRF, JWT, OAuth 2.0, OpenID Connect, SSO

Six small projects that run locally. Each one teaches one concept, and you can test every scenario yourself.
Start here: this page explains **how the concepts relate**. Each project's own README explains the
details and contains its **Test Scenarios** table.

| # | Folder | Concept | Tech | URL(s) |
|---|--------|---------|------|--------|
| 1 | [01-session-cookie](01-session-cookie/README.md) | Server-side session + `JSESSIONID` cookie | Servlet + JSP (embedded Tomcat) | http://localhost:8081 |
| 2 | [02-csrf](02-csrf/README.md) | Why a session cookie needs a CSRF token | Servlet + JSP + attacker site | bank http://localhost:8082, attacker http://127.0.0.1:8092 |
| 3 | [03-jwt](03-jwt/README.md) | Stateless JWT, header vs cookie | Spring Boot API + Angular | API http://localhost:8083, UI http://localhost:4200 |
| 4 | [04-oauth2](04-oauth2/README.md) | Delegated authorization (auth code + PKCE, client credentials) | Spring Boot + Spring Authorization Server | auth server http://localhost:9000, API :8084, client :8085 |
| 5 | [05-openid-connect](05-openid-connect/README.md) | Login/identity on top of OAuth 2.0 (ID token) | Spring Boot (Spring MVC) | http://localhost:8086 (uses auth server :9000) |
| 6 | [06-sso](06-sso/README.md) | One login, many apps | Spring Boot, 2 apps | app A :8087, app B :8088 (uses auth server :9000) |

Test users everywhere: **alice / password**, **bob / password**.
JDK: **17** (`C:\path\to\jdk-17`). The default `java` on PATH is JDK 8, so set `JAVA_HOME` as each README shows.

---

## 1. Two questions behind everything

Every concept answers one of two questions:

| Question | Name | Answered by |
|----------|------|-------------|
| **Who are you?** | Authentication (AuthN) | Login form + session, JWT, OpenID Connect, SSO |
| **What are you allowed to do?** | Authorization (AuthZ) | Roles in a session, claims/scopes in a JWT, OAuth 2.0 |

A third question sits on top of both:

| Question | Answered by |
|----------|-------------|
| **Did the user really intend to make this request, or did another website trigger it?** | CSRF token / Origin check / SameSite |

---

## 2. Each concept in one line

| Concept | Category | One-line meaning | Analogy |
|---------|----------|------------------|---------|
| **Session cookie** | A *mechanism* to stay logged in | Server stores your state; browser keeps only a random ID (`JSESSIONID`) and **sends it automatically** on every request | Cloakroom ticket: the coat (data) stays at the counter, you hold a number |
| **CSRF token** | A *defence* | A secret value only *our own pages* know, sent with every state-changing request, proving the request came from our page | A signature on the cheque, not just a stolen chequebook |
| **JWT** | A *token format* | A signed, self-contained JSON "pass" (`header.payload.signature`). The server verifies the signature instead of looking up a session | A stamped visitor badge: the guard checks the stamp, not a list |
| **OAuth 2.0** | A *protocol for authorization/delegation* | Lets an app get **limited access** to an API **on your behalf** without seeing your password (access token + scopes) | Hotel key card: opens only your room and the gym, expires at checkout |
| **OpenID Connect (OIDC)** | A *protocol for authentication* | A thin layer on OAuth 2.0 that adds an **ID token** (a JWT that says *who* logged in) plus `/userinfo` | The key card also comes with a printed ID slip saying who you are |
| **SSO** | An *outcome/pattern* | Log in once at a central Identity Provider, then get into many apps without logging in again | One company badge opens every building |

Key distinctions:
- **JWT is a format, OAuth is a protocol.** OAuth access tokens are *often* JWTs but don't have to be. A JWT can also be used without OAuth (project 03).
- **OAuth is not login.** It answers "may this app call this API?". OIDC adds "who is the user?".
- **SSO is a result, not a protocol.** You get it with OIDC, SAML, or a custom shared-session service (a common pattern in older enterprise apps).

---

## 3. How they fit together

```mermaid
flowchart LR
    subgraph Browser
      C1[Session cookie<br/>JSESSIONID]
      T1[JWT in memory /<br/>Authorization header]
    end
    subgraph IdP["Identity Provider (auth server :9000)"]
      L[Login page]
      S[IdP session cookie<br/>= SSO]
    end
    App[Web app<br/>Servlet/JSP or Spring MVC]
    API[REST API / Resource server]

    Browser -- "1. login form → server creates session" --> App
    App -- "Set-Cookie: JSESSIONID" --> C1
    C1 -- "sent automatically on every request<br/>(so CSRF protection is needed)" --> App
    App -- "2. OIDC: redirect to log in" --> IdP
    IdP -- "ID token (who) + access token (what)" --> App
    S -. "3. second app redirects here,<br/>user already logged in = SSO" .-> IdP
    App -- "4. OAuth: Bearer access token (JWT)" --> API
    T1 -- "Authorization: Bearer ... (never sent automatically,<br/>so no CSRF risk)" --> API
```

A typical modern login uses all of them:
1. You open **App A**. It has no session, so it redirects you to the **Identity Provider** (**OIDC**).
2. You log in at the IdP. The IdP sets **its own session cookie** (this is what makes **SSO** work later).
3. The IdP sends App A an **ID token** (a **JWT** saying who you are) and an **access token** (an **OAuth** token, often a JWT, saying what App A may call).
4. App A creates **its own session** and sets a **session cookie** for the browser. Its forms now need **CSRF tokens**, because cookies are sent automatically.
5. App A calls an API with the **access token** in the `Authorization` header. The API checks the signature and scopes.
6. You open **App B**. It redirects to the IdP, and the IdP session cookie is still valid, so you're logged in **without a password** (**SSO**).

---

## 4. "If there's a session cookie, why do we need a CSRF token?"

Because **the browser attaches cookies automatically to every request sent to a site, even when another website triggered the request.**

```mermaid
sequenceDiagram
    participant U as User's browser
    participant B as bank (localhost:8082)
    participant E as evil site (127.0.0.1:8092)
    U->>B: POST /login (alice/password)
    B-->>U: Set-Cookie: JSESSIONID=abc
    Note over U: user opens evil site in another tab
    U->>E: GET /
    E-->>U: page with hidden form + auto-submit
    U->>B: POST /transfer to=mallory&amount=1000<br/>Cookie: JSESSIONID=abc  (attached automatically!)
    B-->>U: 200 "Transferred"  ← server can't tell the difference
```

- The **session cookie** proves *which browser* is calling. It doesn't prove *that the user meant to* send this request.
- A **CSRF token** is a random value placed inside our own pages. The evil site **can send** a request to our server but **can't read** our pages (same-origin policy), so it can't know the token. If the token is missing or wrong, the request is rejected.

| Defence | How it works | Limitation |
|---------|--------------|------------|
| **Synchronizer token** (classic servlet filter) | Token in the session + hidden field in the form; the filter compares them | Every form and AJAX call must include it |
| **Origin / Referer check** (cheap first hardening step) | Reject a non-GET request whose `Origin` isn't our host | Some requests carry no header |
| **SameSite cookie** (`Lax` / `Strict`) | The browser won't send the cookie on cross-*site* POSTs | Cross-*site* ≠ cross-*origin*: `localhost:8082` and `localhost:8092` are the **same site**. `Lax` still allows top-level GET navigation. Needs a modern browser |
| **Token in an `Authorization` header** (JWT, project 03) | Browsers never add this header automatically | Not usable for classic HTML form posts; storing the token in JS exposes it to XSS |

**Rule of thumb:** if the browser sends your credential automatically (a cookie, including a JWT kept *in a cookie*, or HTTP Basic auth), you need CSRF protection. If JS must attach it explicitly (an `Authorization: Bearer` header), you don't.

Try it: **project 02**, scenarios for modes NONE → SAMESITE_LAX → SYNCHRONIZER_TOKEN → ORIGIN_CHECK.

---

## 5. Comparison tables

### Session cookie vs JWT

| | Session cookie | JWT (Bearer header) |
|--|----------------|---------------------|
| Where the state lives | Server (HttpSession) | In the token itself |
| What the browser holds | A random ID | Signed JSON (readable by anyone, so never put secrets in it) |
| Logout / revoke | Easy: `session.invalidate()` | Hard: valid until `exp` unless you keep a denylist |
| Scaling across servers | Needs sticky sessions or a shared store (Redis) | Stateless, so any server can verify it |
| Sent automatically? | Yes, so **CSRF is a risk** | No, so **no CSRF risk** |
| XSS exposure | Low if `HttpOnly` | High if stored in `localStorage` |
| Typical use | Server-rendered apps (JSP, Spring MVC) | SPAs (Angular), mobile apps, service-to-service |

### OAuth 2.0 vs OpenID Connect vs SAML

| | OAuth 2.0 | OpenID Connect | SAML 2.0 |
|--|-----------|----------------|----------|
| Purpose | Authorization / delegation | Authentication (login) | Authentication (login), enterprise SSO |
| Main artifact | Access token (+ refresh) | **ID token** (JWT) + access token | XML assertion |
| Format | Any (often JWT) | JWT | Signed XML |
| Typical client | Apps calling APIs | Web/SPA/mobile login | Enterprise web apps |
| Gives SSO? | Not by itself | Yes, via the IdP session | Yes |

### Who reads which token (OIDC)

| Token | Audience | Read by | Never… |
|-------|----------|---------|--------|
| ID token | The client app | Client, to learn who logged in | …send it to an API as authorization |
| Access token | The API (resource server) | API, to check scopes | …have the client parse it to identify the user |
| Refresh token | The auth server | Auth server only | …send it to an API |

---

## 6. How a typical legacy enterprise app maps to these concepts

Many older Java EE apps (Servlet/JSP on WebSphere, JBoss or WebLogic) look like this:

| Concept | In a typical legacy Java EE app |
|---------|---------------------------------|
| Session cookie | `JSESSIONID` from the app server; the logged-in user object stored in `HttpSession` |
| CSRF | A hand-written servlet filter with a synchronizer token, often covering only some actions; an Origin/Referer check is a cheap first hardening step |
| SSO | Often a **custom shared session**: one cookie on a shared parent domain plus a session-lookup web service that every app (Java, .NET, ...) calls. It works like project 06's IdP session, but it's proprietary instead of OIDC |
| OAuth | OAuth 1.0a for older partner integrations |
| SAML | SAML SSO for enterprise customers |
| JWT | Often not used in the core app |

---

## 7. Suggested learning order

1. **01-session-cookie**: understand what the browser stores and sends automatically.
2. **02-csrf**: see the attack succeed, then block it four different ways.
3. **03-jwt**: remove the server session; see why CSRF disappears with headers and returns with cookies.
4. **04-oauth2**: an app calls an API on your behalf with scopes; watch the redirects in DevTools (turn on *Preserve log*).
5. **05-openid-connect**: add identity: ID token vs access token.
6. **06-sso**: two apps, one login; compare with the custom shared-session approach.

### DevTools habits for every scenario
- **Application → Cookies**: name, value, `HttpOnly`, `Secure`, `SameSite`, domain/path.
- **Network**: tick **Preserve log**, click a request, and compare **Request Headers** (`Cookie`, `Origin`, `Authorization`) with **Response Headers** (`Set-Cookie`, `Location` on 302s).
- Use an **Incognito window** to get a clean set of cookies, for example a fresh SSO session.

## 8. Ports at a glance

| Port | App |
|------|-----|
| 8081 | 01 session-cookie |
| 8082 / 8092 | 02 bank / attacker (open the attacker as `127.0.0.1`, not `localhost`) |
| 8083 / 4200 / 8093 | 03 JWT API / Angular / attacker page for the JWT-in-cookie CSRF demo (open as `localhost:8093`; `127.0.0.1:8093` shows SameSite blocking) |
| 9000 | Auth server (used by 04, 05, 06) |
| 8084 / 8085 | 04 resource server / OAuth client |
| 8086 | 05 OIDC client |
| 8087 / 8088 | 06 SSO app A / app B |

All apps run on `localhost`, and browsers scope cookies by **host, not port**. So every Spring app here uses its **own session-cookie name**; otherwise they would overwrite each other's `JSESSIONID`. The project READMEs explain this.
