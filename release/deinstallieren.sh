#!/bin/bash
# Entfernt kuckuck (Stufe 1) und stellt Punkts Ausgangszustand wieder her.
# Vorher im Helfer „Farben“ auf „Punkt-Grün“ stellen: Nur so kommt Punkts gesichertes Hintergrundbild zurück.
cd "$(dirname "$0")"
[ -d tools ] && export PATH="$PWD/tools:$PATH"   # beigelegtes adb und fastboot, wie in entsperren.sh
. ./gemeinsam.sh   # App-Liste (apps.txt) und Punkts ersetzte Apps
[ "$(adb get-state 2>/dev/null </dev/null | tr -d '\r')" = device ] || { tx "Kein Telefon gefunden. Kabel und USB-Debugging pruefen, dann erneut starten. Es wurde nichts veraendert." "No phone found. Check the cable and USB debugging, then start again. Nothing was changed."; exit 1; }
ist_mp02 && read -r -p "$(tx "Farben im Helfer auf Punkt-Grün gestellt? Enter = weiter " "Colors in Helper set to Punkt green? Enter = continue ")" _
# Erst Punkts Apps wieder einschalten und zum Standard machen, dann unsere entfernen – nie ohne Startbildschirm/Telefon dastehen
if ist_mp02; then
  punkt_einschalten
  adb shell cmd package set-home-activity com.android.launcher3/.Launcher >/dev/null 2>&1
  adb shell telecom set-default-dialer com.android.dialer >/dev/null 2>&1
  adb shell settings put secure sms_default_application com.android.mms
fi
if ! ist_mp02; then   # andere Telefone: die vorherige Telefon- und SMS-App wieder als Standard (siehe vorher_merken)
  d=$(adb shell settings get global mp02_dialer_vorher </dev/null | tr -d '\r'); m=$(adb shell settings get global mp02_sms_vorher </dev/null | tr -d '\r')
  case "$d" in null|"") ;; *) adb shell telecom set-default-dialer "$d" >/dev/null 2>&1; adb shell cmd role add-role-holder --user 0 android.app.role.DIALER "$d" >/dev/null 2>&1 ;; esac
  case "$m" in null|"") ;; *) adb shell settings put secure sms_default_application "$m"; adb shell cmd role add-role-holder --user 0 android.app.role.SMS "$m" >/dev/null 2>&1 ;; esac
  adb shell settings delete global mp02_dialer_vorher >/dev/null; adb shell settings delete global mp02_sms_vorher >/dev/null
fi
adb shell settings put global mp02_farbe 0
ist_mp02 && adb shell settings put secure accessibility_display_inversion_enabled 0
ist_mp02 && adb shell settings delete secure enabled_accessibility_services
meldungen_entziehen   # Zugriff des Startbildschirms auf Benachrichtigungen
adb shell settings delete global mp02_tastenhilfe
adb shell settings delete global mp02_akzent
adb shell settings delete global mp02_ruhe_signal   # Gestaltung
for d in 2 3 4 5 6 7 8 9; do adb shell settings delete global mp02_kurz$d >/dev/null 2>&1; done   # Kurzwahl der Kontakte-App
if ist_mp02; then
  for k in animator_duration_scale window_animation_scale transition_animation_scale; do adb shell settings put global $k 1; done
  adb shell settings put system vibrate_when_ringing 0
  adb shell settings put global low_power_trigger_level 15
  adb shell settings put secure night_display_activated 0
fi
if [ "$(adb shell settings get global mp02_netz_vorher </dev/null | tr -d '\r')" = 1 ]; then   # Netzsperre wie vorher (siehe netzsperre_pruefen)
  adb shell settings put global restricted_networking_mode 1; adb shell settings delete global mp02_netz_vorher
fi
ist_mp02 && wlancall_ausschalten                             # WLAN-Call: Schalter zurueck (die Zeilen im Systemabbild nimmt zurueck.sh)
adb shell settings put global low_power 0                    # falls der Ruhemodus des Helfers noch an war
adb shell settings put global zen_mode 0                     # falls die Schlafenszeit des Weckers gerade „Nicht stören“ hielt
W=5; ist_mp02 || W=1   # andere Telefone: Startbildschirm, Telefon und SMS fallen beim Entfernen von selbst auf die Apps des Telefons zurueck
for a in $(namen); do adb uninstall "$(paket "$a")" </dev/null; sleep $W; done
tx "Fertig. AnkiDroid bleibt installiert (eigene App, ggf. von Hand entfernen)." "Done. AnkiDroid stays installed (separate app, remove by hand if you like)."
tx "Dateien bleiben auf dem Telefon: /sdcard/Notizen, /sdcard/MP02, /sdcard/Klangraeume, Sprachnotizen." "Files stay on the phone: /sdcard/Notizen, /sdcard/MP02, /sdcard/Klangraeume, Sprachnotizen."
