#!/bin/bash
# Aussehen und Warten fuer die Skripte am Rechner (entsperren.sh, zurueck.sh, installer.sh).
# Einbinden nach gemeinsam.sh (braucht tx) und VOR sicher.sh: sicher.sh nimmt dann die farbigen Meldungen hier.
# Laeuft mit dem bash 3.2 von macOS. Farben und Drehzeichen nur im Terminal und nicht mit NO_COLOR.

if [ -t 1 ] && [ -z "${NO_COLOR:-}" ]; then
  C_G=$'\e[38;5;114m'; C_R=$'\e[38;5;203m'; C_Y=$'\e[38;5;221m'; C_C=$'\e[38;5;117m'; C_B=$'\e[1m'; C_D=$'\e[2m'; C_0=$'\e[0m'
else
  C_G=; C_R=; C_Y=; C_C=; C_B=; C_D=; C_0=
fi
DREH=(⠋ ⠙ ⠹ ⠸ ⠼ ⠴ ⠦ ⠧ ⠇ ⠏); DREH_I=0
LAUF_LOG=$(mktemp "${TMPDIR:-/tmp}/kuckuck.XXXXXX"); trap 'rm -f "$LAUF_LOG"' EXIT
LAUF_ZEIT=0

zeile_leeren() { [ -t 1 ] && printf '\r\033[K'; return 0; }
zeit() { if [ "$1" -ge 60 ]; then printf '%d:%02d' $(($1/60)) $(($1%60)); else printf '%ds' "$1"; fi; }
dreh() { [ -t 1 ] || return 0; printf '\r\033[K  %s%s%s %s  %s%s%s' "$C_C" "${DREH[$((DREH_I % 10))]}" "$C_0" "$1" "$C_D" "$2" "$C_0"; DREH_I=$((DREH_I+1)); }

# Ueberschriften und Meldungen; ok/warn/erklaer nehmen (deutsch, englisch), stopp einen fertigen Text
titel()   { echo; printf '  %s%s%s\n' "$C_B" "$(tx "$1" "$2")" "$C_0"; [ -n "${3:-}" ] && printf '  %s%s%s\n' "$C_D" "$(tx "$3" "$4")" "$C_0"; echo; }
schritt() { zeile_leeren; echo; printf '%s%s━━ %s/%s  %s%s\n' "$C_G" "$C_B" "$1" "${SCHRITTE:-?}" "$(tx "$2" "$3")" "$C_0"; }
ok()      { zeile_leeren; printf '  %s✓%s %s\n' "$C_G" "$C_0" "$(tx "$1" "$2")"; }
meld_ok() { ok "$1" "$2"; }                      # von sicher.sh benutzt
warn()    { zeile_leeren; printf '  %s!%s %s\n' "$C_Y" "$C_0" "$(tx "$1" "$2")"; }
erklaer() { printf '    %s%s%s\n' "$C_D" "$(tx "$1" "$2")" "$C_0"; }
# kasten <Farbe> <Zeile>…: Block mit farbigem Strich links, fuer alles, was man nicht ueberlesen darf
kasten()  { local c=$1 z; shift; zeile_leeren; echo; for z in "$@"; do printf '  %s┃%s %s\n' "$c" "$C_0" "$z"; done; echo; }
stopp()   { zeile_leeren; printf '\n  %s✕ %s%s\n\n' "$C_R" "$1" "$C_0"; exit 1; }
frage()   { read -r -p "  $1 $(tx "[j/n]" "[y/n]") " x; case "$x" in j|J|y|Y) return 0 ;; *) return 1 ;; esac; }
zustand() { printf '    %-34s %s\n' "$1" "$2"; }          # Tabellenzeile: Bezeichnung, Zustand
offen_txt() { printf '%s✓ %s%s' "$C_G" "$(tx "offen" "open")" "$C_0"; }
zu_txt()    { printf '%s● %s%s' "$C_Y" "$(tx "zu" "closed")" "$C_0"; }

# warte_bis <max s, 0 = ohne Ende> <Text> <Befehl…>: dreht, bis der Befehl gelingt; 1 bei Zeitablauf
warte_bis() {
  local max=$1 label=$2 t0=$SECONDS; shift 2
  [ -t 1 ] || echo "  … $label"
  until "$@" >/dev/null 2>&1 </dev/null; do
    [ "$max" -gt 0 ] && [ $((SECONDS-t0)) -ge "$max" ] && { zeile_leeren; return 1; }
    dreh "$label" "$(zeit $((SECONDS-t0)))"; sleep 0.3
  done
  zeile_leeren
}
# laeuft <Text> <Befehl…>: Befehl im Hintergrund, Drehzeichen davor; Ausgabe in $LAUF_LOG, Dauer in LAUF_ZEIT
laeuft() {
  local label=$1 t0=$SECONDS pid rc; shift
  "$@" >"$LAUF_LOG" 2>&1 </dev/null & pid=$!
  [ -t 1 ] || echo "  … $label"
  while kill -0 "$pid" 2>/dev/null; do dreh "$label" "$(zeit $((SECONDS-t0)))"; sleep 0.2; done
  wait "$pid"; rc=$?
  zeile_leeren; LAUF_ZEIT=$((SECONDS-t0)); return $rc
}
log_zeigen() { tail -"${1:-5}" "$LAUF_LOG" | sed 's/^/      /'; }
# mit_frist <s> <Befehl…>: bricht nach s Sekunden ab (macOS hat kein timeout). Gelernt: „adb install“ kann direkt
# nach dem ersten Start ohne jede Meldung haengen bleiben.
mit_frist() {
  local s=$1 pid w rc; shift
  "$@" & pid=$!
  ( sleep "$s"; kill "$pid" 2>/dev/null ) >/dev/null 2>&1 & w=$!
  wait "$pid"; rc=$?
  kill "$w" 2>/dev/null; wait "$w" 2>/dev/null
  return $rc
}

# --- Telefon -------------------------------------------------------------------------------------------------------
im_bootloader()  { [ -n "$(fastboot devices 2>/dev/null)" ]; }
android_fertig() { [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; }
# Sekunden seit dem Start des Telefons
laufzeit() { adb shell cat /proc/uptime </dev/null 2>/dev/null | cut -d. -f1; }
ruhig()    { [ "$(laufzeit)" -ge "${RUHE_AB:-180}" ] 2>/dev/null; }

kabel_hinweis() {
  kasten "$C_Y" \
    "$(tx "Noch kein Telefon zu sehen. Laedt das Telefon, wird aber nicht gefunden, ist es fast immer ein" \
          "Still no phone. If the phone charges but is not found, it is almost always a")" \
    "$(tx "reines Ladekabel. Ein Datenkabel nehmen (z. B. das vom MP02) und direkt am Rechner einstecken." \
          "charge-only cable. Use a data cable (e.g. the one that came with the MP02), straight into the computer.")" \
    "$(tx "Ausserdem: USB-Debugging an · am Telefon USB-Modus „Dateiuebertragung“ · Mac: Systemeinstellungen ›" \
          "Also: USB debugging on · on the phone, USB mode “File transfer” · Mac: System Settings ›")" \
    "$(tx "Datenschutz & Sicherheit › „Zubehoer erlauben“ auf „Fragen“ oder „Immer“, dann neu einstecken." \
          "Privacy & Security › “Allow accessories to connect” → “Ask” or “Always”, then plug in again.")"
}
# telefon_warten [Kabelhinweis nach s, 0 = nie]: wartet auf adb und sagt unterwegs, was fehlt
telefon_warten() {
  local nach=${1:-20} t0=$SECONDS st u= k= label; label=$(tx "Warte auf das Telefon" "Waiting for the phone")
  [ -t 1 ] || echo "  … $label"
  while :; do
    st=$(adb get-state 2>&1 </dev/null | tr -d '\r')
    case "$st" in
      device) break ;;
      *unauthorized*) [ -z "$u" ] && { warn "Am Telefon „USB-Debugging zulassen?“ bestaetigen (am besten „Immer zulassen“)." \
                                            "On the phone, confirm “Allow USB debugging?” (best tick “Always allow”)."; u=1; } ;;
      *) [ "$nach" -gt 0 ] && [ -z "$k" ] && [ $((SECONDS-t0)) -ge "$nach" ] && { kabel_hinweis; k=1; } ;;
    esac
    dreh "$label" "$(zeit $((SECONDS-t0)))"; sleep 0.5
  done
  zeile_leeren
}
android_warten() { telefon_warten "${1:-20}"; warte_bis 0 "$(tx "Android startet" "Android is starting")" android_fertig; }
