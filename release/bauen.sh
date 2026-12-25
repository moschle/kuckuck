#!/bin/bash
# Baut release/dist/mp02-rebirth-<version>.zip: nur eigene Apps und Skripte, nichts von Punkt.
# Welche Apps hineinkommen, steht in apps.txt (Umfang „release“); Listen und Frage (Claude) fehlen bewusst:
# sie brauchen einen eigenen Server.
set -e
cd "$(dirname "$0")/.."
M=$(pwd); LISTE="$M/apps.txt"; . release/gemeinsam.sh
V=${1:-0.1}
D=release/dist/mp02-rebirth-$V; rm -rf "$D"; mkdir -p "$D/apps"
for a in $(namen release); do
  baue "$a" "$M" >/dev/null
  cp "$(apk "$a" "$M")" "$D/apps/$a.apk"
done
cp extern/variant-abi-AnkiDroid-2.25.3-armeabi-v7a.apk "$D/apps/0_ankidroid.apk"   # AnkiDroid (GPL-3), Voraussetzung fuer Anki
cp apks/tt9-punkt.apk "$D/apps/0_tt9.apk"   # Traditional T9 (Apache-2.0) im Punkt-Look, Quelle: ~/Projects/tt9-punkt
# apps.txt im Paket: nur die Apps, die drin sind (der Assistent und deinstallieren.sh lesen sie)
awk '/^[[:space:]]*#/ || NF<5 || $5=="release"' apps.txt > "$D/apps.txt"
cp release/installer.sh release/deinstallieren.sh release/zurueck.sh release/retten.sh release/entsperren.sh release/unlock.sh release/sicher.sh release/flash_pruefen.sh release/aussehen.sh release/gemeinsam.sh release/ANLEITUNG-SYSTEM.md release/SYSTEM-GUIDE.md ANLEITUNG.md GUIDE.md "$D/"
echo "$V" > "$D/VERSION"   # der Assistent schreibt sie ins Telefon, damit es neue Versionen erkennt
cp sys/wlancall.sh "$D/"   # WLAN-Call: drei Zeilen in die build.prop des eigenen Systemabbilds, fuer Schritt 4
cp sys/speicher.sh "$D/"   # voller Datenspeicher (experimentell), fuer zurueck.sh
cp sys/startbild.sh extern/boot/bootanimation.zip "$D/"   # Startbild von kuckuck (eigene Arbeit), fuer Schritt 4
cp sys/ohnebide.sh "$D/"   # BIDE-App aus dem System entfernen (experimentell), fuer Schritt 4
mkdir -p "$D/unlock/scripts" && cp release/unlock/LICENSE release/unlock/README.md "$D/unlock/" && cp release/unlock/scripts/*.py release/unlock/scripts/*.sh "$D/unlock/scripts/"   # Fork moschle/punkt-mp02-gen1-unlock (MIT, remowashere)
mkdir -p "$D/tools" && cp vdexExtractor/bin/vdexExtractor vdexExtractor/LICENSE "$D/tools/" && mv "$D/tools/LICENSE" "$D/tools/LICENSE-vdexExtractor.txt"   # Apache-2.0, nur Mac mit Apple-Chip
cp "release/MP02 einrichten.command" "release/MP02 retten.command" "release/MP02 entsperren.command" "$D/"; cp lk2nd-mp02.img "$D/lk2nd.img"; cp "release/Zugang eingeben.command" "release/Am Mac tippen.command" "$D/"
# Selbstpruefung: jede App der Liste liegt im Paket
for a in $(namen release); do [ -s "$D/apps/$a.apk" ] || { echo "FEHLT im Paket: $a"; exit 1; }; done
bash release/liste.sh "$V" "$D/apps" "release/dist/aktualisieren-$V"   # einzelne Apps und Liste fuer „Aktualisieren“ am Telefon
cp release/LIESMICH.txt release/README.txt release/LICENSES.txt "$D/"
cp tools/emoji/OFL.txt "$D/LICENSE-OFL.txt"
# adb/fastboot (Apache-2.0, siehe LICENSES.txt) beilegen, damit der Assistent ohne Homebrew auskommt
for w in adb fastboot; do if [ -x /opt/homebrew/bin/$w ]; then mkdir -p "$D/tools"; cp -L /opt/homebrew/bin/$w "$D/tools/"; fi; done
# mke2fs der Platform-Tools (e2fsprogs, GPL-2.0) beilegen: zurueck.sh und retten.sh legen damit cache neu an
if [ -L /opt/homebrew/bin/fastboot ]; then K="$(cd /opt/homebrew/bin && cd "$(dirname "$(readlink fastboot)")" && pwd)/mke2fs"; if [ -x "$K" ]; then cp "$K" "$D/tools/"; fi; fi
if [ -L /opt/homebrew/bin/adb ]; then N="$(dirname "$(readlink /opt/homebrew/bin/adb)")/NOTICE.txt"; if [ -f "$N" ]; then cp "$N" "$D/tools/NOTICE-platform-tools.txt"; fi; fi
# Fenster-Assistent fuer macOS; Quelltext vorher nach UTF-16 mit BOM, damit osacompile die Umlaute sicher liest
if command -v osacompile >/dev/null; then
  iconv -f UTF-8 -t UTF-16 release/Assistent.applescript > release/dist/Assistent-utf16.applescript
  osacompile -o "$D/MP02 einrichten.app" release/dist/Assistent-utf16.applescript
else echo "Hinweis: osacompile fehlt (kein Mac) – Paket ohne Fenster-Assistent."; fi
(cd release/dist && rm -f mp02-rebirth-$V.zip && zip -qr mp02-rebirth-$V.zip mp02-rebirth-$V && shasum -a 256 mp02-rebirth-$V.zip > mp02-rebirth-$V.zip.sha256)
echo "OK release/dist/mp02-rebirth-$V.zip"
echo "OK release/dist/aktualisieren-$V/ (alle Dateien darin einzeln ans GitHub-Release v$V haengen, sonst finden die Telefone nichts)"
# Website-Paket: aktuelles Release neben die Seite legen (site/download/mp02-rebirth.zip) und alles als ZIP zum Hochladen
mkdir -p site/download && cp release/dist/mp02-rebirth-$V.zip site/download/mp02-rebirth.zip
(rm -f release/dist/mp02-website.zip && zip -qr release/dist/mp02-website.zip site)
echo "OK release/dist/mp02-website.zip (Ordner site/ auf den Server laden)"
