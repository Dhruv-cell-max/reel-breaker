#!/usr/bin/env bash
# Verify the APK's signature and print what it declares, as an annotation.
set -euo pipefail
apk="$1"
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
report=$(
  "$tools/apksigner" verify --verbose --print-certs "$apk" 2>&1 |
    grep -E "^Verifies|Verified using .*: true|certificate (DN|SHA-256)" || echo "SIGNATURE CHECK FAILED"
  "$tools/aapt2" dump badging "$apk" |
    grep -iE "^package:|sdkversion|^uses-permission|^application-label:"
  "$tools/aapt2" dump xmltree --file AndroidManifest.xml "$apk" |
    grep -E "BIND_ACCESSIBILITY_SERVICE|allowBackup|debuggable|:exported" | sed 's/^ *//; s/(0x[0-9a-f]*)//; s/http[^ ]*res\/android://'
)
report=${report//'%'/'%25'}
report=${report//$'\n'/'%0A'}
echo "::notice title=apk::${report:0:3900}"
