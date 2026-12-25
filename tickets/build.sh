#!/bin/bash
# Baut die Tickets-App ohne Gradle: aapt2 -> javac -> d8 (mit ZXing fuer Aztec-/QR-Codes) -> zipalign -> apksigner.
set -euo pipefail
K="$(cd "$(dirname "$0")" && pwd)"
. "$K/../common/bau.sh"   # SDK, JAR, Lambda-Stub, Signaturschluessel
cd "$K"
rm -rf build && mkdir -p build/res build/classes build/dex build/gen
$BT/aapt2 compile --dir res -o build/res/
$BT/aapt2 link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A ../common/assets --java build/gen build/res/*.flat
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -bootclasspath "$LAMBDA:$JAR" -cp libs/zxing-core.jar -d build/classes $(find src build/gen ../common -name "*.java")
$BT/d8 --min-api 26 --release --output build/dex $(find build/classes -name '*.class') libs/zxing-core.jar --lib "$JAR"
cp build/base.apk build/unaligned.apk
(cd build/dex && touch -t 200801010000 classes*.dex && zip -qX ../unaligned.apk classes*.dex)   # feste Zeit: gleicher Quelltext, gleiche Pruefsumme (Aktualisieren)
$BT/zipalign -f -p 4 build/unaligned.apk build/aligned.apk
P="$KP"
$BT/apksigner sign --ks "$KS" --ks-pass pass:$P --key-pass pass:$P --out build/tickets.apk build/aligned.apk
echo "OK build/tickets.apk"
