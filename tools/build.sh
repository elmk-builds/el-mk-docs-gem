#!/usr/bin/env bash
# Build + sign EL MK Docs Gem (no Gradle). Refuses to build unless the EXISTING signing key
# opens: a silent key change forces every installed copy to be uninstalled first.
set -euo pipefail
J=/workspace/android/jdk/bin
# build-tools: kept in /tmp for speed, but the durable copy lives in /workspace
BT=/tmp/andbuild/bt/android-14
[ -x "$BT/aapt2" ] || BT=/workspace/android/bt_tmp/android-14
JAR=/workspace/android/plat_tmp/android-34-ext12/android.jar
APP=/workspace/docsgem-src/app
B=/tmp/docsgem/build
# the signing key is the one thing that must never be lost or replaced
KS=/workspace/elmk-keys/elmk-release.jks
[ -f "$KS" ] || KS=/downloads/elmk-build/keys/elmk-release.jks
[ -f "$KS" ] || KS=/tmp/elmk/elmk-release.jks
PW=/workspace/elmk-keys/keystore.pw
[ -f "$PW" ] || PW=/downloads/elmk-build/keys/keystore.pw
[ -f "$PW" ] || PW=/downloads/.elmk-signing.pw
ALIAS=elmkdocs

[ -f "$KS" ] || { echo "FATAL: keystore $KS missing. Do NOT generate a new key silently — recover it or ask main."; exit 2; }
[ -f "$PW" ] || { echo "FATAL: password file $PW missing. A new key means every install must be uninstalled first. Stop and report."; exit 2; }
"$J/keytool" -list -keystore "$KS" -alias "$ALIAS" -storepass:file "$PW" >/dev/null 2>&1 \
  || { echo "FATAL: the password in $PW does not open $KS. Refusing to build. Do NOT create a new key without telling main."; exit 3; }
echo "signing key OK: $(basename "$KS") alias=$ALIAS"

rm -rf "$B"; mkdir -p "$B/gen" "$B/classes" "$B/dex"
cd "$B"
"$BT/aapt2" compile --dir "$APP/res" -o res.zip
"$BT/aapt2" link -o base.apk -I "$JAR" --manifest "$APP/AndroidManifest.xml" res.zip \
--java gen --min-sdk-version 23 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0.0
"$J/javac" -encoding UTF-8 -source 8 -target 8 -classpath "$JAR" -d classes \
  gen/com/elmk/docsgem/R.java $(find "$APP/src" -name '*.java') 2>javac.log || {
    echo "FATAL: javac failed"; cat javac.log; exit 4; }
grep -v deprecat javac.log || true
"$BT/d8" --lib "$JAR" --min-api 23 --output dex $(find classes -name '*.class')
cp base.apk unsigned.apk && (cd dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 unsigned.apk aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-key-alias "$ALIAS" --ks-pass "file:$PW" --out docsgem-signed.apk aligned.apk
"$BT/apksigner" verify --print-certs docsgem-signed.apk | head -3
ls -l docsgem-signed.apk
sha256sum docsgem-signed.apk
