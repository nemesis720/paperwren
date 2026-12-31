#!/usr/bin/env bash
# Builds gust.apk from this folder with Ubuntu's own Android tools:
#   sudo apt install aapt apksigner zipalign android-framework-res dalvik-exchange libandroid-23-java default-jdk
# Signing: set KEYSTORE and KEYSTORE_PASSWORD, or it makes a throwaway test key.
set -euo pipefail
cd "$(dirname "$0")"; rm -rf out; mkdir -p out/{gen,stubs,classes,tests}
SDK=/usr/lib/android-sdk/platforms/android-23/android.jar
FRAMEWORK=$(find /usr/share -name framework-res.apk | head -1)
aapt2 compile --dir res -o out/res.zip
aapt2 link -o out/raw.apk -I "$FRAMEWORK" --manifest AndroidManifest.xml -A assets --java out/gen out/res.zip
J=(javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -proc:none)
"${J[@]}" -bootclasspath "$SDK" -d out/stubs $(find stubs -name '*.java')
"${J[@]}" -bootclasspath "$SDK:out/stubs" -d out/classes $(find src out/gen -name '*.java')
"${J[@]}" -bootclasspath "$SDK:out/stubs:out/classes" -d out/tests tests/Tests.java
java -cp "out/tests:out/classes:$SDK" io.github.nemesis720.gust.Tests
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/classes
test -s out/classes.dex
(cd out && zip -q raw.apk classes.dex && zipalign -f 4 raw.apk aligned.apk)
if [ -z "${KEYSTORE:-}" ]; then
  KEYSTORE=out/test.jks KEYSTORE_PASSWORD=throwaway
  keytool -genkeypair -alias gust -keystore $KEYSTORE -storepass $KEYSTORE_PASSWORD -keyalg RSA -keysize 3072 -validity 10000 -dname CN=Test 2>/dev/null
fi
export KEYSTORE_PASSWORD
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASSWORD --out gust.apk out/aligned.apk
rm -f gust.apk.idsig
# The promise: this list may never grow by accident, and the internet may never be on it.
WANT="android.permission.FOREGROUND_SERVICE android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK"
GOT=$(aapt dump permissions gust.apk | sed -n "s/^uses-permission[^:]*: name='\([^']*\)'.*/\1/p" | sort | xargs)
[ "$GOT" = "$WANT" ] || { echo "Permissions changed: $GOT"; rm gust.apk; exit 1; }
echo "gust.apk  $(stat -c %s gust.apk) bytes, permissions as promised"
