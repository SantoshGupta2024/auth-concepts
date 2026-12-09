# 01 - Sessions and Cookies (Jakarta Servlet + JSP, embedded Tomcat)

A tiny app on **http://localhost:8081** that shows how a browser and a servlet container keep track of a user:
the `JSESSIONID` cookie, the server-side `HttpSession`, cookie attributes, login/logout, timeout,
session fixation, and cookie theft through JavaScript.

No Spring. Plain `HttpServlet`, `HttpFilter` and JSP, the same building blocks as a WebSphere/JBoss app.

---

## 1. The concept

HTTP is stateless: every request stands alone. To "remember" a user, the server:

1. Creates an `HttpSession` object **in its own memory** (a map of attributes: user, cart, counter...).
2. Gives it a long random id, e.g. `6828C37A44E3739C4F3B91D388D5CC64`.
3. Sends the id to the browser in a cookie: `Set-Cookie: JSESSIONID=6828...; Path=/; HttpOnly; SameSite=Lax`.
4. The browser automatically sends `Cookie: JSESSIONID=6828...` on every later request to the same site.
5. The container looks the id up and hands your code the matching `HttpSession` via `request.getSession()`.

The cookie holds **no data**, only a key. Whoever presents the key *is* that session - that is why the id
must be unguessable, must change at login, and must be hidden from JavaScript.

```mermaid
sequenceDiagram
    participant B as Browser
    participant T as Tomcat (servlet container)
    participant S as Session store (server memory)

    B->>T: GET /  (no cookie)
    T->>S: create HttpSession id=A, visits=1
    T-->>B: 200 OK<br/>Set-Cookie: JSESSIONID=A#59; Path=/#59; HttpOnly#59; SameSite=Lax
    B->>T: GET /  Cookie: JSESSIONID=A
    T->>S: lookup A -> visits=2
    T-->>B: 200 OK (no Set-Cookie, id unchanged)
    B->>T: POST /login  Cookie: JSESSIONID=A  (alice/password)
    T->>S: changeSessionId(): A -> B, set user=alice
    T-->>B: 302 /account.jsp<br/>Set-Cookie: JSESSIONID=B#59; Path=/#59; HttpOnly#59; SameSite=Lax
    B->>T: GET /account.jsp  Cookie: JSESSIONID=B
    T->>S: lookup B -> user=alice -> AuthFilter lets it through
    T-->>B: 200 Welcome alice
    B->>T: POST /logout  Cookie: JSESSIONID=B
    T->>S: invalidate B
    T-->>B: 302 /login  (cookie still in browser, but B no longer exists)
```

### Cookie attributes in one table

| Attribute | Meaning | In this lab |
|---|---|---|
| `Path=/` | Browser only sends the cookie for URLs under this path | Cookie lab, `/lab` vs `/lab/echo` |
| *no* `Max-Age`/`Expires` | **Session cookie**: lives until the browser is closed (not related to `HttpSession` timeout!) | `JSESSIONID` is always one |
| `Max-Age=60` | **Persistent cookie**: survives browser restart, deleted after 60 s; `Max-Age=0` deletes now | Cookie lab |
| `HttpOnly` | `document.cookie` cannot see it, so injected JS cannot steal it | Settings page, theft demo |
| `Secure` | Only sent over HTTPS (browsers treat `http://localhost` as secure, see S13) | `-Dsecure=true` startup flag |
| `SameSite=Lax/Strict/None` | Whether the cookie is sent on requests triggered by *another site* (the CSRF topic, see `../02-csrf`) | Settings page |

Two different timeouts, often confused:
* **Cookie lifetime** - decided by the *browser* from `Max-Age`/`Expires`.
* **Session idle timeout** - decided by the *server* (`session.setMaxInactiveInterval(seconds)` or
  `<session-config><session-timeout>` minutes in `web.xml`). When it passes, the id in the cookie points to nothing.

---

## 2. How to run

Requires JDK 17 (the default `java` on this machine is JDK 8, so set `JAVA_HOME`). Maven comes from the wrapper.

**PowerShell**
```powershell
cd C:\dev\auth-concepts\01-session-cookie
$env:JAVA_HOME = "C:\path\to\jdk-17"
.\mvnw.cmd -q compile exec:java
```

**Git Bash**
```bash
cd /c/dev/auth-concepts/01-session-cookie
export JAVA_HOME="/c/path/to/jdk-17"
./mvnw -q compile exec:java
```

Open **http://localhost:8081**. Stop with `Ctrl+C`. Run from the project folder (it serves `src/main/webapp`).

Startup flags (same defaults as the Settings page; in PowerShell quote each one, e.g. `"-Dhttponly=false"`):

| Flag | Default | Effect |
|---|---|---|
| `-Dhttponly=false` | `true` | JSESSIONID without HttpOnly (also switchable at runtime) |
| `-Dfixation=false` | `true` | Do not rotate the session id at login (also runtime) |
| `-Dsamesite=strict` | `lax` | `unset`, `lax`, `strict`, `none` (also runtime) |
| `-Dtimeout=20` | `300` | Idle timeout in seconds applied at login (also runtime) |
| `-Dsecure=true` | `false` | Adds `Secure` to JSESSIONID. **Startup only** - `SessionCookieConfig` can only be changed while the app starts |
| `-Dport=9081` | `8081` | Port |

Example: `./mvnw -q compile exec:java -Dhttponly=false -Dfixation=false`

### Using curl
* **PowerShell 5.1**: type `curl.exe`, not `curl` (`curl` is an alias for `Invoke-WebRequest`). Use `$SID` style variables as shown.
* **Git Bash**: run `export MSYS_NO_PATHCONV=1` first, otherwise Git Bash rewrites arguments like `path=/lab` into Windows paths.
* `-i` shows response headers (look for `Set-Cookie`), `-c jar.txt` saves cookies, `-b jar.txt` sends them.

### Map of the app
| URL | What |
|---|---|
| `/` | Home: visit counter + cart stored in the session (no login needed) |
| `/login`, `POST /logout` | Login (alice/password, bob/password), logout (`session.invalidate()`) |
| `/account.jsp` | Protected by `AuthFilter`; shows session id before/after login |
| `/settings` | Toggle HttpOnly, fixation protection, SameSite, timeout at runtime |
| `/theft.jsp` | "XSS" script that reads `document.cookie` and sends it to the attacker |
| `/evil/stolen` | What the attacker collected |
| `/evil/plant?sid=X` | Simulates an attacker planting a session id in the victim's browser |
| `/lab`, `/lab/echo` | Cookie attribute lab: set any cookie with any attributes |

The grey box on every page shows the `Cookie` header the browser sent, the session id the server resolved,
and whether the session is new.

---

## 3. Test scenarios

DevTools = F12. **Application > Storage > Cookies > http://localhost:8081** shows stored cookies and their attributes.
**Network > click a request > Headers** shows `Cookie` (request) and `Set-Cookie` (response).
Tip: tick "Preserve log" in Network so redirects stay visible.

| ID | Goal | Browser steps | Expected result | Look in DevTools |
|---|---|---|---|---|
| S1 | First visit creates a session | Open a fresh Incognito window, go to `/` | Grey box: "new on this request: true", counter = 1 | Network `/`: response `Set-Cookie: JSESSIONID=...; Path=/; HttpOnly; SameSite=Lax`. Application: JSESSIONID, Expires = "Session" |
| S2 | Cookie links browser to server state | Refresh 3 times, add "book" and "pen" to the cart | Counter grows, cart keeps items, id is the same | Request header `Cookie: JSESSIONID=...` on each request, no new `Set-Cookie` |
| S3 | State lives on the server, not in the cookie | Application > Cookies, delete JSESSIONID, refresh | Counter back to 1, cart empty, new id | New `Set-Cookie` in the response |
| S4 | Protected page needs a logged-in session | Fresh window, open `/account.jsp` | Redirect to `/login` | 302 with `Location: /login` |
| S5 | Login rotates the id (fixation protection ON) | Note the id on `/login`, log in as alice | Account page: "Changed on login? YES", ids differ; cart from before login is still there | `POST /login` response has a new `Set-Cookie: JSESSIONID=...` |
| S6 | Logout kills the server session | Copy the JSESSIONID value, click Logout, then replay the old value (curl below) | Redirected to login; the old id is useless | After logout the browser still holds the old cookie until the next response replaces it |
| S7 | Idle timeout | Settings: timeout = 20, Save, Logout, Login. Wait 25 s without clicking, reload `/account.jsp` | Login page with "Your session expired" | Request still sends the old cookie; server answers 302 `/login?expired` |
| S8 | Session fixation attack (protection OFF) | Settings: untick fixation protection. **Attacker** = Incognito window: open `/login`, copy its JSESSIONID from the grey box. **Victim** = normal window: open `/evil/plant?sid=<that id>`, log in as alice. Attacker: open `/account.jsp` | Attacker is logged in as alice without a password. Victim's account page says "NO - same id" | Both windows show the same JSESSIONID value |
| S9 | The fix | Settings: tick fixation protection, repeat S8 | Attacker's id is now dead: redirected to `/login?expired` | Victim's `POST /login` response has a new `Set-Cookie` |
| S10 | Cookie theft when HttpOnly is OFF | Settings: untick HttpOnly, Save, Logout, Login. Open `/theft.jsp`, then `/evil/stolen` | Theft page shows "STOLEN: JSESSIONID=..."; loot page lists it; replaying it with curl (below) gets alice's account | Application > Cookies: HttpOnly column empty. Console: `document.cookie` shows JSESSIONID |
| S11 | HttpOnly blocks it | Settings: tick HttpOnly, Logout, Login, open `/theft.jsp` | "JSESSIONID not visible to JavaScript"; loot shows "(nothing readable)" | HttpOnly column ticked; `document.cookie` in Console does not include JSESSIONID |
| S12 | Max-Age vs session cookie, Path | Cookie lab: set `demo` with Max-Age blank; set `demo2` with Max-Age 30; set `demo3` with Path `/lab/echo` | `demo` Expires = "Session"; `demo2` disappears after 30 s; `demo3` is listed on `/lab/echo` but not on `/lab` | Application > Cookies: Expires / Max-Age and Path columns |
| S13 | Secure flag | Restart with `-Dsecure=true`, log in | Still works on `http://localhost:8081` because browsers treat localhost as a secure context. To see Secure block the cookie, open the app via your LAN IP, e.g. `http://192.168.x.x:8081`: the cookie is rejected/not sent, so every request gets a new session and login never sticks | Application > Cookies: Secure ticked. On the LAN IP, Network shows a warning icon next to `Set-Cookie` |
| S14 | SameSite attribute | Settings: SameSite = strict, Logout, Login | `Set-Cookie ... SameSite=Strict`. What it actually changes (cross-site requests) is demonstrated in `../02-csrf` | Application > Cookies: SameSite column |

### curl versions (Git Bash; for PowerShell use `curl.exe` and `$VAR = ...`)

```bash
export MSYS_NO_PATHCONV=1
B=http://localhost:8081

# S1 - first visit: look at Set-Cookie and its attributes
curl -i -c jar.txt $B/ | grep -iE "^HTTP|set-cookie|Visit counter"

# S2 - send the cookie back: counter goes up, no new Set-Cookie
curl -i -b jar.txt -c jar.txt $B/ | grep -iE "set-cookie|Visit counter"
curl -s -b jar.txt -c jar.txt -d "item=book&action=add" $B/cart -o /dev/null
curl -s -b jar.txt $B/ | grep -A4 "<h3>Cart"

# S4 - protected page without login
curl -i -b jar.txt $B/account.jsp | grep -iE "^HTTP|location"

# S5 - login: new Set-Cookie = rotated id
curl -i -b jar.txt -c jar.txt -d "username=alice&password=password" $B/login | grep -iE "^HTTP|set-cookie|location"
curl -s -b jar.txt $B/account.jsp | grep -E "Changed on login" -A1

# S6 - logout, then replay the old id
OLD=$(grep JSESSIONID jar.txt | awk '{print $7}')
curl -s -o /dev/null -b jar.txt -X POST $B/logout
curl -i -b "JSESSIONID=$OLD" $B/account.jsp | grep -iE "^HTTP|location"      # 302 /login?expired

# S7 - timeout of 5 s
curl -s -o /dev/null -d "fixation=on&httpOnly=on&sameSite=lax&timeout=5" $B/settings
curl -s -o /dev/null -c t.txt -d "username=alice&password=password" $B/login
sleep 7; curl -i -b t.txt $B/account.jsp | grep -iE "^HTTP|location"           # 302 /login?expired

# S8 - session fixation (protection OFF): attacker jar = att.txt, victim jar = vic.txt
curl -s -o /dev/null -d "httpOnly=on&sameSite=lax&timeout=300" $B/settings       # no "fixation" => off
SID=$(curl -s -i -c att.txt $B/login | grep -i set-cookie | sed -E 's/.*JSESSIONID=([^;]+).*/\1/')
curl -s -o /dev/null -c vic.txt "$B/evil/plant?sid=$SID"                          # attacker plants id in victim
curl -i -b vic.txt -c vic.txt -d "username=alice&password=password" $B/login | grep -iE "set-cookie|location"  # no Set-Cookie!
curl -s -b att.txt $B/account.jsp | grep -o "Welcome, <b>alice"                     # attacker is alice

# S9 - same with protection ON: attacker gets 302 /login?expired
curl -s -o /dev/null -d "fixation=on&httpOnly=on&sameSite=lax&timeout=300" $B/settings
# ...repeat the four S8 lines (the last one now prints nothing; use -i to see the 302)

# S10 - replay a stolen id (copy it from /evil/stolen)
curl -i -b "JSESSIONID=<stolen value>" $B/account.jsp

# S12 - cookie lab
curl -i -d "name=demo3&value=x&path=/lab/echo&maxAge=60&sameSite=Strict" $B/lab | grep -i set-cookie
```

PowerShell example for S1/S5:
```powershell
$B = "http://localhost:8081"
curl.exe -i -c jar.txt "$B/"
curl.exe -i -b jar.txt -c jar.txt -d "username=alice&password=password" "$B/login"
```

---

## 4. Code tour (small on purpose)

| File | Role |
|---|---|
| `Main.java` | Starts embedded Tomcat, registers servlets/filters in code (like `web.xml` would) |
| `LoginServlet` | Checks password, **`request.changeSessionId()`**, sets `user` + timeout |
| `AuthFilter` | Lets a request through only if the session has a `user`; detects expired ids with `isRequestedSessionIdValid()` |
| `LogoutServlet` | `session.invalidate()` |
| `LabSettings` | Runtime toggles: `context.setUseHttpOnly()`, `Rfc6265CookieProcessor.setSameSiteCookies()` |
| `EvilServlet` | The attacker: plant a session id, collect stolen cookies |
| `CookieLabServlet` | `new Cookie(...)`, `setHttpOnly`, `setSecure`, `setMaxAge`, `setPath`, `setAttribute("SameSite", ...)` |

---

## 5. Common mistakes and interview-style Q&A

1. **"The session data is in the cookie."** No - only the id is. The data is in server memory. Consequence: in a
   cluster you need sticky sessions or session replication/persistence (WebSphere memory-to-memory or database
   session persistence), otherwise node B does not know the id node A issued.
2. **Not rotating the id at login (session fixation).** If the id issued to an anonymous visitor survives login, anyone
   who knew it beforehand is now logged in. Fix: `request.changeSessionId()` (Servlet 3.1+), or the older
   `session.invalidate(); request.getSession(true);` and copy attributes. `changeSessionId()` keeps attributes (the cart
   survives in S5); invalidate-and-recreate loses them. Container-managed FORM login often rotates for you; custom login
   servlets (very common in legacy apps) must do it themselves.
3. **"HttpOnly prevents XSS."** It does not. It only stops injected script from *reading* the cookie. The script can still
   call `fetch('/transfer', {method:'POST', ...})` from the victim's page and the browser attaches the cookie. HttpOnly
   reduces the damage (no session replay from the attacker's machine); output escaping and CSP prevent XSS.
4. **"Logout deletes the cookie."** `session.invalidate()` deletes the server-side session; the browser keeps the old
   value until it is replaced or expires. That is fine as long as the server truly invalidated it (S6). If you also
   want to remove it, send `Set-Cookie: JSESSIONID=; Max-Age=0; Path=/`.
5. **Session cookie vs session timeout.** A "session cookie" (no Max-Age) dies when the browser closes; the
   `HttpSession` dies after the idle timeout on the server. They are independent. Units differ too:
   `web.xml <session-timeout>` is **minutes**, `setMaxInactiveInterval()` is **seconds**. In WebSphere the server/app
   session-management settings can override what you expect - check the effective value with `getMaxInactiveInterval()`.
6. **JSPs create sessions silently.** Every JSP has `session="true"` by default, so even a public page creates an
   `HttpSession` (S1). Use `<%@ page session="false" %>` on pages that do not need one, and `request.getSession(false)`
   in filters that only want to *check* for a session.
7. **URL rewriting (`;jsessionid=...`).** If cookies are off, containers can put the id in the URL, where it leaks into
   logs, browser history and `Referer` headers, and makes fixation trivial. Disable with
   `<session-config><tracking-mode>COOKIE</tracking-mode></session-config>`.
8. **Q: Why is `SameSite=None` without `Secure` a problem?** Modern browsers reject such a cookie outright.
   `None` must always be paired with `Secure`. (Explored in `../02-csrf`.)

What this lab does **not** cover: TLS setup, distributed sessions, and remember-me tokens.
