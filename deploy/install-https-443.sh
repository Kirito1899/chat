#!/usr/bin/env bash
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
    printf 'Run HTTPS 443 installation as root\n' >&2
    exit 1
fi
source /opt/secure-messenger/deploy/load-env.sh
load_env /etc/secure-messenger/server.env
if [[ -f /etc/secure-messenger/https.env ]]; then
    load_env /etc/secure-messenger/https.env
fi
if [[ ! "${PUBLIC_DOMAIN:-}" =~ ^[A-Za-z0-9.-]+\.[A-Za-z]{2,}$ ]]; then
    printf 'Set PUBLIC_DOMAIN in server.env\n' >&2
    exit 1
fi
CERT_ROOT="/etc/letsencrypt/live/$PUBLIC_DOMAIN"
test -f "$CERT_ROOT/fullchain.pem"
test -f "$CERT_ROOT/privkey.pem"
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y --no-install-recommends nginx
install -d -m 0755 /etc/nginx/sites-available /etc/nginx/sites-enabled /etc/nginx/conf.d
cat > /etc/nginx/conf.d/ami-websocket.conf <<'EOF'
map $http_upgrade $ami_connection_upgrade {
    default upgrade;
    '' close;
}
EOF
cat > /etc/nginx/sites-available/ami <<EOF
server {
    listen 443 ssl;
    listen [::]:443 ssl;
    server_name $PUBLIC_DOMAIN ${ALTERNATIVE_PUBLIC_DOMAIN:-};
    ssl_certificate $CERT_ROOT/fullchain.pem;
    ssl_certificate_key $CERT_ROOT/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;
    ssl_session_cache shared:AmiTLS:10m;
    client_max_body_size 2m;
    access_log off;
    error_log /var/log/nginx/ami-error.log warn;

    location / {
        proxy_pass https://127.0.0.1:8443;
        proxy_http_version 1.1;
        proxy_ssl_server_name on;
        proxy_ssl_name $PUBLIC_DOMAIN;
        proxy_ssl_verify on;
        proxy_ssl_trusted_certificate /etc/ssl/certs/ca-certificates.crt;
        proxy_ssl_verify_depth 3;
        proxy_set_header Host \$host;
        proxy_set_header X-Forwarded-Proto https;
        proxy_set_header X-Forwarded-For \$remote_addr;
        proxy_set_header Upgrade \$http_upgrade;
        proxy_set_header Connection \$ami_connection_upgrade;
        proxy_read_timeout 3600s;
        proxy_send_timeout 3600s;
    }
}
EOF
ln -sfn /etc/nginx/sites-available/ami /etc/nginx/sites-enabled/ami
install -d -m 0755 /etc/letsencrypt/renewal-hooks/pre /etc/letsencrypt/renewal-hooks/post /etc/letsencrypt/renewal-hooks/deploy
printf '#!/bin/sh\nsystemctl stop nginx.service\n' > /etc/letsencrypt/renewal-hooks/pre/ami-nginx-stop.sh
printf '#!/bin/sh\nsystemctl start nginx.service\n' > /etc/letsencrypt/renewal-hooks/post/ami-nginx-start.sh
printf '#!/bin/sh\nnginx -t || exit 1\nif systemctl is-active --quiet nginx.service; then systemctl reload nginx.service; else systemctl start nginx.service; fi\n' > /etc/letsencrypt/renewal-hooks/deploy/ami-nginx-reload.sh
chmod 0700 /etc/letsencrypt/renewal-hooks/pre/ami-nginx-stop.sh /etc/letsencrypt/renewal-hooks/post/ami-nginx-start.sh /etc/letsencrypt/renewal-hooks/deploy/ami-nginx-reload.sh
nginx -t
ufw allow 443/tcp comment 'Ami HTTPS'
systemctl enable nginx.service
systemctl restart nginx.service
systemctl is-active --quiet nginx.service
systemctl is-active --quiet secure-messenger.service
for attempt in $(seq 1 20); do
    if curl --fail --silent --show-error "https://$PUBLIC_DOMAIN/v1/health"; then
        printf '\nHTTPS 443 is active\n'
        exit 0
    fi
    sleep 1
done
exit 1
