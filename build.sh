#!/bin/bash
# Usage: ./build.sh <tools folder> [player address]   Builds, tests and signs rcvr-switch.apk
set -euo pipefail
cd "$(dirname "$0")"; T="$1"; export JAVA_HOME="$(echo "$T"/jdk/*/Contents/Home)"; export PATH="$JAVA_HOME/bin:$PATH"
B="$(echo "$T"/bt/*)"; A="$(echo "$T"/pf34/android-34/android.jar)"; O="$T/out"; rm -rf "$O"; mkdir -p "$O/t" "$O/c" "$O/d"
( javac -Xlint:all -d "$O/t" src/com/averia/rcvrswitch/{Trigger,Net,Lsdp,Screen,Yamaha,PlayStation}.java test/Tests.java && java -cp "$O/t" com.averia.rcvrswitch.Tests ${2:-} ) & TEST=$!
"$B/aapt2" compile --dir res -o "$O/res.zip"
"$B/aapt2" link -I "$A" --manifest AndroidManifest.xml --java "$O/gen" -o "$O/base.apk" "$O/res.zip"
javac -source 11 -target 11 -Xlint:-options -cp "$A" -d "$O/c" src/com/averia/rcvrswitch/*.java "$O"/gen/com/averia/rcvrswitch/R.java
"$B/d8" --min-api 26 --lib "$A" --output "$O/d" "$O"/c/com/averia/rcvrswitch/*.class
( cd "$O/d" && zip -q ../base.apk classes.dex )
"$B/zipalign" -f 4 "$O/base.apk" "$O/aligned.apk"
# Your own signing key, created on the first build. Keep both files: updates must be signed with the same key.
[ -f signing.p12 ] || { openssl rand -hex 24 | tr -d '\n' > signing.pass; chmod 600 signing.pass
  keytool -genkeypair -keystore signing.p12 -storetype PKCS12 -storepass:file signing.pass -alias k -keyalg RSA -keysize 2048 -validity 10000 -dname CN=RcvrSwitch 2>/dev/null; }
"$B/apksigner" sign --ks signing.p12 --ks-pass file:signing.pass --out rcvr-switch.apk "$O/aligned.apk"
rm -f rcvr-switch.apk.idsig
wait $TEST; "$B/apksigner" verify --verbose rcvr-switch.apk | head -4; ls -l rcvr-switch.apk
"$B/aapt2" dump badging rcvr-switch.apk | grep -E "^package|sdkVersion|targetSdk|uses-permission|leanback-launch"
