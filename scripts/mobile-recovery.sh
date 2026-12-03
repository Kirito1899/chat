#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
export MSYS2_ARG_CONV_EXCL='*'
export JAVA_HOME="${JAVA_HOME:-C:/Program Files/Android/Android Studio/jbr}"
export PATH="$JAVA_HOME/bin:$PATH"
SSH_HOST="${SSH_HOST:-87.247.142.137}"
DOMAIN="${DOMAIN:-ami.87.247.142.137.sslip.io}"
KNOWN_HOSTS="${KNOWN_HOSTS:-.local/server-87-247-142-137-known-hosts}"
BASE="https://$DOMAIN/"
ADB="${ADB:-/c/Users/aleks/AppData/Local/Android/Sdk/platform-tools/adb.exe}"
RUN_ID="$(date +%s | tail -c 9)"
USERNAME="mobile_$RUN_ID"
PASSWORD="Device-UI-Password-1"
NEW_PASSWORD="Mobile-Recovery-Pass-2"
A_SUFFIX=".moba$RUN_ID"
B_SUFFIX=".mobb$RUN_ID"
A_PACKAGE="dev.securemessenger$A_SUFFIX"
B_PACKAGE="dev.securemessenger$B_SUFFIX"
CREATED=false

run_remote() {
    ssh -i .local/deploy-key -o BatchMode=yes -o StrictHostKeyChecking=yes \
        -o UserKnownHostsFile="$ROOT/$KNOWN_HOSTS" "root@$SSH_HOST" "$@"
}
restore_network() {
    if [[ "${WIFI_STATE:-1}" == "1" ]]; then "$ADB" shell svc wifi enable >/dev/null; else "$ADB" shell svc wifi disable >/dev/null; fi
    if [[ "${MOBILE_STATE:-1}" == "1" ]]; then "$ADB" shell svc data enable >/dev/null; else "$ADB" shell svc data disable >/dev/null; fi
}
cleanup() {
    if [[ "$CREATED" == "true" ]]; then run_remote "/opt/secure-messenger/deploy/lock-test-account.sh $USERNAME" || true; fi
    restore_network || true
}
trap cleanup EXIT

EMAIL=$(run_remote "/opt/secure-messenger/deploy/create-test-account.sh $USERNAME '$PASSWORD'")
CREATED=true
EMAIL="${EMAIL//$'\r'/}"
CLIENT_SUFFIX="$A_SUFFIX" API_BASE_URL="$BASE" API_FALLBACK_URL="https://$DOMAIN:8443/" CALLS_ENABLED=false bash scripts/build-release.sh
cp app/build/outputs/apk/release/app-release.apk .local/mobile-a.apk
CLIENT_SUFFIX="$B_SUFFIX" API_BASE_URL="$BASE" API_FALLBACK_URL="https://$DOMAIN:8443/" CALLS_ENABLED=false bash scripts/build-release.sh
cp app/build/outputs/apk/release/app-release.apk .local/mobile-b.apk
install_apk() {
    "$ADB" shell input keyevent KEYCODE_WAKEUP
    "$ADB" shell wm dismiss-keyguard
    for attempt in 1 2 3; do
        if "$ADB" install -r "$1"; then return 0; fi
        sleep 5
    done
    return 1
}
install_apk .local/mobile-a.apk
install_apk .local/mobile-b.apk
"$ADB" shell pm grant "$A_PACKAGE" android.permission.POST_NOTIFICATIONS
"$ADB" shell pm grant "$B_PACKAGE" android.permission.POST_NOTIFICATIONS
WIFI_STATE=$("$ADB" shell settings get global wifi_on | tr -d '\r')
MOBILE_STATE=$("$ADB" shell settings get global mobile_data | tr -d '\r')
"$ADB" shell svc wifi disable
"$ADB" shell svc data enable
sleep 10
export ADB="$(cygpath -m "$ADB")"

python scripts/android-ui.py check_server "$A_PACKAGE"
printf 'Mobile server availability button passed\n'
python scripts/android-ui.py login "$A_PACKAGE" "$EMAIL" "$USERNAME" "$PASSWORD"
printf 'Mobile login on first release client passed\n'
RECOVERY_EPOCH=$(date +%s)
python scripts/android-ui.py recover "$B_PACKAGE" "$EMAIL"
CODE=$(run_remote "source /opt/secure-messenger/deploy/load-env.sh; load_env /etc/secure-messenger/server.env; export AFTER_EPOCH='$RECOVERY_EPOCH' EXPECTED_SUBJECT='Восстановление доступа' SMTP_HOST SMTP_USERNAME SMTP_PASSWORD; python3 /opt/secure-messenger/deploy/imap-code.py")
CODE="${CODE//$'\r'/}"
python scripts/android-ui.py reset "$CODE" "$NEW_PASSWORD"
python scripts/android-ui.py login "$B_PACKAGE" "$EMAIL" "$USERNAME" "$NEW_PASSWORD"
printf 'Mobile email recovery and login on second release client passed\n'
