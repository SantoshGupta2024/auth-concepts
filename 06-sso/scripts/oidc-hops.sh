#!/usr/bin/env bash
# Plays "the browser" for an OIDC login with curl and prints every redirect hop.
# Logs in at the auth server only if it asks for /login - that is how you SEE SSO happen.
#
#   ./oidc-hops.sh /tmp/browser1 http://localhost:8087/secure alice   # App A: password typed
#   ./oidc-hops.sh /tmp/browser1 http://localhost:8088/secure alice   # App B: no password (SSO)
#   ./oidc-hops.sh /tmp/browser2 http://localhost:8088/secure bob     # "incognito": new jar -> new login
#
# The first argument is a cookie-jar file = one browser profile. Delete it to "close the browser".

JAR=$1
URL=$2
USER_NAME=${3:-alice}
C="curl -s -c $JAR -b $JAR"

for hop in $(seq 1 12); do
  HEADERS=$($C -D - -o /tmp/oidc-body.html "$URL")
  STATUS=$(echo "$HEADERS" | head -1 | awk '{print $2}')
  NEXT=$(echo "$HEADERS" | grep -i '^location:' | tr -d '\r' | sed 's/^[Ll]ocation: //')
  echo "[$STATUS] GET $URL"
  if [ "$STATUS" = "302" ]; then
    URL=$NEXT
    continue
  fi
  if echo "$URL" | grep -q 'localhost:9000/login'; then
    CSRF=$(grep -o 'name="_csrf"[^>]*value="[^"]*"' /tmp/oidc-body.html | sed 's/.*value="//;s/"//')
    URL=$($C -D - -o /dev/null --data-urlencode "username=$USER_NAME" --data-urlencode password=password \
           --data-urlencode "_csrf=$CSRF" http://localhost:9000/login | grep -i '^location:' | tr -d '\r' | sed 's/^[Ll]ocation: //')
    echo "[302] POST http://localhost:9000/login   <-- PASSWORD TYPED as $USER_NAME"
    continue
  fi
  break
done
grep -o -E 'Not logged in|Logged in as <b>[^<]*' /tmp/oidc-body.html | sed 's/<b>//;s/^/=> /'
