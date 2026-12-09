#!/usr/bin/env bash
# Integrationstest gegen ein lokales Wegwerf-Keycloak (podman, siehe README):
#   Realm "upstream" = spielt den externen Identity Provider (Benutzer mit Vor-/Nachnamen)
#   Realm "app"      = IdP "upstream" mit Kurzname-Importer + Ablauf ohne Rückfragen
# Meldet nacheinander Testpersonen per Browser-Ablauf (curl) über den IdP an und prüft den entstandenen Benutzernamen.
set -euo pipefail
KC=${KC:-http://localhost:18080}
C=kc-plugin-test
ENGINE=${ENGINE:-podman}
kc() { $ENGINE exec $C /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config; }
$ENGINE exec $C /opt/keycloak/bin/kcadm.sh config credentials --config /tmp/kcadm.config --server http://localhost:18080 --realm master --user admin --password admin >/dev/null

for r in upstream app; do kc delete realms/$r >/dev/null 2>&1 || true; kc create realms -s realm=$r -s enabled=true >/dev/null; done
kc update realms/upstream -s sslRequired=none; kc update realms/app -s sslRequired=none
kc update realms/master -s sslRequired=none

# Upstream-Client für den Broker
kc create clients -r upstream -s clientId=broker-app -s publicClient=false -s secret=test-broker-secret \
   -s 'redirectUris=["*"]' -s standardFlowEnabled=true >/dev/null
# App-Client (nur als Ziel des Logins)
kc create clients -r app -s clientId=web -s publicClient=true -s 'redirectUris=["http://localhost/cb"]' -s standardFlowEnabled=true >/dev/null

# IdP + Ablauf + Mapper im Realm app
kc create identity-provider/instances -r app -b '{"alias":"upstream","providerId":"oidc","enabled":true,"trustEmail":true,
 "config":{"clientId":"broker-app","clientSecret":"test-broker-secret","clientAuthMethod":"client_secret_post",
 "authorizationUrl":"'$KC'/realms/upstream/protocol/openid-connect/auth","tokenUrl":"'$KC'/realms/upstream/protocol/openid-connect/token",
 "userInfoUrl":"'$KC'/realms/upstream/protocol/openid-connect/userinfo","jwksUrl":"'$KC'/realms/upstream/protocol/openid-connect/certs",
 "useJwksUrl":"true","validateSignature":"true","issuer":"'$KC'/realms/upstream","defaultScope":"openid profile email","syncMode":"IMPORT"}}' >/dev/null
F=auto
kc create authentication/flows -r app -s alias=$F -s providerId=basic-flow -s topLevel=true -s builtIn=false >/dev/null
kc create authentication/flows/$F/executions/flow -r app -s alias=auto-link -s type=basic-flow -s provider=registration-page-form >/dev/null
kc create authentication/flows/auto-link/executions/execution -r app -s provider=idp-create-user-if-unique >/dev/null
kc create authentication/flows/auto-link/executions/execution -r app -s provider=idp-auto-link >/dev/null
for id in $(kc get authentication/flows/$F/executions -r app --fields id,level --format csv --noquotes | cut -d, -f1); do
  lvl=$(kc get authentication/flows/$F/executions -r app --fields id,level --format csv --noquotes | grep "^$id," | cut -d, -f2)
  [ "$lvl" = 0 ] && rq=REQUIRED || rq=ALTERNATIVE
  kc update authentication/flows/$F/executions -r app -b "{\"id\":\"$id\",\"requirement\":\"$rq\"}"
done
kc update identity-provider/instances/upstream -r app -s firstBrokerLoginFlowAlias=$F
kc create identity-provider/instances/upstream/mappers -r app -b '{"name":"kurzname","identityProviderAlias":"upstream","identityProviderMapper":"short-username-idp-mapper","config":{"syncMode":"IMPORT"}}' >/dev/null

# vorhandenes Konto im Realm app, das dem Schema nicht folgt (hält "mustermannma")
kc create users -r app -s username=mustermannma -s enabled=true -s firstName=Mara -s lastName=Andersname -s email=mara@test.invalid >/dev/null

login() { # $1 upstream-username
  local jar; jar=$(mktemp)
  local page; page=$(curl -s -c $jar -b $jar -L "$KC/realms/app/protocol/openid-connect/auth?client_id=web&response_type=code&scope=openid&redirect_uri=http://localhost/cb&kc_idp_hint=upstream")
  local action; action=$(printf '%s' "$page" | grep -o 'action="[^"]*"' | head -1 | sed 's/action="//;s/"$//;s/&amp;/\&/g')
  local end; end=$(curl -s -o /dev/null -c $jar -b $jar -L --max-redirs 10 -w '%{url_effective}' "$action" \
       --data-urlencode "username=$1" --data-urlencode "password=test-passwort-123" || true)   # Ziel localhost/cb existiert nicht
  printf '%s' "$end" | grep -q 'localhost/cb?.*code=' || { echo "Login $1 fehlgeschlagen ($end)"; return 1; }
  rm -f $jar
}

i=0
check() { # first last expected
  i=$((i+1)); local u="person$i"
  kc create users -r upstream -s username=$u -s enabled=true -s "firstName=$1" -s "lastName=$2" -s email=$u@test.invalid -s emailVerified=true >/dev/null
  kc set-password -r upstream --username $u --new-password test-passwort-123
  login $u
  local got; got=$(kc get users -r app -q email=$u@test.invalid --fields username --format csv --noquotes)
  if [ "$got" = "$3" ]; then echo "OK   $1 $2 -> $got"; else echo "FAIL $1 $2 -> $got (erwartet $3)"; FAILED=1; fi
}
FAILED=0
check "Max" "Mustermann" mustermannm
check "Marina" "Mustermann" mustermannmar
check "Max Peter" "Mustermann" mustermannmaxp
check "Max" "Mustermann" mustermannmax
check "Jörg" "Müller-Lüdenscheidt" muellerluedenscheidtj
# zweiter Login derselben Person: kein neues Konto, Name bleibt
login person1 && echo "OK   erneuter Login person1 -> $(kc get users -r app -q email=person1@test.invalid --fields username --format csv --noquotes)"
echo "Warnungen im Log:"; $ENGINE logs $C 2>&1 | grep "Kurzname-Importer" | tail -3
exit $FAILED
