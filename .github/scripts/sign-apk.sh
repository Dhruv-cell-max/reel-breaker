#!/usr/bin/env bash
# Sign an APK with the key in REELGUARD_KEYSTORE_FILE, replacing the debug signature the build gave
# it. Passwords are read from the environment so that they never appear on a command line.
# Usage: sign-apk.sh <in.apk> <out.apk>
set -euo pipefail
: "${REELGUARD_KEYSTORE_FILE:?}" "${REELGUARD_KEYSTORE_PASSWORD:?}"
: "${REELGUARD_KEY_ALIAS:?}" "${REELGUARD_KEY_PASSWORD:?}"
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
"$tools/apksigner" sign \
  --ks "$REELGUARD_KEYSTORE_FILE" --ks-pass env:REELGUARD_KEYSTORE_PASSWORD \
  --ks-key-alias "$REELGUARD_KEY_ALIAS" --key-pass env:REELGUARD_KEY_PASSWORD \
  --v4-signing-enabled false --out "$2" "$1"
"$tools/apksigner" verify "$2"
"$tools/zipalign" -c -p 4 "$2"
