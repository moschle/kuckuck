#!/bin/bash
# kuckuck – Einrichtungsassistent (macOS/Linux). Inoffiziell, nicht von Punkt.
# Fuehrt Schritt fuer Schritt durch alles; jeder Schritt fragt vorher. Drei Stufen: 1 Punkt repariert, 2 dazu TT9 und
# kuckuck-Apps einzeln (mit Zugaengen), 3 dazu Extras (Signalfarbe, Farben). Abbrechen jederzeit mit Strg+C,
# erneut starten setzt fort (fertige Apps werden einfach erneut eingespielt).
# Meldungen auf Deutsch, wenn der Rechner auf Deutsch steht, sonst Englisch (tx in gemeinsam.sh).
set -uo pipefail
cd "$(dirname "$0")"
[ -d tools ] && export PATH="$PWD/tools:$PATH"   # beigelegtes adb und fastboot, wie in entsperren.sh
. ./gemeinsam.sh   # App-Liste (apps.txt), Berechtigungen, Einstellungen, Sprache (tx) – dieselben wie einrichten.sh im Repo
. ./aussehen.sh    # Farben, Meldungen (ok, warn, stopp, frage), Warten auf das Telefon mit Kabelhinweis – wie entsperren.sh
G=$C_G; D=$C_D; A=$C_0
schritt() { zeile_leeren; echo; echo "${G}● $1${A}"; }   # eigene Fassung: „2/8  Text“ in einem Stueck
weiter() { read -r -p "${D}  $(tx "Enter = weiter" "Enter = continue") ${A}" _; }
PAUSE=${PAUSE:-120}
trap abgebrochen INT   # Strg+C sagt, wie es weitergeht (SKRIPT ist hier installer.sh)
# grund <Ausgabe von adb install>: die haeufigen Fehler in Klartext, sonst nichts
grund() {
  case "$1" in
    *INSUFFICIENT_STORAGE*) tx "Der Speicher des Telefons ist voll. Am Telefon Fotos, Musik oder Apps loeschen, dann den Assistenten erneut starten." "The phone's storage is full. Delete photos, music or apps on the phone, then start the assistant again." ;;
    *UPDATE_INCOMPATIBLE*|*INCONSISTENT_CERTIFICATES*) tx "Auf dem Telefon ist dieselbe App aus einer anderen Quelle. Erst dort entfernen (ihre Daten gehen verloren)." "The phone has the same app from another source. Remove it there first (its data is lost)." ;;
    *VERSION_DOWNGRADE*) tx "Auf dem Telefon ist schon eine neuere Fassung. Nichts zu tun." "The phone already has a newer version. Nothing to do." ;;
    *OLDER_SDK*) tx "Die App braucht ein neueres Android, als das Telefon hat." "The app needs a newer Android than the phone has." ;;
    *"no devices"*|*"not found"*|*offline*) tx "Die Verbindung zum Telefon ist weg. Kabel pruefen." "The connection to the phone is gone. Check the cable." ;;
  esac
}

clear
if [ "$MP02_SPRACHE" = de ]; then cat <<'TXT'

   kuckuck – Einrichtung

   Dauer: etwa 45 Minuten. Das Telefon bleibt am Kabel, du musst es nicht bedienen,
   ausser wenn der Assistent darum bittet. Apps kommen einzeln mit Pausen aufs
   Telefon, damit der alte Akku keine Lastspitzen sieht.

   Laeuft vorne das Drehzeichen mit der Zeit, arbeitet der Assistent: einfach warten.
   Abbrechen jederzeit mit Strg+C, erneut starten setzt fort.

TXT
else cat <<'TXT'

   kuckuck – Setup

   Takes about 45 minutes. The phone stays on the cable; you don't need to touch it
   unless the assistant asks. Apps go onto the phone one at a time with pauses,
   so the old battery sees no load peaks.

   While the spinner and the time are moving, the assistant is working: just wait.
   Cancel any time with Ctrl+C; starting again carries on.

TXT
fi
weiter

schritt "1/8  $(tx "Werkzeug pruefen" "Checking tools")"
if ! command -v adb >/dev/null; then
  if command -v brew >/dev/null && frage "$(tx "adb fehlt. Jetzt mit Homebrew installieren?" "adb is missing. Install it now with Homebrew?")"; then brew install android-platform-tools || stopp "$(tx "Homebrew konnte adb nicht installieren (Meldung oben). Am Telefon wurde nichts veraendert." "Homebrew could not install adb (see above). Nothing was changed on the phone.")" "$(nochmal)"
  else stopp "$(tx "Das Werkzeug adb fehlt auf diesem Rechner. Am Telefon wurde nichts veraendert." "The tool adb is missing on this computer. Nothing was changed on the phone.")" \
         "Mac: brew install android-platform-tools · Linux: sudo apt install adb" "$(nochmal)"; fi
fi
ok "adb ist da" "adb is there"

schritt "2/8  $(tx "Telefon verbinden" "Connect the phone")"
if [ "$MP02_SPRACHE" = de ]; then cat <<'TXT'
  Am MP02:  Einstellungen › Info › 7× „Build-Nummer“ → Entwickleroptionen an
            Einstellungen › System › Entwickleroptionen › „USB-Debugging“ an
  Noch nie eigene Apps auf diesem MP02 gehabt? Dann gleich auch „OEM-Entsperrung“ an,
            sie steht im selben Menue und wird zum Entsperren gebraucht.
  Kabel direkt an den Rechner. Auf dem Telefon „Zulassen“ bestaetigen.
  Mac: Fragt er, ob das Zubehoer verbunden werden darf → „Erlauben“.
  Laedt das Telefon, wird aber nicht gefunden? Dann ist es meist ein reines Ladekabel.
TXT
else cat <<'TXT'
  On the MP02:  Settings › About › tap “Build number” 7× → developer options on
                Settings › System › Developer options › “USB debugging” on
  Never had your own apps on this MP02? Then also turn on “OEM unlocking” now;
                it is in the same menu and is needed for unlocking.
  Cable straight into the computer. Confirm “Allow” on the phone.
  Mac: if it asks whether the accessory may connect → “Allow”.
  Phone charges but is not found? Then it is usually a charge-only cable.
TXT
fi
telefon_warten 20   # erklaert unterwegs: „Zulassen“ am Telefon, Ladekabel ohne Daten, Zubehoer-Freigabe am Mac
modell=$(adb shell getprop ro.product.model </dev/null | tr -d '\r')
if ist_mp02; then ok "Verbunden: $modell" "Connected: $modell"
else
  # Anderes Android-Tastentelefon: nur die Apps, keine System-Eingriffe, keine geaenderten Einstellungen
  tx "  Gefunden: '$modell' – kein MP02. kuckuck kommt als App-Paket darauf: nur die Apps, nichts am System." \
     "  Found: '$modell' – not an MP02. kuckuck goes on as an app package: the apps only, nothing in the system."
  tx "  Vorschau: auf diesem Modell nicht erprobt. Rueckgaengig jederzeit mit deinstallieren.sh" \
     "  Preview: not tried on this model. Undo any time with deinstallieren.sh"
  frage "$(tx "Fortfahren?" "Continue?")" || exit 0
  [ "$PAUSE" = 120 ] && PAUSE=3              # die langen Pausen schonen nur den alten MP02-Akku
fi
android_start_warten

schritt "3/8  $(tx "Akku" "Battery")"
lvl=$(adb shell dumpsys battery </dev/null | awk '/level/{print $2; exit}' | tr -d '\r')
tx "  Akku: ${lvl:-?} %" "  Battery: ${lvl:-?} %"
ist_mp02 || lvl=100   # andere Telefone: kein schwacher Altakku, keine Grenze
[ "${lvl:-0}" -lt 60 ] && stopp "$(tx "Der Akku ist zu leer, noetig sind 60 %. Es wurde nichts veraendert." "The battery is too low, 60 % is needed. Nothing was changed.")" \
  "$(tx "Telefon am Kabel laden lassen." "Leave the phone on the cable to charge.")" "$(nochmal)"

# Drei Stufen (je weiter, desto mehr kuckuck). Von aussen festlegbar: STUFE=1|2|3
if [ -z "${STUFE:-}" ]; then
  echo
  tx "  Wie viel soll sich aendern?" "  How much should change?"
  tx "   1  Punkt, repariert – Punkts Apps bleiben, nur die Fehler sind behoben (System, Tastendienst, Akku, Einstellungen)" \
     "   1  Punkt, repaired – Punkt's apps stay, only the bugs are fixed (system, key service, battery, settings)"
  tx "   2  Dazu einzeln waehlbar: neue Tastatur (TT9) und kuckuck-Apps, mit Zugaengen (Kalender, Chat)" \
     "   2  Plus, each by choice: new keyboard (TT9) and kuckuck apps, with accounts (calendar, chat)"
  tx "   3  Dazu Extras: Gestaltung (wie Punkt oder kuckuck mit Punkten), Signalfarbe, Farben (Punkt-Gruen, Schwarz oder Hell)" \
     "   3  Plus extras: design (like Punkt or kuckuck with dots), signal colour, colours (Punkt green, black or light)"
  read -r -p "  $(tx "Stufe [1/2/3, Enter = 2]" "Level [1/2/3, Enter = 2]"): " STUFE
fi
case "${STUFE:-2}" in 1|2|3) STUFE=${STUFE:-2} ;; *) STUFE=2 ;; esac
ist_mp02 || [ "$STUFE" != 1 ] || { tx "  Stufe 1 gibt es nur fuer das MP02 – weiter mit Stufe 2." "  Level 1 is MP02 only – continuing with level 2."; STUFE=2; }

schritt "4/8  $(tx "System-Reparaturen (optional, fuer Fortgeschrittene)" "System repairs (optional, for advanced users)")"
if ! ist_mp02; then
  tx "  Uebersprungen (nur fuer das MP02)." "  Skipped (MP02 only)."
elif [ -f system.img ] && [ -f lk2nd.img ]; then
  tx "  system.img gefunden. Voraussetzung: entsperrter Bootloader und eine eigene Sicherung." "  system.img found. Requires an unlocked bootloader and your own backup."
  tx "  Achtung: Startet Android danach nicht mehr, hilft nur retten.sh (Tastenkombination fuer Fastboot, erst an einem MP02 beobachtet)." \
     "  Warning: if Android no longer starts afterwards, only retten.sh helps (key combination for fastboot, observed on one MP02 so far)."
  tx "  Rueckweg nur mit zurueck.sh (spielt die Sicherung zurueck und loescht die Daten in einem Durchgang)." \
     "  Way back only with zurueck.sh (restores the backup and erases the data in one go)."
  if frage "$(tx "System jetzt aufspielen? (Telefon startet dabei neu)" "Flash the system now? (the phone restarts)")"; then
    . ./sicher.sh
    command -v fastboot >/dev/null || stopp "$(tx "Das Werkzeug fastboot fehlt auf diesem Rechner. Am Telefon wurde nichts veraendert." "The tool fastboot is missing on this computer. Nothing was changed on the phone.")" \
      "Mac: brew install android-platform-tools · Linux: sudo apt install fastboot" "$(nochmal)"
    sicherung_pruefen; akku_pruefen; oem_pruefen_android
    cmp -s system.img "$SICHERUNG/system.img" && stopp "$(tx "system.img ist dieselbe Datei wie in der Sicherung, also ohne Reparaturen. Nichts aufgespielt." "system.img is the same file as in the backup, so it has no repairs. Nothing was flashed.")" \
      "$(tx "Entweder system.img reparieren (ANLEITUNG-SYSTEM.md) oder erneut starten und Schritt 4 mit n ueberspringen." "Either repair system.img (SYSTEM-GUIDE.md) or start again and skip step 4 with n.")"
    if [ -f startbild.sh ] && [ -f bootanimation.zip ]; then   # Startbild von kuckuck (Eule, Schriftzug, Ruf) ins Abbild
      tx "  Setze das Startbild ins Abbild (am Rechner, ohne Telefon) …" "  Adding the start screen to the image (on the computer, not the phone) …"
      bash startbild.sh system.img bootanimation.zip >/dev/null; case $? in
        0) tx "  Startbild eingesetzt" "  Start screen added" ;;
        2) tx "  Startbild uebersprungen: debugfs fehlt (Mac: brew install e2fsprogs)" "  Start screen skipped: debugfs is missing (Mac: brew install e2fsprogs)" ;;
        *) stopp "$(tx "Startbild liess sich nicht einsetzen. Nichts aufgespielt, das Telefon laeuft normal." "Could not add the start screen. Nothing was flashed, the phone runs normally.")" \
             "$(tx "system.img ist jetzt vielleicht unvollstaendig: neu aus der Sicherung kopieren." "system.img may now be incomplete: copy it from your backup again.")" "$(nochmal)" ;;
      esac
    fi
    # WLAN-Call: drei Zeilen in die build.prop des Abbilds (wlancall.sh); eingeschaltet wird in Schritt 7
    if [ -f wlancall.sh ]; then
      tx "  WLAN-Call: Telefonieren ueber das WLAN, wenn das Mobilfunknetz schwach ist. Am Modem aendert sich nichts." \
         "  Wi-Fi calling: phone calls over Wi-Fi where the mobile network is weak. Nothing is changed in the modem."
      tx "  Belegt auf einem MP02 mit deutscher Telekom und gutem WLAN. Andere Anbieter und Notrufe ueber WLAN: ungeprueft." \
         "  Shown to work on one MP02 with Deutsche Telekom and good Wi-Fi. Other carriers and emergency calls over Wi-Fi: untested."
      tx "  Noch ungeprueft: Von einem so geaenderten Abbild ist bisher kein Telefon gestartet (dort kamen die Werte auf anderem Weg hinein)." \
         "  Not yet checked: no phone has been started from an image changed this way so far (there the values got in another way)."
      tx "  Startet das Telefon danach nicht: retten.sh, dann zurueck.sh. Im Zweifel mit n antworten." \
         "  If the phone does not start afterwards: retten.sh, then zurueck.sh. If in doubt, answer n."
      if frage "$(tx "WLAN-Call einschalten?" "Turn on Wi-Fi calling?")"; then
        bash wlancall.sh system.img >/dev/null; case $? in
          0) WLANCALL=1; tx "  WLAN-Call eingetragen" "  Wi-Fi calling added" ;;
          2) tx "  WLAN-Call uebersprungen: debugfs fehlt (Mac: brew install e2fsprogs)" "  Wi-Fi calling skipped: debugfs is missing (Mac: brew install e2fsprogs)" ;;
          *) stopp "$(tx "WLAN-Call liess sich nicht eintragen. Nichts aufgespielt, das Telefon laeuft normal." "Could not add Wi-Fi calling. Nothing was flashed, the phone runs normally.")" \
               "$(tx "system.img ist jetzt vielleicht unvollstaendig: neu aus der Sicherung kopieren." "system.img may now be incomplete: copy it from your backup again.")" "$(nochmal)" ;;
        esac
      else
        bash wlancall.sh system.img aus >/dev/null 2>&1 || true
      fi
    fi
    ohnebide=""   # BlackBerrys BIDE-App entfernen (experimentell, sys/ohnebide.sh): sonst verklemmt sich der Start oft
    if [ -f ohnebide.sh ]; then
      tx "  BIDE (BlackBerry-Pruefdienst) verklemmt oft den Start: das Telefon schlaeft dann nie (gemessen: 1,8 % Akku pro Stunde bei dunklem Bildschirm)." \
         "  BIDE (BlackBerry check service) often jams the start: the phone then never sleeps (measured: 1.8 % battery per hour with the screen off)."
      tx "  Entfernt wird nur die App; von Hand an einem MP02 erprobt, dieser Schritt selbst ist noch ungetestet. Rueckweg (alle Daten bleiben): system.img.mitbide." \
         "  Only the app is removed; tried by hand on one MP02, this step itself is still untested. Way back (all data stays): system.img.mitbide."
      if frage "$(tx "BIDE aus dem System entfernen? (experimentell)" "Remove BIDE from the system? (experimental)")"; then
        bash ohnebide.sh system.img | sed 's/^/  /'; case ${PIPESTATUS[0]} in
          0) [ -f system.img.mitbide ] && ohnebide=1 ;;
          2) tx "  BIDE bleibt: debugfs fehlt (Mac: brew install e2fsprogs)" "  BIDE stays: debugfs is missing (Mac: brew install e2fsprogs)" ;;
          *) stopp "$(tx "BIDE liess sich nicht sauber entfernen (Meldung oben). Nichts aufgespielt." "Could not remove BIDE cleanly (message above). Nothing was flashed.")" ;;
        esac
      fi
    fi
    adb reboot bootloader </dev/null; fastboot_warten
    bootloader_vorbereiten
    kasten "$C_R" "$(tx "Jetzt wird system aufgespielt (etwa 1 Minute)." "system is flashed now (about 1 minute).")" \
      "$(tx "Kabel und Telefon NICHT beruehren, Rechner nicht zuklappen, nicht abbrechen." "Do NOT touch the cable or the phone, do not close the computer, do not cancel.")"
    trap '' INT     # waehrend des Aufspielens kein Strg+C, wie in entsperren.sh
    fastboot flash system system.img || stopp "$(tx "Aufspielen fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen." "Flashing failed. Do NOT restart the phone, leave the cable plugged in.")" \
      "$(tx "Jetzt starten: $(befehl zurueck.sh)" "Run this now: $(befehl zurueck.sh)")" \
      "$(tx "Das spielt deine Sicherung zurueck und loescht alle Daten; das Telefon ist danach wie neu." "It restores your backup and erases all data; the phone is then like new.")"
    trap abgebrochen INT
    ok "system aufgespielt" "system flashed"
    erklaer "Der erste Start kann bis zu 10 Minuten dauern. Nichts druecken." "The first start can take up to 10 minutes. Do not press anything."
    fastboot reboot
    if [ -z "$ohnebide" ]; then android_neustart
    else ohnebide_pruefen system.img.mitbide; fi   # ohne BIDE: mit Zeitgrenze, bei Problemen zurueck zum Abbild mit BIDE
    ok "Android laeuft" "Android is running"
  else
    tx "  Uebersprungen, das System bleibt, wie es ist." "  Skipped, the system stays as it is."
  fi
else
  tx "  Uebersprungen (kein system.img neben dem Assistenten). Siehe ANLEITUNG-SYSTEM.md." "  Skipped (no system.img next to the assistant). See SYSTEM-GUIDE.md."
fi

schritt "5/8  $(tx "Apps aufspielen (je ${PAUSE} s Pause)" "Installing apps (${PAUSE} s pause each)")"
up() { adb shell cat /proc/uptime 2>/dev/null </dev/null | cut -d. -f1; }
while ist_mp02 && u=$(up) && [ "$u" -lt 300 ] 2>/dev/null; do
  pause_zeigen "$((300 - u))" "$(tx "Telefon kommt nach dem Start zur Ruhe" "Phone is settling down after starting")"
done
# Reihenfolge: AnkiDroid (Voraussetzung fuer Anki), dann die Apps wie in apps.txt; was im Paket fehlt, wird uebersprungen
dateien=""
if [ "$STUFE" = 1 ]; then
  [ -f apps/helfer.apk ] && dateien="apps/helfer.apk"     # Stufe 1: nur der Helfer (Tastendienst, Akku, Einstellungen)
  [ -f apps/aktualisieren.apk ] && dateien="$dateien apps/aktualisieren.apk"   # und spaetere Updates ohne Rechner
else
  # Opt-in: Tastatur und jede App einzeln; Helfer kommt immer mit (Einstellungen, Tastendienst)
  [ -f apps/0_tt9.apk ] && frage "$(tx "Neue Tastatur TT9 (Punkt-Look, deutsches Woerterbuch)?" "New keyboard TT9 (Punkt look, dictionaries)?")" && dateien="apps/0_tt9.apk"
  [ -f apps/helfer.apk ] && dateien="$dateien apps/helfer.apk"
  [ -f apps/aktualisieren.apk ] && dateien="$dateien apps/aktualisieren.apk"
  tx "  Welche kuckuck-Apps? (j = aufspielen)" "  Which kuckuck apps? (y = install)"
  for a in $(namen); do
    case "$a" in helfer|aktualisieren) continue ;; esac
    [ -f "apps/$a.apk" ] || continue
    if ! ist_mp02 && v=$(vorhandene_app "$a") && [ -n "$v" ]; then   # Dopplung: das Telefon hat schon eine eigene App dafuer
      v=$(app_name "$v"); tx "  $a: auf dem Telefon gibt es schon $v." "  $a: the phone already has $v."
      read -r -p "  $(tx "1 kuckuck dazu (die vorhandene bleibt im Ordner Anwendungen), 2 nur die vorhandene [Enter = 1]" "1 add kuckuck (the existing one stays in the Applications folder), 2 only the existing one [Enter = 1]"): " d
      [ "${d:-1}" = 2 ] && continue
    fi
    if frage "$(printf '%-12s' "$a")"; then
      [ "$a" = karten ] && [ -f apps/0_ankidroid.apk ] && dateien="apps/0_ankidroid.apk $dateien"   # Voraussetzung fuer Karten
      dateien="$dateien apps/$a.apk"
    fi
  done
fi
alte_entfernen
ist_mp02 || netzsperre_pruefen
# Probe: Laesst das Telefon eigene Apps zu? Die kleinste App zuerst (Punkts Firmware sperrt „adb install“).
probe=$(ls -S $dateien 2>/dev/null | tail -1)
if [ -n "$probe" ]; then
  tx "  Probe, ob das Telefon eigene Apps zulaesst ($(basename "$probe" .apk), bis 2 Minuten) …" \
     "  Testing whether the phone accepts your own apps ($(basename "$probe" .apk), up to 2 minutes) …"
  sperre_pruefen "$probe"
  case $? in
    0) ok "Eigene Apps sind erlaubt" "Your own apps are allowed" ;;
    1) echo
       if ist_mp02 && [ -f entsperren.sh ] && frage "$(tx "Jetzt entsperren? Das LOESCHT ALLE DATEN auf dem Telefon; vor dem Loeschen fragt das Skript noch einmal." "Unlock now? This ERASES ALL DATA on the phone; the script asks once more before erasing.")"; then
         trap ':' INT          # Strg+C beantwortet entsperren.sh selbst
         bash entsperren.sh || exit 1
         trap abgebrochen INT
         tx "  Zurueck im Assistenten. Pruefe die Sperre noch einmal …" "  Back in the assistant. Checking the block once more …"
         sperre_pruefen "$probe" || stopp "$(tx "Das Telefon laesst noch keine eigenen Apps zu." "The phone does not accept your own apps yet.")" \
           "$(tx "Entsperren abgebrochen? Dann fortsetzen: $(befehl entsperren.sh)" "Cancelled the unlocking? Then carry on with: $(befehl unlock.sh)")" "$(nochmal)"
       elif ist_mp02; then
         stopp "$(tx "Ohne Entsperren gehen keine eigenen Apps auf das Telefon. Es wurde nichts aufgespielt." "Without unlocking, your own apps cannot go on the phone. Nothing was installed.")" \
           "$(tx "Wenn du so weit bist (loescht alle Daten): $(befehl entsperren.sh)" "When you are ready (erases all data): $(befehl unlock.sh)")" "$(nochmal)"
       else
         stopp "$(tx "Dieses Telefon laesst keine eigenen Apps ueber USB zu. Es wurde nichts aufgespielt." "This phone does not accept your own apps over USB. Nothing was installed.")" "$(melden)"
       fi ;;
    2) warn "Die Probe hat nicht geklappt, der Assistent versucht es trotzdem weiter. Antwort des Telefons:" "The test did not work; the assistant carries on anyway. The phone answered:"
       echo "$SPERRE_AUSGABE" | tail -1 | sed 's/^/      /'
       grund "$SPERRE_AUSGABE" | sed 's/^/      /' ;;
  esac
fi
anzahl=$(set -- $dateien; echo $#); nr=0; fehlt=""
[ "$anzahl" -gt 0 ] && tx "  Anzahl: $anzahl. Nach jeder App $PAUSE s Pause, zusammen mindestens $(( (anzahl * PAUSE + 59) / 60 )) min. Du musst nichts tun." \
                          "  Number of apps: $anzahl. $PAUSE s pause after each, at least $(( (anzahl * PAUSE + 59) / 60 )) min in total. Nothing for you to do."
for f in $dateien; do
  n=$(basename "$f" .apk); nr=$((nr+1))
  if ! apk_passt "$f"; then   # mitgelieferte fremde APK fuer einen anderen Prozessor (z. B. AnkiDroid nur 32 Bit)
    printf "  %-12s " "$n"; tx "uebersprungen: gebaut fuer $APK_ABIS, das Telefon kann $TEL_ABIS." "skipped: built for $APK_ABIS, the phone runs $TEL_ABIS."
    [ "$n" = 0_ankidroid ] && tx "               AnkiDroid bitte selbst installieren (F-Droid oder Play Store); Anki von kuckuck nutzt es dann." \
                                 "               Please install AnkiDroid yourself (F-Droid or Play Store); kuckuck's Anki then uses it."
    continue
  fi
  vor=$(up)
  laeuft "$(tx "Spiele $n auf ($nr/$anzahl)" "Installing $n ($nr/$anzahl)")" adb install -r "$f"; aus=$(cat "$LAUF_LOG")
  case "$aus" in
    *INSTALL_FAILED_NOT_SUPPORT*)
      stopp "$(tx "Das Telefon laesst keine eigenen Apps zu (Installationssperre). $n wurde nicht aufgespielt." "The phone does not accept your own apps (install block). $n was not installed.")" \
        "$(tx "Erst entsperren (loescht alle Daten): $(befehl entsperren.sh)" "Unlock it first (erases all data): $(befehl unlock.sh)")" "$(nochmal)" ;;
    *Success*) ok "$n aufgespielt ($nr/$anzahl)" "$n installed ($nr/$anzahl)" ;;
    *) warn "$n wurde NICHT aufgespielt ($nr/$anzahl). Antwort des Telefons:" "$n was NOT installed ($nr/$anzahl). The phone answered:"; log_zeigen 1
       grund "$aus" | sed 's/^/      /'; fehlt="$fehlt $n" ;;
  esac
  pause_zeigen "$PAUSE" "$(tx "Pause fuer den Akku, dann geht es weiter" "Pause for the battery, then it carries on")"
  nach=$(up)
  [ -z "$nach" ] && stopp "$(tx "Das Telefon antwortet nicht mehr: Kabel locker, oder es startet gerade neu." "The phone no longer answers: loose cable, or it is restarting.")" \
    "$(tx "Die Apps mit Haken oben bleiben auf dem Telefon, es ist nichts verloren." "The apps ticked above stay on the phone, nothing is lost.")" \
    "$(tx "Kabel pruefen und 5 Minuten warten. $(nochmal)" "Check the cable and wait 5 minutes. $(nochmal)")"
  [ "$nach" -lt "${vor:-0}" ] && stopp "$(tx "Das Telefon ist neu gestartet. Bei einem alten Akku passiert das unter Last." "The phone has restarted. With an old battery this happens under load.")" \
    "$(tx "Die Apps mit Haken oben bleiben auf dem Telefon, es ist nichts verloren." "The apps ticked above stay on the phone, nothing is lost.")" \
    "$(tx "5 Minuten am Kabel warten. $(nochmal)" "Wait 5 minutes with the phone on the cable. $(nochmal)")"
done

schritt "6/8  $(tx "Berechtigungen" "Permissions")"
haenger_pruefen   # MP02: BIDE-Startverklemmung loesen, sonst gingen die Berechtigungen beim naechsten Start verloren
laeuft "$(tx "Vergebe Berechtigungen, das kann einige Minuten dauern" "Granting permissions, this can take a few minutes")" rechte_vergeben; cat "$LAUF_LOG"
ok "Berechtigungen vergeben" "Permissions granted"

schritt "7/8  $(tx "Einstellungen" "Settings")"
laeuft "$(tx "Setze Einstellungen" "Applying settings")" einstellungen_setzen; cat "$LAUF_LOG"
if [ "${WLANCALL:-0}" = 1 ] && ist_mp02; then
  if wlancall_moeglich; then wlancall_einschalten; tx "  WLAN-Call eingeschaltet (WLAN bevorzugt). Abschalten: deinstallieren.sh" "  Wi-Fi calling turned on (Wi-Fi preferred). To turn it off: deinstallieren.sh"
  else tx "  WLAN-Call: Das Telefon meldet die Freigabe nicht – nicht eingeschaltet." "  Wi-Fi calling: the phone does not report it as available – not turned on."; fi
fi
ok "Einstellungen gesetzt" "Settings applied"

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
    else warn "Nicht angekommen. Spaeter am Telefon eingeben: Kalender › Anmeldung" "Did not arrive. Enter it later on the phone: Calendar › sign-in"; fi
  else tx "  uebersprungen" "  skipped"; fi
  unset zu zp zurl
fi

if adb shell pm list packages "$P.chat" </dev/null | tr -d '\r' | grep -q "package:$P.chat\$" \
   && frage "$(tx "Chat-Zugang (eigener Server, mp02-gateway) jetzt hier eingeben?" "Enter the chat account (own server, mp02-gateway) here now?")"; then
  read -r -p "  $(tx "Adresse (https://…)" "Address (https://…)"): " cu
  read -r -s -p "  Token ($(tx "unsichtbar" "hidden")): " ct; echo
  if chat_zugang_senden "$cu" "$ct"; then tx "  ok: Chat liest den Zugang beim naechsten Start" "  ok: Chat picks up the account on its next start"
  else warn "Nicht angekommen. Die Adresse muss mit https:// beginnen. Den Assistenten spaeter erneut starten." "Did not arrive. The address must start with https://. Start the assistant again later."; fi
  unset cu ct
fi
tx "  Am Telefon gehen jetzt kurz mehrere Apps auf und wieder zu (etwa eine halbe Minute). Nichts druecken." \
   "  Several apps now open and close briefly on the phone (about half a minute). Do not press anything."
einmal_oeffnen   # sonst kommen nach einem Neustart keine Wecker, Termine und Chat-Meldungen, bis jede App einmal offen war

fi

if [ "$STUFE" = 3 ]; then
  schritt "$(tx "Extras" "Extras")"
  tx "  Gestaltung: 0 wie Punkt, 1 kuckuck mit Punkten (Punktreihen statt Zahlen fuer Helligkeit und Lautstaerke)" \
     "  Design: 0 like Punkt, 1 kuckuck with dots (rows of dots instead of numbers for brightness and volume)"
  read -r -p "  [0/1, Enter = 0]: " fg; case "${fg:-0}" in 0|1) adb shell settings put global mp02_ruhe_signal "${fg:-0}" </dev/null ;; esac
  tx "  Signalfarbe (zeigt nur an, dass etwas laeuft): 0 weiss, 1 Bernstein, 2 Gruen, 3 Blau" \
     "  Signal colour (only shows that something is running): 0 white, 1 amber, 2 green, 3 blue"
  read -r -p "  [0-3, Enter = 1]: " fa; case "${fa:-1}" in [0-3]) adb shell settings put global mp02_akzent "${fa:-1}" </dev/null ;; esac
  read -r -p "  $(tx "Grund: 0 Punkt-Gruen, 1 Schwarz, 2 Hell (schwarz auf weiss) [Enter = 0]" "Background: 0 Punkt green, 1 black, 2 light (black on white) [Enter = 0]"): " fb
  case "${fb:-0}" in
    0|1) adb shell settings put global mp02_farbe "${fb:-0}" </dev/null; adb shell settings put secure accessibility_display_inversion_enabled 0 </dev/null ;;
    2) adb shell settings put global mp02_farbe 1 </dev/null; adb shell settings put secure accessibility_display_inversion_enabled 1 </dev/null ;;   # wie „Hell“ im Helfer
  esac
  unset fa fb fg
fi

[ -f VERSION ] && adb shell settings put global mp02_version "$(cat VERSION)" </dev/null >/dev/null 2>&1
if [ -n "$fehlt" ]; then
  warn "Nicht aufgespielt:$fehlt (Grund siehe Schritt 5). Alles andere ist fertig." "Not installed:$fehlt (see step 5 for the reason). Everything else is done."
  nochmal | sed 's/^/    /'
fi
echo; if [ -n "$fehlt" ]; then echo "$C_Y  $(tx "Fertig, bis auf:$fehlt" "Done, except for:$fehlt")${A}"; else echo "${G}  $(tx "Fertig." "Done.")${A}"; fi
if [ "$MP02_SPRACHE" = de ]; then cat <<'TXT'
  Jetzt am Telefon: Die Ersteinrichtung folgt automatisch (Uhrzeit, WLAN, Zuhause,
  Kalender, Kurzwahl …). Spaeter jederzeit: Menue › Ersteinrichtung.
  Neue Versionen meldet das Telefon im Statusmenue (Taste hoch) und holt sie dort ueber WLAN.
  Sicherheit: Wenn alles laeuft, USB-Debugging wieder ausschalten.
  Rueckgaengig: deinstallieren.sh
TXT
else cat <<'TXT'
  Now on the phone: first-time setup follows automatically (time, Wi-Fi, home,
  calendar, speed dial …). Later any time: menu › First-time setup.
  The phone shows new versions in the status menu (up key) and gets them there over Wi-Fi.
  Security: once everything works, turn USB debugging off again.
  Undo: deinstallieren.sh
TXT
fi
