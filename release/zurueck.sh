#!/bin/bash
# kuckuck – Rueckweg zu Punkts System aus der eigenen Sicherung (MP02).
# Spielt system, vendor und boot aus sicherung/ zurueck, loescht in derselben Fastboot-Sitzung userdata und legt
# cache neu an. Nur system/vendor allein zurueckzuspielen kann eine Neustartschleife ausloesen: Die Daten von kuckuck
# passen dann nicht mehr zum System.
# Zwei Dinge, die am 22.12.2026 ein MP02 beim ersten Punkt-Bild haengen liessen (siehe retten.sh):
#   cache    nur zu loeschen reicht nicht. Android legt sie nicht selbst an, darum hier: neu als ext4 anlegen.
#   userdata nur loeschen, NIE vom Rechner formatieren (fastboot format / -w). Android legt sie selbst an und
#            verschluesselt sie; ein vom Rechner angelegtes Dateisystem laesst dafuer keinen Platz.
#            Ausnahme auf ausdrueckliche Wahl: das vom Telefon selbst gebaute Abbild aus speicher.sh (laesst den Platz frei).
# Haengt das Telefon schon: retten.sh zeigt den Weg in den Bootloader und repariert, ohne zurueckzuspielen.
set -uo pipefail
cd "$(dirname "$0")"
[ -d tools ] && export PATH="$PWD/tools:$PATH"
. ./gemeinsam.sh
. ./aussehen.sh
. ./sicher.sh

titel "kuckuck · zurueck zu Punkts System" "kuckuck · Back to Punkt's system" \
      "Spielt deine Sicherung aus sicherung/ zurueck und loescht alle Daten." "Restores your backup from sicherung/ and erases all data."
sicherung_pruefen
[ -f lk2nd.img ] || stopp "lk2nd.img fehlt / missing"
mke2fs_finden || stopp "$(tx "mke2fs fehlt (Mac: brew install e2fsprogs). Es wird gebraucht, um cache neu anzulegen. Nichts veraendert." \
                           "mke2fs missing (Mac: brew install e2fsprogs). It is needed to recreate cache. Nothing changed.")"

if im_bootloader; then
  ok "Telefon ist schon im Bootloader" "The phone is already in the bootloader"
else
  telefon_warten 20
  ist_mp02 || stopp "$(tx "Kein MP02 angeschlossen." "No MP02 connected.")"
  ok "MP02 verbunden" "MP02 connected"
  akku_pruefen; oem_pruefen_android
fi

kasten "$C_R" \
  "$(tx "ACHTUNG: Danach ist das Telefon wie neu. Alle Daten darauf werden geloescht" \
        "WARNING: Afterwards the phone is like new. All data on it is erased")" \
  "$(tx "(Kontakte, Nachrichten, Fotos, Einstellungen, alle Apps). Das laesst sich nicht rueckgaengig machen." \
        "(contacts, messages, photos, settings, all apps). This cannot be undone.")" \
  "$(tx "Waehrend des Zurueckspielens Kabel und Telefon nicht beruehren." "Do not touch the cable or the phone while restoring.")"
read -r -p "  $(tx "Zum Bestaetigen LOESCHEN tippen:" "Type ERASE to confirm:") " x
case "$x" in LOESCHEN|ERASE) ;; *) tx "  Abgebrochen, nichts veraendert." "  Cancelled, nothing changed."; exit 0 ;; esac

# Voller Datenspeicher: nur wenn das Abbild vorher eigens gebaut wurde UND hier ausdruecklich gewaehlt wird.
VOLL=0
if [ -s "$SICHERUNG/$SPEICHER_ABBILD" ] && speicher_finden; then
  echo
  tx "  In der Sicherung liegt $SPEICHER_ABBILD. Damit bekommt das Telefon den ganzen Datenspeicher (rund 13 GB)" \
     "  The backup contains $SPEICHER_ABBILD. With it the phone gets its whole data storage (about 13 GB)"
  tx "  statt der 1,6 GB, die Android 8.1 nach dem Loeschen selbst anlegt. Experimentell: auf einem MP02 gelungen," \
     "  instead of the 1.6 GB Android 8.1 creates itself after erasing. Experimental: worked on one MP02,"
  tx "  dieser Ablauf als Ganzes ist noch ungeprueft (ANLEITUNG-SYSTEM.md)." \
     "  this procedure as a whole is still unchecked (SYSTEM-GUIDE.md)."
  read -r -p "  $(tx "Vollen Speicher anlegen? Dann VOLL tippen, sonst Eingabe:" "Create full storage? Then type FULL, otherwise press return:") " x
  case "$x" in VOLL|FULL) VOLL=1 ;; esac
fi

if ! im_bootloader; then
  adb reboot bootloader </dev/null >/dev/null 2>&1
  warte_bis 60 "$(tx "Starte in den Bootloader" "Restarting into the bootloader")" im_bootloader \
    || stopp "$(tx "Bootloader nicht erreicht. Telefon startet normal weiter, nichts veraendert." "Bootloader not reached. The phone keeps starting normally, nothing changed.")"
  sleep 2
fi
bootloader_vorbereiten
trap '' INT     # mitten im Zurueckspielen kein Strg+C
for p in boot system vendor; do
  laeuft "$(tx "Spiele $p zurueck" "Restoring $p")" fastboot flash "$p" "$SICHERUNG/$p.img" \
    || { log_zeigen; stopp "$(tx "$p fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen, zurueck.sh erneut starten." \
                                 "$p failed. Do NOT restart the phone, keep the cable in, run zurueck.sh again.")"; }
  ok "$p zurueckgespielt ($(zeit "$LAUF_ZEIT"))" "$p restored ($(zeit "$LAUF_ZEIT"))"
done
laeuft "$(tx "Loesche userdata" "Erasing userdata")" fastboot erase userdata \
  || { log_zeigen; stopp "$(tx "Loeschen fehlgeschlagen. Telefon NICHT neu starten, zurueck.sh erneut starten." "Erase failed. Do NOT restart the phone, run zurueck.sh again.")"; }
ok "userdata geloescht" "userdata erased"
tx "  Lege cache neu an …" "  Recreating cache …"
cache_anlegen || stopp "$(tx "cache nicht angelegt. Telefon NICHT neu starten, Kabel stecken lassen, zurueck.sh erneut starten." \
                            "cache not recreated. Do NOT restart the phone, keep the cable in, run zurueck.sh again.")"
if [ "$VOLL" = 1 ]; then
  speicher_aufspielen
  if [ $? = 2 ]; then
    # Halb geschriebenes Dateisystem nicht stehen lassen: wieder leeren, dann legt Android es selbst an (1,6 GB).
    warn "Schreiben fehlgeschlagen. Loesche userdata erneut, es bleibt beim ueblichen Weg." "Writing failed. Erasing userdata again, keeping the usual way."
    laeuft "$(tx "Loesche userdata" "Erasing userdata")" fastboot erase userdata \
      || { log_zeigen; stopp "$(tx "Loeschen fehlgeschlagen. Telefon NICHT neu starten, zurueck.sh erneut starten." "Erase failed. Do NOT restart the phone, run zurueck.sh again.")"; }
  fi
fi
trap - INT
fastboot reboot >/dev/null 2>&1
echo
ok "Fertig: Punkts System ist zurueck." "Done: Punkt's system is back."
erklaer "Der erste Start dauert bis zu 10 Minuten; der Bildschirm kann dabei eine Weile schwarz und beleuchtet sein." \
        "The first start takes up to 10 minutes; the screen may stay black but lit for a while."
erklaer "Haengt das Telefon danach beim ersten Punkt-Bild: retten.sh starten." \
        "If the phone then hangs on the first Punkt picture: run retten.sh."
echo
