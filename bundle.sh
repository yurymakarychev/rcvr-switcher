#!/bin/bash
# Usage: ./bundle.sh <tools folder>   Run after build.sh. Makes rcvr-switch.aab for Google Play; also needs bundletool/bundletool.jar.
set -euo pipefail
cd "$(dirname "$0")"; T="$1"; export JAVA_HOME="$(echo "$T"/jdk/*/Contents/Home)"; export PATH="$JAVA_HOME/bin:$PATH"
B="$(echo "$T"/bt/*)"; A="$(echo "$T"/pf34/android-34/android.jar)"; O="$T/out"; M="$O/aab"; rm -rf "$M"; mkdir -p "$M/base/manifest" "$M/base/dex"
"$B/aapt2" link --proto-format -I "$A" --manifest AndroidManifest.xml -o "$O/proto.apk" "$O/res.zip"
( cd "$M/base" && unzip -q "$O/proto.apk" && mv AndroidManifest.xml manifest/ && cp "$O/d/classes.dex" dex/ && zip -qr ../base.zip . )
rm -f rcvr-switch.aab; java -jar "$T/bundletool/bundletool.jar" build-bundle --modules="$M/base.zip" --output=rcvr-switch.aab
jarsigner -keystore signing.p12 -storetype PKCS12 -storepass:file signing.pass -sigalg SHA256withRSA -digestalg SHA-256 rcvr-switch.aab k > "$O/sign.txt"
java -jar "$T/bundletool/bundletool.jar" validate --bundle=rcvr-switch.aab > "$O/validate.txt"; jarsigner -verify rcvr-switch.aab | grep -i "verified"; ls -l rcvr-switch.aab
