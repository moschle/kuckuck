#!/bin/bash
# Richtet das MP02 nach dem Aufspielen in einem Durchgang ein (Telefon per USB, USB-Debugging an).
# Installiert alle eigenen Apps aus apps.txt, vergibt Berechtigungen, schaltet den Helfer ein und setzt Akku-Einstellungen.
# Dasselbe wie der Einrichtungsassistent (release/installer.sh), nur ohne Rueckfragen und mit Listen/Claude (eigener Server).
# Einzige Ausnahme: bei einer BIDE-Startverklemmung fragt haenger_pruefen, bevor es Androids Oberflaeche neu startet.
#   STANDARD=1 bash einrichten.sh   macht zusaetzlich Start, Telefon und Nachrichten zu den Standard-Apps
#                                   und blendet Punkts ersetzte Apps aus (rueckgaengig: release/deinstallieren.sh)
set -uo pipefail
export PATH=/opt/homebrew/bin:$PATH
M=${M:-$(cd "$(dirname "$0")" && pwd)}
LISTE="$M/apps.txt"; . "$M/release/gemeinsam.sh"
adb wait-for-device
adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 1; done'

# Nur mit Kabel und ab 50 % Akku: Installieren und Übersetzen sind die größten Lastspitzen
lvl=$(adb shell dumpsys battery | awk '/level/{print $2; exit}' | tr -d "\r")
[ "${lvl:-0}" -lt 50 ] && { echo "Akku unter 50 % – erst laden"; exit 1; }

echo "== Apps installieren"
alte_entfernen
anki="$M/extern/variant-abi-AnkiDroid-2.25.3-armeabi-v7a.apk"
[ -f "$anki" ] && { adb install -r "$anki" 2>&1 | tail -1 | sed "s/^/AnkiDroid: /"; sleep "${PAUSE:-8}"; }   # zuerst: die Anki-App braucht dessen Berechtigung
for a in $(namen); do
  f=$(apk "$a" "$M")
  [ -f "$f" ] || { echo "$a: nicht gebaut ($f fehlt) – uebersprungen"; continue; }
  adb install -r "$f" 2>&1 | tail -1 | sed "s/^/$a: /"
  sleep "${PAUSE:-8}"   # Lastspitzen vermeiden (schwacher Akku)
done

echo "== Berechtigungen"
haenger_pruefen || true   # MP02: BIDE-Startverklemmung loesen, sonst gingen die Berechtigungen beim naechsten Start verloren
rechte_vergeben

echo "== Zugang zur eigenen Schnittstelle (Listen, Claude, Tickets)"
# Schluessel liegt nur Sekunden im gemeinsamen Download-Ordner: App sofort starten, sie uebernimmt und loescht die Datei
if [ -f "$M/overlay/tools/mp02_token" ]; then
  for a in $(namen privat) tickets; do
    adb push "$M/overlay/tools/mp02_token" /sdcard/Download/mp02_token_$a.txt >/dev/null
    adb shell am start -W -n "$(paket "$a")/.MainActivity" >/dev/null
    sleep 2
    adb shell input keyevent KEYCODE_HOME
    adb shell ls /sdcard/Download/mp02_token_$a.txt >/dev/null 2>&1 && { adb shell rm -f /sdcard/Download/mp02_token_$a.txt; echo "$a: Schluessel nicht uebernommen – Datei entfernt, bitte erneut einrichten"; }
  done
else
  echo "kein Schluessel (overlay/tools/mp02_token) – Listen und Claude bleiben ohne Zugang"
fi

echo "== Akku und Bedienung"
einstellungen_setzen

if [ "${STANDARD:-0}" = 1 ]; then
  echo "== Standard-Apps (Start, Telefon, Nachrichten) und Punkts ersetzte Apps ausblenden"
  standard_setzen
  punkt_ausblenden
else
  # Punkts alter Kalender: ersetzt durch unseren (rueckgaengig: pm enable)
  adb shell pm list packages "$P.kalender" | grep -q kalender && adb shell pm disable-user --user 0 ch.punkt.mp02.calendar >/dev/null 2>&1
  echo "Hinweis: Start/Telefon/Nachrichten sind noch nicht Standard – dafuer STANDARD=1 bash einrichten.sh"
fi

echo "== Apps einmal oeffnen (sonst kommen nach einem Neustart keine Wecker, Termine und Chat-Meldungen)"
einmal_oeffnen

adb shell sync
echo "FERTIG"
