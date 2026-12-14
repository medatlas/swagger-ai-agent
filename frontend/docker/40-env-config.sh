#!/bin/sh
# Writes /env-config.js (served from a writable tmp dir, so the root filesystem can stay read-only).
set -eu

NL='
'
CR="$(printf '\r')"

# Prints a JSON string literal; values with line breaks are rejected (they could break out of the script).
js_string() {
  printf '"%s"' "$(printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's#</#<\\/#g')"
}

validate() {
  case "$2" in
    *"$NL"*|*"$CR"*) echo "env-config: $1 contains a line break" >&2; exit 1 ;;
  esac
}

API="${API_BASE_URL:-/api}"
AUTHORITY="${OIDC_AUTHORITY:?OIDC_AUTHORITY must be set}"
CLIENT="${OIDC_CLIENT_ID:-agent-web}"
validate API_BASE_URL "$API"
validate OIDC_AUTHORITY "$AUTHORITY"
validate OIDC_CLIENT_ID "$CLIENT"

API_JS="$(js_string "$API")"
AUTHORITY_JS="$(js_string "$AUTHORITY")"
CLIENT_JS="$(js_string "$CLIENT")"

mkdir -p /tmp/runtime
printf 'window.__ENV__ = {\n  API_BASE_URL: %s,\n  OIDC_AUTHORITY: %s,\n  OIDC_CLIENT_ID: %s\n};\n' \
  "$API_JS" "$AUTHORITY_JS" "$CLIENT_JS" > /tmp/runtime/env-config.js
echo "env-config: wrote /tmp/runtime/env-config.js"
