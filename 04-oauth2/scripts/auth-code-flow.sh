#!/usr/bin/env bash
# Walks the authorization-code + PKCE flow of client-app (8085) hop by hop with curl,
# playing the role of the browser. Run from Git Bash with all three 04 apps started.
#
#   ./auth-code-flow.sh alice "messages.read messages.write"   # approve both scopes
#   ./auth-code-flow.sh bob   "messages.read"                  # approve read only -> POST gives 403
#   ./auth-code-flow.sh alice DENY                             # click Cancel on consent -> access_denied
#
# Note: the auth server remembers consent per user+client. Restart it to see the consent page again.

USER_NAME=${1:-alice}
APPROVE=${2:-"messages.read messages.write"}
JAR=$(mktemp)
C="curl -s -c $JAR -b $JAR"
location() { grep -i '^location:' | tr -d '\r' | sed 's/^[Ll]ocation: //'; }

echo "== 1. Browser asks client-app for /messages (client has no token yet)"
AUTHZ=$($C -D - -o /dev/null http://localhost:8085/messages | location)
echo "   302 -> $AUTHZ"

echo "== 2. Browser follows to the auth server's /oauth2/authorize (no AUTHSERVER_SESSION yet)"
LOGIN=$($C -D - -o /dev/null "$AUTHZ" | location)
echo "   302 -> $LOGIN"

echo "== 3. Login form: read the CSRF token, POST username/password to the AUTH SERVER (never to the client)"
CSRF=$($C http://localhost:9000/login | grep -o 'name="_csrf"[^>]*value="[^"]*"' | sed 's/.*value="//;s/"//')
BACK=$($C -D - -o /dev/null --data-urlencode "username=$USER_NAME" --data-urlencode password=password \
        --data-urlencode "_csrf=$CSRF" http://localhost:9000/login | location)
echo "   302 -> $BACK"

echo "== 4. Back at /oauth2/authorize, now authenticated -> consent page (or straight redirect if consent remembered)"
$C -D /tmp/consent-headers.txt -o /tmp/consent.html "$BACK"
NEXT=$(location < /tmp/consent-headers.txt)
if [ -z "$NEXT" ]; then
  STATE=$(grep -o 'name="state" value="[^"]*"' /tmp/consent.html | sed 's/.*value="//;s/"//')
  echo "   200 consent page, scopes offered: $(grep -o 'value="messages[^"]*"' /tmp/consent.html | tr '\n' ' ')"
  echo "== 5. Submit consent: $APPROVE"
  SCOPES=""
  if [ "$APPROVE" != "DENY" ]; then for s in $APPROVE; do SCOPES="$SCOPES -d scope=$s"; done; fi
  NEXT=$($C -D - -o /dev/null -d client_id=messaging-client --data-urlencode "state=$STATE" $SCOPES \
          http://localhost:9000/oauth2/authorize | location)
fi
echo "   302 -> $NEXT"

echo "== 6. Browser delivers code+state to the client's redirect_uri; client swaps code (+code_verifier) for tokens"
FINAL=$($C -D - -o /tmp/callback.html "$NEXT" | location)
echo "   302 -> ${FINAL:-'(no redirect - see /authorized error page)'}"

echo "== 7. GET /messages through the client"
$C -o /tmp/messages.html -w '   HTTP %{http_code}\n' http://localhost:8085/messages
grep -o -E '<td>[^<]*</td>' /tmp/messages.html | sed 's/<[^>]*>//g' | paste -d'|' - - - - | sed 's/^/   /'

echo "== 8. POST a message through the client (needs messages.write)"
FORM_CSRF=$($C http://localhost:8085/ | grep -o 'name="_csrf" value="[^"]*"' | head -1 | sed 's/.*value="//;s/"//')
$C -o /tmp/post.html -w '   HTTP %{http_code} %{redirect_url}\n' --data-urlencode "text=hello from $USER_NAME" \
    --data-urlencode "_csrf=$FORM_CSRF" http://localhost:8085/messages
grep -o -E 'HTTP <span>[0-9]+|WWW-Authenticate: <code>[^<]*' /tmp/post.html | sed 's/<[^>]*>//g;s/^/   API said: /'

echo "== Cookies the 'browser' now holds (all on host localhost, different names):"
grep -o -E '(CLIENT_SESSION|AUTHSERVER_SESSION)\s+\S+' "$JAR" | awk '{print "   " $1 "=" substr($2,1,12) "..."}'
rm -f "$JAR"
