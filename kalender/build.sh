#!/bin/bash
# Baut die Kalender-App ohne Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Aufruf: build.sh [test]   ("test" = eigener Paketname zum Ausprobieren neben dem Original)
set -euo pipefail
K="$(cd "$(dirname "$0")" && pwd)"
. "$K/../common/bau.sh"   # SDK, JAR, Lambda-Stub, Signaturschluessel
cd "$K"
rm -rf build && mkdir -p build/res build/classes build/dex build/gen
RENAME=""
OUT=build/kalender.apk
if [ "${1:-}" = "test" ]; then RENAME="--rename-manifest-package de.schlenstedt.mp02.kalender"; OUT=build/kalender-test.apk; fi
$BT/aapt2 compile --dir res -o build/res/
$BT/aapt2 link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A ../common/assets $RENAME --java build/gen --custom-package ch.punkt.mp02.calendar build/res/*.flat
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -bootclasspath "$LAMBDA:$JAR" -d build/classes $(find src build/gen ../common -name "*.java")
$BT/d8 --min-api 26 --output build/dex $(find build/classes -name '*.class') --lib "$JAR"
cp build/base.apk build/unaligned.apk
(cd build/dex && touch -t 200801010000 classes.dex && zip -qX ../unaligned.apk classes.dex)   # feste Zeit: gleicher Quelltext, gleiche Pruefsumme (Aktualisieren)
$BT/zipalign -f -p 4 build/unaligned.apk build/aligned.apk
$BT/apksigner sign --ks "$KS" --ks-key-alias "$KA" --ks-pass "pass:$KP" --key-pass "pass:$KP" --out "$OUT" build/aligned.apk
echo "OK $OUT"
