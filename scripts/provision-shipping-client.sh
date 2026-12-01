#!/bin/sh
# Runs inside the local Keycloak container against either an existing or newly imported realm.
set -eu
umask 077
config=$(mktemp)
trap 'rm -f "$config"' EXIT
realm=maritime-ops
client=maritime-shipping-line
role=ORG_AUTHORIZATION_READER
secret=${MARITIME_SHIPPING_CLIENT_SECRET:?Run make security-config}
case "$secret" in
    *[!0-9a-f]*|'') echo "The local shipping client secret must be hexadecimal." >&2; exit 1 ;;
esac
test "${#secret}" -ge 64 || { echo "The local shipping client secret is too short." >&2; exit 1; }

admin() {
    /opt/keycloak/bin/kcadm.sh "$@" --config "$config"
}

attempt=0
until admin config credentials --server http://127.0.0.1:8080 --realm master \
    --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" >/dev/null 2>&1
do
    attempt=$((attempt + 1))
    if [ "$attempt" -ge 20 ]; then
        echo "Could not authenticate to local Keycloak with the configured bootstrap credentials." >&2
        exit 1
    fi
    sleep 2
done

only_id() {
    while IFS= read -r line; do
        case "$line" in
            ????????-????-????-????-????????????) printf '%s\n' "$line" ;;
        esac
    done
}

role_record=$(admin get "roles/$role" -r "$realm" --fields id,name 2>/dev/null) || {
    admin create roles -r "$realm" -s "name=$role" >/dev/null
    role_record=$(admin get "roles/$role" -r "$realm" --fields id,name)
}

client_rows=$(admin get clients -r "$realm" -q "clientId=$client" --fields id --format csv --noquotes)
client_id=$(printf '%s\n' "$client_rows" | only_id)
if [ -z "$client_id" ]; then
    client_id=$(admin create clients -r "$realm" -i -f - <<JSON
{
  "clientId": "$client",
  "enabled": true,
  "protocol": "openid-connect",
  "publicClient": false,
  "secret": "$secret",
  "standardFlowEnabled": false,
  "implicitFlowEnabled": false,
  "directAccessGrantsEnabled": false,
  "serviceAccountsEnabled": true,
  "fullScopeAllowed": false,
  "defaultClientScopes": [],
  "optionalClientScopes": [],
  "protocolMappers": [
    {"name":"organization-audience","protocol":"openid-connect","protocolMapper":"oidc-audience-mapper",
     "config":{"included.custom.audience":"maritime-organization-internal","access.token.claim":"true","id.token.claim":"false"}},
    {"name":"realm-roles","protocol":"openid-connect","protocolMapper":"oidc-usermodel-realm-role-mapper",
     "config":{"claim.name":"realm_access.roles","jsonType.label":"String","multivalued":"true","access.token.claim":"true"}},
    {"name":"subject","protocol":"openid-connect","protocolMapper":"oidc-sub-mapper",
     "config":{"access.token.claim":"true"}}
  ]
}
JSON
)
fi

printf '[%s]\n' "$role_record" | admin create "clients/$client_id/scope-mappings/realm" -r "$realm" -f - >/dev/null
admin add-roles -r "$realm" --uusername "service-account-$client" --rolename "$role"
printf '%s\n' "Provisioned the local shipping-line service account and its authorization role."
