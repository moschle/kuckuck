#!/bin/bash
# Legt die Apps einzeln und die Liste aktualisieren.txt bereit, aus der sich die App „Aktualisieren“ bedient.
# Aufruf: liste.sh <version> <ordner mit apks> <zielordner>     (ruft bauen.sh auf)
# Braucht eine Ausgabe den Computer (neue Rechte, neues Systemabbild): MP02_LISTE_STUFE=2, dann sagt das Telefon genau das.
set -euo pipefail
cd "$(dirname "$0")/.."
V=$1; VON=$2; ZIEL=$3
case "$V" in ''|*[!0-9.]*) echo "Version nur aus Ziffern und Punkten: $V" >&2; exit 1 ;; esac
. common/bau.sh
rm -rf "$ZIEL"; mkdir -p "$ZIEL"
unser=""
{
  echo "kuckuck ${MP02_LISTE_STUFE:-1}"; echo "version $V"
  for f in "$VON"/*.apk; do
    n=$(basename "$f")
    [ "$n" = 0_ankidroid.apk ] && continue      # fremde App mit fremder Signatur
    z=$("$BT/apksigner" verify --print-certs "$f" | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
    unser=${unser:-$z}
    [ -n "$z" ] && [ "$z" = "$unser" ] || { echo "Andere Signatur als die uebrigen Apps: $n" >&2; exit 1; }
    cp "$f" "$ZIEL/$n"
    echo "app $("$BT/aapt2" dump packagename "$f") $n $(wc -c < "$f" | tr -d ' ') $(shasum -a 256 "$f" | cut -d' ' -f1)"
  done
} > "$ZIEL/aktualisieren.txt"
echo "OK $ZIEL/aktualisieren.txt: $(grep -c '^app' "$ZIEL/aktualisieren.txt") Apps"
