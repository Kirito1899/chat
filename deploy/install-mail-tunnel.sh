#!/usr/bin/env bash
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
    printf 'Run mail tunnel setup as root\n' >&2
    exit 1
fi
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y --no-install-recommends autossh
if [[ ! -f /etc/secure-messenger/mail-tunnel-key ]]; then
    ssh-keygen -q -t ed25519 -N '' -C ami-mail-tunnel -f /etc/secure-messenger/mail-tunnel-key
fi
chown root:messenger /etc/secure-messenger/mail-tunnel-key
chmod 0640 /etc/secure-messenger/mail-tunnel-key
test -s /etc/secure-messenger/mail-tunnel-known-hosts
install -m 0644 /opt/secure-messenger/deploy/mail-tunnel.service /etc/systemd/system/ami-mail-tunnel.service
if ! awk '$1 == "127.0.0.1" && $2 == "smtp.yandex.ru" { found = 1 } END { exit !found }' /etc/hosts; then
    printf '127.0.0.1 smtp.yandex.ru\n' >> /etc/hosts
fi
install -m 0640 -o root -g messenger /dev/null /etc/secure-messenger/smtp-override.env
printf 'SMTP_HOST=smtp.yandex.ru\nSMTP_PORT=1025\nSMTP_STARTTLS=true\nSMTP_SSL=false\n' > /etc/secure-messenger/smtp-override.env
install -m 0644 /opt/secure-messenger/deploy/secure-messenger.service /etc/systemd/system/secure-messenger.service
systemctl daemon-reload
systemctl enable ami-mail-tunnel.service
systemctl restart ami-mail-tunnel.service
systemctl is-active --quiet ami-mail-tunnel.service
for attempt in $(seq 1 20); do
    if timeout 5 bash -c 'exec 3<>/dev/tcp/127.0.0.1/1025'; then
        systemctl restart secure-messenger.service
        source /opt/secure-messenger/deploy/load-env.sh
        load_env /etc/secure-messenger/server.env
        for health_attempt in $(seq 1 30); do
            if curl --fail --silent "https://$PUBLIC_DOMAIN:8443/v1/health" >/dev/null; then break; fi
            sleep 1
        done
        printf 'Restricted SMTP tunnel is active\n'
        exit 0
    fi
    sleep 1
done
printf 'SMTP tunnel did not open\n' >&2
exit 1
