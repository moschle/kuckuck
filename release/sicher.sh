#!/bin/bash
# Schutz vor dem Flashen (Installer Schritt 4 und zurueck.sh). Einbinden nach gemeinsam.sh; braucht tx und stopp.
# Ein MP02 kommt nur ueber `adb reboot bootloader` sicher in Fastboot – eine Tastenkombination ist nicht bekannt.
# Darum wird nichts geflasht, solange nicht alles fuer den Rueckweg bereitliegt.

SICHERUNG="${SICHERUNG:-sicherung}"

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
  tx "  ok: Sicherung vollstaendig und unbeschaedigt" "  ok: backup complete and intact"
}

# Akku mindestens 50 % (ein leerer Akku mitten im Flashen ist der schlimmste Fall)
akku_pruefen() {
  local l; l=$(adb shell dumpsys battery </dev/null 2>/dev/null | tr -d '\r' | awk -F': ' '/^ *level:/{print $2; exit}')
  case "$l" in ''|*[!0-9]*) stopp "$(tx "Akkustand nicht lesbar." "Cannot read the battery level.")" ;; esac
  local m=${AKKU_MIN:-50}
  [ "$l" -ge "$m" ] || stopp "$(tx "Akku bei $l %. Erst ueber $m % laden, dann erneut starten." "Battery at $l %. Charge above $m %, then start again.")"
  tx "  ok: Akku $l %" "  ok: battery $l %"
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

# Im Bootloader: Flashen erlaubt? Dann lk2nd starten und pruefen, dass es wirklich laeuft. Sonst zurueck ins Android.
bootloader_vorbereiten() {
  # Ein entsperrter Bootloader flasht – unabhaengig von der OEM-Entsperrung. Das ist hier die richtige Frage:
  # „fastboot flashing unlock“ setzt das Telefon zurueck, und danach steht die OEM-Entsperrung wieder auf aus.
  if ! fastboot getvar unlocked 2>&1 | grep -q "unlocked: yes"; then
    entsperr_status
    case "$ENTSPERR_STATUS" in
      ja) : ;;   # noch gesperrt, aber entsperrbar – entsperren.sh macht das vor dem Flashen
      *) fastboot_diagnose
         fastboot reboot >/dev/null 2>&1
         stopp "$(tx "Der Bootloader ist gesperrt und erlaubt kein Flashen. Telefon startet neu, nichts aufgespielt." \
                     "The bootloader is locked and does not allow flashing. Restarting, nothing was flashed.")" ;;
    esac
  fi
  [ "$(_sha lk2nd.img | cut -d' ' -f1)" = 2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7 ] || {
    fastboot reboot >/dev/null 2>&1; stopp "$(tx "lk2nd.img ist nicht die gepruefte Fassung. Nichts aufgespielt." "lk2nd.img is not the checked version. Nothing was flashed.")"; }
  fastboot boot lk2nd.img >/dev/null 2>&1
  local i; for i in $(seq 1 40); do fastboot getvar product 2>&1 | grep -q lk2nd && { tx "  ok: lk2nd laeuft" "  ok: lk2nd running"; return 0; }; sleep 1; done
  fastboot reboot >/dev/null 2>&1
  stopp "$(tx "lk2nd startete nicht. Telefon startet neu, nichts aufgespielt." "lk2nd did not start. Restarting, nothing was flashed.")"
}
