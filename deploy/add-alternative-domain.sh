#!/usr/bin/env bash
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
    printf 'Run alternative domain setup as root\n' >&2
    exit 1
fi
source /opt/secure-messenger/deploy/load-env.sh
load_env /etc/secure-messenger/server.env
load_env /etc/secure-messenger/https.env
if [[ ! "${ALTERNATIVE_PUBLIC_DOMAIN:-}" =~ ^[A-Za-z0-9.-]+\.[A-Za-z]{2,}$ ]]; then
    printf 'Set ALTERNATIVE_PUBLIC_DOMAIN in /etc/secure-messenger/https.env\n' >&2
    exit 1
fi
PUBLIC_IP=$(ip -4 route get 1.1.1.1 | awk '{for (i = 1; i <= NF; i++) if ($i == "src") print $(i + 1)}')
python3 - "$ALTERNATIVE_PUBLIC_DOMAIN" "$PUBLIC_IP" <<'PY'
import socket
import sys

addresses = {row[4][0] for row in socket.getaddrinfo(sys.argv[1], 443, type=socket.SOCK_STREAM)}
if sys.argv[2] not in addresses:
    raise SystemExit("Alternative domain does not resolve to this server")
PY
systemctl stop nginx.service
trap 'systemctl start nginx.service' EXIT
certbot certonly --standalone --expand --preferred-challenges http \
    --domain "$PUBLIC_DOMAIN" --domain "$ALTERNATIVE_PUBLIC_DOMAIN" \
    --email "$LETSENCRYPT_EMAIL" --agree-tos --non-interactive
/opt/secure-messenger/deploy/convert-tls.sh
/opt/secure-messenger/deploy/turn-tls-acl.sh
/opt/secure-messenger/deploy/install-https-443.sh
curl --fail --silent --show-error "https://$ALTERNATIVE_PUBLIC_DOMAIN/v1/health"
printf '\nAlternative domain is active\n'
