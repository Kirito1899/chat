#!/usr/bin/env bash
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
    printf 'Run migration import as root\n' >&2
    exit 1
fi
IMPORT_DATABASE="${IMPORT_DATABASE:-secure_messenger_import}"
if [[ ! "$IMPORT_DATABASE" =~ ^[a-z_][a-z0-9_]*$ ]]; then
    printf 'Invalid import database name\n' >&2
    exit 1
fi
test -s /tmp/ami-migration.pg
test -f /tmp/ami-media-migration.tar.gz
source /opt/secure-messenger/deploy/load-env.sh
load_env /etc/secure-messenger/server.env
export PGPASSWORD="$DATABASE_PASSWORD"
EXISTS=$(runuser -u postgres -- psql -tAqc "SELECT 1 FROM pg_database WHERE datname = '$IMPORT_DATABASE'")
if [[ "$EXISTS" == "1" ]]; then
    TABLES=$(runuser -u postgres -- psql -tAqc "SELECT count(*) FROM pg_tables WHERE schemaname = 'public'" "$IMPORT_DATABASE")
    if [[ "$TABLES" != "0" ]]; then
        printf 'Import database is not empty; refusing to overwrite it\n' >&2
        exit 1
    fi
else
    runuser -u postgres -- psql --quiet -c "CREATE DATABASE $IMPORT_DATABASE OWNER $DATABASE_USER"
fi
runuser -u postgres -- pg_restore --exit-on-error --dbname "$IMPORT_DATABASE" /tmp/ami-migration.pg
install -d -m 0750 -o messenger -g messenger /var/lib/secure-messenger/media
tar -xzf /tmp/ami-media-migration.tar.gz -C /var/lib/secure-messenger
chown -R messenger:messenger /var/lib/secure-messenger/media
install -m 0640 -o root -g messenger /dev/null /etc/secure-messenger/database.env
printf 'DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/%s\nMEDIA_STORAGE_PATH=/var/lib/secure-messenger/media\n' "$IMPORT_DATABASE" > /etc/secure-messenger/database.env
install -m 0644 /opt/secure-messenger/deploy/secure-messenger.service /etc/systemd/system/secure-messenger.service
systemctl daemon-reload
systemctl restart secure-messenger.service
for attempt in $(seq 1 30); do
    if curl --fail --silent "https://$PUBLIC_DOMAIN/v1/health" >/dev/null; then
        psql -h 127.0.0.1 -U "$DATABASE_USER" -d "$IMPORT_DATABASE" -tAqc "SELECT 'accounts=' || (SELECT count(*) FROM accounts) || ', invites=' || (SELECT count(*) FROM invites) || ', queued=' || (SELECT count(*) FROM message_queue) || ', media=' || (SELECT count(*) FROM media_objects)"
        exit 0
    fi
    sleep 1
done
printf 'Imported server health check failed\n' >&2
exit 1
