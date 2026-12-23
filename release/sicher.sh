#!/bin/bash
# Schutz vor dem Flashen (Installer Schritt 4 und zurueck.sh). Einbinden nach gemeinsam.sh und aussehen.sh.
# Ein MP02 kommt ueber `adb reboot bootloader` sicher in Fastboot. Ohne laufendes Android half am 22.12.2026 an einem
# MP02 eine Tastenkombination (siehe fastboot_tasten); sie ist erst an diesem einen Geraet beobachtet.
# Darum wird weiter nichts geflasht, solange nicht alles fuer den Rueckweg bereitliegt.

SICHERUNG="${SICHERUNG:-sicherung}"

_sha() { if command -v shasum >/dev/null 2>&1; then shasum -a 256 "$@"; else sha256sum "$@"; fi; }

_summen_pruefen() { ( cd "$SICHERUNG" && _sha -c pruefsummen.txt ); }
# Eigene Sicherung: sicherung/system.img, vendor.img, boot.img und pruefsummen.txt (sha256), alles muss stimmen
sicherung_pruefen() {
  local f
  for f in system.img vendor.img boot.img pruefsummen.txt; do
    [ -s "$SICHERUNG/$f" ] || stopp "$(tx "Sicherung unvollstaendig: $SICHERUNG/$f fehlt. Am Telefon wurde nichts veraendert." \
                                           "Backup incomplete: $SICHERUNG/$f is missing. Nothing was changed on the phone.")" \
        "$(tx "Den Ordner mit deiner Sicherung nach $PWD/$SICHERUNG legen (system.img, vendor.img, boot.img, pruefsummen.txt)." \
              "Put the folder with your backup at $PWD/$SICHERUNG (system.img, vendor.img, boot.img, pruefsummen.txt).")" \
        "$(tx "Noch keine Sicherung? Wie man sie anlegt, steht in ANLEITUNG-SYSTEM.md." "No backup yet? SYSTEM-GUIDE.md explains how to make one.")"
  done
  for f in system.img vendor.img boot.img; do
    grep -q " \*\{0,1\}$f\$" "$SICHERUNG/pruefsummen.txt" || stopp "$(tx "pruefsummen.txt nennt $f nicht. Am Telefon wurde nichts veraendert." "pruefsummen.txt does not list $f. Nothing was changed on the phone.")" \
      "$(tx "Neu anlegen, im Ordner $SICHERUNG: shasum -a 256 system.img vendor.img boot.img > pruefsummen.txt" \
            "Create it again, in the folder $SICHERUNG: shasum -a 256 system.img vendor.img boot.img > pruefsummen.txt")" \
      "$(tx "Nur, wenn die Dateien seit dem Sichern unveraendert sind." "Only if the files are unchanged since the backup.")"
  done
  laeuft "$(tx "Pruefe die Sicherung (etwa 1 Minute)" "Checking the backup (about 1 minute)")" _summen_pruefen \
    || { log_zeigen; stopp "$(tx "Die Sicherung ist beschaedigt (Pruefsummen stimmen nicht). Am Telefon wurde nichts veraendert." \
                                 "The backup is damaged (checksums do not match). Nothing was changed on the phone.")" \
           "$(tx "Eine unbeschaedigte Kopie der Sicherung nach $PWD/$SICHERUNG legen." "Put an undamaged copy of the backup at $PWD/$SICHERUNG.")" "$(nochmal)"; }
  meld_ok "Sicherung vollstaendig und unbeschaedigt" "Backup complete and intact"
}

# Akku mindestens 50 % (ein leerer Akku mitten im Flashen ist der schlimmste Fall)
akku_pruefen() {
  local l; l=$(adb shell dumpsys battery </dev/null 2>/dev/null | tr -d '\r' | awk -F': ' '/^ *level:/{print $2; exit}')
  case "$l" in ''|*[!0-9]*) stopp "$(tx "Akkustand nicht lesbar. Nichts aufgespielt." "Cannot read the battery level. Nothing was flashed.")" \
    "$(tx "Kabel pruefen und das Telefon einschalten und entsperren." "Check the cable, then switch the phone on and unlock its screen.")" "$(nochmal)" ;; esac
  local m=${AKKU_MIN:-50}
  [ "$l" -ge "$m" ] || stopp "$(tx "Akku bei $l %, noetig sind $m %. Nichts aufgespielt." "Battery at $l %, $m % is needed. Nothing was flashed.")" \
    "$(tx "Telefon am Kabel laden lassen." "Leave the phone on the cable to charge.")" "$(nochmal)"
  meld_ok "Akku $l %" "Battery $l %"
}

# OEM-Entsperrung (Entwickleroptionen). Nach einem Werksreset steht sie wieder auf aus, dann verweigert der Bootloader alles.
oem_pruefen_android() {
  # Alles ausser einer klaren 1 gilt als aus: eine leere Antwort hiess hier frueher „in Ordnung“.
  case "$(adb shell getprop sys.oem_unlock_allowed </dev/null 2>/dev/null | tr -d '\r')" in
    1) ;;
    *) stopp "$(tx "„OEM-Entsperrung“ ist aus. Nichts aufgespielt." "“OEM unlocking” is off. Nothing was flashed.")" \
         "$(tx "Am MP02: Einstellungen › System › Entwickleroptionen › „OEM-Entsperrung“ einschalten." \
               "On the MP02: Settings › System › Developer options › turn on “OEM unlocking”.")" "$(nochmal)" ;;
  esac
}

# Im Bootloader warten (hoechstens 60 s), danach dem USB einen Moment geben:
# direkt nach dem Auftauchen kann das erste Kommando noch ins Leere laufen.
fastboot_warten() {
  warte_bis 60 "$(tx "Telefon startet in den Bootloader (bis 1 Minute)" "Phone is starting into the bootloader (up to 1 minute)")" im_bootloader \
    && { sleep 2; bootloader_da; return 0; }
  bootloader_fehlt
}
bootloader_da() {
  ok "Im Bootloader. Das Punkt-Bild bleibt jetzt stehen, das ist richtig so. Am Telefon nichts druecken." \
     "In the bootloader. The Punkt picture now stays on the screen, as it should. Do not press anything on the phone."
}
bootloader_fehlt() {
  command -v fastboot >/dev/null || stopp "$(tx "Das Werkzeug „fastboot“ fehlt auf diesem Rechner. Nichts aufgespielt." "The tool “fastboot” is missing on this computer. Nothing was flashed.")" \
    "Mac: brew install android-platform-tools · Linux: sudo apt install fastboot" "$(bild_haengt)" "$(nochmal)"
  stopp "$(tx "Der Rechner findet das Telefon im Bootloader nicht. Nichts aufgespielt." "The computer cannot find the phone in the bootloader. Nothing was flashed.")" \
    "$(tx "Steht am Telefon das Punkt-Bild: Kabel ab- und direkt am Rechner wieder anstecken." "If the phone shows the Punkt picture: unplug the cable and plug it back in, straight into the computer.")" \
    "$(nochmal)" "$(bild_haengt)"
}

# Fragt den Bootloader, ob entsperrt werden darf, und setzt ENTSPERR_STATUS auf genau eines:
#   ja            get_unlock_ability: 1
#   nein          get_unlock_ability: 0 – ausdrueckliches Nein, Wiederholen bringt nichts
#   unbekannt     der Bootloader kennt die Frage nicht (aeltere LK-Fassungen)
#   keine_antwort gar keine Antwort (USB), erst nach mehreren Versuchen
# ENTSPERR_ROH haelt die Rohausgabe – sie wird gezeigt, statt sie wegzuwerfen.
# Nicht als $(entsperr_status) aufrufen: in der Subshell gingen beide Werte verloren.
ENTSPERR_STATUS=keine_antwort; ENTSPERR_ROH=""
entsperr_status() {
  local i
  ENTSPERR_STATUS=keine_antwort; ENTSPERR_ROH=""
  for i in 1 2 3 4 5; do
    ENTSPERR_ROH=$(fastboot flashing get_unlock_ability 2>&1)
    case $ENTSPERR_ROH in
      *"get_unlock_ability: 1"*) ENTSPERR_STATUS=ja; return 0 ;;
      *"get_unlock_ability: 0"*) ENTSPERR_STATUS=nein; return 0 ;;
      *"unknown command"*|*"Command not supported"*|*"unsupported"*|*"not supported"*) ENTSPERR_STATUS=unbekannt; return 0 ;;
    esac
    sleep 2
  done
  return 0
}

# Was der Bootloader wirklich sagt – bei jedem Abbruch, damit ein Fehler berichtet werden kann.
fastboot_diagnose() {
  zeile_leeren; echo
  tx "  Was der Bootloader sagt (nur wichtig, wenn du den Fehler meldest):" \
     "  What the bootloader says (only needed if you report the problem):"
  printf '%s\n' "${ENTSPERR_ROH:-}" | sed 's/^/    /'
  fastboot getvar unlocked 2>&1 | sed 's/^/    /'
  fastboot oem device-info 2>&1 | sed 's/^/    /'
}

# Zweites Schloss des Bootloaders. Das MP02 hat zwei: „unlocked“ (fastboot flashing unlock) und „critical unlocked“
# (fastboot flashing unlock_critical). Steht nur das erste offen, meldet der Bootloader „unlocked: yes“, kann aber
# „fastboot boot“ – und damit lk2nd – mit „unlock device to use this command“ verweigern. Bisher an einem MP02 gesehen
# (22.12.2026, Firmware EU.02.01.0091). Die Zeile allein ist darum kein Grund abzubrechen oder zu loeschen: erst
# lk2nd_starten zeigt, ob Schloss 2 wirklich gebraucht wird. Setzt KRITISCH auf offen | zu | unbekannt (aeltere Bootloader kennen die Zeile nicht).
KRITISCH=unbekannt
kritisch_lesen() {
  local info; info=$(fastboot oem device-info 2>&1)
  case "$info" in
    *"critical unlocked: true"*)  KRITISCH=offen ;;
    *"critical unlocked: false"*) KRITISCH=zu ;;
    *) KRITISCH=unbekannt ;;
  esac
}
kritisch_zu_stopp() {
  local s1; s1=$(fastboot getvar unlocked 2>&1)
  fastboot_diagnose
  fastboot reboot >/dev/null 2>&1
  local weg; weg=$(tx "Oeffnen (loescht alle Daten auf dem Telefon): „OEM-Entsperrung“ einschalten, dann $(befehl entsperren.sh)" \
                      "To open it (erases all data on the phone): turn on “OEM unlocking”, then $(befehl unlock.sh)")
  case "$s1" in
    *"unlocked: yes"*) stopp "$(tx "Das zweite Schloss des Bootloaders („critical“) ist noch zu, darum startet lk2nd nicht. Nichts aufgespielt." \
                                   "The bootloader's second lock (“critical”) is still closed, so lk2nd does not start. Nothing was flashed.")" "$weg" ;;
    *) stopp "$(tx "Der Bootloader ist noch gesperrt, darum startet lk2nd nicht. Nichts aufgespielt." \
                   "The bootloader is still locked, so lk2nd does not start. Nothing was flashed.")" "$weg" ;;
  esac
}
lk2nd_laeuft() { case "$(fastboot getvar product 2>&1)" in *lk2nd*) return 0 ;; *) return 1 ;; esac; }

# lk2nd in den Arbeitsspeicher laden. Rueckgabe: 0 laeuft, 1 startete nicht, 2 vom Bootloader verweigert (Schloss 2 zu).
# Die Antwort von „fastboot boot“ steht danach in LK2ND_ANTWORT: sie sagt, warum lk2nd nicht startet.
LK2ND_ANTWORT=""
lk2nd_starten() {
  lk2nd_laeuft && return 0
  LK2ND_ANTWORT=$(fastboot boot lk2nd.img 2>&1)
  case "$LK2ND_ANTWORT" in *"unlock device to use this command"*) return 2 ;; esac
  warte_bis 40 "$(tx "Starte lk2nd (bis 40 Sekunden)" "Starting lk2nd (up to 40 seconds)")" lk2nd_laeuft
}
lk2nd_stopp() {
  tx "  Antwort von „fastboot boot“:" "  What “fastboot boot” answered:"
  printf '%s\n' "$LK2ND_ANTWORT" | sed 's/^/    /'
  fastboot_diagnose
  fastboot reboot >/dev/null 2>&1
  stopp "$(tx "lk2nd ist nicht gestartet. Nichts aufgespielt, das Telefon startet neu." "lk2nd did not start. Nothing was flashed, the phone is restarting.")" \
    "$(tx "Kabel direkt am Rechner einstecken (kein Verteiler), warten, bis das Telefon wieder laeuft." "Plug the cable straight into the computer (no hub) and wait until the phone is running again.")" \
    "$(nochmal)" "$(melden)"
}

# Im Bootloader: Flashen erlaubt? Dann lk2nd starten und pruefen, dass es wirklich laeuft. Sonst zurueck ins Android.
bootloader_vorbereiten() {
  # lk2nd laeuft schon (abgebrochener Lauf, Rettung): nicht noch einmal starten, es kennt „unlocked“ nicht.
  fastboot getvar product 2>&1 | grep -q lk2nd && { meld_ok "lk2nd laeuft" "lk2nd is running"; return 0; }
  # Ein entsperrter Bootloader flasht – unabhaengig von der OEM-Entsperrung. Das ist hier die richtige Frage:
  # „fastboot flashing unlock“ setzt das Telefon zurueck, und danach steht die OEM-Entsperrung wieder auf aus.
  case "$(fastboot getvar unlocked 2>&1)" in
    *"unlocked: yes"*) ;;
    *) entsperr_status
       case "$ENTSPERR_STATUS" in
         ja) : ;;   # noch gesperrt, aber entsperrbar – entsperren.sh macht das vor dem Flashen
         *) fastboot_diagnose
            fastboot reboot >/dev/null 2>&1
            stopp "$(tx "Der Bootloader ist gesperrt. Nichts aufgespielt, das Telefon startet neu." \
                        "The bootloader is locked. Nothing was flashed, the phone is restarting.")" \
              "$(tx "Entsperren geht nur bei laufendem Android und loescht alle Daten: $(befehl entsperren.sh)" \
                    "Unlocking only works while Android is running and erases all data: $(befehl unlock.sh)")" \
              "$(tx "Startet Android nicht mehr, koennen diese Skripte nichts reparieren. Bitte melden: https://github.com/moschle/kuckuck/issues" \
                    "If Android no longer starts, these scripts cannot repair anything. Please report it: https://github.com/moschle/kuckuck/issues")" ;;
       esac ;;
  esac
  [ "$(_sha lk2nd.img | cut -d' ' -f1)" = 2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7 ] || {
    fastboot reboot >/dev/null 2>&1; stopp "$(tx "lk2nd.img ist nicht die gepruefte Fassung. Nichts aufgespielt, das Telefon startet neu." "lk2nd.img is not the checked version. Nothing was flashed, the phone is restarting.")" \
      "$(tx "Das kuckuck-Paket neu herunterladen und lk2nd.img daraus nehmen." "Download the kuckuck package again and use the lk2nd.img from it.")" "$(nochmal)"; }
  lk2nd_starten
  case $? in
    0) meld_ok "lk2nd laeuft (in den Arbeitsspeicher geladen, nichts aufgespielt)" "lk2nd is running (loaded into memory, nothing flashed)" ;;
    2) kritisch_zu_stopp ;;
    *) lk2nd_stopp ;;
  esac
}

# Der Weg in Fastboot ohne laufendes Android. Am 22.12.2026 an einem MP02 (EU.02.01.0091) mehrfach so gelungen.
fastboot_tasten() {
  tx "  So kommt ein MP02 ohne laufendes Android in den Bootloader (an einem Geraet beobachtet):" \
     "  How an MP02 gets into the bootloader without a running Android (observed on one device):"
  tx "    1. Kabel abziehen. Ein/Aus und die Punkt-Taste zusammen halten, bis das Telefon neu startet (Hardware-Reset)." \
     "    1. Unplug the cable. Hold power and the Punkt key together until the phone restarts (hardware reset)."
  tx "    2. Sofort Zurueck, Runter, Adressbuch und 0 gedrueckt halten und dabei das Kabel zum Rechner anstecken." \
     "    2. At once hold back, down, address book and 0, and plug in the cable to the computer while holding them."
  tx "    3. Der Bildschirm bleibt beim Punkt-Bild stehen; der Rechner sieht das Telefon dann als Fastboot-Geraet." \
     "    3. The screen stays on the Punkt picture; the computer then sees the phone as a fastboot device."
}

# mke2fs suchen: im Pfad, im Paket, neben fastboot (platform-tools bringen es mit), Homebrew. Setzt MKE2FS.
MKE2FS=""
mke2fs_finden() {
  local k f
  f=$(command -v fastboot 2>/dev/null); [ -L "$f" ] && f="$(cd "$(dirname "$f")" && cd "$(dirname "$(readlink "$f")")" && pwd)/fastboot"
  for k in "$(command -v mke2fs 2>/dev/null)" tools/mke2fs "$(dirname "${f:-/x}")/mke2fs" /opt/homebrew/opt/e2fsprogs/sbin/mke2fs /usr/local/opt/e2fsprogs/sbin/mke2fs /sbin/mke2fs /usr/sbin/mke2fs; do
    [ -n "$k" ] && [ -x "$k" ] && { MKE2FS="$k"; return 0; }
  done
  return 1
}

# Hat die Abbilddatei $1 ein ext4-Dateisystem? (Kennzahl 0xEF53 bei Byte 1080)
ist_ext4() { [ "$(dd if="$1" bs=1 skip=1080 count=2 2>/dev/null | od -An -tx1 | tr -d ' \n')" = 53ef ]; }

# cache als leeres ext4 neu anlegen. Braucht laufendes lk2nd und MKE2FS.
# Hintergrund (ein MP02, 22.12.2026): Die fstab des MP02 fuehrt cache als ext4 OHNE „formattable“. Android legt
# das Dateisystem also nicht selbst an. Nach einem blossen „fastboot erase cache“ ist die Partition leer, und der Start
# bleibt beim ersten Punkt-Bild stehen. Die Merkmale unten sind die, die der Kernel 3.18 des MP02 kennt; genau so ist
# es am echten MP02 gelungen. Das Ergebnis wird zurueckgelesen und verglichen.
cache_anlegen() {
  local g b t="${TMPDIR:-/tmp}/kuckuck-cache.$$"
  [ -n "$MKE2FS" ] || mke2fs_finden || { tx "  ✕ mke2fs fehlt (Mac: brew install e2fsprogs)." "  ✕ mke2fs missing (Mac: brew install e2fsprogs)."; return 1; }
  g=$(( $(fastboot getvar partition-size:cache 2>&1 | awk -F': ' '/partition-size/{print $2; exit}') ))
  [ "$g" -ge 16777216 ] && [ "$g" -le 1073741824 ] || { tx "  ✕ Groesse von cache nicht lesbar ($g)." "  ✕ Cannot read the size of cache ($g)."; return 1; }
  b=$(( g / 4096 )); rm -f "$t.img" "$t.ist"
  "$MKE2FS" -q -F -t ext4 -b 4096 -m 0 -L cache \
    -O none,has_journal,ext_attr,resize_inode,dir_index,filetype,extent,sparse_super,large_file,huge_file,uninit_bg,dir_nlink,extra_isize \
    "$t.img" "$b" >/dev/null 2>&1 && ist_ext4 "$t.img" || { rm -f "$t.img"; tx "  ✕ Leeres Dateisystem liess sich nicht erzeugen." "  ✕ Could not create the empty file system."; return 1; }
  tx "  Schreibe cache und lese sie zur Kontrolle zurueck. Kabel nicht beruehren …" "  Writing cache and reading it back to check. Do not touch the cable …"
  fastboot flash cache "$t.img" >/dev/null 2>&1 || { rm -f "$t.img"; tx "  ✕ cache liess sich nicht schreiben." "  ✕ Could not write cache."; return 1; }
  if fastboot fetch cache "$t.ist" >/dev/null 2>&1 && cmp -s "$t.img" "$t.ist"; then
    rm -f "$t.img" "$t.ist"; tx "  ok: cache neu angelegt und geprueft" "  ok: cache recreated and checked"; return 0
  fi
  rm -f "$t.img" "$t.ist"; tx "  ✕ cache stimmt nach dem Schreiben nicht." "  ✕ cache does not match after writing."; return 1
}

# Voller Datenspeicher (experimentell, nur auf ausdrueckliche Wahl). Braucht laufendes lk2nd, ein vorher mit
# `speicher.sh bauen` erzeugtes Abbild in der Sicherung und ein gerade geloeschtes userdata.
# Rueckgabe: 0 aufgespielt, 1 nichts getan (userdata ist unveraendert leer), 2 Schreiben fehlgeschlagen.
SPEICHER_ABBILD="userdata-leer.simg"
# speicher.sh liegt im Paket neben den Skripten, im Repository unter sys/. Setzt SPEICHER_SH.
SPEICHER_SH=""
speicher_finden() {
  local k; for k in speicher.sh ../sys/speicher.sh; do [ -f "$k" ] && { SPEICHER_SH="$k"; return 0; }; done; return 1
}
speicher_aufspielen() {
  local f="$SICHERUNG/$SPEICHER_ABBILD" g
  [ -s "$f" ] || return 1
  [ -n "$SPEICHER_SH" ] || speicher_finden || return 1
  g=$(fastboot getvar partition-size:userdata 2>&1 | grep -o '0x[0-9a-fA-F]*' | head -1)
  [ -n "$g" ] || { tx "  Groesse der Datenpartition nicht lesbar, es bleibt beim ueblichen Weg." "  Cannot read the size of the data partition, keeping the usual way."; return 1; }
  bash "$SPEICHER_SH" pruefen "$f" "$((g))" || { tx "  $SPEICHER_ABBILD passt nicht zu diesem Telefon, es bleibt beim ueblichen Weg." "  $SPEICHER_ABBILD does not fit this phone, keeping the usual way."; return 1; }
  fastboot flash userdata "$f" >/dev/null 2>&1 || return 2
  tx "  ok: Datenspeicher in voller Groesse angelegt" "  ok: data storage created at full size"
}
