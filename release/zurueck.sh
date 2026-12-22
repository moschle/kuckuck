#!/bin/bash
# kuckuck – Rueckweg zu Punkts System aus der eigenen Sicherung (MP02).
# Spielt system, vendor und boot aus sicherung/ zurueck, loescht in derselben Fastboot-Sitzung userdata und legt
# cache neu an. Nur system/vendor allein zurueckzuspielen kann eine Neustartschleife ausloesen: Die Daten von kuckuck
# passen dann nicht mehr zum System.
# Zwei Dinge, die am 22.12.2026 ein MP02 beim ersten Punkt-Bild haengen liessen (siehe retten.sh):
#   cache    nur zu loeschen reicht nicht. Android legt sie nicht selbst an, darum hier: neu als ext4 anlegen.
#   userdata nur loeschen, NIE vom Rechner formatieren (fastboot format / -w). Android legt sie selbst an und
#            verschluesselt sie; ein vom Rechner angelegtes Dateisystem laesst dafuer keinen Platz.
# Haengt das Telefon schon: retten.sh zeigt den Weg in den Bootloader und repariert, ohne zurueckzuspielen.
set -uo pipefail
cd "$(dirname "$0")"
[ -d tools ] && export PATH="$PWD/tools:$PATH"
. ./gemeinsam.sh
stopp() { echo "  ✕ $1"; exit 1; }
. ./sicher.sh

tx "kuckuck – zurueck zu Punkts System" "kuckuck – back to Punkt's system"
sicherung_pruefen
[ -f lk2nd.img ] || stopp "lk2nd.img fehlt / missing"
mke2fs_finden || stopp "$(tx "mke2fs fehlt (Mac: brew install e2fsprogs). Es wird gebraucht, um cache neu anzulegen. Nichts veraendert." \
                           "mke2fs missing (Mac: brew install e2fsprogs). It is needed to recreate cache. Nothing changed.")"

if [ -n "$(fastboot devices 2>/dev/null)" ]; then
  tx "  Telefon ist schon im Bootloader." "  Phone is already in the bootloader."
else
  tx "  Warte auf das Telefon (USB-Debugging an) …" "  Waiting for the phone (USB debugging on) …"
  adb wait-for-device </dev/null
  ist_mp02 || stopp "$(tx "Kein MP02 angeschlossen." "No MP02 connected.")"
  akku_pruefen; oem_pruefen_android
fi

echo
tx "  ACHTUNG: Danach ist das Telefon wie neu. Alle Daten darauf werden geloescht" \
   "  WARNING: Afterwards the phone is like new. All data on it is erased"
tx "  (Kontakte, Nachrichten, Fotos, Einstellungen, alle Apps). Das laesst sich nicht rueckgaengig machen." \
   "  (contacts, messages, photos, settings, all apps). This cannot be undone."
read -r -p "  $(tx "Zum Bestaetigen LOESCHEN tippen:" "Type ERASE to confirm:") " x
case "$x" in LOESCHEN|ERASE) ;; *) tx "  Abgebrochen, nichts veraendert." "  Cancelled, nothing changed."; exit 0 ;; esac

[ -n "$(fastboot devices 2>/dev/null)" ] || { adb reboot bootloader </dev/null; fastboot_warten; }
bootloader_vorbereiten
for p in boot system vendor; do
  tx "  Spiele $p zurueck …" "  Restoring $p …"
  fastboot flash "$p" "$SICHERUNG/$p.img" || stopp "$(tx "$p fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen, zurueck.sh erneut starten." \
                                                       "$p failed. Do NOT restart the phone, keep the cable in, run zurueck.sh again.")"
done
tx "  Loesche userdata und lege cache neu an …" "  Erasing userdata and recreating cache …"
fastboot erase userdata || stopp "$(tx "Loeschen fehlgeschlagen. Telefon NICHT neu starten, zurueck.sh erneut starten." "Erase failed. Do NOT restart the phone, run zurueck.sh again.")"
cache_anlegen || stopp "$(tx "cache nicht angelegt. Telefon NICHT neu starten, Kabel stecken lassen, zurueck.sh erneut starten." \
                            "cache not recreated. Do NOT restart the phone, keep the cable in, run zurueck.sh again.")"
fastboot reboot
tx "  Fertig. Der erste Start dauert bis zu 10 Minuten; der Bildschirm kann dabei eine Weile schwarz und beleuchtet sein." \
   "  Done. The first start takes up to 10 minutes; the screen may stay black but lit for a while."
tx "  Haengt das Telefon danach beim ersten Punkt-Bild: retten.sh starten." \
   "  If the phone then hangs on the first Punkt picture: run retten.sh."
