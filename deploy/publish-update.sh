#!/usr/bin/env bash
set -euo pipefail
if [[ $EUID -ne 0 ]]; then
    printf 'Run update publishing as root on the Linux host\n' >&2
    exit 1
fi
VARIANT=${1:?Usage: publish-update.sh a|b APK VERSION_CODE VERSION_NAME}
APK=${2:?APK path is required}
VERSION_CODE=${3:?Version code is required}
VERSION_NAME=${4:?Version name is required}
[[ "$VARIANT" == "a" || "$VARIANT" == "b" || "$VARIANT" == "testa" || "$VARIANT" == "testb" ]] || { printf 'Variant must be a, b, testa or testb\n' >&2; exit 1; }
[[ "$VERSION_CODE" =~ ^[0-9]+$ ]] || { printf 'Version code must be numeric\n' >&2; exit 1; }
[[ "$VERSION_NAME" =~ ^[0-9A-Za-z._-]{1,40}$ ]] || { printf 'Invalid version name\n' >&2; exit 1; }
[[ -f "$APK" ]] || { printf 'APK not found\n' >&2; exit 1; }
ROOT=/var/lib/secure-messenger/updates
install -d -m 0755 "$ROOT"
SHA256=$(sha256sum "$APK" | awk '{print $1}')
SIZE=$(stat -c %s "$APK")
APK_TEMP="$ROOT/.$VARIANT.apk.$$.tmp"
JSON_TEMP="$ROOT/.$VARIANT.json.$$.tmp"
trap 'rm -f "$APK_TEMP" "$JSON_TEMP"' EXIT
cp "$APK" "$APK_TEMP"
chmod 0644 "$APK_TEMP"
python3 - "$JSON_TEMP" "$VARIANT" "$VERSION_CODE" "$VERSION_NAME" "$SHA256" "$SIZE" <<'PY'
import json
import sys
path, variant, code, name, digest, size = sys.argv[1:]
with open(path, "w", encoding="utf-8") as output:
    json.dump({
        "variant": variant,
        "versionCode": int(code),
        "versionName": name,
        "sha256": digest,
        "sizeBytes": int(size),
    }, output, separators=(",", ":"))
PY
chmod 0644 "$JSON_TEMP"
mv "$APK_TEMP" "$ROOT/$VARIANT.apk"
mv "$JSON_TEMP" "$ROOT/$VARIANT.json"
printf 'Published Ami %s version %s (%s): %s bytes\n' "$VARIANT" "$VERSION_NAME" "$VERSION_CODE" "$SIZE"
