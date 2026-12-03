#!/usr/bin/env bash
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
    printf 'Run TURN TLS ACL setup as root\n' >&2
    exit 1
fi
source /opt/secure-messenger/deploy/load-env.sh
load_env /etc/secure-messenger/server.env
if [[ ! "${PUBLIC_DOMAIN:-}" =~ ^[A-Za-z0-9.-]+\.[A-Za-z]{2,}$ ]]; then
    printf 'Set PUBLIC_DOMAIN in server.env\n' >&2
    exit 1
fi
id turnserver >/dev/null
CERT_ROOT="/etc/letsencrypt/live/$PUBLIC_DOMAIN"
test -f "$CERT_ROOT/fullchain.pem"
test -f "$CERT_ROOT/privkey.pem"
setfacl -m u:turnserver:rx /etc/letsencrypt/live /etc/letsencrypt/archive
setfacl -m u:turnserver:rx "$CERT_ROOT"
setfacl -m u:turnserver:r "$CERT_ROOT/fullchain.pem" "$CERT_ROOT/privkey.pem"
if systemctl is-active --quiet coturn.service; then
    systemctl restart coturn.service
fi
