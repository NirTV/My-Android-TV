#!/bin/bash
# Builds dist/NirTV.apk. Needs: aapt, dalvik-exchange, zipalign, apksigner (Debian and Ubuntu packages), a JDK.
# Signed with $NIRTV_KEYSTORE and $NIRTV_KEYSTORE_PASSWORD (alias nirtv). Without them with a new key of your own,
# in debug.jks: Android then takes it for another app than the released one, and updates of one do not fit the other.
set -euo pipefail
cd "$(dirname "$0")"
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
# API 34 classes and resources.
api=lib/android-all.jar
[ -f "$api" ] || { mkdir -p lib; curl -fsSo "$api" https://repo1.maven.org/maven2/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar; }
if [ -z "${NIRTV_KEYSTORE:-}" ]; then
  NIRTV_KEYSTORE=debug.jks; export NIRTV_KEYSTORE_PASSWORD=android
  [ -f debug.jks ] || keytool -genkeypair -keystore debug.jks -storepass android -alias nirtv -keyalg RSA -keysize 2048 -validity 10000 -dname CN=debug
fi
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
mkdir -p "$out/classes" "$out/gen" dist
aapt package -f -m -J "$out/gen" -M app/AndroidManifest.xml -S app/res -I "$api"
javac -Xlint:-options --release 8 -cp "$api" -d "$out/classes" -encoding UTF-8 app/src/io/github/nirtv/home/*.java "$out"/gen/io/github/nirtv/home/R.java
dalvik-exchange --dex --min-sdk-version=26 --output="$out/classes.dex" "$out/classes"
aapt package -f -M app/AndroidManifest.xml -S app/res -A app/assets -I "$api" -0 arsc -F "$out/raw.apk"
(cd "$out" && aapt add raw.apk classes.dex >/dev/null)
zipalign -f -p 4 "$out/raw.apk" "$out/aligned.apk"
apksigner sign --ks "$NIRTV_KEYSTORE" --ks-pass env:NIRTV_KEYSTORE_PASSWORD --ks-key-alias nirtv --min-sdk-version 26 --out dist/NirTV.apk "$out/aligned.apk"
rm -f dist/*.idsig
apksigner verify --min-sdk-version 26 dist/NirTV.apk
