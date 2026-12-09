# 03 - JWT (JSON Web Tokens)

A runnable lab that teaches JWT to a Java developer who already knows the classic
`JSESSIONID` + `HttpSession` model of a Servlet/JSP application.

```
03-jwt/
  api/        Spring Boot 3.4.1 REST API on :8083 (Spring Security, stateless, jjwt 0.12, HS256)
  web/        Angular 19 standalone SPA on :4200 (login, interceptor, refresh, token inspector, cookie mode)
  attacker/   One-file Java HTTP server on :8093 serving a CSRF attack page
  README.md   This file: concepts, how to run, test scenarios
```

Users (in memory): `alice / password` (ROLE_USER), `bob / password` (ROLE_ADMIN).

---

## 1. What a JWT is

A JWT (RFC 7519) is a compact, URL-safe string with three parts separated by dots:

```
eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzI1NiJ9 . eyJzdWIiOiJhbGljZSIsInJvbGVzIjpbIlJPTEVfVVNFUiJdLCJleHAiOjE3OTY3NDE5NDN9 . 4yi3Gb3XZTIE7cZVJFPNGDcV28IX-us4l7Gf-P2AnKo
        header (base64url JSON)                          payload (base64url JSON = the claims)                                 signature (base64url bytes)
```

| Part | Decoded example from this API | Meaning |
|------|-------------------------------|---------|
| Header | `{"typ":"JWT","alg":"HS256"}` | Which algorithm produced the signature |
| Payload | `{"iss":"auth-concepts-03-jwt","sub":"alice","jti":"f1cc...","iat":1796741923,"exp":1796742043,"token_type":"access","roles":["ROLE_USER"]}` | The claims |
| Signature | `HMAC-SHA256(secret, base64url(header) + "." + base64url(payload))` | Proof the first two parts were produced by someone holding the secret |

**base64url** is base64 with `+` -> `-`, `/` -> `_` and the `=` padding removed, so the token can sit in a
URL or HTTP header without escaping. It is an *encoding*, not encryption.

**Signed, not encrypted.** Anybody who has the token can read the payload (try the Token inspector page or
`echo <payload> | base64 -d`). The signature only guarantees *integrity* and *authenticity*: nobody can change
a byte without the server noticing. Never put secrets (passwords, SSNs, internal IDs you would not show the
user) in a JWT. (Encrypted JWTs exist - JWE - but are rare for access tokens.)

### Claims used here

| Claim | Registered? | Value here | Purpose |
|-------|-------------|------------|---------|
| `iss` | yes | `auth-concepts-03-jwt` | Who issued it. The API rejects tokens from any other issuer (`requireIssuer`). |
| `sub` | yes | `alice` | Who the token is about (the principal). |
| `iat` | yes | epoch seconds | Issued at. |
| `exp` | yes | `iat + 120` | Expiry. After this the signature is still valid but the token is rejected. |
| `jti` | yes | UUID | Unique token id. Used to track/revoke refresh tokens; would be the key of a denylist. |
| `roles` | private | `["ROLE_USER"]` | Authorities. Spring Security builds `GrantedAuthority` objects straight from this. |
| `token_type` | private | `access` / `refresh` | Stops a refresh token being used as an access token (scenario T9). |

### How verification works (what `JwtAuthenticationFilter` + `JwtService.parse` do on every request)

1. Read `Authorization: Bearer <token>` (or, in cookie mode, the `ACCESS_TOKEN` cookie).
2. Split on `.`; base64url-decode the header; **check `alg` is the one we expect** (jjwt refuses `none` and
   refuses an HMAC key being used with an RSA alg).
3. Recompute `HMAC-SHA256(secret, header + "." + payload)` and compare with the signature (constant time).
   Different -> `SignatureException` -> 401.
4. Check `exp` (and `nbf` if present) against the clock -> `ExpiredJwtException` -> 401.
5. Check `iss` and `token_type`.
6. Build an `Authentication` from `sub` + `roles` and put it in the `SecurityContext` **for this request only**.

There is no database or session lookup. That is the whole point - and the whole problem (see revocation).

### Stateless vs session - the mental model

| Your legacy app (session cookie) | This API (JWT) |
|---|---|
| Login creates an `HttpSession` on the server; the browser gets an opaque `JSESSIONID`. | Login creates *nothing* on the server; the browser gets a signed token that *contains* the user and roles. |
| Each request: container looks up the session by id (memory / DB / sticky node). | Each request: filter verifies a signature with a key. Any node with the key can do it. |
| `session.invalidate()` logs the user out instantly. | Nothing to invalidate. The token is valid until `exp` unless you add server state (denylist). |
| Role change takes effect next request (session attr updated). | Role change takes effect when a new token is issued (here: at refresh). |

`SessionCreationPolicy.STATELESS` in `SecurityConfig` tells Spring Security never to create or use an
`HttpSession`. Check DevTools > Application > Cookies: no `JSESSIONID` appears.

### Why jjwt and not Spring's `oauth2-resource-server`?

Both work. Spring's resource server (`NimbusJwtDecoder` + `.oauth2ResourceServer(o -> o.jwt())`) is what you
would use in production, especially when tokens come from an external Authorization Server (lessons 04/05).
Here the API *issues* its own tokens and we want every step visible, so the lab uses **jjwt 0.12** plus a
~60-line `OncePerRequestFilter` - the same shape as a servlet `Filter` you would write in a legacy app. You can
read exactly where the header is parsed, where the signature is checked, and where the `SecurityContext` is
populated. jjwt also has safe defaults that make good teaching points: it rejects `alg=none`, and
`Keys.hmacShaKeyFor` throws if the HS256 key is shorter than 256 bits.

---

## 2. Sequence: login, bearer calls, expiry, refresh, logout

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser (Angular :4200)
    participant A as API (:8083)
    participant S as RefreshTokenStore (server memory)

    B->>A: POST /api/auth/login {username, password}
    A->>A: AuthenticationManager checks BCrypt password
    A->>S: save(refresh jti)
    A-->>B: {accessToken (exp 2 min), refreshToken (exp 30 min)}
    Note over B: store tokens (memory or localStorage)

    B->>A: GET /api/me  Authorization: Bearer <access>
    A->>A: verify signature + exp (no DB, no session)
    A-->>B: 200 {username, roles}

    Note over B,A: ...2 minutes later the access token expires...
    B->>A: GET /api/me  Authorization: Bearer <expired access>
    A-->>B: 401 "Token expired at ..."
    B->>A: POST /api/auth/refresh {refreshToken}   (interceptor, automatic)
    A->>S: consume(jti)  (one-time use = rotation)
    A->>A: reload user roles, issue new pair
    A->>S: save(new refresh jti)
    A-->>B: {new accessToken, new refreshToken}
    B->>A: retry GET /api/me with new access token
    A-->>B: 200

    B->>A: POST /api/auth/logout {refreshToken}
    A->>S: revoke(jti)
    Note over B: browser discards tokens
    Note over A: the old ACCESS token is still valid until its exp (stateless)
```

Design choices:
- **Access token: short (2 min, `app.jwt.access-ttl`).** It cannot be revoked, so keep the damage window small.
- **Refresh token: longer (30 min), stateful.** Its `jti` is kept in `RefreshTokenStore`; refresh is one-time
  (rotation) and logout deletes it. This is the usual compromise: stateless on the hot path, state where you
  need revocation. Refresh is also where the server reloads roles from the user store.

---

## 3. Session cookie vs JWT

| Aspect | Server session + `JSESSIONID` cookie | JWT in `Authorization` header | JWT in HttpOnly cookie |
|--------|--------------------------------------|-------------------------------|------------------------|
| Where state lives | Server (HttpSession, replicated or sticky) | Client (inside the token) | Client (inside the token) |
| Per-request cost | Session lookup | HMAC/RSA verify (CPU only) | HMAC/RSA verify |
| Horizontal scaling | Needs sticky sessions or shared store | Trivial: any node with the key | Trivial |
| Logout / revocation | Instant: `invalidate()` | Not possible before `exp` without a denylist | Same as header; clearing the cookie only affects that browser |
| Role/permission changes | Immediate | At next token issue | At next token issue |
| Size on every request | ~32-byte id | 300 B - several KB (grows with claims) | Same, and cookie limit ~4 KB |
| XSS exposure | Low if cookie HttpOnly (script cannot read it, but can still act as the user while on page) | **High if in localStorage** - script can read and exfiltrate the token and use it elsewhere until `exp` | Low: script cannot read it (same caveat) |
| CSRF exposure | **Yes** - browser auto-sends cookie | **No** - browser never auto-attaches the header | **Yes** - back to cookie semantics |
| Cross-domain APIs / mobile / service-to-service | Awkward | Natural | Awkward |
| Who can read the content | Nobody (opaque) | Anyone holding it (base64) | JS cannot; anyone who intercepts it can |

Neither is "more secure" in general. JWT buys statelessness and easy cross-service use, and pays with
revocation and a larger XSS blast radius when held in JavaScript.

---

## 4. "Do I need CSRF protection with JWT?"

CSRF works because **the browser automatically attaches credentials** (cookies, HTTP Basic, client certs)
to any request to a site, even one triggered by a form on `evil.com`. The attacker never sees the credential;
they just make the browser send it.

- **JWT sent in the `Authorization` header by your JS: No CSRF protection needed.** A browser never adds
  `Authorization: Bearer` on its own. A cross-site form cannot set headers, and a cross-site `fetch` with a
  custom header triggers a CORS preflight that the API refuses. That is why `/api/transfer` works in bearer
  mode with no CSRF token (scenario T14 shows the attacker page failing with 401).
- **JWT stored in a cookie: Yes, CSRF is back.** The cookie is attached automatically, so the token is just a
  fancier session id. Scenario T11/T12: with protection off, the attacker page moves money; with Spring's
  `CsrfFilter` + `CookieCsrfTokenRepository` on, it gets 403.

How the fix works here (double-submit cookie pattern):
1. `GET /api/auth/csrf` makes Spring generate a random token and set it in a readable `XSRF-TOKEN` cookie
   (the JSON body also returns it).
2. Legit JS sends it back in the `X-XSRF-TOKEN` header.
3. `CsrfFilter` compares header vs cookie. The attacker's form cannot read the cookie of another origin nor
   set a custom header -> missing -> 403.

`SecurityConfig.cookieAuthenticatedStateChange(...)` limits the check to unsafe methods that authenticate
via the cookie (no `Authorization` header) and to when the demo toggle is on. The handler is also restricted to
the header only (Spring also accepts a `_csrf` form field by default, which a same-site page on another port
could fill in after reading the non-HttpOnly `XSRF-TOKEN` cookie - cookies are not port-isolated).

### SameSite and CORS are *not* the same as CSRF protection

- **SameSite=Lax** (set on `ACCESS_TOKEN`) stops the cookie being sent on cross-*site* POSTs. But "site" is
  scheme + registrable domain, **ports do not count**: `http://localhost:8093` is the *same site* as
  `http://localhost:8083`, so Lax does not help there (that is why the attack works from `localhost:8093`).
  From `http://127.0.0.1:8093` (a different site) the browser withholds the cookie and the attack gets 401
  even with CSRF protection off (scenario T13). Real-world equivalent: `evil.yourcompany.com` vs
  `app.yourcompany.com` are the same site. SameSite is defense in depth, not a replacement.
- **CORS** controls whether JavaScript on another origin may *read* a response or send non-simple requests.
  A plain HTML form POST is a "simple request": no preflight, it is sent anyway. Spring's `CorsFilter` happens
  to 403 any request whose `Origin` is not allowed - a useful side effect, but many apps (including legacy
  ones without CORS config) do not have it. This lab defaults to `app.cors.reject-disallowed-origins=false`
  to model that; flip it to `true` for scenario T15.

---

## 5. How to run

Prerequisites: JDK 17 (the default `java` on PATH here is JDK 8, so set `JAVA_HOME`), Node 20, Angular CLI 19.
Run each component in its own terminal. Paths assume the repo at `C:\dev\auth-concepts`.

### 5.1 API (:8083)

PowerShell:
```powershell
cd C:\dev\auth-concepts\03-jwt\api
$env:JAVA_HOME = "C:\path\to\jdk-17"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd clean package -DskipTests
java -jar target\jwt-demo-api-0.0.1-SNAPSHOT.jar
# short expiry for the expiry/refresh scenarios:
java -jar target\jwt-demo-api-0.0.1-SNAPSHOT.jar --app.jwt.access-ttl=20s
```

Git Bash:
```bash
cd /c/dev/auth-concepts/03-jwt/api
export JAVA_HOME=/c/path/to/jdk-17
export PATH="$JAVA_HOME/bin:$PATH"
./mvnw clean package -DskipTests
java -jar target/jwt-demo-api-0.0.1-SNAPSHOT.jar                       # 2 min access tokens
java -jar target/jwt-demo-api-0.0.1-SNAPSHOT.jar --app.jwt.access-ttl=20s
```

Useful startup overrides (append to `java -jar ...`):

| Option | Default | Effect |
|--------|---------|--------|
| `--app.jwt.access-ttl=20s` | `2m` | Access token lifetime |
| `--app.jwt.refresh-ttl=5m` | `30m` | Refresh token lifetime |
| `--app.csrf.cookie-mode-protection=true` | `false` | Start with CSRF protection on for cookie mode (also toggleable at runtime) |
| `--app.cookie.same-site=Strict` | `Lax` | SameSite attribute of `ACCESS_TOKEN` |
| `--app.cors.reject-disallowed-origins=true` | `false` | Spring default CORS behaviour (403 unknown origins) |
| env `JWT_SECRET=<base64 of >= 32 bytes>` | dev key in `application.properties` | Signing key |

Ready when the log shows `Started JwtDemoApplication`. Stop with Ctrl+C.

### 5.2 Angular SPA (:4200)

PowerShell or Git Bash:
```bash
cd C:\dev\auth-concepts\03-jwt\web     # bash: cd /c/dev/auth-concepts/03-jwt/web
npm install
ng serve          # or: npx ng serve
```
Open http://localhost:4200. (`ng build` produces `dist/web`.)

### 5.3 Attacker site (:8093) - only for the CSRF scenarios

Uses JDK 11+ single-file source launch, no build:
```powershell
cd C:\dev\auth-concepts\03-jwt
& "C:\path\to\jdk-17\bin\java.exe" attacker\AttackerServer.java
```
```bash
cd /c/dev/auth-concepts/03-jwt
/c/path/to/jdk-17/bin/java attacker/AttackerServer.java
```
It serves `attacker/attacker.html` on http://localhost:8093 and http://127.0.0.1:8093 (loopback only).

### 5.4 Shell helpers used by the scenarios

Git Bash (the curl examples below use these variables):
```bash
API=http://localhost:8083
login() { curl -s -X POST $API/api/auth/login -H 'Content-Type: application/json' \
            -d "{\"username\":\"$1\",\"password\":\"password\"}"; }
field() { sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"; }      # crude JSON field extractor, no jq needed
```

PowerShell 5.1 (`curl` is an alias of `Invoke-WebRequest` there, so use these helpers or `curl.exe`):
```powershell
$API = "http://localhost:8083"
function Invoke-Demo([string]$Method, [string]$Path, [string]$Token, $Body) {
  $h = @{}; if ($Token) { $h.Authorization = "Bearer $Token" }
  $json = if ($Body) { $Body | ConvertTo-Json } else { $null }
  try {
    $r = Invoke-WebRequest -UseBasicParsing -Method $Method -Uri "$API$Path" -Headers $h -Body $json -ContentType "application/json"
    "[$($r.StatusCode)] $($r.Content)"
  } catch {
    $resp = $_.Exception.Response; $msg = $_.ErrorDetails.Message
    if (-not $msg -and $resp) { $msg = (New-Object IO.StreamReader($resp.GetResponseStream())).ReadToEnd() }
    "[$([int]$resp.StatusCode)] $msg"
  }
}
function ConvertFrom-Base64Url([string]$s) {
  $s = $s.Replace('-', '+').Replace('_', '/'); switch ($s.Length % 4) { 2 { $s += '==' } 3 { $s += '=' } }
  [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($s))
}
function ConvertTo-Base64Url([string]$t) {
  [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($t)).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}
```

---

## 6. Test scenarios

Run the API with `--app.jwt.access-ttl=20s` if you want T6/T8/T16 to go quickly; with the default 2 min
everything still works, you just wait longer.

| ID | Goal | Steps | Expected | DevTools / hints |
|----|------|-------|----------|------------------|
| T1 | Login and call a protected endpoint with curl | **bash:** `R=$(login alice); echo $R; AT=$(echo $R \| field accessToken); RT=$(echo $R \| field refreshToken); curl -s $API/api/me -H "Authorization: Bearer $AT"` <br> **PS:** `$r = Invoke-RestMethod -Method Post "$API/api/auth/login" -ContentType application/json -Body '{"username":"alice","password":"password"}'; $AT=$r.accessToken; $RT=$r.refreshToken; Invoke-Demo GET /api/me $AT` | Login: `{"tokenType":"Bearer","accessToken":"eyJ...","expiresIn":120,"refreshToken":"eyJ..."}`. /api/me: 200 `{"username":"alice","roles":["ROLE_USER"],"authenticatedVia":"bearer-header",...}` | Note: no `Set-Cookie` in the login response (`curl -i`). The server remembered nothing except the refresh `jti`. |
| T2 | No token -> 401 | **bash:** `curl -i $API/api/me` <br> **PS:** `Invoke-Demo GET /api/me` | 401, header `WWW-Authenticate: Bearer`, body `reason: "No token provided ..."` | Equivalent of the legacy app redirecting to the login JSP - but an API answers 401 and the SPA decides what to do. |
| T3 | Authorization: alice on admin -> 403, bob -> 200 | **bash:** `curl -s $API/api/admin/report -H "Authorization: Bearer $AT"` then `BT=$(login bob \| field accessToken); curl -s $API/api/admin/report -H "Authorization: Bearer $BT"` <br> **PS:** `Invoke-Demo GET /api/admin/report $AT` <br> **Browser:** log in as alice > Admin report; log out; log in as bob > Admin report | alice: **403** `"Authenticated, but your roles do not allow /api/admin/report"`. bob: 200 with report rows. | 401 = "who are you?" (no/invalid token). 403 = "I know you, but no." The role came from the token's `roles` claim, not from a DB lookup. |
| T4 | Tamper with the payload (make alice an admin) -> 401 | **bash:** <br>`H=$(echo $AT\|cut -d. -f1); P=$(echo $AT\|cut -d. -f2); S=$(echo $AT\|cut -d. -f3)` <br>`PAD=$P; while [ $(( ${#PAD} % 4 )) -ne 0 ]; do PAD="$PAD="; done` <br>`echo "$PAD" \| tr '_-' '/+' \| base64 -d` (see `"roles":["ROLE_USER"]`) <br>`NEWP=$(echo "$PAD" \| tr '_-' '/+' \| base64 -d \| sed 's/ROLE_USER/ROLE_ADMIN/' \| base64 -w0 \| tr '+/' '-_' \| tr -d '=')` <br>`curl -s $API/api/admin/report -H "Authorization: Bearer $H.$NEWP.$S"` <br> **PS:** `$p = $AT.Split('.'); $forged = "$($p[0]).$(ConvertTo-Base64Url ((ConvertFrom-Base64Url $p[1]).Replace('ROLE_USER','ROLE_ADMIN'))).$($p[2])"; Invoke-Demo GET /api/admin/report $forged` | **401** `"Signature invalid: header/payload were changed or the token was signed with a different key"` | Reading the payload was trivial (no key). Changing it is useless without the key: the HMAC no longer matches. Paste `$forged` into the Token inspector's decode or `/api/public/decode` to see `verified:false`. |
| T5 | `alg=none` attack -> 401 | **bash:** `NH=$(echo -n '{"alg":"none","typ":"JWT"}' \| base64 -w0 \| tr '+/' '-_' \| tr -d '='); curl -s $API/api/admin/report -H "Authorization: Bearer $NH.$NEWP."` <br> **PS:** `$nh = ConvertTo-Base64Url '{"alg":"none","typ":"JWT"}'; $np = ConvertTo-Base64Url ((ConvertFrom-Base64Url $p[1]).Replace('ROLE_USER','ROLE_ADMIN')); Invoke-Demo GET /api/admin/report "$nh.$np."` | **401** `"Unsupported token: Unsecured JWSs (those with an 'alg' (Algorithm) header value of 'none') are disallowed..."` | Old libraries trusted the token's own `alg` header. A verifier must decide the algorithm itself. |
| T6 | Expired token -> 401, then refresh -> 200; refresh rotation | Start API with `--app.jwt.access-ttl=20s`. **bash:** `R=$(login alice); AT=$(echo $R\|field accessToken); RT=$(echo $R\|field refreshToken)`; wait 25 s; `curl -i $API/api/me -H "Authorization: Bearer $AT"`; then `R2=$(curl -s -X POST $API/api/auth/refresh -H 'Content-Type: application/json' -d "{\"refreshToken\":\"$RT\"}"); AT2=$(echo $R2\|field accessToken); curl -s $API/api/me -H "Authorization: Bearer $AT2"`; finally replay the OLD refresh token: same refresh command with `$RT` again. <br> **PS:** `Start-Sleep 25; Invoke-Demo GET /api/me $AT; $r2 = Invoke-RestMethod -Method Post "$API/api/auth/refresh" -ContentType application/json -Body (@{refreshToken=$RT}\|ConvertTo-Json); Invoke-Demo GET /api/me $r2.accessToken; Invoke-Demo POST /api/auth/refresh $null @{refreshToken=$RT}` | Expired: **401** `WWW-Authenticate: Bearer error="invalid_token"`, `"Token expired at 2026-..."`. Refresh: 200 new pair; /api/me 200. Replaying the old refresh token: **401** `"Refresh token revoked or already used (rotation)"`. | Rotation means a stolen refresh token can be used at most once, and the legitimate client then fails loudly (real systems revoke the whole token family on reuse). |
| T7 | Decode a token safely | **bash:** `curl -s "$API/api/public/decode?token=$AT"` <br> **PS:** `Invoke-RestMethod "$API/api/public/decode?token=$AT" \| ConvertTo-Json -Depth 5` <br> **Browser:** Token inspector page | JSON with `header`, `payload`, `expiresAt`, `secondsUntilExpiry`, `verified: true/false` and a reason. | Do **not** paste real (production) tokens into jwt.io or any third-party site: a live token is a credential. Decoding needs no key - use this local endpoint, the inspector page, or `base64 -d`. |
| T8 | Logout does not kill the access token (stateless revocation problem) | **bash:** `R=$(login alice); AT=$(echo $R\|field accessToken); RT=$(echo $R\|field refreshToken); curl -s -X POST $API/api/auth/logout -H 'Content-Type: application/json' -d "{\"refreshToken\":\"$RT\"}"; curl -s $API/api/me -H "Authorization: Bearer $AT"`; then try refreshing with `$RT`. <br> **Browser:** log in, click Logout (top right), open Token inspector, click "Call /api/me with this discarded token". | After logout `/api/me` with the old access token still returns **200**. Refresh with the logged-out refresh token: **401**. After `exp` the old access token finally gets 401. | Fixes: short access TTL (done), a denylist of `jti` checked by the filter (adds a lookup - partially giving up statelessness), or "token version" per user in the DB. |
| T9 | Refresh token cannot be used as access token | `curl -s $API/api/me -H "Authorization: Bearer $RT"` / `Invoke-Demo GET /api/me $RT` | **401** `"Unsupported token: Expected token_type=access but got refresh"` | Same key signs both; the `token_type` claim keeps them apart. Without it a long-lived refresh token would be a long-lived access token. |
| T10 | Browser login, interceptor, storage tradeoff | Open http://localhost:4200, log in as alice with **Memory**. Profile loads. Press F5. Log in again with **localStorage**, press F5. | Memory: after F5 you are logged out (token lived in a JS variable). localStorage: still logged in after F5. | DevTools > Network > `me` > Request Headers: `Authorization: Bearer eyJ...`. DevTools > Application > Local Storage > `http://localhost:4200`: the tokens are in plain sight in localStorage mode - and so they are for any injected script (XSS). No cookies for localhost:8083 are created in this mode. |
| T11 | Cookie-mode CSRF in the browser | Start the attacker server. In the SPA open **Cookie mode (CSRF)**. Make sure protection shows DISABLED. Click **1. Login (cookie)** (alice). Open http://localhost:8093 in a new tab, click "Claim my prize". Back in the SPA click **Enable**. Login (cookie) again if >2 min passed, then click the attacker button again. | Protection OFF: the attacker tab shows `{"status":"TRANSFERRED","from":"alice","to":"mallory","amount":9999,"authenticatedVia":"cookie"}`. Protection ON: **403** `"CSRF check failed: ..."`. In the SPA, **4a** (no header) gets 403 and **3** then **4b** (with header) gets 200. | DevTools on the attacker tab > Network > `transfer` (POST, document): Request Headers include `Cookie: ACCESS_TOKEN=...` (sent by the browser, not the page) and `Origin: http://localhost:8093`. Application > Cookies > `http://localhost:8083`: `ACCESS_TOKEN` is HttpOnly, `XSRF-TOKEN` is not. |
| T12 | Cookie-mode CSRF with curl (no browser needed) | **bash:** <br>`J=/tmp/jar.txt; curl -s -c $J -X POST $API/api/auth/login-cookie -H 'Content-Type: application/json' -d '{"username":"alice","password":"password"}'` <br>`curl -s -X POST "$API/api/public/demo/csrf?enabled=false"` <br>`curl -s -b $J -X POST $API/api/transfer -H 'Origin: http://localhost:8093' -d 'to=mallory&amount=9999'` (the forged form) <br>`curl -s -X POST "$API/api/public/demo/csrf?enabled=true"` <br>repeat the forged POST <br>`TOK=$(curl -s -b $J -c $J $API/api/auth/csrf \| field token)` <br>`curl -s -b $J -X POST $API/api/transfer -H "X-XSRF-TOKEN: $TOK" -H 'Content-Type: application/json' -d '{"to":"bob","amount":5}'` <br>`curl -s -X POST "$API/api/public/demo/csrf?enabled=false"` (reset) | OFF: 200 `TRANSFERRED ... "to":"mallory"`. ON without header: **403** `"CSRF check failed: Could not verify the provided CSRF token because no token was found..."`. ON with header: 200. | `cat /tmp/jar.txt` shows both cookies. The forged request is exactly what a browser sends for an HTML form: cookie + url-encoded body, no custom headers. |
| T13 | SameSite=Lax as defense in depth | Protection **DISABLED**, logged in via cookie (T11). Open **http://127.0.0.1:8093** (not localhost) and click the button. | **401** "No token provided": the browser did not send `ACCESS_TOKEN` because 127.0.0.1 is a different *site* from localhost. From `http://localhost:8093` it worked because ports do not make a different site. | Network > `transfer` > Request Headers: no `Cookie` header. In Chrome, the Cookies tab of that request shows the cookie as filtered out (SameSite). |
| T14 | Bearer mode is immune to CSRF | Log out of cookie mode (button "Logout (clear cookie)"), log in normally (Login page). Open http://localhost:8093 and click the button. | **401**: nothing the attacker page can do makes the browser attach `Authorization: Bearer`. | This is the answer to section 4 in one click. |
| T15 | (Optional) Spring's default CORS rejection | Restart API with `--app.cors.reject-disallowed-origins=true`, repeat T12's forged POST with CSRF OFF. | 403 `Invalid CORS request` before any authentication happens. | Works because browsers send `Origin` on cross-origin POSTs. A valid extra check (OWASP "verify origin"), but don't confuse it with the CSRF token defense. |
| T16 | Automatic refresh in the SPA | API with `--app.jwt.access-ttl=20s`. Log in, open Token inspector, wait for the countdown to hit EXPIRED, then go to Profile. | Profile loads normally. | Network shows: `me` 401 -> `refresh` 200 -> `me` 200. The inspector shows a new `jti`/`exp`. After Logout the refresh token is revoked server-side, so the same flow ends on the login page with "session ended". |

---

## 7. Common mistakes and interview Q&A

**Q: Is a JWT encrypted?** No. A JWS is base64url-encoded and signed. Anyone can read the claims. Don't put
secrets or sensitive PII in it. Use HTTPS so it cannot be sniffed in transit.

**Q: What is the `alg=none` attack?** Some early libraries read `alg` from the token's own header. An
attacker set `"alg":"none"`, dropped the signature, and the token was accepted. Related: *algorithm confusion*
- if a server verifies RS256 tokens with "the public key" but lets the token choose HS256, an attacker HMACs
with the (public) key. Fix: the server pins the algorithm and key type. jjwt 0.12 rejects both by default (T5).

**Q: How strong must an HS256 secret be?** At least 256 random bits (32 bytes), from a CSPRNG, kept out of
source control (env var / vault). Short or dictionary secrets can be brute-forced offline from a single token
with hashcat - the attacker then mints any token. jjwt refuses keys < 256 bits. HS256 also means every service
that verifies can also *sign*; with many services prefer RS256/ES256 (private key signs, public key verifies,
published via JWKS - lesson 04/05).

**Q: Why short expiry?** You cannot revoke a stateless token. `exp` *is* your revocation mechanism. Typical:
access 5-15 min, refresh hours-days with rotation and server-side tracking. A 24h access token means a leaked
token is usable for 24h after logout or a password change.

**Q: localStorage or memory or cookie?**
- *localStorage*: survives reload, but any XSS reads it and ships it to the attacker, who then uses it from
  anywhere until `exp`.
- *Memory*: XSS can still call your API while the page is open, but cannot easily steal a reusable token;
  lost on reload (re-obtain via a refresh token kept in an HttpOnly cookie, or silent re-auth).
- *HttpOnly cookie*: not readable by JS, but brings back CSRF (needs SameSite + CSRF token) and is tied to
  one domain.
- A common production pattern: access token in memory, refresh token in an HttpOnly, `Secure`,
  `SameSite=Strict` cookie scoped to the refresh endpoint path; or a Backend-for-Frontend that keeps tokens on
  the server and gives the browser a plain session cookie (lesson 06).

**Q: Can I log a user out / ban a user immediately?** Not with pure stateless JWT. Options: short TTL;
a `jti` denylist (Redis) checked in the filter; a per-user "token version"/"not-before" timestamp in the DB
checked on each request. All of these re-introduce a lookup - you are trading back toward sessions.

**Q: Where do roles come from, and when do changes apply?** From the `roles` claim at issue time. If bob is
demoted, his current access token still says ADMIN until it expires. This API re-reads the user at refresh.

**Q: Why not just use the JWT as a session replacement for a classic server-rendered app?** You'd get
the worst of both: still cookies (CSRF), bigger cookies, and no logout. Server sessions are a fine choice for a
single server-rendered app. JWT shines for APIs called by SPAs/mobile/other services and for federation.

**Q: Difference between 401 and 403?** 401 Unauthorized = not authenticated (no/invalid/expired token),
with `WWW-Authenticate`. 403 Forbidden = authenticated but not allowed (role) - or CSRF failure.

**Q: Access token vs refresh token vs ID token?** Access token: presented to APIs. Refresh token: presented
only to the auth server to get new access tokens. ID token (OpenID Connect, lesson 05): tells the *client* who
logged in; never send it to APIs as a credential.

**Other mistakes to watch for**
- Not validating `exp`/`iss`/`aud`, or using `parse` methods that skip signature checks (e.g. decoding without verifying).
- Logging full tokens (they are credentials) - log the `jti` instead.
- Putting tokens in URLs (`?token=`) where they end up in proxy logs and browser history. (The `/api/public/decode`
  endpoint does exactly that and is for local learning only.)
- Accepting a refresh token as an access token (T9), or never rotating refresh tokens.
- Huge payloads: every claim is sent on every request.
- Clock skew between servers: allow a small leeway (`clockSkewSeconds`) if issuer and verifier are different machines.

---

## 8. Code map

| File | What to read it for |
|------|---------------------|
| `api/src/main/java/com/example/jwtdemo/security/JwtService.java` | Creating and verifying tokens with jjwt (claims, key, alg, exceptions) |
| `api/.../security/JwtAuthenticationFilter.java` | Header vs cookie extraction, building the `Authentication` per request |
| `api/.../config/SecurityConfig.java` | Stateless config, URL rules, CSRF only for cookie auth, CORS, users |
| `api/.../security/JsonSecurityHandlers.java` | JSON 401 (entry point) and 403 (access denied / CSRF) responses |
| `api/.../security/RefreshTokenStore.java` | The only server-side state: active refresh token ids |
| `api/.../web/AuthController.java` | login, refresh (rotation), logout, login-cookie, csrf token |
| `api/.../web/ApiController.java` | `/api/me`, `/api/admin/report`, `/api/transfer` (JSON and form) |
| `api/.../web/PublicController.java` | `/api/public/decode`, CSRF demo toggle |
| `web/src/app/auth/auth.interceptor.ts` | Adds `Bearer`, 401 -> refresh -> retry |
| `web/src/app/auth/token-storage.service.ts` | Memory vs localStorage |
| `web/src/app/pages/inspector.component.ts` | Client-side decode, exp countdown, reuse of a logged-out token |
| `web/src/app/pages/cookie-mode.component.ts` | Cookie transport, CSRF token fetch and header |
| `attacker/attacker.html` | The forged form |

### API reference

| Method | Path | Auth | Notes |
|--------|------|------|-------|
| POST | `/api/auth/login` | none | `{username,password}` -> `{tokenType, accessToken, expiresIn, refreshToken}` |
| POST | `/api/auth/refresh` | none | `{refreshToken}` -> new pair; old refresh token is consumed |
| POST | `/api/auth/logout` | none | `{refreshToken}` -> revokes it |
| POST | `/api/auth/login-cookie` | none | Sets `ACCESS_TOKEN` HttpOnly cookie |
| POST | `/api/auth/logout-cookie` | none | Clears the cookie |
| GET | `/api/auth/csrf` | none | Sets `XSRF-TOKEN` cookie, returns `{headerName, token}` |
| GET | `/api/me` | any user | Who am I, and via header or cookie |
| GET | `/api/admin/report` | ROLE_ADMIN | 403 for alice |
| POST | `/api/transfer` | any user | JSON `{to, amount}` or form `to=..&amount=..` |
| GET | `/api/public/decode?token=` | none | Learning helper: decode + verify |
| GET/POST | `/api/public/demo/csrf[?enabled=true\|false]` | none | Read / toggle cookie-mode CSRF protection (demo only - would never exist in a real app) |
