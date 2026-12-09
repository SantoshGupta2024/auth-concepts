# 02 - CSRF (Cross-Site Request Forgery) with a session-cookie bank

Two web apps in one process (plain Jakarta Servlet + JSP on embedded Tomcat, no Spring):

| App | URL | Role |
|---|---|---|
| **Demo Bank** | **http://localhost:8082** | Victim. Session-cookie login (alice/password), balance, transfer + change-email forms, one bad state-changing GET, a runtime-switchable **defence mode** and a **request log** |
| **Attacker site** | **http://127.0.0.1:8092** | Evil page on a *different site*: auto-submitting forms, `<img>` GET, link GET, `fetch()` |
| (same attacker) | http://localhost:8092 | Same pages, but *same-site* with the bank (only the port differs) |

---

## The question: "If there is a session cookie, why do we need a CSRF token?"

Because **the browser attaches the session cookie automatically to every request sent to the bank's site,
no matter which page triggered it** - including a hidden form on `evil.example` that auto-submits to
`bank.example/transfer`.

* The **cookie** proves *which browser* is calling (alice's browser, logged in).
* It does **not** prove *that alice intended this request*, or that it came from the bank's own page.

A **CSRF token** fills that gap. The bank puts a random value into its own pages (hidden field) and remembers it in
the session. A request is accepted only if it carries the same value. The attacker's page can make alice's browser
*send* requests to the bank, but the same-origin policy stops it from *reading* the bank's pages, so it can never learn
the token. Cookie = "who"; token = "really from our own page".

You will see exactly this in the request log: in `SYNCHRONIZER_TOKEN` mode the forged request arrives **with**
alice's cookie (`Session cookie arrived? = yes (alice)`) and is still rejected with 403.

---

## 1. Concepts

### 1.1 The attack

```mermaid
sequenceDiagram
    participant U as Alice's browser
    participant BK as Bank http://localhost:8082
    participant EV as Attacker http://127.0.0.1:8092

    U->>BK: POST /login alice/password
    BK-->>U: Set-Cookie: JSESSIONID=S1#59; Path=/#59; HttpOnly
    Note over U: Later, in another tab...
    U->>EV: GET /transfer-post.html
    EV-->>U: HTML: hidden form action=http://localhost:8082/transfer (to=mallory, amount=100) + auto-submit script
    U->>BK: POST /transfer to=mallory&amount=100<br/>Cookie: JSESSIONID=S1 (attached by the browser!)<br/>Origin: http://127.0.0.1:8092
    BK-->>U: 302 / (money moved: request looked like alice's)
```

### 1.2 The synchronizer-token defence

```mermaid
sequenceDiagram
    participant U as Alice's browser
    participant BK as Bank
    participant EV as Attacker

    U->>BK: GET /  Cookie: JSESSIONID=S1
    BK-->>U: page with hidden field _csrf=T1 (T1 stored in session S1)
    U->>BK: POST /transfer _csrf=T1  Cookie: JSESSIONID=S1
    BK-->>U: CsrfFilter: T1 == session token -> OK
    U->>EV: open evil page
    EV-->>U: forged form (cannot read T1, so no or wrong _csrf)
    U->>BK: POST /transfer _csrf=guess  Cookie: JSESSIONID=S1
    BK-->>U: 403 Forbidden (cookie was valid, token was not)
```

### 1.3 Origin vs site (why we use localhost **and** 127.0.0.1)

| Term | Made of | Example |
|---|---|---|
| **Origin** | scheme + host + port | `http://localhost:8082` |
| **Site** | scheme + registrable domain (eTLD+1); **port ignored**; for `localhost`/IPs the host itself | `http://localhost` |

| From page | To bank `http://localhost:8082` | Same origin? | Same site? |
|---|---|---|---|
| `http://localhost:8082` | | yes | yes |
| `http://localhost:8092` | | **no** (port) | **yes** -> SameSite cookies are sent |
| `http://127.0.0.1:8092` | | no | **no** -> genuine cross-site |

* The **same-origin policy** (who may *read* responses, CORS) works on origins.
* **SameSite cookies** work on sites. So `SameSite=Lax/Strict` does **not** protect you from a sibling app on another
  port or another subdomain of the same registrable domain (`evil.bank.example` vs `www.bank.example`).

### 1.4 SameSite values

| Value | Cookie sent on cross-site... | Notes |
|---|---|---|
| `Strict` | never | Even clicking a link from email/Google arrives "logged out" |
| `Lax` | only top-level **GET** navigations (clicking a link, `window.location`) | Blocks forms POSTed from another site, `<img>`, `fetch`, iframes. That is why a state-changing GET is still exploitable |
| `None` | always | **Must** be combined with `Secure`, otherwise browsers reject the cookie |
| (absent) | browser-dependent | **Chrome/Edge treat it as Lax** ("Lax by default") with a temporary exception: a cookie younger than **2 minutes** is still sent on a cross-site top-level POST ("Lax+POST"). Firefox and Safari have not shipped Lax-by-default, so they send it. Legacy apps (no SameSite) therefore get partial protection in Chrome only |

Also: sub-resource requests (`<img>`, `fetch`) from 127.0.0.1 to localhost are *third-party* requests. Even with
`SameSite=None`, a browser that blocks third-party cookies (Chrome Incognito, Safari, Firefox Total Cookie Protection)
will not send the cookie. **Use a normal Chrome/Edge window** and trust the bank's request log column
"Session cookie arrived?".

### 1.5 Defence modes in this lab (Settings page)

| Mode | Session cookie | Token check | Origin check |
|---|---|---|---|
| `NONE` | no SameSite (*) | - | - |
| `SAMESITE_LAX` | `SameSite=Lax` | - | - |
| `SAMESITE_NONE` | `SameSite=None` **without** Secure | - | - |
| `SAMESITE_NONE_SECURE` (extra) | `SameSite=None; Secure` | - | - |
| `SYNCHRONIZER_TOKEN` | no SameSite (*) | yes | - |
| `ORIGIN_CHECK` | no SameSite (*) | - | yes |
| `TOKEN_AND_ORIGIN` | no SameSite (*) | yes | yes |

(*) The **baseline** checkbox on the Settings page switches these to `SameSite=None; Secure`. Tick it in Chrome/Edge so the
cookie is always sent cross-site and you see the token / Origin check do the blocking, rather than Chrome's
Lax-by-default. Chrome and Edge accept `Secure` cookies on `http://localhost` because localhost counts as a secure context.

Changing the mode rotates your session id (`changeSessionId()`), so the browser immediately gets a new `Set-Cookie`
with the new attributes. Defence code: `CsrfFilter`, `CsrfTokens`, `OriginCheck`.

* Token: 32 bytes from `SecureRandom`, Base64url, stored in the session at login, rendered as hidden `_csrf`
  field (or accepted from an `X-CSRF-Token` header), compared with `MessageDigest.isEqual` (constant time).
* Origin check: for non-GET requests, `Origin` must equal `scheme://Host`; if there is no `Origin`, the `Referer`'s
  origin is used; `Origin: null` is rejected; if **both** headers are missing the request is allowed (a deliberate,
  common trade-off - some proxies/privacy tools strip them).
* Both checks skip GET/HEAD/OPTIONS. `/login` and `/settings` are exempt (see Q&A about login CSRF).

---

## 2. How to run

**PowerShell**
```powershell
cd C:\dev\auth-concepts\02-csrf
$env:JAVA_HOME = "C:\path\to\jdk-17"
.\mvnw.cmd -q compile exec:java
```

**Git Bash**
```bash
cd /c/dev/auth-concepts/02-csrf
export JAVA_HOME="/c/path/to/jdk-17"
./mvnw -q compile exec:java
```

Both servers start (8082 bank, 8092 attacker). Stop with `Ctrl+C`. Run from the project folder.

Optional startup flags: `-Dmode=SYNCHRONIZER_TOKEN` (initial mode), `-Dbaseline=none-secure` (tick the baseline box).
In PowerShell quote them: `.\mvnw.cmd -q compile exec:java "-Dmode=ORIGIN_CHECK"`.

curl notes: PowerShell 5.1 needs `curl.exe` (plain `curl` is `Invoke-WebRequest`). In Git Bash run
`export MSYS_NO_PATHCONV=1` first. curl ignores SameSite completely - it always sends the cookie jar - so curl
simulates **the worst case: a browser that did send the cookie**. We add the `Origin` header ourselves to play the
attacker.

---

## 3. Test scenarios

Setup for every browser scenario: tab 1 = bank `http://localhost:8082` (logged in as alice), tab 2 = attacker
`http://127.0.0.1:8092`. Keep DevTools open on the attacker tab with **Network > Preserve log**.
After each attack, reload the bank's **Settings / attack log** page. "Reset balances" there between runs.

What to look at in DevTools:
* **Application > Cookies > http://localhost:8082**: JSESSIONID, columns SameSite / Secure / HttpOnly.
* **Network > the request to localhost:8082 > Headers**: does `Cookie: JSESSIONID=...` appear in the request headers?
  `Origin` and `Referer`? In Chrome the **Cookies** tab of a request also lists cookies that were *filtered out* and why
  (e.g. "SameSite=Lax ... cross-site").

| ID | Goal | Mode (Settings) | Steps | Expected result | DevTools / log |
|---|---|---|---|---|---|
| C1 | See the session cookie | NONE, baseline off | Log in as alice | Balance 1000 | Response `Set-Cookie: JSESSIONID=...; Path=/; HttpOnly` (no SameSite) |
| C2 | Classic CSRF POST works | NONE, **baseline on** (or Firefox) | Attacker: "Auto-submitting hidden form" (transfer) | Address bar lands on the bank, alice 900, mallory 100 | Log: `POST /transfer`, Origin `http://127.0.0.1:8092`, cookie `yes (alice)`, **EXECUTED** (red) |
| C3 | Chrome's Lax-by-default on a legacy cookie | NONE, baseline **off**, Chrome/Edge | Log out, log in, run C2 within 2 minutes; then wait > 2 minutes and run it again | 1st run: money moves (Lax+POST exception). 2nd run: bank login page, no money moved | Log: cookie `NO`, "BLOCKED: no logged-in session". Request Cookies tab shows JSESSIONID filtered |
| C4 | Account takeover step | NONE, baseline on | Attacker: change-email page | alice's email becomes `mallory@evil.example` (next step for a real attacker: "forgot password") | Log: EXECUTED change-email |
| C5 | `<img>` GET attack | NONE, baseline on | Attacker: "<img src> GET" | Broken image; alice -25 | Network: `transfer-get` request with Cookie (type "img"). Fails if your browser blocks third-party cookies |
| C6 | `fetch()` simple vs preflighted | NONE, baseline on | Attacker: fetch page, run A, then B | A: JS gets `TypeError: Failed to fetch` **but alice -10** (request was sent; only reading the response was blocked). B: only an OPTIONS preflight reaches the bank; no money moves | Console: CORS error for both. Network: A = one POST; B = OPTIONS only. Log: A = EXECUTED, B = "CORS preflight only" |
| C7 | Attacker cannot read the token | any | Attacker: fetch page, run C | `TypeError`: the page cannot read the bank's HTML, so it cannot extract `_csrf` | Console: CORS error |
| C8 | SameSite=Lax stops cross-site POST | SAMESITE_LAX | Run C2, C5, C6-A | All three fail, no money moves | Log: cookie `NO` for each. Cookies tab: "blocked because SameSite=Lax" |
| C9 | ...but not top-level GET | SAMESITE_LAX | Attacker: "Claim your prize" link | alice -50: Lax cookies **are** sent on top-level GET navigation. Lesson: GET must not change state | Log: `GET /transfer-get`, cookie yes, EXECUTED |
| C10 | Same-site is not cross-site | SAMESITE_LAX | Open the attacker as **http://localhost:8092**, run C2 | **Money moves.** localhost:8092 and localhost:8082 are the same site, so Lax does not apply | Log: Origin `http://localhost:8092`, cookie yes, EXECUTED |
| C11 | `SameSite=None` without `Secure` | SAMESITE_NONE | Apply mode, reload bank, try to log in | Chrome/Edge reject the cookie: you are logged out after applying the mode and **cannot stay logged in** (every request is a new session). curl does not care and works | Network > `/login` response > Cookies tab: yellow warning "SameSite=None ... must be Secure"; Application shows no new JSESSIONID |
| C12 | `SameSite=None; Secure` sends everywhere | SAMESITE_NONE_SECURE | Log in, run C2, C5, C6-A | All succeed (on localhost Chrome accepts Secure over http) | Cookie column SameSite=None, Secure ticked |
| C13 | Token stops forged POSTs | SYNCHRONIZER_TOKEN, baseline on | Run C2, C4, C6-A; then use the bank's own forms | Attacks: 403 page in the attacker tab, no money moved. Own forms: work | Log: cookie **yes (alice)** + "BLOCKED 403: missing or invalid CSRF token" - the cookie arrived, the token did not |
| C14 | Token does not protect a GET | SYNCHRONIZER_TOKEN, baseline on | Run C5 and C9 | Both still move money: filters skip GET. Fix the endpoint, not the filter | Log: EXECUTED `GET /transfer-get` |
| C15 | Origin check | ORIGIN_CHECK, baseline on | Run C2 from 127.0.0.1:8092 **and** from localhost:8092; then use the bank's own form | Both attacks 403 (the port is compared too), own form OK | Log: "Origin/Referer is not http://localhost:8082". Request header `Origin: http://127.0.0.1:8092` |
| C16 | Belt and braces | TOKEN_AND_ORIGIN, baseline on | Run C2 (Origin fails first); then curl a same-origin POST without token (below) | Both 403 with different reasons | Log reasons differ |

### curl versions (Git Bash; PowerShell: use `curl.exe`, `$T = ...`)

```bash
export MSYS_NO_PATHCONV=1
B=http://localhost:8082 ; ATK=http://127.0.0.1:8092
bal() { curl -s -b bank.txt $B/ | grep -o "All balances: [^<]*"; }

# C1 - login and look at Set-Cookie
curl -s -o /dev/null -d "mode=NONE" $B/settings
curl -i -c bank.txt -d "username=alice&password=password" $B/login | grep -iE "^HTTP|set-cookie|location"
bal

# C2 - forged POST in NONE mode: browser would attach alice's cookie -> we use her jar
curl -i -b bank.txt -H "Origin: $ATK" -H "Referer: $ATK/transfer-post.html" \
     -d "to=mallory&amount=100&_csrf=guess" $B/transfer | grep -iE "^HTTP|location"   # 302 = executed
bal                                                                                  # alice 900, mallory 100

# C4 - change email
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -H "Origin: $ATK" -d "email=mallory@evil.example" $B/change-email

# C5/C9 - GET attack
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt "$B/transfer-get?to=mallory&amount=25"

# C6-B - what the preflight looks like (no Access-Control-Allow-Origin in the answer)
curl -i -X OPTIONS -H "Origin: $ATK" -H "Access-Control-Request-Method: POST" \
     -H "Access-Control-Request-Headers: content-type" $B/transfer

# C13 - token mode: forged POST is 403 even with the valid cookie
curl -s -o /dev/null -b bank.txt -c bank.txt -d "mode=SYNCHRONIZER_TOKEN" $B/settings
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -H "Origin: $ATK" -d "to=mallory&amount=100&_csrf=guess" $B/transfer   # 403
T=$(curl -s -b bank.txt $B/ | grep -o 'name="_csrf" value="[^"]*"' | head -1 | sed -E 's/.*value="([^"]*)"/\1/')
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -d "to=bob&amount=10&_csrf=$T" $B/transfer      # 302 (legit)
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -H "X-CSRF-Token: $T" -d "to=bob&amount=1" $B/transfer  # 302 (AJAX style)

# C14 - GET still works in token mode
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt "$B/transfer-get?to=mallory&amount=25"; bal

# C15 - Origin check
curl -s -o /dev/null -b bank.txt -c bank.txt -d "mode=ORIGIN_CHECK" $B/settings
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -H "Origin: $ATK" -d "to=mallory&amount=1" $B/transfer                 # 403
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -H "Origin: http://localhost:8092" -d "to=mallory&amount=1" $B/transfer # 403
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -H "Origin: null" -d "to=mallory&amount=1" $B/transfer                  # 403
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -H "Referer: $ATK/x.html" -d "to=mallory&amount=1" $B/transfer          # 403
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -H "Origin: $B" -d "to=bob&amount=1" $B/transfer                       # 302
curl -s -o /dev/null -w "%{http_code}\n" -b bank.txt -d "to=bob&amount=1" $B/transfer                                       # 302 (no headers: allowed)

# C16 - both
curl -s -o /dev/null -b bank.txt -c bank.txt -d "mode=TOKEN_AND_ORIGIN" $B/settings
curl -s -b bank.txt -H "Origin: $ATK" -d "to=mallory&amount=1" $B/transfer | grep -o "Reason: <b>[^<]*"   # Origin reason
curl -s -b bank.txt -H "Origin: $B"   -d "to=mallory&amount=1" $B/transfer | grep -o "Reason: <b>[^<]*"   # token reason

# Cookie attributes per mode (watch the Set-Cookie produced by the session-id rotation)
for m in NONE SAMESITE_LAX SAMESITE_NONE SAMESITE_NONE_SECURE; do
  curl -s -i -b bank.txt -c bank.txt -d "mode=$m" $B/settings | grep -i set-cookie; done

# Reset
curl -s -o /dev/null -d "action=reset" $B/settings
```

The bank also prints every log line to the console (`[bank] time | mode | request | Origin | Referer | cookie | outcome`).

---

## 4. Double submit cookie (explanation only, not implemented)

For apps that do not want server-side state for the token (e.g. stateless JWT APIs):

1. On login, the server sets a **second** cookie, readable by JS: `Set-Cookie: XSRF-TOKEN=<random>; Path=/; SameSite=Lax; Secure` (no HttpOnly).
2. The page's JavaScript reads it and copies it into a header (`X-XSRF-TOKEN`) or a hidden field on every state-changing request.
3. The server only checks **cookie value == header/field value**.

Why it works: the attacker's page can make the browser *send* the cookie, but cannot *read* it (different origin)
and so cannot put the same value in the header. Weaknesses: anyone who can *write* cookies for your site
(a compromised or user-controlled subdomain, a man-in-the-middle on plain http) can plant a matching pair.
Prefer the **signed** variant (token = HMAC(session id, server secret)) so a planted value does not validate.
This is what Angular's `HttpClient` XSRF support and Spring Security's `CookieCsrfTokenRepository` do.

---

## 5. How this maps to a legacy Servlet app

The typical pattern (and the one in this lab) is one servlet `Filter` in front of everything:

```xml
<filter>
  <filter-name>CsrfFilter</filter-name>
  <filter-class>com.example.web.CsrfFilter</filter-class>
</filter>
<filter-mapping>
  <filter-name>CsrfFilter</filter-name>
  <url-pattern>/*</url-pattern>
</filter-mapping>
```

```java
// doFilter, simplified - see CsrfFilter.java
if (session != null) request.setAttribute("csrfToken", CsrfTokens.getOrCreate(session)); // for JSPs
if (SAFE_METHODS.contains(method) || EXEMPT.contains(path)) { chain.doFilter(...); return; }
if (!OriginCheck.isAllowed(request)) { reject(403); return; }
if (!CsrfTokens.isValid(request))    { reject(403); return; }
chain.doFilter(...);
```

```jsp
<%-- one include used by every form --%>
<input type="hidden" name="_csrf" value="${csrfToken}">
```

Points that matter when hardening an existing app:

1. **Protect by default, exempt by exception.** A filter that validates only a configured list of "important actions"
   leaves every action nobody remembered (or added later) open. Validate every non-GET/HEAD/OPTIONS request and keep a
   small, reviewed exemption list. If the app uses a front controller (`/Controller?action=...`), the "action" is not a
   safe signal - the method is.
2. **Find state-changing GETs** (links like `?action=delete&id=5`, `<a href>` logouts, approve/reject links in emails).
   No token filter that skips GET will catch them (C14). Convert them to POST forms, or validate a token on those
   specific GET actions.
3. **Add the Origin/Referer check as a second layer**, not a replacement: it is cheap, needs no JSP changes, and blocks
   the common case. Compare **scheme + host + port** (C15 shows `localhost:8092` would pass a host-only check). Behind a
   load balancer or reverse proxy the `Host`/scheme the app sees may differ from what the browser used: compare against a
   configured list of allowed origins instead of `request.getHeader("Host")`. Decide deliberately what to do when both
   headers are missing (this lab allows it).
4. **Token lifecycle**: create it at login (after rotating the session id), keep it per session, never put it in a URL
   (leaks via logs/Referer), compare with `MessageDigest.isEqual`.
5. **AJAX**: send the token in a header (`X-CSRF-Token`); expose it to JS via a `<meta>` tag rendered by the JSP.
   Custom headers also force a CORS preflight, which a cross-site attacker cannot pass.
6. **Multipart forms** (file upload): `request.getParameter()` may return null in a filter for `multipart/form-data`
   unless the target servlet has multipart config; read the token from a header or a query parameter on those forms.
7. **Set `SameSite=Lax` on the session cookie** as defence in depth (WebSphere: session management cookie settings /
   `SameSite` custom property in recent fix packs; Tomcat: `Rfc6265CookieProcessor sameSiteCookies`). Test cross-site
   flows such as SAML/SSO POST-backs and payment-provider returns - they are cross-site POSTs and will lose a `Lax` cookie.
8. **Return 403 and log** (user, path, reason, Origin) so false positives show up quickly after rollout.

---

## 6. Common mistakes / interview Q&A

1. **Q: We use a session cookie and HTTPS - are we safe from CSRF?** No. HTTPS protects the cookie in transit; the
   browser still attaches it to forged requests. See the top section.
2. **Q: Doesn't CORS protect us?** CORS only decides whether the attacker's JavaScript may **read** the response.
   "Simple" requests (GET/POST with form/text content types, no custom headers) are **sent** anyway (C6-A). Only
   non-simple requests get a preflight that blocks them (C6-B). CORS is not a CSRF defence; a wrong `Access-Control-Allow-Origin: *` + credentials config can even make things worse.
3. **Q: Is `SameSite=Lax` enough?** It is a strong default but: GET endpoints that change state remain exploitable (C9);
   same-site attackers (other subdomains, other ports, C10) are not stopped; Chrome's 2-minute Lax+POST window applies
   to cookies without an explicit attribute; older browsers ignore it. Use it plus tokens/Origin checks.
4. **Q: Why is a CSRF token not needed for GET?** Because GET must be safe (no state change). The token protects
   state changes; if a GET changes state, that is the bug.
5. **Q: Do REST APIs with `Authorization: Bearer` tokens need CSRF protection?** Not for the bearer token itself:
   the browser never attaches an `Authorization` header automatically, so a forged request carries no credentials.
   CSRF is a problem of *ambient* credentials: cookies, HTTP Basic auth, client certificates. If your JWT lives in a
   cookie, you are back to needing CSRF protection.
6. **Q: What is login CSRF?** The attacker logs the victim into the *attacker's* account (forged POST /login), so the
   victim's later actions (saved cards, search history) land in an account the attacker controls. Protect the login form
   with a pre-session token or an Origin check. This lab exempts `/login` for simplicity.
7. **Mistake: comparing tokens with `equals()`.** Use `MessageDigest.isEqual` to avoid timing side channels; treat a
   missing session token as failure (not "skip check").
8. **Mistake: putting the token in a cookie only.** A token that is only in a cookie is sent automatically, just like the
   session cookie - it proves nothing. The value has to come back in something the attacker cannot set: a form field or a
   header (or the double-submit comparison).

## What was verified with curl vs. what you must check in a browser

curl verified (server-side logic): login and `Set-Cookie` attributes per mode, forged POST executed in NONE mode,
403 in SYNCHRONIZER_TOKEN / ORIGIN_CHECK / TOKEN_AND_ORIGIN modes, legit requests with token (field and header)
succeed, GET attack succeeds in token mode, preflight OPTIONS returns no CORS headers.
Browser-only (curl ignores SameSite, CORS and third-party cookie rules): C3, C5-C12. The expected results above
describe current Chrome/Edge behaviour; other browsers differ - the bank's request log is the source of truth.
