#!/usr/bin/env bash
# v1.0.0 packaging recipe, verbatim: unsigned -> zipalign -p 4096 ->
# manual apksigner sign (v1+v2+v3 requested) with the fixed keystore.
set -euo pipefail
cd "$(dirname "$0")"
BT=/home/hatch/workspace/android-sdk/build-tools/35.0.0
[ -x "$BT/apksigner" ] || BT=/home/hatch/workspace/android-sdk/build-tools/36.0.0
echo "build-tools: $BT"

# Load signing values without printing them.
while IFS='=' read -r k v; do export "SIGN_$k=$v"; done < signing/passwords.properties
KS="signing/${SIGN_KEYSTORE_FILE:-mangareader.jks}"

# Checklist (ج): prove the key opens with the recorded passwords first.
export JAVA_HOME=/home/hatch/build-tools-env/jdk21
export PATH="$JAVA_HOME/bin:$PATH"
"$JAVA_HOME/bin/keytool" -list -keystore "$KS" -storepass "$SIGN_STORE_PASSWORD" -alias "$SIGN_KEY_ALIAS" >/dev/null
echo "keystore opens + alias present"

cp app/build/outputs/apk/release/app-release-unsigned.apk packaging/unsigned-v1.4.2.apk
"$BT/zipalign" -f -p 4096 packaging/unsigned-v1.4.2.apk packaging/aligned-v1.4.2.apk
"$BT/apksigner" sign \
  --ks "$KS" --ks-key-alias "$SIGN_KEY_ALIAS" \
  --ks-pass "pass:$SIGN_STORE_PASSWORD" --key-pass "pass:$SIGN_KEY_PASSWORD" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out packaging/MangaTower-v1.4.2.apk packaging/aligned-v1.4.2.apk
echo "signed -> packaging/MangaTower-v1.4.2.apk"
