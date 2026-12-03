#!/usr/bin/env bash
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
    printf 'Run TURN installation as root on the Linux host\n' >&2
    exit 1
fi
source /opt/secure-messenger/deploy/load-env.sh
load_env /etc/secure-messenger/server.env
if [[ ! "${PUBLIC_DOMAIN:-}" =~ ^[A-Za-z0-9.-]+\.[A-Za-z]{2,}$ ]]; then
    printf 'Set PUBLIC_DOMAIN in server.env\n' >&2
    exit 1
fi
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y coturn acl
id turnserver >/dev/null
install -d -m 0750 -o root -g messenger /etc/secure-messenger
if [[ -f /etc/secure-messenger/turn.env ]]; then
    load_env /etc/secure-messenger/turn.env
fi
if [[ ! "${TURN_SECRET:-}" =~ ^[0-9a-f]{64}$ ]]; then
    TURN_SECRET=$(openssl rand -hex 32)
fi
TURN_SECRET_BASE64=$(printf '%s' "$TURN_SECRET" | base64 | tr -d '\n')
install -m 0640 -o root -g messenger /dev/null /etc/secure-messenger/turn.env
printf 'TURN_SECRET=%s\nTURN_SECRET_BASE64=%s\n' "$TURN_SECRET" "$TURN_SECRET_BASE64" > /etc/secure-messenger/turn.env
chown root:messenger /etc/secure-messenger/turn.env
chmod 0640 /etc/secure-messenger/turn.env
PUBLIC_IP="${PUBLIC_IP:-$(ip -4 route get 1.1.1.1 | awk '{for (i = 1; i <= NF; i++) if ($i == "src") print $(i + 1)}')}"
if [[ ! "$PUBLIC_IP" =~ ^[0-9.]+$ ]]; then
    printf 'Set PUBLIC_IP to the public IPv4 address\n' >&2
    exit 1
fi
CERT_ROOT="/etc/letsencrypt/live/$PUBLIC_DOMAIN"
test -f "$CERT_ROOT/fullchain.pem"
test -f "$CERT_ROOT/privkey.pem"
umask 0077
install -m 0640 -o root -g turnserver /dev/null /etc/turnserver.conf
cat > /etc/turnserver.conf <<EOF
listening-port=3478
tls-listening-port=5349
listening-ip=0.0.0.0
listening-ip=::
relay-ip=$PUBLIC_IP
realm=$PUBLIC_DOMAIN
server-name=$PUBLIC_DOMAIN
fingerprint
use-auth-secret
static-auth-secret=$TURN_SECRET
stale-nonce=600
min-port=50000
max-port=50050
user-quota=16
total-quota=100
no-multicast-peers
denied-peer-ip=127.0.0.0-127.255.255.255
denied-peer-ip=::1
denied-peer-ip=0.0.0.0-0.255.255.255
denied-peer-ip=10.0.0.0-10.255.255.255
denied-peer-ip=100.64.0.0-100.127.255.255
denied-peer-ip=169.254.0.0-169.254.255.255
denied-peer-ip=172.16.0.0-172.31.255.255
denied-peer-ip=192.168.0.0-192.168.255.255
denied-peer-ip=198.18.0.0-198.19.255.255
denied-peer-ip=fc00::-fdff:ffff:ffff:ffff:ffff:ffff:ffff:ffff
denied-peer-ip=fe80::-febf:ffff:ffff:ffff:ffff:ffff:ffff:ffff
cert=$CERT_ROOT/fullchain.pem
pkey=$CERT_ROOT/privkey.pem
no-tlsv1
no-tlsv1_1
no-cli
syslog
EOF
printf 'TURNSERVER_ENABLED=1\n' > /etc/default/coturn
/opt/secure-messenger/deploy/turn-tls-acl.sh
install -m 0644 /opt/secure-messenger/deploy/secure-messenger.service /etc/systemd/system/secure-messenger.service
install -d -m 0755 /etc/letsencrypt/renewal-hooks/deploy
install -m 0700 /opt/secure-messenger/deploy/turn-tls-acl.sh /etc/letsencrypt/renewal-hooks/deploy/ami-turn-tls-acl.sh
ufw allow 3478/udp comment 'Ami TURN UDP'
ufw allow 5349/tcp comment 'Ami TURN TLS'
ufw allow 50000:50050/udp comment 'Ami TURN relay'
systemctl daemon-reload
systemctl enable coturn.service
systemctl restart coturn.service
systemctl restart secure-messenger.service
systemctl is-active --quiet coturn.service
systemctl is-active --quiet secure-messenger.service
for attempt in $(seq 1 30); do
    if curl --fail --silent --show-error "https://$PUBLIC_DOMAIN:8443/v1/health"; then
        printf '\nTURN and messenger services are active\n'
        exit 0
    fi
    sleep 1
done
printf 'Messenger health check failed\n' >&2
exit 1
