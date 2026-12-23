#!/bin/bash
# Schutz vor dem Flashen (Installer Schritt 4 und zurueck.sh). Einbinden nach gemeinsam.sh; braucht tx und stopp.
# Ein MP02 kommt ueber `adb reboot bootloader` sicher in Fastboot. Ohne laufendes Android half am 22.12.2026 an einem
# MP02 eine Tastenkombination (siehe fastboot_tasten); sie ist erst an diesem einen Geraet beobachtet.
# Darum wird weiter nichts geflasht, solange nicht alles fuer den Rueckweg bereitliegt.

SICHERUNG="${SICHERUNG:-sicherung}"

# Meldungen: entsperren.sh bringt farbige Fassungen mit (vor dem Einbinden definiert), sonst schlicht wie bisher.
type meld_ok >/dev/null 2>&1 || meld_ok() { tx "  ok: $1" "  ok: $2"; }
# warte_bis <max s, 0 = ohne Ende> <Text> <Befehl…>: wartet, bis der Befehl gelingt; 1 bei Zeitablauf
type warte_bis >/dev/null 2>&1 || warte_bis() {
  local max=$1 i=0; shift 2
  until "$@" >/dev/null 2>&1 </dev/null; do i=$((i+1)); [ "$max" -gt 0 ] && [ "$i" -ge "$max" ] && return 1; sleep 1; done
}

_sha() { if command -v shasum >/dev/null 2>&1; then shasum -a 256 "$@"; else sha256sum "$@"; fi; }

# Eigene Sicherung: sicherung/system.img, vendor.img, boot.img und pruefsummen.txt (sha256), alles muss stimmen
sicherung_pruefen() {
  local f
  for f in system.img vendor.img boot.img pruefsummen.txt; do
    [ -s "$SICHERUNG/$f" ] || stopp "$(tx "Sicherung unvollstaendig: $SICHERUNG/$f fehlt. Ohne vollstaendige Sicherung wird nichts aufgespielt (ANLEITUNG-SYSTEM.md)." \
                                           "Backup incomplete: $SICHERUNG/$f is missing. Nothing is flashed without a complete backup (SYSTEM-GUIDE.md).")"
  done
  for f in system.img vendor.img boot.img; do
    grep -q " \*\{0,1\}$f\$" "$SICHERUNG/pruefsummen.txt" || stopp "$(tx "pruefsummen.txt nennt $f nicht." "pruefsummen.txt does not list $f.")"
  done
  tx "  Pruefe die Sicherung (dauert etwa eine Minute) …" "  Checking the backup (takes about a minute) …"
  ( cd "$SICHERUNG" && _sha -c pruefsummen.txt >/dev/null 2>&1 ) \
    || stopp "$(tx "Pruefsummen der Sicherung stimmen nicht. Nichts aufgespielt." "Backup checksums do not match. Nothing was flashed.")"
  meld_ok "Sicherung vollstaendig und unbeschaedigt" "Backup complete and intact"
}

# Akku mindestens 50 % (ein leerer Akku mitten im Flashen ist der schlimmste Fall)
akku_pruefen() {
  local l; l=$(adb shell dumpsys battery </dev/null 2>/dev/null | tr -d '\r' | awk -F': ' '/^ *level:/{print $2; exit}')
  case "$l" in ''|*[!0-9]*) stopp "$(tx "Akkustand nicht lesbar." "Cannot read the battery level.")" ;; esac
  local m=${AKKU_MIN:-50}
  [ "$l" -ge "$m" ] || stopp "$(tx "Akku bei $l %. Erst ueber $m % laden, dann erneut starten." "Battery at $l %. Charge above $m %, then start again.")"
  meld_ok "Akku $l %" "Battery $l %"
}

# OEM-Entsperrung (Entwickleroptionen). Nach einem Werksreset steht sie wieder auf aus, dann verweigert der Bootloader alles.
oem_pruefen_android() {
  # Alles ausser einer klaren 1 gilt als aus: eine leere Antwort hiess hier frueher „in Ordnung“.
  case "$(adb shell getprop sys.oem_unlock_allowed </dev/null 2>/dev/null | tr -d '\r')" in
    1) ;;
    *) stopp "$(tx "„OEM-Entsperrung“ ist aus (Einstellungen › Entwickleroptionen). Einschalten, dann erneut starten." \
                   "“OEM unlocking” is off (Settings › Developer options). Turn it on, then start again.")" ;;
  esac
}

# Im Bootloader warten (hoechstens 60 s), danach dem USB einen Moment geben:
# direkt nach dem Auftauchen kann das erste Kommando noch ins Leere laufen.
fastboot_warten() {
  local i; for i in $(seq 1 60); do [ -n "$(fastboot devices 2>/dev/null)" ] && { sleep 2; return 0; }; sleep 1; done
  stopp "$(tx "Bootloader nicht erreicht. Telefon startet normal weiter, nichts aufgespielt." "Bootloader not reached. The phone keeps starting normally, nothing was flashed.")"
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
  tx "  Was der Bootloader sagt (bitte mitschicken, wenn du das meldest):" \
     "  What the bootloader says (please include this if you report it):"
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
  fastboot_diagnose
  fastboot reboot >/dev/null 2>&1
  stopp "$(tx "Der Bootloader verweigert „fastboot boot“: sein zweites Schloss („critical“) ist noch zu. „OEM-Entsperrung“ einschalten und entsperren.sh (oder unlock.sh) starten – es oeffnet das Schloss (loescht das Telefon). Nichts aufgespielt." \
              "The bootloader refuses “fastboot boot”: its second lock (“critical”) is still closed. Turn on “OEM unlocking” and run unlock.sh – it opens that lock (erases the phone). Nothing was flashed.")"
}
lk2nd_laeuft() { case "$(fastboot getvar product 2>&1)" in *lk2nd*) return 0 ;; *) return 1 ;; esac; }

# lk2nd in den Arbeitsspeicher laden. Rueckgabe: 0 laeuft, 1 startete nicht, 2 vom Bootloader verweigert (Schloss 2 zu).
# Die Antwort von „fastboot boot“ steht danach in LK2ND_ANTWORT: sie sagt, warum lk2nd nicht startet.
LK2ND_ANTWORT=""
lk2nd_starten() {
  lk2nd_laeuft && return 0
  LK2ND_ANTWORT=$(fastboot boot lk2nd.img 2>&1)
  case "$LK2ND_ANTWORT" in *"unlock device to use this command"*) return 2 ;; esac
  warte_bis 40 "$(tx "Starte lk2nd" "Starting lk2nd")" lk2nd_laeuft
}
lk2nd_stopp() {
  tx "  Antwort von „fastboot boot“:" "  What “fastboot boot” answered:"
  printf '%s\n' "$LK2ND_ANTWORT" | sed 's/^/    /'
  fastboot_diagnose
  fastboot reboot >/dev/null 2>&1
  stopp "$(tx "lk2nd startete nicht. Telefon startet neu, nichts aufgespielt." "lk2nd did not start. Restarting, nothing was flashed.")"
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
            stopp "$(tx "Der Bootloader ist gesperrt und erlaubt kein Flashen. Telefon startet neu, nichts aufgespielt." \
                        "The bootloader is locked and does not allow flashing. Restarting, nothing was flashed.")" ;;
       esac ;;
  esac
  [ "$(_sha lk2nd.img | cut -d' ' -f1)" = 2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7 ] || {
    fastboot reboot >/dev/null 2>&1; stopp "$(tx "lk2nd.img ist nicht die gepruefte Fassung. Nichts aufgespielt." "lk2nd.img is not the checked version. Nothing was flashed.")"; }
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
