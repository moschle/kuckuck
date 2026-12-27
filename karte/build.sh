#!/bin/bash
# Baut die Karten-App ohne Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Aufruf: build.sh [test]   ("test" = eigener Paketname zum Ausprobieren neben dem Original)
set -euo pipefail
K="$(cd "$(dirname "$0")" && pwd)"
. "$K/../common/bau.sh"   # SDK, JAR, Lambda-Stub, Signaturschluessel
cd "$K"
bash holen.sh   # Mapsforge fuer die Karte ohne Netz
if [ ! -f libs/guava-teil.jar ]; then
  echo '-dontobfuscate -dontoptimize -dontwarn ** -ignorewarnings -keep class com.google.common.collect.ImmutableSet { public static *** of(...); public static *** builder(); } -keep class com.google.common.collect.ImmutableSet$Builder { public *; } -keep class com.google.common.collect.ImmutableMap { public *; } -keep class com.google.common.collect.ImmutableMap$Builder { public *; }' > libs/ganz/regeln.txt
  java -cp $BT/lib/d8.jar com.android.tools.r8.R8 --classfile --lib "$JAR" --pg-conf libs/ganz/regeln.txt --output libs/guava-teil.jar libs/ganz/guava.jar 2>/dev/null
fi
L=$(ls "$K"/libs/*.jar)
rm -rf build && mkdir -p build/res build/classes build/dex build/gen
OUT=build/karte.apk
$BT/aapt2 compile --dir res -o build/res/
# die Car App Library liest ihre Fassung aus eigenen Ressourcen (androidx.car.app.R)
mkdir -p build/auto && unzip -qo libs/car-app.aar 'res/*' -d build/auto && $BT/aapt2 compile --dir build/auto/res -o build/auto/res.zip
# FASSUNG: andere Versionsangabe fuer eine Testfassung, siehe auto/testfassung.sh
$BT/aapt2 link ${FASSUNG:-} -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A ../common/assets -A assets --extra-packages androidx.car.app --auto-add-overlay --java build/gen build/auto/res.zip build/res/*.flat
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -bootclasspath "$LAMBDA:$JAR" -cp "$(echo $L | tr ' ' ':')" -d build/classes $(find src build/gen ../common -name "*.java")
$BT/d8 --min-api 26 --release --output build/dex $(find build/classes -name '*.class') $L --lib "$JAR"
cp build/base.apk build/unaligned.apk
(cd build/dex && touch -t 200801010000 classes*.dex && zip -qX ../unaligned.apk classes*.dex)   # feste Zeit: gleicher Quelltext, gleiche Pruefsumme (Aktualisieren)
unzip -qo libs/car-app.jar car-app-api.level -d build/auto && (cd build/auto && zip -qX ../unaligned.apk car-app-api.level)   # auch die liest sie selbst
mkdir -p build/nativ/lib && for a in armeabi-v7a arm64-v8a; do unzip -qo libs/conscrypt.aar "jni/$a/*" -d build/nativ && mv "build/nativ/jni/$a" build/nativ/lib/; done
(cd build/nativ && zip -qrDX ../unaligned.apk lib)
$BT/zipalign -f -p 4 build/unaligned.apk build/aligned.apk
$BT/apksigner sign --ks "$KS" --ks-key-alias "$KA" --ks-pass "pass:$KP" --key-pass "pass:$KP" --out "$OUT" build/aligned.apk
echo "OK $OUT"
