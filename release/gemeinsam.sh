#!/bin/bash
# Gemeinsames fuer alle Skripte (im Repo und im Release-Paket): App-Liste lesen, Berechtigungen, Einstellungen,
# Standard-Apps. Eine Stelle, damit einrichten.sh und der Einrichtungsassistent nie auseinanderlaufen.
# Einbinden:  . "<Ordner>/gemeinsam.sh"   – vorher LISTE auf apps.txt setzen (sonst: neben diesem Skript bzw. eine Ebene hoeher).
# Laeuft mit dem bash 3.2 von macOS (keine Felder mit Namen, kein mapfile).

P=de.schlenstedt.mp02

# Sprache der Meldungen: Deutsch, wenn der Rechner auf Deutsch steht (Mac: AppleLocale, sonst $LANG), sonst Englisch.
# Von aussen festlegbar: MP02_SPRACHE=de oder MP02_SPRACHE=en
if [ -z "${MP02_SPRACHE:-}" ]; then
  _loc=""
  command -v defaults >/dev/null 2>&1 && _loc=$(defaults read -g AppleLocale 2>/dev/null)
  [ -z "$_loc" ] && _loc="${LC_ALL:-${LC_MESSAGES:-${LANG:-}}}"
  case "$_loc" in de*|DE*) MP02_SPRACHE=de ;; *) MP02_SPRACHE=en ;; esac
fi
# tx "deutsch" "english": gibt den Text in der Sprache des Rechners aus
tx() { if [ "$MP02_SPRACHE" = de ]; then printf '%s\n' "$1"; else printf '%s\n' "$2"; fi; }
_hier="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [ -z "${LISTE:-}" ]; then
  if [ -f "$_hier/apps.txt" ]; then LISTE="$_hier/apps.txt"; else LISTE="$_hier/../apps.txt"; fi
fi
[ -f "$LISTE" ] || { tx "apps.txt fehlt ($LISTE)" "apps.txt missing ($LISTE)"; exit 1; }

# MP02 oder ein anderes Android-Tastentelefon? Auf anderen Telefonen kommen nur die Apps aufs Geraet:
# keine Punkt-Einstellungen, keine System-Eingriffe, nichts wird ausgeblendet. Von aussen festlegbar: MP02_GERAET=ja|nein
ist_mp02() {
  if [ -z "${MP02_GERAET:-}" ]; then
    case "$(adb shell getprop ro.product.model </dev/null 2>/dev/null | tr -d '\r')" in *MP02*|*mp02*) MP02_GERAET=ja ;; *) MP02_GERAET=nein ;; esac
  fi
  [ "$MP02_GERAET" = ja ]
}

# Punkts Apps, die unsere ersetzen (ausblenden beim Einrichten, einschalten beim Entfernen)
PUNKT_APPS="com.android.launcher3 com.android.dialer com.android.mms com.android.contacts com.android.deskclock com.android.simnote ch.punkt.mp02.calendar"

# Punkts Dienste, die beim Einrichten ausgehen (einstellungen_setzen) und beim Entfernen wieder an (punkt_einschalten):
#   com.dtinfo.tools               Punkts Updater (/priv-app/SystemFota): weckt das Telefon etwa alle 67 min, fragt einen
#                                  Server, liest die IMEI; ein Update wuerde das entsperrte System ueberschreiben
#   com.dsi.ant.server             ANT (Sport-Funk), am MP02 ohne Gegenstelle
#   com.qti.launcherunreadservice  Zaehler fuer Punkts alten Startbildschirm
AUS_APPS="com.dtinfo.tools com.dsi.ant.server com.qti.launcherunreadservice"

# Fruehere eigene Apps, die in einer anderen aufgegangen sind (Abfahrten -> Karten): beim Aufspielen entfernen
ALTE_APPS="$P.abfahrten"
alte_entfernen() { local a; for a in $ALTE_APPS; do adb uninstall "$a" </dev/null >/dev/null 2>&1; done; }

# Ordnernamen aller Apps; mit Argument nur die dieses Umfangs (release | privat)
namen() { awk -v u="${1:-}" '!/^[[:space:]]*#/ && NF>=5 && (u=="" || $5==u) {print $1}' "$LISTE"; }
# feld <Ordner> <Spalte 2..5>: Paket, Bau, APK, Umfang
feld() { awk -v a="$1" -v n="$2" '!/^[[:space:]]*#/ && NF>=5 && $1==a {print $n; exit}' "$LISTE"; }
paket() { feld "$1" 2; }
# apk <Ordner> <Repo-Wurzel>: Pfad der gebauten APK
apk() { echo "$2/$1/build/$(feld "$1" 4)"; }
# baue <Ordner> <Repo-Wurzel>
baue() { local b; b=$(feld "$1" 3); if [ "$b" = "-" ]; then (cd "$2/$1" && bash build.sh); else (cd "$2/$1" && bash build.sh "$b"); fi; }

# Benachrichtigungen anderer Apps fuer den Startbildschirm (Dienst Meldungen).
# Das MP02 laeuft im Sparmodus fuer wenig Speicher (ro.config.low_ram): dort nimmt Android „cmd notification
# allow_listener“ an, vergibt den Zugriff aber nicht. Beim Start liest es ihn jedoch aus der Einstellung
# enabled_notification_listeners. Also dort eintragen (Eintraege anderer Apps bleiben); er gilt ab dem naechsten Neustart.
# Bis dahin ueberschreibt Android die Einstellung bei jedem Speichern mit seinem alten Stand; darum traegt einmal_oeffnen
# sie zum Schluss noch einmal ein. Ueber diesen Zugriff schaltet der Startbildschirm auch „Nicht stoeren“ (siehe Stille.java).
MELDUNGEN="$P.start/$P.start.Meldungen"
meldungen_liste() { local l; l=$(adb shell settings get secure enabled_notification_listeners </dev/null | tr -d '\r'); [ "$l" = null ] || printf '%s' "$l"; }
meldungen_erlauben() {
  local l
  adb shell pm path "$P.start" </dev/null 2>/dev/null | grep 'package:' >/dev/null || return 0
  if [ "$(adb shell getprop ro.config.low_ram </dev/null | tr -d '\r')" != true ]; then
    adb shell cmd notification allow_listener "$MELDUNGEN" </dev/null >/dev/null 2>&1; return 0
  fi
  l=$(meldungen_liste)
  case ":$l:" in *":$MELDUNGEN:"*) return 0 ;; esac
  adb shell settings put secure enabled_notification_listeners "${l:+$l:}$MELDUNGEN" </dev/null
  tx "  Benachrichtigungen am Startbildschirm und „Nicht stoeren“: ab dem naechsten Neustart. Bitte das Telefon am Ende einmal neu starten." \
     "  Notifications on the home screen and Do Not Disturb: from the next restart. Please restart the phone once at the end."
}
# Den Eintrag wieder entfernen, die anderer Apps bleiben (deinstallieren.sh)
meldungen_entziehen() {
  local l; l=":$(meldungen_liste):"
  case "$l" in *":$MELDUNGEN:"*) ;; *) return 0 ;; esac
  l="${l%%":$MELDUNGEN:"*}:${l#*":$MELDUNGEN:"}"; l="${l#:}"; l="${l%:}"
  if [ -n "$l" ]; then adb shell settings put secure enabled_notification_listeners "$l" </dev/null
  else adb shell settings delete secure enabled_notification_listeners </dev/null >/dev/null; fi
}

# Alle Berechtigungen und Sonderrechte. Darf beliebig oft laufen.
rechte_vergeben() {
  local pkg perm p
  # 1. Alles, was die Apps selbst im Manifest anfordern (Laufzeit- und Entwickler-Berechtigungen wie WRITE_SECURE_SETTINGS,
  #    DUMP; alles andere lehnt pm grant ab – das ist in Ordnung und bleibt still).
  for pkg in $(adb shell pm list packages "$P" </dev/null | tr -d '\r' | sed 's/package://'); do
    for perm in $(adb shell dumpsys package "$pkg" </dev/null | tr -d '\r' | awk '/requested permissions:/{f=1;next} /install permissions:|runtime permissions:|User 0:/{f=0} f{print $1}' | tr -d ':'); do
      adb shell pm grant "$pkg" "$perm" </dev/null >/dev/null 2>&1
    done
  done
  # 2. Nicht stoeren: Helfer (Ruhemodus), Wecker (Schlafenszeit). Am MP02 ohne Wirkung (ro.config.low_ram), dort
  #    schaltet der Startbildschirm im Auftrag, siehe meldungen_erlauben
  for p in helfer start wecker; do adb shell cmd notification allow_dnd "$P.$p" </dev/null >/dev/null 2>&1; done
  # 3. Helfer: Helligkeit/Bildschirmzeit schreiben, Tastendienst (Annehmen-Taste, Ohr-Erkennung)
  adb shell appops set "$P.helfer" WRITE_SETTINGS allow </dev/null >/dev/null 2>&1
  #    Der Tastendienst ist auf die Tasten des MP02 zugeschnitten: auf anderen Telefonen bleibt er aus.
  if ist_mp02; then
    #  Bahn liest den DB Navigator ueber eine eigene Bedienungshilfe; sie kommt dazu, der Tastendienst bleibt.
    hilfen="$P.helfer/.Tasten"
    adb shell pm list packages "$P.bahn" </dev/null | tr -d '\r' | grep -qx "package:$P.bahn" && hilfen="$hilfen:$P.bahn/.Dienst"
    adb shell settings put secure enabled_accessibility_services "$hilfen" </dev/null
    adb shell settings put secure accessibility_enabled 1 </dev/null
  fi
  #    Wecker: darf klingelnd auf den Bildschirm, auch wenn das Telefon schlaeft (ab Android 10 sonst gesperrt)
  adb shell appops set "$P.wecker" SYSTEM_ALERT_WINDOW allow </dev/null >/dev/null 2>&1
  #    Aktualisieren: darf Android neue Fassungen vorlegen; bestaetigt wird jede App am Telefon
  adb shell appops set "$P.aktualisieren" REQUEST_INSTALL_PACKAGES allow </dev/null >/dev/null 2>&1
  # 4. Chat: von der Akku-Optimierung ausnehmen, damit die offene Leitung im Hintergrund laufen darf (sie schlaeft
  #    zwischen den Nachrichten; ohne Ausnahme bleibt es beim Nachschauen alle 15 min)
  adb shell dumpsys deviceidle whitelist "+$P.chat" </dev/null >/dev/null 2>&1
  # 5. Startbildschirm: Benachrichtigungen anderer Apps
  meldungen_erlauben
  # 6. Gemeinsame Ordner: Klangraeume (Fokus), MP02 (Wetter/Termine/Ort fuer „Guten Morgen“ und die Karten-Apps), Notizen
  adb shell mkdir -p /sdcard/Klangraeume /sdcard/MP02 /sdcard/Notizen </dev/null >/dev/null 2>&1
}

# Android stellt einer App nach dem Aufspielen nichts zu, bis sie einmal offen war: kein Start nach dem Einschalten,
# keine geplanten Abgleiche. Darum jede App mit Hintergrundarbeit einmal kurz oeffnen (Chat uebernimmt dabei auch
# seinen Zugang aus Download/). Laeuft gerade ein Anruf, bleibt alles, wie es ist. Darf beliebig oft laufen.
einmal_oeffnen() {
  local a k
  adb shell dumpsys telephony.registry </dev/null 2>/dev/null | grep -q 'mCallState=[12]' && return 0
  for a in wecker kalender kontakte nachrichten telefon hoeren tickets chat; do
    adb shell pm path "$P.$a" </dev/null 2>/dev/null | grep 'package:' >/dev/null || continue
    k=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$P.$a" </dev/null 2>/dev/null | tr -d '\r' | tail -1)
    # ohne -W: bei dunklem Bildschirm kehrt „am start -W“ nicht zurueck (am MP02 so gesehen), der Start selbst genuegt
    case "$k" in */*) adb shell am start -n "$k" </dev/null >/dev/null 2>&1; sleep 3 ;; esac
  done
  adb shell input keyevent KEYCODE_HOME </dev/null >/dev/null 2>&1
  meldungen_erlauben
}

# Akku und Bedienung. Darf beliebig oft laufen.
einstellungen_setzen() {
  ist_mp02 || return 0                       # andere Telefone: ihre Einstellungen bleiben, wie sie sind
  s() { adb shell settings put "$@" </dev/null; }
  s system vibrate_when_ringing 1            # Lautlos = Vibration, Klingeln vibriert mit
  s global low_power_trigger_level 20        # Stromsparen ab 20 %
  s system accelerometer_rotation 0
  s secure location_providers_allowed +gps   # GPS an: nur Karten und Wetter fragen ihn ab, und nur auf Knopfdruck
  s system screen_off_timeout 30000
  # Tastatur: TT9 (aus dem Paket), sonst Punkts eigene; Tasten wie bei Punkts Tastatur (* Sonderzeichen, # gross/klein, # lang Sprache)
  local ime=io.github.sspanak.tt9/.ime.TraditionalT9
  adb shell pm list packages io.github.sspanak.tt9 </dev/null | grep -q tt9 || { ime=com.iqqijni.dv12key/.keyboard_service.view.HDKeyboardService; adb shell pm enable com.iqqijni.dv12key </dev/null >/dev/null 2>&1; }
  adb shell ime enable $ime </dev/null >/dev/null 2>&1; adb shell ime set $ime </dev/null >/dev/null 2>&1
  s system status_bar_show_battery_percent 1
  s global animator_duration_scale 0.4       # Menues gleiten schneller
  s global window_animation_scale 0.5
  s global transition_animation_scale 0.5
  # Qualcomm-Sicherheitsoberflaeche (ohne Fingerabdruck unnoetig) versucht jede Sekunde eine Verbindung
  adb shell pm disable-user --user 0 com.qualcomm.qti.services.secureui </dev/null >/dev/null 2>&1
  # Punkts Dienste, die nur Akku kosten (Liste AUS_APPS). force-stop verwirft auch ihre gestellten Wecker: SystemFota
  # teilt sich die uid 1000 mit dem System, sein Wecker bliebe nach disable-user allein stehen.
  local a
  for a in $AUS_APPS; do
    adb shell pm disable-user --user 0 "$a" </dev/null >/dev/null 2>&1
    adb shell am force-stop "$a" </dev/null >/dev/null 2>&1
  done
  # Weniger Protokoll: nur Info und wichtiger (Punkt laesst alles bis Debug mitschreiben). Rueckgaengig: punkt_einschalten
  adb shell setprop persist.log.tag I </dev/null >/dev/null 2>&1
}

# Startverklemmung durch BlackBerrys BIDE (nur MP02, Firmware EU.02.01.0091 gemessen am 22.12.2026)
# Beim Start nimmt Punkts BlackBerry-App BIDE (com.blackberry.bide) einen Schnappschuss (~13 s). Prozesse, die in dieser
# Zeit starten, bleiben stehen, Android beendet sie nach 10 s. Trifft das KeyChain (gestartet vom Thread „android.bg“
# des system_server), wartet android.bg in KeyChain.bindAsUser fuer immer: Android 8.1 hat dort keine Zeitgrenze.
# Alles andere auf android.bg steht damit auch:
#   - GnssLocationProvider haelt eine Wachsperre, die nur android.bg wieder freigibt: das Telefon schlaeft nie mehr
#     (gemessen: CPU 100 % wach, 1,8 %/h mit dunklem Bildschirm und Ortung aus; danach 0,9 % wach);
#   - der Abgleich (SyncManager) nimmt Auftraege an, fuehrt sie aber nie aus;
#   - Berechtigungen, die danach vergeben werden, sind nach dem naechsten Start wieder weg.
# Abhilfe: „am hang --allow-restart“ haelt system_server an, sein Waechter beendet ihn nach ~60 s, zygote startet ihn
# neu (Bildschirm ~1,5 min eingefroren). Der Kern laeuft weiter und BIDE macht den Schnappschuss nur einmal je Kernstart:
# danach bindet KeyChain normal, bis zum naechsten Einschalten. Dauerhaft: die BIDE-App entfernen (sys/ohnebide.sh).
# Nie BIDE bei laufendem Android abschalten (pm disable): das warf ein MP02 in Qualcomms Absturzmodus (Ein-Taste ~15 s).
_h() { adb shell "$@" </dev/null 2>/dev/null | tr -d '\r'; }
# android.bg des system_server: "<wchan> <freiwillige Kontextwechsel>" – die Schleife laeuft auf dem Telefon (dort kein awk)
_h_bg() {
  case "$1" in ''|*[!0-9]*) return ;; esac
  printf '%s\n' "for t in /proc/$1/task/*; do [ \"\$(cat \$t/comm)\" = android.bg ] || continue
    echo \"\$(cat \$t/wchan) \$(sed -n 's/^voluntary_ctxt_switches:[[:space:]]*//p' \$t/status)\"; break; done" \
    | adb shell sh 2>/dev/null | tr -d '\r'
}
# haenger_da: 0, wenn android.bg haengt. Zeichen: KeyChain-Bindung tot oder beim Start abgelaufen (nur Eintraege des
# laufenden system_server), oder android.bg wartet auf eine Sperre ohne einen einzigen Kontextwechsel in 5 s
# (untaetig wartet er in epoll). grep ohne -q: unter pipefail wuerde ein frueher Abbruch als Fehler zaehlen.
haenger_da() {
  local ss a b
  ss=$(_h pidof system_server); [ -n "$ss" ] || return 1
  _h dumpsys activity services com.android.keychain | grep >/dev/null "CR DEAD" && return 0
  adb logcat -b events -d </dev/null 2>/dev/null | tr -d '\r' \
    | awk -v ss="$ss" '$3 == ss && /am_process_start_timeout: \[[0-9]*,[0-9]*,[0-9]*,com\.android\.keychain\]/' \
    | grep >/dev/null . && return 0
  a=$(_h_bg "$ss"); sleep 5; b=$(_h_bg "$ss")
  case "$a" in futex_wait*) [ "$a" = "$b" ] && return 0 ;; esac
  return 1
}
# Androids Oberflaeche (system_server) neu starten, nicht das Telefon. 0, sobald der neue fertig gestartet ist.
_h_neustart() {
  local alt neu p _
  alt=$(_h pidof system_server)
  tx "  Starte Androids Oberflaeche neu (der Bildschirm steht dabei etwa 1,5 Minuten still) …" \
     "  Restarting Android's UI (the screen freezes for about 1.5 minutes) …"
  adb shell am hang --allow-restart </dev/null >/dev/null 2>&1 &
  p=$!
  for _ in $(seq 1 120); do
    sleep 2
    neu=$(_h pidof system_server)
    [ -n "$neu" ] && [ "$neu" != "$alt" ] && [ "$(_h getprop sys.boot_completed)" = 1 ] && break
  done
  kill "$p" 2>/dev/null; wait "$p" 2>/dev/null
  [ -n "$neu" ] && [ "$neu" != "$alt" ] || return 1
  sleep 20   # zur Ruhe kommen lassen, dann erst wieder pruefen
}
# Berechtigungen im Speicher festschreiben: pm grant + pm revoke einer Laufzeit-Berechtigung, die eine App anfordert,
# aber nicht hat, schreibt runtime-permissions.xml sofort mit allem, was im Speicher steht. Unterm Strich aendert sich nichts.
_h_rechte_sichern() {
  local pkg info p perm
  for pkg in $(_h pm list packages -3 | sed 's/^package://'); do
    info=$(_h dumpsys package "$pkg")
    for p in READ_CONTACTS WRITE_CONTACTS READ_CALENDAR WRITE_CALENDAR ACCESS_COARSE_LOCATION ACCESS_FINE_LOCATION \
             READ_PHONE_STATE CALL_PHONE READ_CALL_LOG READ_SMS RECEIVE_SMS SEND_SMS RECORD_AUDIO CAMERA READ_EXTERNAL_STORAGE; do
      perm=android.permission.$p
      printf '%s\n' "$info" | grep >/dev/null "^ *$perm\$" || continue          # nicht angefordert
      printf '%s\n' "$info" | grep >/dev/null "$perm: granted=true" && continue  # vergeben: nicht anfassen
      _h pm grant "$pkg" "$perm" >/dev/null || continue
      _h pm revoke "$pkg" "$perm" >/dev/null
      tx "  ok: Berechtigungen festgeschrieben. Nach dem naechsten Einschalten den Assistenten erneut laufen lassen." \
         "  ok: permissions written to disk. After the next power-on run the assistant again."
      return 0
    done
  done
  return 1
}
# haenger_pruefen: Startverklemmung finden und nach Rueckfrage loesen (vor dem Vergeben der Berechtigungen aufrufen).
# 0 = alles laeuft.
haenger_pruefen() {
  ist_mp02 || return 0
  if ! haenger_da; then
    tx "  ok: keine Startverklemmung (Schlaf, Abgleich und Berechtigungen gehen)" "  ok: no boot hang (sleep, sync and permissions work)"
    return 0
  fi
  tx "  Startverklemmung gefunden (BlackBerry-Schnappschuss beim Start → KeyChain): das Telefon kann so nicht schlafen," \
     "  Boot hang found (BlackBerry snapshot at start → KeyChain): like this the phone cannot sleep,"
  tx "  und Berechtigungen, die jetzt vergeben werden, waeren nach dem naechsten Start weg." \
     "  and permissions granted now would be gone after the next start."
  tx "  Abhilfe: Androids Oberflaeche einmal neu starten. Der Bildschirm friert dabei etwa 1,5 Minuten ein;" \
     "  Remedy: restart Android's UI once. The screen freezes for about 1.5 minutes;"
  tx "  das Telefon selbst startet nicht neu, offene Apps werden geschlossen." \
     "  the phone itself does not restart, open apps are closed."
  # Nur mit Ja: ohne Terminal (z. B. umgeleitete Eingabe) wird nichts neu gestartet
  local x=""
  [ -t 0 ] && read -r -p "  $(tx "Oberflaeche jetzt neu starten? [j/n]" "Restart the UI now? [y/n]") " x
  case "$x" in
    j|J|y|Y)
      if _h_neustart && ! haenger_da; then
        tx "  ok: behoben bis zum naechsten Einschalten. Dauerhaft: BlackBerry-Pruefdienst entfernen (Schritt 4, ANLEITUNG-SYSTEM.md)." \
           "  ok: fixed until the next power-on. For good: remove the BlackBerry check service (step 4, SYSTEM-GUIDE.md)."
        return 0
      fi
      tx "  Weiter verklemmt." "  Still stuck." ;;
    *) tx "  Nicht neu gestartet: das Telefon schlaeft bis zum naechsten Einschalten nicht." \
          "  Not restarted: the phone will not sleep until the next power-on." ;;
  esac
  tx "  Schreibe wenigstens die Berechtigungen fest …" "  Writing the permissions to disk at least …"
  _h_rechte_sichern
  return 1
}

# Nach dem Aufspielen ohne BIDE (Assistent Schritt 4, braucht frage, stopp und sicher.sh): startet Android in 10 Minuten,
# bleibt system_server 3 Minuten derselbe, laeuft BIDEs HAL weiter? Sonst das Abbild mit BIDE zurueck (alle Daten bleiben).
# ohnebide_pruefen <Abbild mit BIDE>
ohnebide_pruefen() {
  local alt=$1 ss neu i
  tx "  Warte auf Android (hoechstens 10 Minuten) …" "  Waiting for Android (at most 10 minutes) …"
  for i in $(seq 1 200); do [ "$(_h getprop sys.boot_completed)" = 1 ] && break; sleep 3; done
  [ "$(_h getprop sys.boot_completed)" = 1 ] || _ohnebide_zurueck "$alt" "$(tx "Android ist in 10 Minuten nicht gestartet." "Android has not started in 10 minutes.")"
  ss=$(_h pidof system_server)
  tx "  Android laeuft. Beobachte es 3 Minuten …" "  Android is running. Watching it for 3 minutes …"
  for i in $(seq 1 18); do
    sleep 10; neu=$(_h pidof system_server)
    [ -n "$neu" ] && [ "$neu" = "$ss" ] && continue
    _ohnebide_zurueck "$alt" "$(tx "Androids Oberflaeche ist nach $((i * 10)) s neu gestartet: nicht stabil." "Android's UI restarted after $((i * 10)) s: not stable.")"
  done
  _h pm path com.blackberry.bide | grep >/dev/null '^package:' \
    && tx "  ! BIDE ist weiter installiert (anderes Abbild aufgespielt?)" "  ! BIDE is still installed (a different image flashed?)"
  [ "$(_h getprop init.svc.bide-hal-1-0)" = running ] \
    || tx "  ! BIDEs Systemdienst (HAL) laeuft nicht – bitte melden. Rueckweg: $alt" "  ! BIDE's system service (HAL) is not running – please report. Way back: $alt"
  tx "  ok: Android stabil ohne BIDE. Rueckweg jederzeit (Daten bleiben): $alt in Schritt 4 als system.img aufspielen." \
     "  ok: Android stable without BIDE. Way back at any time (data stays): flash $alt as system.img in step 4."
}
# _ohnebide_zurueck <Abbild mit BIDE> <Grund>: spielt das Abbild mit BIDE per lk2nd auf (behaelt alle Daten). Kehrt nicht zurueck.
_ohnebide_zurueck() {
  local i
  tx "  ✕ $2" "  ✕ $2"
  tx "  Rueckweg: $1 (dasselbe System mit BIDE; alle Daten bleiben)." "  Way back: $1 (the same system with BIDE; all data stays)."
  frage "$(tx "Jetzt zurueck aufspielen?" "Flash it back now?")" \
    || stopp "$(tx "Nicht zurueckgespielt. Spaeter: $1 als system.img neben den Assistenten legen, Schritt 4." "Not flashed back. Later: put $1 next to the assistant as system.img, step 4.")"
  if adb get-state </dev/null 2>/dev/null | grep >/dev/null '^device'; then adb reboot bootloader </dev/null; fi
  if [ -z "$(fastboot devices 2>/dev/null)" ]; then
    for i in $(seq 1 30); do [ -n "$(fastboot devices 2>/dev/null)" ] && break; sleep 1; done
  fi
  if [ -z "$(fastboot devices 2>/dev/null)" ]; then
    fastboot_tasten
    tx "  Warte auf das Telefon im Bootloader (bis zu 10 Minuten) …" "  Waiting for the phone in the bootloader (up to 10 minutes) …"
  fi
  for i in $(seq 1 600); do [ -n "$(fastboot devices 2>/dev/null)" ] && break; sleep 1; done
  fastboot_warten
  bootloader_vorbereiten
  trap '' INT     # waehrend des Aufspielens kein Strg+C: ein halb geschriebenes System startet nicht
  fastboot flash system "$1" || stopp "$(tx "Aufspielen fehlgeschlagen. Kabel stecken lassen, NICHT neu starten: fastboot flash system $1 && fastboot reboot" \
                                            "Flashing failed. Keep the cable in, do NOT restart: fastboot flash system $1 && fastboot reboot")"
  fastboot reboot >/dev/null 2>&1
  stopp "$(tx "System mit BIDE ist zurueck (keine Daten verloren). Nach dem Start den Assistenten erneut starten, Schritt 4 ueberspringen." \
              "The system with BIDE is back (no data lost). After it has started, run the assistant again and skip step 4.")"
}

# WLAN-Call (Telefonieren ueber WLAN, nur MP02). Voraussetzung sind drei Zeilen in der build.prop des Systemabbilds
# (wlancall.sh, Schritt 4); „adb shell“ darf sie auf Punkts Firmware nicht setzen. Hier nur der Schalter in den Einstellungen.
# Android 8.1 fuehrt ihn je SIM (Schluessel mit angehaengter Nummer der SIM-Karte in der Liste) und einmal ohne Nummer.
wlancall_moeglich() { [ "$(adb shell getprop persist.dbg.wfc_avail_ovr </dev/null | tr -d '\r')" = 1 ] && [ "$(adb shell getprop persist.data.iwlan.enable </dev/null | tr -d '\r')" = true ]; }
wlancall_schluessel() {   # vorhandene Schluessel und die Nummern der eingelegten SIM-Karten
  { echo ""; adb shell settings list global </dev/null | tr -d '\r' | sed -n 's/^wfc_ims_enabled\([0-9][0-9]*\)=.*/\1/p'
    adb shell dumpsys isub </dev/null 2>/dev/null | tr -d '\r' | grep -oE '\{id=[0-9]+' | tr -dc '0-9\n'; } | sort -u
}
wlancall_einschalten() {   # 2 = WLAN bevorzugt
  local n; for n in $(wlancall_schluessel) ""; do
    adb shell settings put global "wfc_ims_enabled$n" 1 </dev/null; adb shell settings put global "wfc_ims_mode$n" 2 </dev/null
  done
  adb shell settings put global mp02_wlancall 1 </dev/null
}
wlancall_ausschalten() {   # nur, wenn der Assistent es eingeschaltet hat; die Zeilen im Abbild nimmt zurueck.sh mit der Sicherung zurueck
  [ "$(adb shell settings get global mp02_wlancall </dev/null | tr -d '\r')" = 1 ] || return 0
  local n; for n in $(wlancall_schluessel) ""; do
    adb shell settings put global "wfc_ims_enabled$n" 0 </dev/null; adb shell settings delete global "wfc_ims_mode$n" </dev/null >/dev/null
  done
  adb shell settings delete global mp02_wlancall </dev/null >/dev/null
}

# Anleitung zum Entsperren (Bootloader, lk2nd, Installationssperre in services.jar) – von remowashere, MIT
ENTSPERREN_URL="https://github.com/moschle/punkt-mp02-gen1-unlock"   # Fork von remowashere/punkt-mp02-gen1-unlock (MIT)

# Punkts Firmware (ro.build.type=user) verweigert „adb install“ mit INSTALL_FAILED_NOT_SUPPORT – eine Sperre in
# PackageManagerShellCommand.isAllowed() (services.jar). Probe mit einer kleinen App, bevor alle anderen folgen.
# sperre_pruefen <apk>: 0 = Installieren geht, 1 = gesperrt (Meldung ausgegeben), 2 = anderer Fehler (Ausgabe in SPERRE_AUSGABE)
sperre_pruefen() {
  SPERRE_AUSGABE=$(adb install -r "$1" </dev/null 2>&1)
  case "$SPERRE_AUSGABE" in
    *INSTALL_FAILED_NOT_SUPPORT*)
      tx "  Dieses MP02 laesst noch keine eigenen Apps zu. Mit Punkts Firmware ist das normal, nichts ist kaputt." \
         "  This MP02 does not accept your own apps yet. That is normal with Punkt's firmware, nothing is broken."
      tx "  Es muss einmal entsperrt werden (Meldung des Telefons: INSTALL_FAILED_NOT_SUPPORT)." \
         "  It has to be unlocked once (the phone's message: INSTALL_FAILED_NOT_SUPPORT)."
      tx "  Hintergrund (von remowashere): $ENTSPERREN_URL" "  Background (by remowashere): $ENTSPERREN_URL"
      return 1 ;;
    *Success*) return 0 ;;
    *) return 2 ;;
  esac
}

# Eigener Startbildschirm, Telefon und Nachrichten als Standard – nur was installiert ist.
# Startbildschirm: eingeschaltet lassen, als Standard setzen, pruefen (einmal wiederholen), dann die Home-Taste druecken,
# damit keine Auswahl „Welche App?“ stehen bleibt.
startseite_setzen() {
  local n
  adb shell pm enable "$P.start" </dev/null >/dev/null 2>&1
  for n in 1 2; do
    adb shell cmd package set-home-activity --user 0 "$P.start/.Start" </dev/null >/dev/null 2>&1 \
      || adb shell cmd package set-home-activity "$P.start/.Start" </dev/null >/dev/null 2>&1
    adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME </dev/null 2>/dev/null \
      | tr -d '\r' | grep -q "$P.start/" && break
    sleep 2
  done
  adb shell input keyevent KEYCODE_HOME </dev/null >/dev/null 2>&1
}

# Ab Android 10 vergibt das System Standard-Apps als „Rollen“; auf dem MP02 (Android 8.1) gibt es den Befehl nicht (bleibt still).
rolle() { adb shell cmd role add-role-holder --user 0 "android.app.role.$1" "$2" </dev/null >/dev/null 2>&1; }
# Bisherige Standard-Telefon- und SMS-App merken (nur einmal, nie unsere eigene)
vorher_merken() {
  local d m
  d=$(adb shell telecom get-default-dialer </dev/null | tr -d '\r'); m=$(adb shell settings get secure sms_default_application </dev/null | tr -d '\r')
  case "$(adb shell settings get global mp02_dialer_vorher </dev/null | tr -d '\r')" in null|"") case "$d" in null|""|"$P".*) ;; *) adb shell settings put global mp02_dialer_vorher "$d" </dev/null ;; esac ;; esac
  case "$(adb shell settings get global mp02_sms_vorher </dev/null | tr -d '\r')" in null|"") case "$m" in null|""|"$P".*) ;; *) adb shell settings put global mp02_sms_vorher "$m" </dev/null ;; esac ;; esac
}
# standard_setzen [ohne_start]: Stufe 2 setzt nur Telefon und Nachrichten, der neue Startbildschirm gehoert zu Stufe 3
standard_setzen() {
  local da; da=$(adb shell pm list packages "$P" </dev/null | tr -d '\r')
  vorher_merken   # bisherige Telefon- und SMS-App, damit deinstallieren.sh sie zuruecksetzen kann
  [ "${1:-}" = ohne_start ] || case "$da" in *"$P.start"*) rolle HOME "$P.start"; startseite_setzen ;; esac
  case "$da" in *"$P.telefon"*) adb shell telecom set-default-dialer "$P.telefon" </dev/null >/dev/null 2>&1; rolle DIALER "$P.telefon" ;; esac
  case "$da" in *"$P.nachrichten"*)
    adb shell settings put secure sms_default_application "$P.nachrichten" </dev/null
    rolle SMS "$P.nachrichten"
    # Als Standard-SMS-App muss sie in die SMS-Datenbank schreiben duerfen (sonst gehen empfangene SMS verloren)
    adb shell appops set "$P.nachrichten" WRITE_SMS allow </dev/null >/dev/null 2>&1 ;;
  esac
}

# Punkts ersetzte Apps ausblenden – jeweils nur, wenn unser Ersatz wirklich installiert ist (sonst stuende man ohne da).
punkt_ausblenden() {
  ist_mp02 || return 0                       # andere Telefone: ihre eigenen Apps bleiben unangetastet
  local da paar o e; da=$(adb shell pm list packages "$P" </dev/null | tr -d '\r')
  for paar in com.android.launcher3:start com.android.dialer:telefon com.android.mms:nachrichten com.android.contacts:kontakte \
              com.android.deskclock:wecker com.android.simnote:notizen ch.punkt.mp02.calendar:kalender; do
    o=${paar%%:*}; e=${paar##*:}
    case "$da" in *"package:$P.$e"*) adb shell pm disable-user --user 0 "$o" </dev/null >/dev/null 2>&1 && tx "  ausgeblendet: $o" "  hidden: $o" ;;
      *) tx "  bleibt: $o (unser $e ist nicht installiert)" "  kept: $o (our $e is not installed)" ;; esac
  done
}

punkt_einschalten() {
  local o
  for o in $PUNKT_APPS com.qualcomm.qti.services.secureui $AUS_APPS; do adb shell pm enable "$o" </dev/null >/dev/null 2>&1; done
  adb shell setprop persist.log.tag "''" </dev/null >/dev/null 2>&1   # Protokoll wieder wie von Punkt
}

# Zugaenge vom Rechner (Schritt „Zugaenge eingeben“): Apple-ID und App-Passwort fuer den Kalender, optional eine eigene
# CalDAV-Adresse (nur https). Geht per Broadcast an den Empfaenger Zugang der Kalender-App, den nur die adb-Shell
# erreicht (Berechtigung DUMP). Die Werte stehen nur im Speicher: nichts wird auf dem Rechner oder dem Telefon in eine
# Datei geschrieben oder protokolliert. Der Befehl geht ueber die Standardeingabe an die Telefon-Shell (nicht als
# adb-Argument) und jeder Wert ist in einfache Anfuehrungszeichen gesetzt, damit kein Zeichen als Befehl wirkt.
sq() { printf "'%s'" "$(printf '%s' "$1" | sed "s/'/'\\\\''/g")"; }
zugang_senden() {
  local c
  c="am broadcast -n $P.kalender/ch.punkt.mp02.calendar.Zugang --es user $(sq "$1") --es pass $(sq "$2")"
  [ -n "${3:-}" ] && c="$c --es url $(sq "$3")"
  printf '%s\n' "$c" | adb shell sh 2>/dev/null | tr -d '\r' | grep -q 'result=1'
}

# Chat-Zugang vom Rechner (Stufe 2): schreibt Download/mp02_chat.txt aufs Telefon; die Chat-App uebernimmt die Datei beim
# naechsten Start in ihre privaten Einstellungen und loescht sie. Werte gehen ueber die Standardeingabe, nicht als Argument.
# chat_zugang_senden <url> <token> [cf_id] [cf_secret]
chat_zugang_senden() {
  case "$1" in https://*) ;; *) return 1 ;; esac
  [ -n "$2" ] || return 1
  { printf 'url=%s\ntoken=%s\n' "$1" "$2"; [ -n "${3:-}" ] && printf 'cf_id=%s\ncf_secret=%s\n' "$3" "${4:-}"; } \
    | adb shell 'mkdir -p /sdcard/Download && cat > /sdcard/Download/mp02_chat.txt' 2>/dev/null
  adb shell 'test -s /sdcard/Download/mp02_chat.txt && echo ok' </dev/null 2>/dev/null | tr -d '\r' | grep -q ok
}

# Andere Telefone: gibt es fuer eine kuckuck-App schon eine eigene App des Telefons? Gibt das Paket aus (oder nichts).
vorhandene_app() {
  local q
  case "$1" in
    hoeren)   q="-a android.intent.action.MAIN -c android.intent.category.APP_MUSIC" ;;
    kalender) q="-a android.intent.action.MAIN -c android.intent.category.APP_CALENDAR" ;;
    wecker)   q="-a android.intent.action.SET_ALARM" ;;
    wetter)   adb shell pm list packages </dev/null | tr -d '\r' | sed 's/^package://' | grep -i weather | grep -v '^de\.schlenstedt' | head -1; return ;;
    *) return ;;
  esac
  adb shell cmd package query-activities --brief $q </dev/null | tr -d '\r' | awk '/\//{print $1}' | cut -d/ -f1 | grep -v '^de\.schlenstedt' | head -1
}

# Netzsperre mancher Telefone (z. B. Qin): Android 11 kennt „restricted_networking_mode“, dann haben neue Apps kein Netz.
# Der alte Wert wird gemerkt (mp02_netz_vorher), deinstallieren.sh stellt ihn wieder her.
netzsperre_pruefen() {
  local v; v=$(adb shell settings get global restricted_networking_mode </dev/null | tr -d '\r')
  [ "$v" = 1 ] || return 0
  tx "  Dieses Telefon sperrt das Netz fuer neue Apps (restricted_networking_mode = 1)." \
     "  This phone blocks the network for new apps (restricted_networking_mode = 1)."
  tx "  Ohne Netz gehen Wetter, Karte, Kalender-Abgleich und Chat nicht." "  Without network, Weather, Map, calendar sync and Chat do not work."
  if frage "$(tx "Sperre aufheben? (rueckgaengig mit deinstallieren.sh)" "Lift the block? (undo with deinstallieren.sh)")"; then
    adb shell settings put global mp02_netz_vorher 1 </dev/null
    adb shell settings put global restricted_networking_mode 0 </dev/null && tx "  ok: aufgehoben" "  ok: lifted"
  fi
}

# Passt eine APK zum Prozessor des Telefons? APKs ohne eigene Bibliotheken passen immer.
apk_passt() {
  local libs abis a
  libs=$(unzip -Z1 "$1" 'lib/*' 2>/dev/null | cut -d/ -f2 | sort -u)
  [ -z "$libs" ] && return 0
  abis=$(adb shell getprop ro.product.cpu.abilist </dev/null | tr -d '\r' | tr ',' ' ')
  for a in $libs; do case " $abis " in *" $a "*) return 0 ;; esac; done
  APK_ABIS=$(echo $libs); TEL_ABIS=$abis; return 1
}

# Lesbarer Name einer App fuer die Dopplungsfrage: bekannte Pakete mit Namen, sonst der letzte Teil des Paketnamens.
# (Den echten Namen kennt nur die APK; ohne aapt auf dem Rechner bleibt es bei dieser Naeherung.)
app_name() {
  local n
  case "$1" in
    com.android.calendar|com.google.android.calendar|com.samsung.android.calendar) n=$(tx "Kalender" "Calendar") ;;
    com.android.deskclock|com.google.android.deskclock) n=$(tx "Uhr" "Clock") ;;
    com.android.music|com.google.android.music|com.google.android.apps.youtube.music) n=$(tx "Musik" "Music") ;;
    *weather*) n=$(tx "Wetter" "Weather") ;;
    *) n=$(echo "$1" | awk -F. '{print $NF}') ;;
  esac
  echo "$n ($1)"
}
