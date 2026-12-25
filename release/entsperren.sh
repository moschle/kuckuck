#!/bin/bash
# kuckuck – MP02 (1. Generation) entsperren, genau der Weg, der am 12./13.12. am eigenen MP02 lief,
# ergaenzt um das, was am 22.12.2026 an einem zweiten MP02 dazugelernt wurde (siehe ANLEITUNG-SYSTEM.md, „Gelernt“).
# Grundlage: remowashere/punkt-mp02-gen1-unlock (MIT), eingebunden als Fork moschle/punkt-mp02-gen1-unlock
# (Ordner unlock/ im Paket). Punkts Software wird nie verteilt: gepatcht wird nur die Kopie vom eigenen Telefon.
# Auf Englisch: unlock.sh (gleiches Skript, alle Meldungen englisch, mit --help).
#
# Ablauf (jeder Schritt wird geprueft, bei einem Fehler wird nichts weiter aufgespielt):
#   1 Rechner pruefen (e2fsprogs, python3, vdexExtractor, zip, lk2nd-Pruefsumme)
#   2 Telefon pruefen (Datenkabel, MP02 mit Android 8.1, Firmware, Akku; schon entsperrt? dann fertig)
#   3 Bootloader oeffnen:
#       Schloss 1 „unlocked“          fastboot flashing unlock            – loescht alle Daten
#       Schloss 2 „critical unlocked“ fastboot flashing unlock_critical   – loescht alle Daten
#     Schloss 2 nur, wenn der Bootloader „fastboot boot“ (also lk2nd) wirklich mit „unlock device to use this command“
#     verweigert. Das ist bisher an einem MP02 beobachtet; ein Versuch vorweg erspart den anderen ein Loeschen.
#     Jedes Loeschen schaltet „OEM-Entsperrung“ wieder aus: das Skript wartet, bis sie wieder an ist.
#   4 lk2nd starten (nur im Arbeitsspeicher)
#   5 Vollsicherung per lk2nd: boot (+ boot-anfang), recovery, system, vendor -> sicherung/ + pruefsummen.txt
#   6 Installationssperre in der KOPIE von system patchen (1 Byte in services, remowasheres Skripte)
#   7 gepatchtes system per lk2nd aufspielen, Test-Installation
# Neu starten setzt fort: offene Schloesser und eine vorhandene Sicherung werden erkannt.
set -uo pipefail
cd "$(dirname "$0")"
[ -d tools ] && export PATH="$PWD/tools:$PATH"
. ./gemeinsam.sh

. ./aussehen.sh    # Farben, Meldungen, Drehzeichen, Warten auf das Telefon (gemeinsam mit zurueck.sh und installer.sh)
SCHRITTE=7
SKRIPT=${SKRIPT:-entsperren.sh}; trap abgebrochen INT   # Strg+C sagt, wie es weitergeht
. ./sicher.sh      # nach aussehen.sh: sicher.sh nimmt dann dessen farbige Meldungen

# --- Telefon: warten, Zustaende ------------------------------------------------------------------------------------
g() { adb shell getprop "$1" </dev/null 2>/dev/null | tr -d '\r'; }
oem_ist_an() { [ "$(adb shell getprop sys.oem_unlock_allowed 2>/dev/null | tr -d '\r')" = 1 ]; }
ins_bootloader() {
  im_bootloader && return 0
  adb reboot bootloader </dev/null >/dev/null 2>&1
  warte_bis 60 "$(tx "Telefon startet in den Bootloader (bis 1 Minute)" "Phone is starting into the bootloader (up to 1 minute)")" im_bootloader \
    || bootloader_fehlt
  sleep 2   # direkt nach dem Auftauchen kann das erste Kommando noch ins Leere laufen
  bootloader_da
}
zu_android() {
  fastboot reboot >/dev/null 2>&1
  android_neustart
  ok "Android laeuft wieder" "Android is running again"
}
# Gelernt: Jedes Loeschen (Schloss 1 wie Schloss 2) schaltet „OEM-Entsperrung“ aus. Ohne sie oeffnet der Bootloader
# kein Schloss mehr („oem unlock is not allowed“). Darum hier warten, bis sie wieder an ist.
oem_an_warten() {
  if ! oem_ist_an; then
    kasten "$C_Y" \
      "$(tx "„OEM-Entsperrung“ ist aus. Am MP02: Einstellungen › System › Entwickleroptionen › „OEM-Entsperrung“ an." \
            "“OEM unlocking” is off. On the MP02: Settings › System › Developer options › “OEM unlocking” on.")" \
      "$(tx "(Jedes Loeschen schaltet sie wieder aus.) Das Skript macht von selbst weiter, sobald sie an ist." \
            "(Every erase switches it off again.) The script carries on by itself as soon as it is on.")"
    warte_bis 0 "$(tx "Warte, bis du „OEM-Entsperrung“ einschaltest" "Waiting for you to turn on “OEM unlocking”")" oem_ist_an
  fi
  ok "„OEM-Entsperrung“ ist an" "“OEM unlocking” is on"
}

oem_ist_aus() { [ "$(adb shell getprop sys.oem_unlock_allowed 2>/dev/null | tr -d '\r')" = 0 ]; }
# „OEM-Entsperrung“ steht auf an, der Bootloader meldet aber get_unlock_ability: 0. Aus- und Einschalten schreibt den
# Wert neu, den der Bootloader liest. Ob das an solchen Telefonen reicht, ist nicht belegt; geloescht wird dabei nichts.
oem_umlegen() {
  kasten "$C_Y" \
    "$(tx "„OEM-Entsperrung“ ist an, der Bootloader sagt trotzdem nein. Bitte am MP02 einmal AUS und wieder AN schalten:" \
          "“OEM unlocking” is on, but the bootloader still says no. Please turn it OFF and ON again on the MP02:")" \
    "$(tx "Einstellungen › System › Entwickleroptionen › „OEM-Entsperrung“. Das Skript macht danach von selbst weiter." \
          "Settings › System › Developer options › “OEM unlocking”. The script then carries on by itself.")"
  warte_bis 0 "$(tx "Warte, bis du „OEM-Entsperrung“ ausschaltest" "Waiting for you to turn “OEM unlocking” off")" oem_ist_aus
  oem_an_warten
}
# Nach „n“: die Wahrheit sagen, wenn in diesem Lauf schon ein Schloss geoeffnet (und damit geloescht) wurde
abgelehnt() {
  if [ $((V1+V2)) -gt 0 ]; then tx "  Abgebrochen. Ein Schloss ist schon offen, das Telefon wurde dabei geloescht. Das System ist unveraendert." \
                                   "  Cancelled. One lock is already open, which erased the phone. The system itself is unchanged."
  else tx "  Abgebrochen, nichts veraendert." "  Cancelled, nothing changed."; fi
}
oem_nein_stopp() {
  local wann; wann=$(tx "In diesem Lauf wurde kein Schloss geoeffnet und nichts geloescht." "No lock was opened and nothing was erased in this run.")
  [ $((V1+V2)) -gt 0 ] && wann=$(tx "Das Telefon wurde in diesem Lauf bereits geloescht, das Systemabbild ist unveraendert." "The phone has already been erased in this run; its system image is unchanged.")
  tx "  Firmware: $VER" "  Firmware: $VER"
  stopp "$(tx "Der Bootloader erlaubt das Entsperren nicht, obwohl „OEM-Entsperrung“ an ist. $wann" \
             "The bootloader does not allow unlocking although “OEM unlocking” is on. $wann")" \
    "$(tx "Bitte die Ausgabe oben melden, vor allem die Firmware. Noch einmal versuchen aendert vermutlich nichts." \
          "Please report the output above, above all the firmware. Trying again will probably not change anything.")" "$(melden)"
}

# schloss_oeffnen <unlock|unlock_critical>: Telefon ist im Bootloader und erlaubt das Entsperren
schloss_oeffnen() {
  local aus; aus=$(fastboot flashing "$1" 2>&1)
  case "$aus" in
    *FAILED*|*error*) printf '%s\n' "$aus" | sed 's/^/      /'
                      fastboot reboot >/dev/null 2>&1
                      stopp "$(tx "Der Bootloader hat „fastboot flashing $1“ abgelehnt. Das Schloss bleibt zu. Ob das Telefon dabei geloescht wurde, siehst du nach dem Neustart." \
                                 "The bootloader refused “fastboot flashing $1”. The lock stays closed. Whether this erased the phone shows after the restart.")" \
                        "$(tx "Steht oben „not allowed“: am MP02 „OEM-Entsperrung“ einschalten (Einstellungen › System › Entwickleroptionen)." \
                              "If it says “not allowed” above: turn on “OEM unlocking” on the MP02 (Settings › System › Developer options).")" \
                        "$(nochmal)" "$(melden)" ;;
  esac
  ok "Bootloader hat „fastboot flashing $1“ angenommen" "The bootloader accepted “fastboot flashing $1”"
  kasten "$C_C" \
    "$(tx "Das Telefon loescht sich jetzt und startet neu. Das dauert einige Minuten, der Bildschirm kann dabei" \
          "The phone now erases itself and restarts. This takes a few minutes; the screen may stay black or")" \
    "$(tx "schwarz sein oder beim Punkt-Bild stehen. Fragt es etwas, mit seinen Tasten bestaetigen." \
          "show the Punkt picture meanwhile. If it asks something, confirm with its keys.")" \
    "" \
    "$(tx "Jetzt bist du dran, am Telefon:" "Now it is your turn, on the phone:")" \
    "$(tx "  1  Ersteinrichtung durchgehen" "  1  Go through the first-time setup")" \
    "$(tx "  2  Einstellungen › Info › 7× auf „Build-Nummer“" "  2  Settings › About › tap “Build number” 7×")" \
    "$(tx "  3  Einstellungen › System › Entwickleroptionen › „USB-Debugging“ an, diesen Rechner „Immer zulassen“" "  3  Settings › System › Developer options › “USB debugging” on, “Always allow” this computer")" \
    "$(tx "  4  Im selben Menue „OEM-Entsperrung“ wieder an (das Loeschen hat sie ausgeschaltet)" "  4  In the same menu, “OEM unlocking” on again (the erase switched it off)")" \
    "" \
    "$(tx "Hier am Rechner nichts tun: Das Skript wartet und macht von selbst weiter, sobald 3 und 4 erledigt sind. Es wartet beliebig lange." \
          "Nothing to do here on the computer: the script waits and carries on by itself once 3 and 4 are done. It waits as long as you need.")"
  # erst nach 10 Minuten an Kabel und USB-Debugging erinnern: vorher ist das Telefon noch mit sich beschaeftigt
  android_warten 600 "$(tx "Warte, bis USB-Debugging am Telefon wieder an ist" "Waiting until USB debugging is on again")"
  ok "Telefon ist zurueck" "The phone is back"
  oem_an_warten
  akku_pruefen
}

# Was am Ende als erledigt dasteht
ERLEDIGT=()
erledigt() { ERLEDIGT+=("$(tx "$1" "$2")"); }

# --- Los -----------------------------------------------------------------------------------------------------------
echo
printf '  %s%s%s\n' "$C_B" "$(tx "kuckuck · MP02 entsperren" "kuckuck · Unlock the MP02")" "$C_0"
printf '  %s%s%s\n' "$C_D" "$(tx "Punkt MP02, 1. Generation · Android 8.1" "Punkt MP02, 1st generation · Android 8.1")" "$C_0"
echo
tx "  Damit eigene Apps aufs Telefon duerfen, sind drei Dinge noetig:" "  For your own apps to be allowed on the phone, three things are needed:"
tx "    · der Bootloader offen (Schloss 1 „unlocked“; Schloss 2 „critical“ nur, wenn das Telefon es verlangt)" \
   "    · the bootloader open (lock 1 “unlocked”; lock 2 “critical” only if the phone insists on it)"
tx "    · eine Vollsicherung deines Telefons (der einzige Weg zurueck)" "    · a full backup of your phone (the only way back)"
tx "    · die Installationssperre in Punkts System entfernt (1 Byte, nur in der Kopie deines Telefons)" \
   "    · Punkt's install gate removed (1 byte, only in the copy of your own phone)"
echo
tx "  Es sind 7 Schritte. Am Telefon hast du nur in Schritt 3 zu tun (nach dem Loeschen kurz neu einrichten)." \
   "  There are 7 steps. You only have to do something on the phone in step 3 (brief setup after the erase)."
tx "  Laeuft vorne das Drehzeichen mit der Zeit, arbeitet das Skript. Dann einfach warten." \
   "  While the spinner and the time are moving, the script is working. Just wait."
tx "  Bereits Erledigtes wird erkannt und uebersprungen. Abbrechen jederzeit mit Strg+C, ausser beim Aufspielen." \
   "  Anything already done is detected and skipped. Cancel any time with Ctrl+C, except while flashing."
kasten "$C_Y" \
  "$(tx "Ganz ohne Risiko ist das nicht. Startet Android nach dem Aufspielen nicht mehr (Schritt 7), hilft:" \
        "This is not entirely without risk. If Android no longer starts after flashing (step 7), use:")" \
  "  $(befehl retten.sh)" \
  "$(tx "Es zeigt, welche Tasten du dann halten musst. Dieser Weg ist bisher erst an einem MP02 erprobt." \
        "It shows which keys to hold. So far this way has been tried on one MP02 only.")"
# Mac waehrend des Ablaufs wach halten
command -v caffeinate >/dev/null && { caffeinate -dims -w $$ & }
GEPRUEFT="EU.02.01.0091"   # Firmware, mit der dieser Weg am echten MP02 lief

U=unlock/scripts
DBG="$(command -v debugfs || echo /opt/homebrew/opt/e2fsprogs/sbin/debugfs)"
FSCK="$(command -v e2fsck || echo /opt/homebrew/opt/e2fsprogs/sbin/e2fsck)"
VDEX="$(command -v vdexExtractor || echo "$PWD/tools/vdexExtractor")"
ARB="${ARBEIT:-arbeit}"
# e2fsck ohne Schreiben; Androids eigene Abbilder melden immer „Padding at end of inode bitmap is not set“ – das ist harmlos
fs_sauber() {
  local out rc; out=$(LC_ALL=C "$FSCK" -fn "$1" 2>&1); rc=$?
  [ $rc = 0 ] && return 0
  [ $rc = 4 ] && ! printf '%s\n' "$out" | grep -E "\? no$" | grep -vq "Padding at end of inode bitmap is not set"
}

# --- 1 Rechner -------------------------------------------------------------------------------------------------------
schritt 1 "Rechner pruefen" "Checking the computer"
for w in "$DBG" "$FSCK"; do [ -x "$w" ] || stopp "$(tx "Das Werkzeug e2fsprogs fehlt auf diesem Rechner. Am Telefon wurde nichts veraendert." "The tool e2fsprogs is missing on this computer. Nothing was changed on the phone.")" \
  "Mac: brew install e2fsprogs · Linux: sudo apt install e2fsprogs" "$(nochmal)"; done
# vdexExtractor liegt fuer Macs mit Apple-Chip in tools/. Gelernt: die Datei kann fehlen (geloescht, anderer Rechner).
# Dann aus dem Quelltext bauen. Neuere clang-Fassungen brechen dessen make.sh mit -Werror ab (-Warray-parameter),
# darum direkt make mit eigenen CFLAGS – so lief es am 22.12.2026 auf macOS.
# Fester Stand statt "neuester": genau dieser Commit wurde gebaut und am echten MP02 benutzt.
VDEX_COMMIT=78f283b60ab6991fa27eeaff7d7be16409401c08
vdex_bauen() {
  local q="$PWD/tools/.vdexExtractor-src"
  rm -rf "$q"
  git init -q "$q" \
    && git -C "$q" fetch -q --depth 1 https://github.com/anestisb/vdexExtractor.git "$VDEX_COMMIT" \
    && git -C "$q" checkout -q --detach FETCH_HEAD \
    && [ "$(git -C "$q" rev-parse HEAD)" = "$VDEX_COMMIT" ] \
    && make -C "$q/src" CC=clang CFLAGS="-std=gnu99 -O2 -Wno-error -Wno-everything -c" \
    && [ -x "$q/bin/vdexExtractor" ] && mkdir -p tools && cp "$q/bin/vdexExtractor" tools/vdexExtractor && rm -rf "$q"
}
if [ ! -x "$VDEX" ]; then
  warn "vdexExtractor fehlt (sollte in tools/ liegen)." "vdexExtractor is missing (it should be in tools/)."
  if command -v git >/dev/null && command -v clang >/dev/null && command -v make >/dev/null \
     && frage "$(tx "Jetzt aus dem Quelltext bauen (github.com/anestisb/vdexExtractor, etwa 30 s)?" "Build it from source now (github.com/anestisb/vdexExtractor, about 30 s)?")"; then
    laeuft "$(tx "Baue vdexExtractor" "Building vdexExtractor")" vdex_bauen || { log_zeigen; stopp "$(tx "vdexExtractor liess sich nicht bauen. Am Telefon wurde nichts veraendert." "Could not build vdexExtractor. Nothing was changed on the phone.")" \
      "$(tx "Internetverbindung pruefen." "Check the internet connection.")" "$(nochmal)" "$(melden)"; }
    VDEX="$PWD/tools/vdexExtractor"
  else
    stopp "$(tx "vdexExtractor fehlt. Am Telefon wurde nichts veraendert." "vdexExtractor is missing. Nothing was changed on the phone.")" \
          "$(tx "Von Hand bauen: git clone https://github.com/anestisb/vdexExtractor && git -C vdexExtractor checkout $VDEX_COMMIT && make -C vdexExtractor/src CC=clang CFLAGS=\"-std=gnu99 -O2 -Wno-error -Wno-everything -c\", dann vdexExtractor/bin/vdexExtractor nach tools/ kopieren." \
                "Build it by hand: git clone https://github.com/anestisb/vdexExtractor && git -C vdexExtractor checkout $VDEX_COMMIT && make -C vdexExtractor/src CC=clang CFLAGS=\"-std=gnu99 -O2 -Wno-error -Wno-everything -c\", then copy vdexExtractor/bin/vdexExtractor into tools/.")" "$(nochmal)"
  fi
fi
for w in adb fastboot python3 zip; do
  command -v "$w" >/dev/null || stopp "$(tx "Das Werkzeug $w fehlt auf diesem Rechner. Am Telefon wurde nichts veraendert." "The tool $w is missing on this computer. Nothing was changed on the phone.")" \
    "$(case "$w" in adb|fastboot) echo "Mac: brew install android-platform-tools · Linux: sudo apt install adb fastboot" ;; *) echo "Mac: brew install $w · Linux: sudo apt install $w" ;; esac)" "$(nochmal)"
done
for f in lk2nd.img "$U/patch_install_gate.py" "$U/deploy_to_system.sh"; do [ -f "$f" ] || stopp "$(tx "$f fehlt im Ordner. Am Telefon wurde nichts veraendert." "$f is missing from the folder. Nothing was changed on the phone.")" \
  "$(tx "Das kuckuck-Paket noch einmal vollstaendig entpacken." "Unpack the kuckuck package again completely.")" "$(nochmal)"; done
ok "adb, fastboot, e2fsprogs, python3, zip, vdexExtractor" "adb, fastboot, e2fsprogs, python3, zip, vdexExtractor"
[ "$(_sha lk2nd.img | cut -d' ' -f1)" = 2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7 ] || stopp "$(tx "lk2nd.img ist nicht die gepruefte Fassung. Am Telefon wurde nichts veraendert." "lk2nd.img is not the checked version. Nothing was changed on the phone.")" \
  "$(tx "Das kuckuck-Paket neu herunterladen und lk2nd.img daraus nehmen." "Download the kuckuck package again and use the lk2nd.img from it.")" "$(nochmal)"
ok "lk2nd.img ist die gepruefte Fassung (sha256 2566be7d…)" "lk2nd.img is the checked version (sha256 2566be7d…)"

# --- 2 Telefon -------------------------------------------------------------------------------------------------------
schritt 2 "Telefon pruefen" "Checking the phone"
if im_bootloader; then
  # Ein vorheriger Lauf hat das Telefon im Bootloader gelassen: zurueck ins Android, dort wird geprueft
  warn "Telefon steht noch im Bootloader – starte Android." "The phone is still in the bootloader – starting Android."
  fastboot reboot >/dev/null 2>&1
fi
telefon_warten 20
android_start_warten
ist_mp02 || stopp "$(tx "Das angeschlossene Telefon ist kein MP02. Es wurde nichts veraendert." "The connected phone is not an MP02. Nothing was changed.")" \
  "$(tx "Nur das MP02 anstecken." "Plug in only the MP02.")" "$(nochmal)"
ok "MP02 ueber ein Datenkabel verbunden" "MP02 connected over a data cable"
erledigt "Datenkabel: das Telefon wird gefunden (ein reines Ladekabel laedt nur)" "Data cable: the phone is found (a charge-only cable only charges)"
[ "$(g ro.build.version.sdk)" = 27 ] || stopp "$(tx "Dieses Skript passt nur zum MP02 der 1. Generation (Android 8.1). Am Telefon wurde nichts veraendert." \
                                                               "This script only fits the 1st-generation MP02 (Android 8.1). Nothing was changed on the phone.")"
FP=$(g ro.build.fingerprint); VER=$(g ro.build.display.id)
case " $GEPRUEFT " in
  *" $VER "*) ok "Firmware $VER (mit diesem Weg erprobt)" "Firmware $VER (tried and tested with this method)" ;;
  *) warn "Firmware $VER wurde mit diesem Weg noch nie gemacht (bekannt: $GEPRUEFT)." "Firmware $VER has never been done this way (known: $GEPRUEFT)."
     read -r -p "  $(tx "Trotzdem? Dann WEITER tippen:" "Continue anyway? Type CONTINUE:") " x
     case "$x" in WEITER|CONTINUE) ;; *) tx "  Abgebrochen, nichts veraendert." "  Cancelled, nothing changed."; exit 0 ;; esac ;;
esac
akku_pruefen
# Laesst das Telefon schon eigene Apps zu? Dann ist alles erledigt (z. B. ein frueherer Lauf ist durchgelaufen).
if [ -f apps/helfer.apk ]; then
  laeuft "$(tx "Probe-Installation (bis 2 Minuten)" "Test install (up to 2 minutes)")" mit_frist 120 sperre_pruefen apps/helfer.apk
  case $? in
    0) ok "Probe-Installation klappt: dieses MP02 ist schon ganz entsperrt. Nichts zu tun." \
          "Test install works: this MP02 is already fully unlocked. Nothing to do."
       echo; exit 0 ;;
    1) ok "Installationssperre noch aktiv (erwartet – genau die entfernt dieses Skript)" "Install gate still active (expected – that is what this script removes)" ;;
    *) warn "Probe-Installation: unerwartete Antwort, mache trotzdem weiter:" "Test install: unexpected answer, carrying on anyway:"; log_zeigen ;;
  esac
fi
if [ "$(g ro.boot.flash.locked)" != 0 ]; then
  [ "$(g ro.oem_unlock_supported)" = true ] || stopp "$(tx "Dieses Geraet erlaubt kein Entsperren. Es wurde nichts veraendert." "This device does not allow unlocking. Nothing was changed.")" \
    "$(tx "Gemeldet hat das Telefon: ro.oem_unlock_supported=$(g ro.oem_unlock_supported), Firmware $VER. Fuer dieses Telefon gibt es hier noch keinen Weg." "The phone reported: ro.oem_unlock_supported=$(g ro.oem_unlock_supported), firmware $VER. There is no way for this phone here yet.")" "$(melden)"
fi

# --- 3 Bootloader -----------------------------------------------------------------------------
schritt 3 "Bootloader oeffnen" "Opening the bootloader"
erklaer "Der Bootloader des MP02 hat zwei Schloesser. Schloss 1 („unlocked“) erlaubt das Flashen. Schloss 2 („critical“)" \
        "The MP02's bootloader has two locks. Lock 1 (“unlocked”) allows flashing. Some phones also"
erklaer "verlangen manche Telefone fuer den Start von lk2nd. Es wird nur geoeffnet, wenn der Bootloader lk2nd verweigert." \
        "need lock 2 (“critical”) to start lk2nd. It is only opened if the bootloader refuses to start lk2nd."
BESTAETIGT=; V1=0; V2=0; NEIN=0
while :; do
  ins_bootloader
  tx "  Lese den Zustand der Schloesser (bis 15 Sekunden) …" "  Reading the state of the locks (up to 15 seconds) …"
  case "$(fastboot getvar unlocked 2>&1)" in *"unlocked: yes"*) S1=offen ;; *) S1=zu ;; esac
  kritisch_lesen
  entsperr_status
  echo
  zustand "$(tx "Schloss 1  unlocked" "Lock 1  unlocked")" "$([ "$S1" = offen ] && offen_txt || zu_txt)"
  case "$KRITISCH" in
    offen) zustand "$(tx "Schloss 2  critical unlocked" "Lock 2  critical unlocked")" "$(offen_txt)" ;;
    zu)    zustand "$(tx "Schloss 2  critical unlocked" "Lock 2  critical unlocked")" "$(zu_txt)" ;;
    *)     zustand "$(tx "Schloss 2  critical unlocked" "Lock 2  critical unlocked")" "$(tx "unbekannt (Bootloader sagt nichts dazu)" "unknown (the bootloader does not say)")" ;;
  esac
  case "$ENTSPERR_STATUS" in
    ja)   zustand "$(tx "OEM-Entsperrung erlaubt" "OEM unlocking allowed")" "$(printf '%s✓ %s%s' "$C_G" "$(tx "ja" "yes")" "$C_0")" ;;
    nein) zustand "$(tx "OEM-Entsperrung erlaubt" "OEM unlocking allowed")" "$(printf '%s● %s%s' "$C_Y" "$(tx "nein" "no")" "$C_0")" ;;
    *)    zustand "$(tx "OEM-Entsperrung erlaubt" "OEM unlocking allowed")" "$(tx "keine klare Antwort" "no clear answer")" ;;
  esac
  echo

  # Schloss 1 offen: lk2nd einfach versuchen. Erst eine echte Verweigerung heisst, dass Schloss 2 auf muss.
  if [ "$S1" = offen ]; then
    lk2nd_starten; rc=$?
    [ "$rc" = 1 ] && lk2nd_stopp
    if [ "$rc" = 0 ]; then
      ok "Schloss 1 offen, der Bootloader startet lk2nd" "Lock 1 open, the bootloader starts lk2nd"
      erledigt "Bootloader Schloss 1 offen (fastboot flashing unlock)" "Bootloader lock 1 open (fastboot flashing unlock)"
      if [ "$KRITISCH" = offen ]; then erledigt "Bootloader Schloss 2 offen (fastboot flashing unlock_critical)" "Bootloader lock 2 open (fastboot flashing unlock_critical)"
      else ok "Schloss 2 („critical“) wird an diesem Telefon nicht gebraucht" "Lock 2 (“critical”) is not needed on this phone"; fi
      break
    fi
    warn "Der Bootloader verweigert lk2nd („unlock device to use this command“): Schloss 2 muss auf." \
         "The bootloader refuses lk2nd (“unlock device to use this command”): lock 2 has to be opened."
  fi

  # In diesem Lauf schon versucht und trotzdem zu: hier Schluss, vor jeder weiteren Frage. Ein zweiter Versuch loescht nur noch einmal.
  if [ "$S1" = zu ] && [ "$V1" -gt 0 ]; then
    fastboot_diagnose; fastboot reboot >/dev/null 2>&1
    tx "  Firmware: $VER" "  Firmware: $VER"
    stopp "$(tx "Der Bootloader hat das Entsperren angenommen, Schloss 1 ist aber noch zu. Das Telefon wurde dabei vermutlich geloescht. Aufgespielt wurde nichts, das Telefon startet neu." \
               "The bootloader accepted the unlock, but lock 1 is still closed. The phone was probably erased by this. Nothing was flashed, the phone is restarting.")" \
      "$(tx "Bitte NICHT noch einmal versuchen: Das loescht das Telefon vermutlich wieder, ohne das Schloss zu oeffnen." \
            "Please do NOT try again: it will probably erase the phone once more without opening the lock.")" \
      "$(tx "Ausgabe oben kopieren und melden, vor allem die Firmware: https://github.com/moschle/kuckuck/issues" \
            "Copy the output above and report it, above all the firmware: https://github.com/moschle/kuckuck/issues")"
  fi
  if [ "$S1" = offen ] && [ "$V2" -gt 0 ]; then
    fastboot_diagnose; fastboot reboot >/dev/null 2>&1; stopp "$(tx "Der Bootloader verweigert lk2nd auch nach dem Oeffnen von Schloss 2. Nichts aufgespielt, das Telefon startet neu." "The bootloader still refuses lk2nd after opening lock 2. Nothing was flashed, the phone is restarting.")" "$(nochmal)" "$(melden)"
  fi

  # Ein Schloss muss auf: das geht nur mit eingeschalteter OEM-Entsperrung
  case "$ENTSPERR_STATUS" in
    ja) ;;
    nein) if [ "$NEIN" = 0 ]; then
            warn "Der Bootloader erlaubt das Entsperren gerade nicht. Sehe am Telefon nach, ob „OEM-Entsperrung“ an ist." \
                 "The bootloader does not allow unlocking right now. Checking on the phone whether “OEM unlocking” is on."
            zu_android
            # Steht der Schalter am Telefon auf an und der Bootloader sagt trotzdem nein: einmal umlegen lassen, danach unten fragen.
            # Ohne diese Zaehlung startete das Telefon endlos zwischen Android und Bootloader hin und her.
            if oem_ist_an; then NEIN=1; oem_umlegen; else oem_an_warten; fi
            continue
          fi
          fastboot_diagnose
          warn "Der Bootloader sagt weiter nein, obwohl „OEM-Entsperrung“ an war. Ein Versuch kann trotzdem das Telefon LOESCHEN, ohne das Schloss zu oeffnen." \
               "The bootloader still says no although “OEM unlocking” was on. Trying anyway may ERASE the phone without opening the lock."
          if frage "$(tx "Trotzdem versuchen? (kann alle Daten loeschen)" "Try anyway? (may erase all data)")"; then BESTAETIGT=   # vor diesem Versuch noch einmal ausdruecklich bestaetigen lassen
          else fastboot reboot >/dev/null 2>&1; oem_nein_stopp; fi ;;
    *) fastboot_diagnose
       warn "Der Bootloader beantwortet die Frage nicht eindeutig. Aeltere Fassungen kennen sie einfach nicht." \
            "The bootloader does not answer that question clearly. Older versions simply do not know it."
       frage "$(tx "Trotzdem entsperren versuchen? (loescht alle Daten)" "Try unlocking anyway? (erases all data)")" || { fastboot reboot >/dev/null 2>&1; abgelehnt; exit 0; } ;;
  esac

  if [ -z "$BESTAETIGT" ]; then
    if [ "$S1" = zu ] && [ "$KRITISCH" != offen ]; then
      mal=$(tx "Das Telefon wird einmal geloescht. Verweigert der Bootloader danach lk2nd, noch ein ZWEITES Mal (Schloss 2)." \
               "The phone is erased once. If the bootloader then refuses lk2nd, it is erased a SECOND time (lock 2).")
    else
      mal=$(tx "Das Telefon wird einmal geloescht und du richtest es danach kurz neu ein." \
               "The phone is erased once and you set it up briefly afterwards.")
    fi
    kasten "$C_R" \
      "$(tx "ACHTUNG: Ein Schloss oeffnen LOESCHT ALLE DATEN auf dem Telefon (Kontakte, Nachrichten, Fotos, Apps)." \
            "WARNING: opening a lock ERASES ALL DATA on the phone (contacts, messages, photos, apps).")" \
      "$mal" \
      "$(tx "Vorher sichern, was du behalten willst. Das Skript fuehrt dich durch jedes Neueinrichten." \
            "Back up what you want to keep first. The script walks you through each setup.")"
    read -r -p "  $(tx "Zum Bestaetigen ENTSPERREN tippen:" "Type UNLOCK to confirm:") " x
    case "$x" in ENTSPERREN|UNLOCK) ;; *) fastboot reboot >/dev/null 2>&1; abgelehnt; exit 0 ;; esac
    BESTAETIGT=1
  fi

  if [ "$S1" = zu ]; then
    V1=$((V1+1))
    tx "  Oeffne Schloss 1 …" "  Opening lock 1 …"
    schloss_oeffnen unlock
  else
    V2=$((V2+1))
    tx "  Oeffne Schloss 2 („critical“) …" "  Opening lock 2 (“critical”) …"
    schloss_oeffnen unlock_critical
  fi
  # und zurueck in den Bootloader: dort wird nachgesehen, ob das Schloss wirklich offen ist
done

# --- 4 lk2nd ---------------------------------------------------------------------------------------------------------
schritt 4 "lk2nd starten" "Starting lk2nd"
erklaer "lk2nd ist ein Hilfs-Bootloader. Er wird nur in den Arbeitsspeicher geladen und kann jede Partition lesen und schreiben." \
        "lk2nd is a helper bootloader. It is only loaded into memory and can read and write every partition."
bootloader_vorbereiten
erledigt "lk2nd startet (fastboot boot, nur im Arbeitsspeicher)" "lk2nd starts (fastboot boot, in memory only)"

# --- 5 Sicherung -----------------------------------------------------------------------------------------------------
schritt 5 "Vollsicherung" "Full backup"
mkdir -p "$SICHERUNG" "$ARB"
abbruch_sicherung() {
  fastboot reboot >/dev/null 2>&1
  stopp "$(tx "Der Ordner $SICHERUNG laesst sich nicht umbenennen. Nichts aufgespielt, das Telefon startet neu." "Could not rename the folder $SICHERUNG. Nothing was flashed, the phone is restarting.")" "$(nochmal)"
}
sicherung_stimmt() { ( cd "$SICHERUNG" && _sha -c pruefsummen.txt ); }
pruefsummen_schreiben() { ( cd "$SICHERUNG" && _sha system.img vendor.img boot.img recovery.img $([ -s boot-anfang.img ] && echo boot-anfang.img) > pruefsummen.txt ); }
if [ -s "$SICHERUNG/pruefsummen.txt" ] && laeuft "$(tx "Pruefe die vorhandene Sicherung" "Checking the existing backup")" sicherung_stimmt; then
  ok "Sicherung liegt schon vor in $SICHERUNG/ (Pruefsummen stimmen)" "Backup already in $SICHERUNG/ (checksums match)"
  sicherung_neu=
else
  # Eine vorhandene, aber nicht pruefbare Sicherung nie ueberschreiben: sie kann Punkts Original sein, das am Telefon schon fehlt.
  if ls "$SICHERUNG"/*.img >/dev/null 2>&1; then
    alt="$SICHERUNG-alt-$(date +%Y%m%d-%H%M%S)"
    mv "$SICHERUNG" "$alt" && mkdir -p "$SICHERUNG" || abbruch_sicherung
    warn "Die vorhandene Sicherung liess sich nicht pruefen. Sie bleibt in $alt/ liegen, es wird neu gesichert." \
         "The existing backup could not be verified. It stays in $alt/, a new one is made."
  fi
  erklaer "boot, recovery, vendor und system vom Telefon in den Ordner $SICHERUNG/ (zusammen etwa 5 Minuten). Kabel stecken lassen." \
          "boot, recovery, vendor and system from the phone into the folder $SICHERUNG/ (about 5 minutes in total). Leave the cable in."
  for p in boot recovery vendor system; do
    laeuft "$(tx "Sichere $p" "Backing up $p")" fastboot fetch "$p" "$SICHERUNG/$p.img" \
      || { log_zeigen; fastboot reboot >/dev/null 2>&1; stopp "$(tx "Sichern von $p fehlgeschlagen. Nichts aufgespielt, das Telefon startet neu." "Backing up $p failed. Nothing was flashed, the phone is restarting.")" \
           "$(tx "Kabel direkt am Rechner einstecken und pruefen, ob auf dem Rechner 3 GB frei sind." "Plug the cable straight into the computer and check that the computer has 3 GB free.")" "$(nochmal)" "$(melden)"; }
    soll=$(( $(fastboot getvar "partition-size:$p" 2>&1 | awk -F': ' '/partition-size/{print $2; exit}') ))
    ist=$(wc -c < "$SICHERUNG/$p.img" | tr -d ' ')
    [ "$soll" -gt 0 ] && [ "$ist" = "$soll" ] || { fastboot reboot >/dev/null 2>&1; stopp "$(tx "Die Sicherung ist unvollstaendig: $p.img hat $ist statt $soll Bytes. Nichts aufgespielt, das Telefon startet neu." "The backup is incomplete: $p.img has $ist instead of $soll bytes. Nothing was flashed, the phone is restarting.")" \
      "$(tx "Kabel direkt am Rechner einstecken und pruefen, ob auf dem Rechner 3 GB frei sind." "Plug the cable straight into the computer and check that the computer has 3 GB free.")" "$(nochmal)" "$(melden)"; }
    mb=$(( ist / 1048576 ))
    ok "$p.img  ${mb} MB, vollstaendig  ($(zeit "$LAUF_ZEIT"))" "$p.img  ${mb} MB, complete  ($(zeit "$LAUF_ZEIT"))"
  done
  # lk2nd blendet die ersten 512 KiB von boot aus (Partition „lk2nd“): boot.img ist darum 512 KiB kuerzer als die
  # Partition und gehoert nur ueber lk2nd zurueck. Den Anfang zusaetzlich sichern; fehlt er, geht es ohne weiter.
  laeuft "$(tx "Sichere den Anfang von boot" "Backing up the start of boot")" fastboot fetch lk2nd "$SICHERUNG/boot-anfang.img" \
    || rm -f "$SICHERUNG/boot-anfang.img"
  laeuft "$(tx "Berechne Pruefsummen" "Computing checksums")" pruefsummen_schreiben \
  || { fastboot reboot >/dev/null 2>&1; stopp "$(tx "Pruefsummen liessen sich nicht schreiben. Nichts aufgespielt, das Telefon startet neu." "Could not write the checksums. Nothing was flashed, the phone is restarting.")" \
      "$(tx "Pruefen, ob auf dem Rechner noch Platz frei ist." "Check that there is free space on the computer.")" "$(nochmal)"; }
  ok "Sicherung in $SICHERUNG/ mit pruefsummen.txt" "Backup in $SICHERUNG/ with pruefsummen.txt (checksums)"
  kasten "$C_C" "$(tx "Diesen Ordner gut aufheben (am besten zusaetzlich woanders hin kopieren):" "Keep this folder safe (ideally copy it somewhere else too):")" \
                "  $PWD/$SICHERUNG" \
                "$(tx "Er ist der einzige Weg zurueck zu Punkts System (mit zurueck.sh)." "It is the only way back to Punkt's system (with zurueck.sh).")"
  sicherung_neu=1
fi
erledigt "Vollsicherung in $SICHERUNG/ (boot, recovery, system, vendor + Pruefsummen)" "Full backup in $SICHERUNG/ (boot, recovery, system, vendor + checksums)"
erklaer "Das Telefon startet jetzt wieder normal (etwa 1 Minute, manchmal laenger). Du musst nichts tun." \
        "The phone now starts normally again (about 1 minute, sometimes longer). There is nothing for you to do."
fastboot reboot >/dev/null 2>&1
android_neustart
ok "Android laeuft wieder" "Android is running again"
laeuft "$(tx "Pruefe das Dateisystem der Sicherung" "Checking the backup's file system")" fs_sauber "$SICHERUNG/system.img" \
  || stopp "$(tx "system.img der Sicherung ist nicht sauber lesbar. Nichts aufgespielt, das Telefon laeuft normal." "The backed-up system.img is not readable. Nothing was flashed, the phone runs normally.")" \
       "$(tx "Den Ordner $PWD/$SICHERUNG umbenennen, damit neu gesichert wird." "Rename the folder $PWD/$SICHERUNG so that a new backup is made.")" "$(nochmal)" "$(melden)"
SFP=$("$DBG" -R "cat /build.prop" "$SICHERUNG/system.img" 2>/dev/null | sed -n 's/^ro.build.fingerprint=//p')
[ -n "$SFP" ] && [ "$SFP" = "$(g ro.build.fingerprint)" ] || stopp "$(tx "Die Sicherung in $SICHERUNG/ gehoert zu einer anderen Firmware ($SFP). Nichts aufgespielt, das Telefon laeuft normal." \
                                                                       "The backup in $SICHERUNG/ belongs to a different firmware ($SFP). Nothing was flashed, the phone runs normally.")" \
  "$(tx "Den Ordner $PWD/$SICHERUNG umbenennen (nicht loeschen), damit neu gesichert wird." "Rename the folder $PWD/$SICHERUNG (do not delete it) so that a new backup is made.")" "$(nochmal)"
ok "Sicherung lesbar und passt zur Firmware des Telefons" "Backup is readable and matches the phone's firmware"

# --- 6 Installationssperre in der Kopie patchen (remowasheres Weg) --------------------------------------------------
schritt 6 "Installationssperre in der Kopie entfernen" "Removing the install gate in the copy"
erklaer "Punkt sperrt „adb install“ in services.jar. Geaendert wird 1 Byte – nur in einer Kopie deiner Sicherung. Das Telefon ist dabei unbeteiligt." \
        "Punkt blocks “adb install” in services.jar. 1 byte is changed – only in a copy of your backup. The phone is not involved."
rm -rf "$ARB"; mkdir -p "$ARB/dequick" "$ARB/jar"
# bis Schritt 7 wird nur am Rechner gearbeitet
abbruch() { stopp "$1" "$(tx "Am Telefon wurde nichts aufgespielt, es laeuft normal. Deine Sicherung bleibt in $SICHERUNG/." \
                           "Nothing was flashed to the phone, it runs normally. Your backup stays in $SICHERUNG/.")" "$(melden)"; }
"$DBG" -R "dump /framework/services.jar $ARB/services.jar" "$SICHERUNG/system.img" >/dev/null 2>&1
"$DBG" -R "dump /framework/oat/arm/services.vdex $ARB/services.vdex" "$SICHERUNG/system.img" >/dev/null 2>&1
[ -s "$ARB/services.jar" ] && [ -s "$ARB/services.vdex" ] || abbruch "$(tx "services.jar/vdex nicht im Abbild gefunden." "services.jar/vdex not found in the image.")"
ok "services.jar und services.vdex aus der Sicherung geholt" "services.jar and services.vdex taken from the backup"
laeuft "$(tx "Entpacke den Code" "Unpacking the code")" "$VDEX" -i "$ARB/services.vdex" -o "$ARB/dequick" --ignore-crc-error
dex=$(ls "$ARB"/dequick/*classes*.dex 2>/dev/null | head -1)
[ -s "$dex" ] || abbruch "$(tx "vdexExtractor lieferte keine dex-Datei." "vdexExtractor produced no dex file.")"
python3 -I "$U/patch_install_gate.py" "$dex" "$ARB/jar/classes.dex" >"$LAUF_LOG" 2>&1 || { log_zeigen; abbruch "$(tx "Sperre nicht eindeutig gefunden – anderes Abbild? Nichts aufgespielt." "Gate not found uniquely – different image? Nothing was flashed.")"; }
ok "Sperre gefunden und gepatcht" "Gate found and patched"
( cd "$ARB/jar" && unzip -o -q ../services.jar META-INF/MANIFEST.MF && zip -X -q services-patched.jar classes.dex META-INF/MANIFEST.MF ) \
  || abbruch "$(tx "services.jar liess sich nicht bauen." "Could not build services.jar.")"
laeuft "$(tx "Baue das gepatchte system-Abbild" "Building the patched system image")" env DBG="$DBG" bash "$U/deploy_to_system.sh" "$SICHERUNG/system.img" "$ARB/jar/services-patched.jar" "$ARB/system-entsperrt.img" \
  || { log_zeigen; abbruch "$(tx "Das gepatchte system-Abbild liess sich nicht bauen. Nichts aufgespielt." "Could not build the patched system image. Nothing was flashed.")"; }
laeuft "$(tx "Pruefe das gepatchte Abbild" "Checking the patched image")" fs_sauber "$ARB/system-entsperrt.img" \
  || abbruch "$(tx "Gepatchtes Abbild nicht sauber. Nichts aufgespielt." "Patched image not clean. Nothing was flashed.")"
# Nur genau 1 Byte Code plus Kopfzeilen-Pruefsummen (Bytes 8–31) duerfen sich in der dex unterscheiden
n=$(cmp -l "$dex" "$ARB/jar/classes.dex" 2>/dev/null | awk '$1>32' | wc -l | tr -d ' ')
[ "$n" = 1 ] && [ "$(wc -c < "$dex")" = "$(wc -c < "$ARB/jar/classes.dex")" ] || abbruch "$(tx "Patch aendert mehr als das eine Byte ($n). Nichts aufgespielt." "Patch changes more than the one byte ($n). Nothing was flashed.")"
# Im Abbild darf sich nur /framework/services.jar aendern und services.{odex,vdex,art} + .prof fehlen
ls_d() { "$DBG" -R "ls -p $2" "$1" 2>/dev/null | awk -F/ 'NF>5{print $6}' | sort; }
a=$(diff <(ls_d "$SICHERUNG/system.img" /framework) <(ls_d "$ARB/system-entsperrt.img" /framework) | grep '^[<>]' | sort -u | tr '\n' ' ')
b=$(diff <(ls_d "$SICHERUNG/system.img" /framework/oat/arm) <(ls_d "$ARB/system-entsperrt.img" /framework/oat/arm) | grep '^[<>]' | tr '\n' ' ')
[ "$a" = "< services.jar.prof " ] || [ "$a" = "" ] || abbruch "$(tx "Unerwartete Aenderung in /framework: $a" "Unexpected change in /framework: $a")"
[ "$b" = "< services.art < services.odex < services.vdex " ] || abbruch "$(tx "Unerwartete Aenderung in oat/arm: $b" "Unexpected change in oat/arm: $b")"
[ -n "$(ls_d "$SICHERUNG/system.img" /priv-app)" ] || abbruch "$(tx "Abbild nicht lesbar." "Image not readable.")"
for d in / /app /priv-app /lib /bin /etc /usr /fonts /media; do
  [ "$(ls_d "$SICHERUNG/system.img" $d)" = "$(ls_d "$ARB/system-entsperrt.img" $d)" ] || abbruch "$(tx "Unerwartete Aenderung in $d. Nichts aufgespielt." "Unexpected change in $d. Nothing was flashed.")"
done
[ "$(wc -c < "$ARB/system-entsperrt.img")" = "$(wc -c < "$SICHERUNG/system.img")" ] || abbruch "$(tx "Abbild hat die falsche Groesse." "Image has the wrong size.")"
ok "Gepatchtes Abbild geprueft: nur services.jar geaendert, genau 1 Byte Code, gleiche Groesse" \
   "Patched image checked: only services.jar changed, exactly 1 byte of code, same size"
erledigt "Installationssperre in der Kopie entfernt und geprueft (1 Byte)" "Install gate removed in the copy and checked (1 byte)"

# --- 7 Aufspielen ----------------------------------------------------------------------------------------------------
schritt 7 "Aufspielen und testen" "Flashing and testing"
AKKU_MIN=70 akku_pruefen
[ "$(g ro.build.fingerprint)" = "$SFP" ] || stopp "$(tx "Die Firmware am Telefon ist nicht mehr die aus der Sicherung. Nichts aufgespielt." "The firmware on the phone is no longer the one in the backup. Nothing was flashed.")" \
  "$(tx "Ist noch dasselbe Telefon angesteckt?" "Is the same phone still plugged in?")" "$(nochmal)"
ok "Firmware unveraendert seit der Sicherung" "Firmware unchanged since the backup"
kasten "$C_R" \
  "$(tx "Jetzt wird system aufgespielt (etwa 1 Minute)." "system is flashed now (about 1 minute).")" \
  "$(tx "Kabel und Telefon NICHT beruehren, Rechner nicht zuklappen, nicht abbrechen." "Do NOT touch the cable or the phone, do not close the computer, do not cancel.")" \
  "$(tx "Danach startet das Telefon von selbst neu." "Afterwards the phone restarts by itself.")"
frage "$(tx "Jetzt aufspielen?" "Flash now?")" || { tx "  Abgebrochen, nichts aufgespielt. Die Sicherung bleibt. Weiter: $(befehl "$SKRIPT")" "  Cancelled, nothing flashed. The backup stays. To carry on: $(befehl "$SKRIPT")"; exit 0; }
ins_bootloader
bootloader_vorbereiten
trap '' INT     # waehrend des Aufspielens kein Strg+C
laeuft "$(tx "Spiele system auf – nicht beruehren" "Flashing system – do not touch")" fastboot flash system "$ARB/system-entsperrt.img" \
  || { log_zeigen; stopp "$(tx "Aufspielen fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen." \
                               "Flashing failed. Do NOT restart the phone, leave the cable plugged in.")" \
         "$(tx "Jetzt starten: $(befehl zurueck.sh)" "Run this now: $(befehl zurueck.sh)")" \
         "$(tx "Das spielt deine Sicherung zurueck und loescht alle Daten; das Telefon ist danach wie neu." "It restores your backup and erases all data; the phone is then like new.")"; }
trap abgebrochen INT
ok "system aufgespielt ($(zeit "$LAUF_ZEIT"))" "system flashed ($(zeit "$LAUF_ZEIT"))"
fastboot reboot >/dev/null 2>&1
erklaer "Der erste Start kann bis zu 10 Minuten dauern, weil Android einen Teil des Systems neu uebersetzt. Nichts druecken." \
        "The first start can take up to 10 minutes because Android recompiles part of the system. Do not press anything."
android_neustart
ok "Android laeuft" "Android is running"
# Gelernt: direkt nach dem ersten Start kann „adb install“ ohne jede Meldung haengen. Darum erst zur Ruhe kommen
# lassen, dann mit Frist und bis zu dreimal versuchen.
warte_bis 0 "$(tx "Telefon kommt nach dem Start zur Ruhe (3 Minuten)" "The phone is settling after starting (3 minutes)")" ruhig
for v in 1 2 3; do
  laeuft "$(tx "Probe-Installation, Versuch $v von 3 (je bis 2 Minuten)" "Test install, attempt $v of 3 (up to 2 minutes each)")" mit_frist 120 adb install -r apps/helfer.apk
  grep -q Success "$LAUF_LOG" && break
  warn "Probe-Installation ohne Erfolg:" "Test install did not succeed:"; log_zeigen 2
  [ -s "$LAUF_LOG" ] || erklaer "(keine Antwort vom Telefon)" "(no answer from the phone)"
  pause_zeigen 20 "$(tx "Kurze Pause" "Short pause")"
done
grep -q Success "$LAUF_LOG" || { log_zeigen; stopp "$(tx "Das neue System ist aufgespielt, aber die Probe-Installation klappt noch nicht. Das Telefon laeuft." "The new system is flashed, but the test install does not work yet. The phone runs.")" \
  "$(tx "5 Minuten warten, das Telefon dabei am Kabel lassen. $(nochmal)" "Wait 5 minutes with the phone on the cable. $(nochmal)")" \
  "$(tx "Das Skript prueft dann zuerst, ob schon alles erledigt ist." "The script then first checks whether everything is already done.")" "$(melden)"; }
ok "Probe-Installation klappt" "Test install works"
erledigt "Gepatchtes system aufgespielt, Probe-Installation klappt" "Patched system flashed, test install works"

# --- Fertig ----------------------------------------------------------------------------------------------------------
echo
printf '%s%s━━ %s%s\n' "$C_G" "$C_B" "$(tx "Fertig: dieses MP02 ist entsperrt" "Done: this MP02 is unlocked")" "$C_0"
echo
for e in ${ERLEDIGT[@]+"${ERLEDIGT[@]}"}; do printf '  %s✓%s %s\n' "$C_G" "$C_0" "$e"; done
echo
tx "  Weiter mit dem Assistenten („MP02 einrichten“), er spielt jetzt die Apps auf." \
   "  Carry on with the assistant (“MP02 einrichten”); it can install the apps now."
tx "  Zurueck zu Punkts System: zurueck.sh (spielt die Sicherung zurueck, loescht alle Daten)." \
   "  Back to Punkt's system: zurueck.sh (restores the backup, erases all data)."
echo
