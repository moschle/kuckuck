#!/bin/bash
# kuckuck – Einrichtungsassistent (macOS/Linux). Inoffiziell, nicht von Punkt.
# Fuehrt Schritt fuer Schritt durch alles; jeder Schritt fragt vorher. Drei Stufen: 1 Punkt repariert, 2 dazu TT9 und
# kuckuck-Apps einzeln (mit Zugaengen), 3 dazu Extras (Signalfarbe, Farben). Abbrechen jederzeit mit Strg+C,
# erneut starten setzt fort (fertige Apps werden einfach erneut eingespielt).
# Meldungen auf Deutsch, wenn der Rechner auf Deutsch steht, sonst Englisch (tx in gemeinsam.sh).
set -uo pipefail
cd "$(dirname "$0")"
G=$'\e[38;5;114m'; D=$'\e[2m'; A=$'\e[0m'
schritt() { echo; echo "${G}● $1${A}"; }
. ./gemeinsam.sh   # App-Liste (apps.txt), Berechtigungen, Einstellungen, Sprache (tx) – dieselben wie einrichten.sh im Repo
frage() { read -r -p "  $1 $(tx "[j/n]" "[y/n]") " x; case "$x" in j|J|y|Y) return 0 ;; *) return 1 ;; esac; }
weiter() { read -r -p "${D}  $(tx "Enter = weiter" "Enter = continue") ${A}" _; }
stopp() { echo "  ✕ $1"; exit 1; }
# Wartet $1 Sekunden und zeigt die Restzeit. Eine stumme Pause sieht sonst aus wie ein Haenger –
# und wer den Assistenten dann abbricht, steht schlechter da als wer wartet.
warten() {   # $1 = Sekunden, $2 = Text davor
  local rest=$1
  while [ "$rest" -gt 0 ]; do
    if [ -t 1 ]; then printf "\r${D}  %s %s${A}\033[K" "$2" "$(tx "noch ${rest} s" "${rest} s left")"
    elif [ $((rest % 30)) = 0 ]; then printf '  %s %s\n' "$2" "$(tx "noch ${rest} s" "${rest} s left")"; fi
    sleep 1; rest=$((rest - 1))
  done
  [ -t 1 ] && printf "\r\033[K"
  return 0
}
PAUSE=${PAUSE:-120}

clear
if [ "$MP02_SPRACHE" = de ]; then cat <<'TXT'

   kuckuck – Einrichtung

   Dauer: etwa 45 Minuten. Das Telefon bleibt am Kabel, du musst es nicht bedienen,
   ausser wenn der Assistent darum bittet. Apps kommen einzeln mit Pausen aufs
   Telefon, damit der alte Akku keine Lastspitzen sieht.

TXT
else cat <<'TXT'

   kuckuck – Setup

   Takes about 45 minutes. The phone stays on the cable; you don't need to touch it
   unless the assistant asks. Apps go onto the phone one at a time with pauses,
   so the old battery sees no load peaks.

TXT
fi
weiter

schritt "1/8  $(tx "Werkzeug pruefen" "Checking tools")"
if ! command -v adb >/dev/null; then
  if command -v brew >/dev/null && frage "$(tx "adb fehlt. Jetzt mit Homebrew installieren?" "adb is missing. Install it now with Homebrew?")"; then brew install android-platform-tools || stopp "$(tx "Installation fehlgeschlagen" "Installation failed")"
  else stopp "$(tx "adb fehlt. Mac: brew install android-platform-tools · Linux: sudo apt install adb" "adb is missing. Mac: brew install android-platform-tools · Linux: sudo apt install adb")"; fi
fi
echo "  ok"

schritt "2/8  $(tx "Telefon verbinden" "Connect the phone")"
if [ "$MP02_SPRACHE" = de ]; then cat <<'TXT'
  Am MP02:  Einstellungen › Info › 7× „Build-Nummer“ → Entwickleroptionen an
            Einstellungen › System › Entwickleroptionen › „USB-Debugging“ an
            Einstellungen › System › Entwickleroptionen › „OEM-Entsperrung“ an
  Beide Schalter werden gebraucht. Ohne „OEM-Entsperrung“ laeuft alles bis Schritt 5
  und bleibt dann stehen: das Telefon laesst sich dann nicht entsperren.
  Kabel direkt an den Rechner. Auf dem Telefon „Zulassen“ bestaetigen.
  Mac: Fragt er, ob das Zubehoer verbunden werden darf → „Erlauben“.
TXT
else cat <<'TXT'
  On the MP02:  Settings › About › tap “Build number” 7× → developer options on
                Settings › System › Developer options › “USB debugging” on
                Settings › System › Developer options › “OEM unlocking” on
  Both switches are needed. Without “OEM unlocking” everything runs to step 5
  and then stops: the phone cannot be unlocked after that.
  Cable straight into the computer. Confirm “Allow” on the phone.
  Mac: if it asks whether the accessory may connect → “Allow”.
TXT
fi
tx "  Warte auf das Telefon …" "  Waiting for the phone …"
adb wait-for-device </dev/null
modell=$(adb shell getprop ro.product.model </dev/null | tr -d '\r')
if ist_mp02; then echo "  ok: $modell"
else
  # Anderes Android-Tastentelefon: nur die Apps, keine System-Eingriffe, keine geaenderten Einstellungen
  tx "  Gefunden: '$modell' – kein MP02. kuckuck kommt als App-Paket darauf: nur die Apps, nichts am System." \
     "  Found: '$modell' – not an MP02. kuckuck goes on as an app package: the apps only, nothing in the system."
  tx "  Vorschau: auf diesem Modell nicht erprobt. Rueckgaengig jederzeit mit deinstallieren.sh" \
     "  Preview: not tried on this model. Undo any time with deinstallieren.sh"
  frage "$(tx "Fortfahren?" "Continue?")" || exit 0
  [ "$PAUSE" = 120 ] && PAUSE=3              # die langen Pausen schonen nur den alten MP02-Akku
fi
adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' </dev/null

# Beide Schalter bestaetigen, bevor es weitergeht. Wer nur USB-Debugging anmacht, merkt das Fehlen der
# OEM-Entsperrung sonst erst in Schritt 5 – nach vielen Minuten, und dann ist nichts zu machen.
gp() { adb shell getprop "$1" </dev/null 2>/dev/null | tr -d '\r'; }
schalter_pruefen() {
  tx "  ok: USB-Debugging an (das Telefon antwortet)" "  ok: USB debugging on (the phone answers)"
  ist_mp02 || return 0
  [ "$(gp ro.boot.flash.locked)" = 0 ] && {        # schon entsperrt: der Schalter spielt keine Rolle mehr
    tx "  ok: Bootloader ist schon entsperrt" "  ok: bootloader is already unlocked"; return 0; }
  [ "$(gp ro.oem_unlock_supported)" = true ] || {  # Geraet kennt den Schalter nicht (z. B. MP02 NG)
    tx "  Hinweis: Dieses Geraet bietet keine OEM-Entsperrung." "  Note: this device offers no OEM unlocking."; return 0; }
  while [ "$(gp sys.oem_unlock_allowed)" != 1 ]; do
    echo
    tx "  Es fehlt der zweite Schalter: „OEM-Entsperrung“." "  The second switch is missing: “OEM unlocking”."
    tx "    Einstellungen › System › Entwickleroptionen › „OEM-Entsperrung“ an" \
       "    Settings › System › Developer options › “OEM unlocking” on"
    tx "  Ohne ihn laeuft alles bis Schritt 5 und bleibt dann stehen." \
       "  Without it everything runs to step 5 and then stops."
    weiter   # Enter = noch einmal nachsehen
  done
  tx "  ok: OEM-Entsperrung an" "  ok: OEM unlocking on"
}
schalter_pruefen

schritt "3/8  $(tx "Akku" "Battery")"
lvl=$(adb shell dumpsys battery </dev/null | awk '/level/{print $2; exit}' | tr -d '\r')
tx "  Akku: ${lvl:-?} %" "  Battery: ${lvl:-?} %"
ist_mp02 || lvl=100   # andere Telefone: kein schwacher Altakku, keine Grenze
[ "${lvl:-0}" -lt 60 ] && stopp "$(tx "Bitte erst auf mindestens 60 % laden, dann neu starten." "Please charge to at least 60 % first, then start again.")"

# Drei Stufen (je weiter, desto mehr kuckuck). Von aussen festlegbar: STUFE=1|2|3
if [ -z "${STUFE:-}" ]; then
  echo
  tx "  Wie viel soll sich aendern?" "  How much should change?"
  tx "   1  Punkt, repariert – Punkts Apps bleiben, nur die Fehler sind behoben (System, Tastendienst, Akku, Einstellungen)" \
     "   1  Punkt, repaired – Punkt's apps stay, only the bugs are fixed (system, key service, battery, settings)"
  tx "   2  Dazu einzeln waehlbar: neue Tastatur (TT9) und kuckuck-Apps, mit Zugaengen (Kalender, Chat)" \
     "   2  Plus, each by choice: new keyboard (TT9) and kuckuck apps, with accounts (calendar, chat)"
  tx "   3  Dazu Extras: Signalfarbe, Farben (Punkt-Gruen, Schwarz oder Hell)" \
     "   3  Plus extras: signal colour, colours (Punkt green, black or light)"
  read -r -p "  $(tx "Stufe [1/2/3, Enter = 2]" "Level [1/2/3, Enter = 2]"): " STUFE
fi
case "${STUFE:-2}" in 1|2|3) STUFE=${STUFE:-2} ;; *) STUFE=2 ;; esac
ist_mp02 || [ "$STUFE" != 1 ] || { tx "  Stufe 1 gibt es nur fuer das MP02 – weiter mit Stufe 2." "  Level 1 is MP02 only – continuing with level 2."; STUFE=2; }

schritt "4/8  $(tx "System-Reparaturen (optional, fuer Fortgeschrittene)" "System repairs (optional, for advanced users)")"
if ! ist_mp02; then
  tx "  Uebersprungen (nur fuer das MP02)." "  Skipped (MP02 only)."
elif [ -f system.img ] && [ -f lk2nd.img ]; then
  tx "  system.img gefunden. Voraussetzung: entsperrter Bootloader und eine eigene Sicherung." "  system.img found. Requires an unlocked bootloader and your own backup."
  tx "  Achtung: Startet Android danach nicht mehr, kommt ein MP02 ohne bekannte Tastenkombination nicht zurueck in Fastboot." \
     "  Warning: if Android no longer starts afterwards, an MP02 cannot get back into fastboot (no known key combination)."
  tx "  Rueckweg nur mit zurueck.sh (spielt die Sicherung zurueck und loescht die Daten in einem Durchgang)." \
     "  Way back only with zurueck.sh (restores the backup and erases the data in one go)."
  if frage "$(tx "System jetzt aufspielen? (Telefon startet dabei neu)" "Flash the system now? (the phone restarts)")"; then
    . ./sicher.sh
    sicherung_pruefen; akku_pruefen; oem_pruefen_android
    cmp -s system.img "$SICHERUNG/system.img" && stopp "$(tx "system.img ist die unveraenderte Sicherung, nichts zu tun." "system.img is the unchanged backup, nothing to do.")"
    if [ -f startbild.sh ] && [ -f bootanimation.zip ]; then   # Startbild von kuckuck (Eule, Schriftzug, Ruf) ins Abbild
      bash startbild.sh system.img bootanimation.zip >/dev/null; case $? in
        0) tx "  Startbild eingesetzt" "  Start screen added" ;;
        2) tx "  Startbild uebersprungen: debugfs fehlt (Mac: brew install e2fsprogs)" "  Start screen skipped: debugfs is missing (Mac: brew install e2fsprogs)" ;;
        *) stopp "$(tx "Startbild liess sich nicht einsetzen. Nichts aufgespielt – system.img neu aus der Sicherung kopieren." "Could not add the start screen. Nothing was flashed – copy system.img from your backup again.")" ;;
      esac
    fi
    adb reboot bootloader </dev/null; fastboot_warten
    bootloader_vorbereiten
    fastboot flash system system.img || stopp "$(tx "Aufspielen fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen, zurueck.sh starten." "Flashing failed. Do NOT restart the phone, keep the cable in, run zurueck.sh.")"
    fastboot reboot
    tx "  Warte auf den Neustart …" "  Waiting for the restart …"; adb wait-for-device </dev/null
    adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' </dev/null
  fi
else
  tx "  Uebersprungen (kein system.img neben dem Assistenten). Siehe ANLEITUNG-SYSTEM.md." "  Skipped (no system.img next to the assistant). See SYSTEM-GUIDE.md."
fi

schritt "5/8  $(tx "Apps aufspielen (je ${PAUSE} s Pause)" "Installing apps (${PAUSE} s pause each)")"
up() { adb shell cat /proc/uptime 2>/dev/null </dev/null | cut -d. -f1; }
# Das Telefon soll nach dem Start 5 Minuten gelaufen sein. Mit Restzeit, damit das Warten nicht wie ein Haenger aussieht.
u=$(up)
while ist_mp02 && [ "${u:-300}" -lt 300 ] 2>/dev/null; do
  warten "$((300 - u))" "$(tx "Telefon kommt nach dem Start zur Ruhe," "Phone is settling down after starting,")"
  u=$(up)
done
# Reihenfolge: AnkiDroid (Voraussetzung fuer Anki), dann die Apps wie in apps.txt; was im Paket fehlt, wird uebersprungen
dateien=""
if [ "$STUFE" = 1 ]; then
  [ -f apps/helfer.apk ] && dateien="apps/helfer.apk"     # Stufe 1: nur der Helfer (Tastendienst, Akku, Einstellungen)
else
  # Opt-in: Tastatur und jede App einzeln; Helfer kommt immer mit (Einstellungen, Tastendienst)
  [ -f apps/0_tt9.apk ] && frage "$(tx "Neue Tastatur TT9 (Punkt-Look, deutsches Woerterbuch)?" "New keyboard TT9 (Punkt look, dictionaries)?")" && dateien="apps/0_tt9.apk"
  [ -f apps/helfer.apk ] && dateien="$dateien apps/helfer.apk"
  tx "  Welche kuckuck-Apps? (j = aufspielen)" "  Which kuckuck apps? (y = install)"
  for a in $(namen); do
    [ "$a" = helfer ] && continue
    [ -f "apps/$a.apk" ] || continue
    if frage "$(printf '%-12s' "$a")"; then
      [ "$a" = karten ] && [ -f apps/0_ankidroid.apk ] && dateien="apps/0_ankidroid.apk $dateien"   # Voraussetzung fuer Karten
      dateien="$dateien apps/$a.apk"
    fi
  done
fi
alte_entfernen
# Probe: Laesst das Telefon eigene Apps zu? Die kleinste App zuerst (Punkts Firmware sperrt „adb install“).
probe=$(ls -S $dateien 2>/dev/null | tail -1)
if [ -n "$probe" ]; then
  tx "  Probe: $(basename "$probe" .apk) …" "  Test install: $(basename "$probe" .apk) …"
  sperre_pruefen "$probe"
  case $? in
    1) echo
       if ist_mp02 && [ -f entsperren.sh ] && frage "$(tx "Jetzt entsperren? (gleiche Schritte wie am echten MP02, jetzt automatisch; loescht alle Daten)" "Unlock now? (same steps as done on a real MP02, now automatic; erases all data)")"; then
         bash entsperren.sh || exit 1
         sperre_pruefen "$probe" || stopp "$(tx "Sperre weiterhin aktiv." "Gate still active.")"
       else
         stopp "$(tx "Abbruch: erst das Telefon entsperren (Anleitung oben oder entsperren.sh), dann den Assistenten erneut starten." "Stopped: unlock the phone first (guide above or entsperren.sh), then start the assistant again.")"
       fi ;;
    2) echo "$SPERRE_AUSGABE" | tail -1 | sed 's/^/  /' ;;
  esac
fi
for f in $dateien; do
  n=$(basename "$f" .apk); vor=$(up)
  printf "  %-12s " "$n"; aus=$(adb install -r "$f" 2>&1 </dev/null); echo "$aus" | tail -1
  case "$aus" in *INSTALL_FAILED_NOT_SUPPORT*) stopp "$(tx "Installationssperre aktiv. Anleitung: $ENTSPERREN_URL" "Install gate active. Guide: $ENTSPERREN_URL")" ;; esac
  warten "$PAUSE" "$(tx "Pause, damit der alte Akku mitkommt," "Pause, to go easy on the old battery,")"
  nach=$(up); { [ -z "$nach" ] || [ "$nach" -lt "$vor" ]; } && stopp "$(tx "Telefon ist neu gestartet. 5 Minuten warten und den Assistenten erneut starten." "The phone restarted. Wait 5 minutes and start the assistant again.")"
done

schritt "6/8  $(tx "Berechtigungen" "Permissions")"
rechte_vergeben
echo "  ok"

schritt "7/8  $(tx "Einstellungen" "Settings")"
einstellungen_setzen
echo "  ok"

schritt "8/8  $(tx "Neue Startseite, Telefon und Nachrichten als Standard" "New home screen, phone and messages as default")"
if [ "$STUFE" -ge 2 ] && frage "$(tx "Telefon und Nachrichten von kuckuck verwenden (soweit aufgespielt)?" "Use the kuckuck phone and messages?")"; then
  standard_setzen ohne_start
fi
if [ "$STUFE" = 3 ] && frage "$(tx "Extra: den neuen Startbildschirm von kuckuck verwenden?" "Extra: use the new kuckuck home screen?")"; then
  standard_setzen
  if ist_mp02 && frage "$(tx "Punkts alte Apps (Startbildschirm, Telefon, SMS, Kontakte, Uhr, Notizen, Kalender) ausblenden? Rueckgaengig mit deinstallieren.sh" "Hide Punkt's old apps (home screen, phone, SMS, contacts, clock, notes, calendar)? Undo with deinstallieren.sh")"; then
    punkt_ausblenden
  fi
fi

if [ "$STUFE" -ge 2 ]; then   # Stufe 1 hat keine kuckuck-Apps, also auch keine Zugaenge
schritt "$(tx "Zugaenge eingeben (optional)" "Enter accounts (optional)")"
# Apple-ID und App-Passwort hier am Rechner tippen statt auf der Zifferntastatur. Das Passwort bleibt unsichtbar,
# nichts wird gespeichert ausser in der Kalender-App auf dem Telefon (siehe zugang_senden in gemeinsam.sh).
if adb shell pm list packages "$P.kalender" </dev/null | tr -d '\r' | grep -q "package:$P.kalender\$" \
   && frage "$(tx "Kalender-Zugang (iCloud) jetzt hier eingeben?" "Enter the calendar account (iCloud) here now?")"; then
  tx "  App-Passwort anlegen: appleid.apple.com › Anmelden und Sicherheit › App-spezifische Passwoerter" \
     "  Create an app password: appleid.apple.com › Sign-In and Security › App-Specific Passwords"
  read -r -p "  Apple-ID: " zu
  read -r -s -p "  $(tx "App-Passwort (unsichtbar)" "App password (hidden)"): " zp; echo
  read -r -p "  $(tx "CalDAV-Adresse (Enter = iCloud)" "CalDAV address (Enter = iCloud)"): " zurl
  if [ -n "$zu" ] && [ -n "$zp" ]; then
    if zugang_senden "$zu" "$zp" "$zurl"; then tx "  ok: Kalender gleicht jetzt ab" "  ok: calendar is syncing now"
    else tx "  ✕ nicht angekommen – spaeter am Telefon: Kalender › Anmeldung" "  ✕ did not arrive – later on the phone: Calendar › sign-in"; fi
  else tx "  uebersprungen" "  skipped"; fi
  unset zu zp zurl
fi

if adb shell pm list packages "$P.chat" </dev/null | tr -d '\r' | grep -q "package:$P.chat\$" \
   && frage "$(tx "Chat-Zugang (eigener Server, mp02-gateway) jetzt hier eingeben?" "Enter the chat account (own server, mp02-gateway) here now?")"; then
  read -r -p "  $(tx "Adresse (https://…)" "Address (https://…)"): " cu
  read -r -s -p "  Token ($(tx "unsichtbar" "hidden")): " ct; echo
  if chat_zugang_senden "$cu" "$ct"; then tx "  ok: Chat liest den Zugang beim naechsten Start" "  ok: Chat picks up the account on its next start"
  else tx "  ✕ nicht angekommen (nur https-Adressen)" "  ✕ did not arrive (https addresses only)"; fi
  unset cu ct
fi

fi

if [ "$STUFE" = 3 ]; then
  schritt "$(tx "Extras" "Extras")"
  tx "  Signalfarbe (zeigt nur an, dass etwas laeuft): 0 weiss, 1 Bernstein, 2 Gruen, 3 Blau" \
     "  Signal colour (only shows that something is running): 0 white, 1 amber, 2 green, 3 blue"
  read -r -p "  [0-3, Enter = 1]: " fa; case "${fa:-1}" in [0-3]) adb shell settings put global mp02_akzent "${fa:-1}" </dev/null ;; esac
  read -r -p "  $(tx "Grund: 0 Punkt-Gruen, 1 Schwarz, 2 Hell (schwarz auf weiss) [Enter = 0]" "Background: 0 Punkt green, 1 black, 2 light (black on white) [Enter = 0]"): " fb
  case "${fb:-0}" in
    0|1) adb shell settings put global mp02_farbe "${fb:-0}" </dev/null; adb shell settings put secure accessibility_display_inversion_enabled 0 </dev/null ;;
    2) adb shell settings put global mp02_farbe 1 </dev/null; adb shell settings put secure accessibility_display_inversion_enabled 1 </dev/null ;;   # wie „Hell“ im Helfer
  esac
  unset fa fb
fi

[ -f VERSION ] && adb shell settings put global mp02_version "$(cat VERSION)" </dev/null >/dev/null 2>&1
echo; echo "${G}  $(tx "Fertig." "Done.")${A}"
if [ "$MP02_SPRACHE" = de ]; then cat <<'TXT'
  Jetzt am Telefon: Die Ersteinrichtung folgt automatisch (Uhrzeit, WLAN, Zuhause,
  Kalender, Kurzwahl …). Spaeter jederzeit: Menue › Ersteinrichtung.
  Neue Versionen meldet das Telefon im Statusmenue (Taste hoch).
  Sicherheit: Wenn alles laeuft, USB-Debugging wieder ausschalten.
  Rueckgaengig: deinstallieren.sh
TXT
else cat <<'TXT'
  Now on the phone: first-time setup follows automatically (time, Wi-Fi, home,
  calendar, speed dial …). Later any time: menu › First-time setup.
  The phone shows new versions in the status menu (up key).
  Security: once everything works, turn USB debugging off again.
  Undo: deinstallieren.sh
TXT
fi
