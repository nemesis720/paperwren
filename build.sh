#!/usr/bin/env bash
# Builds gust.apk from this folder with Ubuntu's own Android tools:
#   sudo apt install aapt apksigner zipalign android-framework-res dalvik-exchange libandroid-23-java default-jdk
# Signing: PaperWren's own key, from KEYSTORE and KEYSTORE_PASSWORD or from ~/.gust-signing (unzip Gust-signing-key.zip there).
# Without it you get "PaperWren test", a separate app with a test key that is kept, so that each test build updates the last.
set -euo pipefail
cd "$(dirname "$0")"; rm -rf out; mkdir -p out/{gen,stubs,classes,tests}
# The public fingerprint of the key behind every release since 0.1. Phones only update PaperWren when it is the same.
CERT=f5a57203d678e891972674593b9419b6aaa2f3e3ba7ecb850816b2daf0ba7c3e
KEYS=${GUST_KEYS:-$HOME/.gust-signing}
if [ -z "${KEYSTORE:-}" ] && [ -f "$KEYS/gust-release.jks" ]; then
  KEYSTORE=$KEYS/gust-release.jks
  KEYSTORE_PASSWORD=${KEYSTORE_PASSWORD:-$(sed -n 's/^Password: //p' "$KEYS/README.txt" | tr -d '\r')}
fi
cp AndroidManifest.xml out/AndroidManifest.xml
if [ -n "${KEYSTORE:-}" ]; then RELEASE=1 NAME=()
elif [ -n "${RELEASE_ONLY:-}" ]; then echo "No release key found"; exit 1
else
  RELEASE= NAME=(--rename-manifest-package io.github.nemesis720.gust.test)
  sed -i 's/android:label="PaperWren"/android:label="PaperWren test"/' out/AndroidManifest.xml
  KEYSTORE=$KEYS/test.jks KEYSTORE_PASSWORD=throwaway
  if [ ! -f "$KEYSTORE" ]; then
    mkdir -p "$KEYS"; chmod 700 "$KEYS"
    keytool -genkeypair -alias gust -keystore "$KEYSTORE" -storepass $KEYSTORE_PASSWORD -keyalg RSA -keysize 3072 -validity 10000 -dname CN=Test 2>/dev/null
  fi
fi
SDK=/usr/lib/android-sdk/platforms/android-23/android.jar
FRAMEWORK=$(find /usr/share -name framework-res.apk | head -1)
aapt2 compile --dir res -o out/res.zip
aapt2 link -o out/raw.apk -I "$FRAMEWORK" --manifest out/AndroidManifest.xml "${NAME[@]}" -A assets --java out/gen out/res.zip
J=(javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -proc:none)
"${J[@]}" -bootclasspath "$SDK" -d out/stubs $(find stubs -name '*.java')
"${J[@]}" -bootclasspath "$SDK:out/stubs" -d out/classes $(find src out/gen -name '*.java')
"${J[@]}" -bootclasspath "$SDK:out/stubs:out/classes" -d out/tests tests/Tests.java
java -cp "out/tests:out/classes:$SDK" io.github.nemesis720.gust.Tests
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/classes
test -s out/classes.dex
(cd out && zip -q raw.apk classes.dex && zipalign -f 4 raw.apk aligned.apk)
export KEYSTORE_PASSWORD
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASSWORD --out gust.apk out/aligned.apk
rm -f gust.apk.idsig
if [ -n "$RELEASE" ] && ! apksigner verify --print-certs gust.apk | grep "certificate SHA-256 digest: $CERT" >/dev/null; then
  echo "This is not the key PaperWren is released with, so phones would refuse the update"; rm gust.apk; exit 1
fi
# The promise: this list may never grow by accident, and the internet may never be on it.
WANT="android.permission.FOREGROUND_SERVICE android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK"
GOT=$(aapt dump permissions gust.apk | sed -n "s/^uses-permission[^:]*: name='\([^']*\)'.*/\1/p" | sort | xargs)
[ "$GOT" = "$WANT" ] || { echo "Permissions changed: $GOT"; rm gust.apk; exit 1; }
echo "gust.apk  $(stat -c %s gust.apk) bytes, permissions as promised, $([ -n "$RELEASE" ] && echo "release key: updates PaperWren" || echo "test key: installs as PaperWren test")"
