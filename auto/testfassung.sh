#!/bin/bash
# Baut die Testfassung der Autoansicht: auto/dist/kuckuck-auto-<nr>.zip mit Karten, Hoeren und Anleitung.
# Aufruf: auto/testfassung.sh [nr]   (Standard: test1)
# Der Name der Version endet auf „+eigen“, damit „Aktualisieren“ die Testfassung nicht ueberspielt. Die Versionsnummer ist
# die der veroeffentlichten App: so laesst sich die normale Fassung jederzeit wieder darueber aufspielen.
# AARE liegt nicht bei, die Anleitung nennt die Quelle.
set -euo pipefail
cd "$(dirname "$0")/.."
NR="${1:-test1}"; D="auto/dist/kuckuck-auto-$NR"
[[ "$NR" =~ ^[a-z0-9]+$ ]] || { echo "Nur Kleinbuchstaben und Ziffern: $NR" >&2; exit 1; }
[ ! -e "$D" ] && [ ! -e "$D.zip" ] || { echo "$D gibt es schon. Andere Nummer nehmen." >&2; exit 1; }
KARTE_CODE=2 HOEREN_CODE=6   # Stand kuckuck 2.3.3; bei einer neuen Ausgabe anpassen
FASSUNG="--replace-version --version-code $KARTE_CODE --version-name 1.1-auto-$NR+eigen" bash karte/build.sh
FASSUNG="--replace-version --version-code $HOEREN_CODE --version-name 1.6-auto-$NR+eigen" bash hoeren/build.sh
mkdir -p "$D"
cp karte/build/karte.apk hoeren/build/hoeren.apk auto/ANLEITUNG.md auto/GUIDE.md "$D/"
cp LICENSE "$D/LICENSE.txt"; cp auto/LIZENZEN.txt "$D/"
(cd "$D" && shasum -a 256 *.apk > SHA256SUMS && cd .. && zip -qrX "kuckuck-auto-$NR.zip" "kuckuck-auto-$NR")
echo "OK $D.zip"
