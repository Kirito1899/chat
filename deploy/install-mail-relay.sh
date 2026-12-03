#!/usr/bin/env bash
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
    printf 'Run mail relay setup as root\n' >&2
    exit 1
fi
if [[ -z "${MAIL_TUNNEL_PUBLIC_KEY:-}" ]]; then
    printf 'MAIL_TUNNEL_PUBLIC_KEY is required\n' >&2
    exit 1
fi
if [[ "$MAIL_TUNNEL_PUBLIC_KEY" != ssh-ed25519\ * ]]; then
    printf 'Only an Ed25519 public key is accepted\n' >&2
    exit 1
fi
if ! id ami-mail-relay >/dev/null 2>&1; then
    useradd --system --home-dir /var/lib/ami-mail-relay --shell /usr/sbin/nologin ami-mail-relay
fi
install -d -m 0700 -o ami-mail-relay -g ami-mail-relay /var/lib/ami-mail-relay /var/lib/ami-mail-relay/.ssh
install -m 0600 -o ami-mail-relay -g ami-mail-relay /dev/null /var/lib/ami-mail-relay/.ssh/authorized_keys
printf 'no-pty,no-agent-forwarding,no-X11-forwarding,permitopen="smtp.yandex.ru:587" %s\n' "$MAIL_TUNNEL_PUBLIC_KEY" > /var/lib/ami-mail-relay/.ssh/authorized_keys
cat > /etc/ssh/sshd_config.d/ami-mail-relay.conf <<'EOF'
Match User ami-mail-relay
    AllowTcpForwarding local
    PermitOpen smtp.yandex.ru:587
    PermitTTY no
    X11Forwarding no
    PermitTunnel no
EOF
sshd -t
systemctl reload ssh.service
printf 'Restricted mail relay account is ready\n'
