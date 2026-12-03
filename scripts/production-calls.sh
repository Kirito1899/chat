#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
export MSYS2_ARG_CONV_EXCL='*'
export JAVA_HOME="${JAVA_HOME:-C:/Program Files/Android/Android Studio/jbr}"
export PATH="$JAVA_HOME/bin:$PATH"
SSH_HOST="${SSH_HOST:-87.247.142.137}"
SSH_USER="${SSH_USER:-root}"
KNOWN_HOSTS="${KNOWN_HOSTS:-$ROOT/.local/server-87-247-142-137-known-hosts}"
DOMAIN="${DOMAIN:-ami.87.247.142.137.sslip.io}"
BASE="https://$DOMAIN:8443/"
ADB="${ADB:-/c/Users/aleks/AppData/Local/Android/Sdk/platform-tools/adb.exe}"
PASSWORD="Device-UI-Password-1"
RUN_ID="$(date +%s | tail -c 9)"
USER_A="prod_a_$RUN_ID"
USER_B="prod_b_$RUN_ID"
A_SUFFIX=".calla$RUN_ID"
B_SUFFIX=".callb$RUN_ID"
A_PACKAGE="dev.securemessenger$A_SUFFIX"
B_PACKAGE="dev.securemessenger$B_SUFFIX"
CREATED_A=false
CREATED_B=false

run_remote() {
    ssh -i .local/deploy-key -o BatchMode=yes -o StrictHostKeyChecking=yes \
        -o UserKnownHostsFile="$KNOWN_HOSTS" "$SSH_USER@$SSH_HOST" "$@"
}
cleanup() {
    if [[ "$CREATED_A" == "true" ]]; then run_remote "/opt/secure-messenger/deploy/lock-test-account.sh $USER_A" || true; fi
    if [[ "$CREATED_B" == "true" ]]; then run_remote "/opt/secure-messenger/deploy/lock-test-account.sh $USER_B" || true; fi
}
trap cleanup EXIT

BUILD_VARIANT="${BUILD_VARIANT:-release}"
if [[ "$BUILD_VARIANT" != "debug" && "$BUILD_VARIANT" != "release" ]]; then
    printf 'BUILD_VARIANT must be debug or release\n' >&2
    exit 1
fi
build_client() {
    if [[ "$BUILD_VARIANT" == "debug" ]]; then
        ./gradlew assembleDebug -PCLIENT_SUFFIX="$1" -PAPI_BASE_URL="$BASE"
        cp app/build/outputs/apk/debug/app-debug.apk "$2"
    else
        CLIENT_SUFFIX="$1" API_BASE_URL="$BASE" CALLS_ENABLED=true bash scripts/build-release.sh
        cp app/build/outputs/apk/release/app-release.apk "$2"
    fi
}
build_client "$A_SUFFIX" .local/call-a.apk
build_client "$B_SUFFIX" .local/call-b.apk
install_apk() {
    "$ADB" shell input keyevent KEYCODE_WAKEUP
    "$ADB" shell wm dismiss-keyguard
    for attempt in 1 2 3; do
        if "$ADB" install -r "$1"; then return 0; fi
        sleep 5
    done
    return 1
}
install_apk .local/call-a.apk
install_apk .local/call-b.apk
for package in "$A_PACKAGE" "$B_PACKAGE"; do
    "$ADB" shell pm grant "$package" android.permission.CAMERA
    "$ADB" shell pm grant "$package" android.permission.RECORD_AUDIO
    "$ADB" shell pm grant "$package" android.permission.POST_NOTIFICATIONS
done

EMAIL_A=$(run_remote "/opt/secure-messenger/deploy/create-test-account.sh $USER_A '$PASSWORD'")
CREATED_A=true
EMAIL_B=$(run_remote "/opt/secure-messenger/deploy/create-test-account.sh $USER_B '$PASSWORD'")
CREATED_B=true
EMAIL_A="${EMAIL_A//$'\r'/}"
EMAIL_B="${EMAIL_B//$'\r'/}"

export ADB="$(cygpath -m "$ADB")"
LOGCAT_START="$("$ADB" shell "date '+%m-%d %H:%M:%S.000'" | tr -d '\r')"

python scripts/android-ui.py login "$A_PACKAGE" "$EMAIL_A" "$USER_A" "$PASSWORD"
python scripts/android-ui.py login "$B_PACKAGE" "$EMAIL_B" "$USER_B" "$PASSWORD"
python scripts/android-ui.py open_chat "$A_PACKAGE" "$USER_B"
python scripts/android-ui.py call
python scripts/android-ui.py accept_call "$B_PACKAGE" "$USER_A"
python scripts/android-ui.py call_active
python scripts/android-ui.py start "$A_PACKAGE"
python scripts/android-ui.py call_active
python scripts/android-ui.py call_controls
sleep 5
python scripts/android-ui.py end_call
python scripts/android-ui.py list "$B_PACKAGE"

A_PID=$("$ADB" shell pidof -s "$A_PACKAGE" | tr -d '\r')
B_PID=$("$ADB" shell pidof -s "$B_PACKAGE" | tr -d '\r')
"$ADB" logcat -d -v threadtime -T "$LOGCAT_START" > .local/call-logcat.txt
python - "$A_PID" "$B_PID" <<'PY'
from pathlib import Path
import sys

lines = Path(".local/call-logcat.txt").read_text(encoding="utf-8", errors="replace").splitlines()
for label, pid in zip(("A", "B"), sys.argv[1:]):
    own = [line for line in lines if f" {pid} " in line]
    for marker in ("Remote video track received", "Remote audio track received", "Relay-only ICE connection verified"):
        if not any(marker in line for line in own):
            raise SystemExit(f"Missing {marker!r} for client {label}")
text = "\n".join(lines)
for forbidden in ("FATAL EXCEPTION", "Fatal signal", "v=0\\r\\n", "a=candidate:", "candidate:1 "):
    if forbidden in text:
        raise SystemExit(f"Sensitive or fatal log entry found: {forbidden}")
print("Both release clients received remote audio/video and verified relay-only ICE")
PY

printf 'Production WebRTC call, controls, hangup and privacy checks passed\n'
