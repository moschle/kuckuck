#!/bin/bash
# kuckuck – Rettung fuer ein MP02, das beim ersten Punkt-Bild haengen bleibt oder immer wieder neu startet.
# Genau der Weg, der am 22.12.2026 ein MP02 wieder zum Starten brachte:
#   1 Telefon mit der Tastenkombination in den Bootloader bringen (kein laufendes Android noetig)
#   2 lk2nd starten und NUR LESEN: Anfang der boot-Partition und cache
#   3 cache neu anlegen, wenn dort kein Dateisystem ist (nur Zwischendaten, nichts Eigenes geht verloren)
#   4 auf Wunsch userdata loeschen (alle Daten weg), damit Android sie selbst neu anlegt und verschluesselt
# Was dieses Skript NICHT anfasst: boot, system, vendor, recovery, Bootloader. Zurueck zu Punkts System: zurueck.sh.
# Braucht keine Sicherung. Braucht einen entsperrten Bootloader, sonst laesst sich nichts schreiben.
set -uo pipefail
cd "$(dirname "$0")"
[ -d tools ] && export PATH="$PWD/tools:$PATH"
. ./gemeinsam.sh
. ./aussehen.sh
. ./sicher.sh
geloescht=; SKRIPT=retten.sh; trap abgebrochen INT   # Strg+C sagt, wie es weitergeht
command -v caffeinate >/dev/null && { caffeinate -dims -w $$ & }

titel "kuckuck · MP02 retten" "kuckuck · Rescue the MP02" \
      "Fuer ein MP02, das beim ersten Punkt-Bild stehen bleibt oder immer wieder neu startet." \
      "For an MP02 that stays on the first Punkt picture or keeps restarting."
tx "  Zuerst wird nur gelesen. Vor jedem Schreiben und Loeschen fragt das Skript." \
   "  At first it only reads. The script asks before it writes or erases anything."
[ -f lk2nd.img ] || stopp "$(tx "lk2nd.img fehlt im Ordner. Am Telefon wurde nichts veraendert." "lk2nd.img is missing from the folder. Nothing was changed on the phone.")" \
  "$(tx "Das kuckuck-Paket noch einmal vollstaendig entpacken." "Unpack the kuckuck package again completely.")" "$(nochmal)"
command -v fastboot >/dev/null || stopp "$(tx "Das Werkzeug fastboot fehlt auf diesem Rechner. Am Telefon wurde nichts veraendert." "The tool fastboot is missing on this computer. Nothing was changed on the phone.")" \
  "Mac: brew install android-platform-tools · Linux: sudo apt install fastboot" "$(nochmal)"
mke2fs_finden || stopp "$(tx "Das Werkzeug mke2fs fehlt auf diesem Rechner. Am Telefon wurde nichts veraendert." "The tool mke2fs is missing on this computer. Nothing was changed on the phone.")" \
  "Mac: brew install e2fsprogs · Linux: sudo apt install e2fsprogs" "$(nochmal)"

# --- 1 Bootloader ---
if [ -z "$(fastboot devices 2>/dev/null)" ]; then
  echo; fastboot_tasten; echo
  tx "  Klappt es nicht gleich, einfach wiederholen. Das Skript merkt es von selbst." \
     "  If it does not work at once, just repeat it. The script notices by itself."
  warte_bis 600 "$(tx "Warte auf das Telefon im Bootloader (bis 10 Minuten)" "Waiting for the phone in the bootloader (up to 10 minutes)")" im_bootloader \
    || stopp "$(tx "Kein Telefon im Bootloader gefunden. Es wurde nichts veraendert." "No phone found in the bootloader. Nothing was changed.")" \
         "$(tx "Ein Datenkabel nehmen (kein reines Ladekabel) und direkt am Rechner einstecken." "Use a data cable (not a charge-only one), straight into the computer.")" \
         "$(tx "Ist der Akku leer: erst am Netzteil laden." "If the battery is empty: charge it from a wall charger first.")" "$(nochmal)"
  sleep 2
fi
bootloader_da
bootloader_vorbereiten

# --- 2 Nur lesen ---
T="${TMPDIR:-/tmp}/kuckuck-retten.$$"; mkdir -p "$T"; trap 'rm -rf "$T"; rm -f "$LAUF_LOG"' EXIT   # LAUF_LOG gehoert aussehen.sh
tx "  Lese den Zustand aus, schreibt nichts. Das kann eine Minute ohne Meldung dauern …" \
   "  Reading the state, writes nothing. This can take a minute without any message …"
# lk2nd zeigt die ersten 512 KiB von boot als eigene Partition „lk2nd“; dort steht der Kopf des Boot-Abbilds.
boot_ok=unbekannt
if fastboot fetch lk2nd "$T/boot-anfang.img" >/dev/null 2>&1; then
  if [ "$(dd if="$T/boot-anfang.img" bs=1 count=8 2>/dev/null)" = "ANDROID!" ]; then boot_ok=ja; else boot_ok=nein; fi
fi
cache_ok=unbekannt
if fastboot fetch cache "$T/cache.img" >/dev/null 2>&1; then
  if ist_ext4 "$T/cache.img"; then cache_ok=ja; else cache_ok=nein; fi
fi
rm -f "$T/cache.img"
case "$boot_ok" in
  ja)   tx "  ok: boot beginnt mit einem gueltigen Boot-Abbild" "  ok: boot starts with a valid boot image" ;;
  nein) tx "  ! boot beginnt NICHT mit einem Boot-Abbild. Das repariert dieses Skript nicht." \
           "  ! boot does NOT start with a boot image. This script does not repair that."
        tx "    Wurde boot.img ohne lk2nd geflasht? Die Sicherung ueber lk2nd ist 512 KiB kuerzer als die Partition und" \
           "    Was boot.img flashed without lk2nd? The backup made via lk2nd is 512 KiB shorter than the partition and"
        tx "    gehoert nur ueber lk2nd zurueck (zurueck.sh macht das). Der Anfang fehlt dann weiter: bitte melden." \
           "    must only be restored via lk2nd (zurueck.sh does that). The start is then still missing: please report." ;;
  *)    tx "  ? Anfang von boot nicht lesbar" "  ? could not read the start of boot" ;;
esac
case "$cache_ok" in
  ja)   tx "  ok: cache hat ein Dateisystem" "  ok: cache has a file system" ;;
  nein) tx "  ! cache hat KEIN Dateisystem. Android legt es nicht selbst an und bleibt deshalb beim ersten Bild stehen." \
           "  ! cache has NO file system. Android does not create it itself and therefore stays on the first picture." ;;
  *)    tx "  ? cache nicht lesbar" "  ? could not read cache" ;;
esac

# --- 3 cache ---
geaendert=
if [ "$cache_ok" != ja ]; then
  echo
  tx "  In cache liegen nur Zwischendaten. Neu anlegen loescht nichts Eigenes." \
     "  cache only holds temporary data. Recreating it erases nothing of yours."
  if frage "$(tx "cache jetzt neu anlegen?" "Recreate cache now?")"; then
    MITTENDRIN=retten.sh
    cache_anlegen || stopp "$(tx "cache liess sich nicht anlegen. Telefon NICHT neu starten, Kabel stecken lassen." \
                                "Could not recreate cache. Do NOT restart the phone, leave the cable plugged in.")" "$(nochmal)" "$(melden)"
    MITTENDRIN=
    geaendert=1
  fi
fi

# --- 4 userdata ---
echo
tx "  Daten loeschen ist nur noetig, wenn das Telefon trotz heiler cache weiter haengt, wenn system oder vendor" \
   "  Erasing the data is only needed if the phone still hangs with a sound cache, if system or vendor were"
tx "  zurueckgespielt wurden und die alten Daten geblieben sind, oder wenn userdata vom Rechner formatiert wurde" \
   "  restored while the old data stayed, or if userdata was formatted from the computer"
tx "  (fastboot format, fastboot -w). Android legt die Partition danach selbst neu an und verschluesselt sie." \
   "  (fastboot format, fastboot -w). Android then recreates and encrypts the partition itself."
tx "  ACHTUNG: Das loescht ALLE Daten auf dem Telefon (Kontakte, Nachrichten, Fotos, Einstellungen, Apps)" \
   "  WARNING: this erases ALL data on the phone (contacts, messages, photos, settings, apps)"
tx "  und laesst sich nicht rueckgaengig machen. Ohne Eingabe bleibt alles, wie es ist." \
   "  and cannot be undone. Without the word below, everything stays as it is."
read -r -p "  $(tx "Zum Loeschen LOESCHEN tippen, sonst nur Enter:" "Type ERASE to erase, otherwise just press Enter:") " x
case "$x" in
  LOESCHEN|ERASE)
    MITTENDRIN=retten.sh
    tx "  Loesche die Daten. Kabel nicht beruehren …" "  Erasing the data. Do not touch the cable …"
    # Nur loeschen, nicht formatieren: ein vom Rechner angelegtes f2fs laesst keinen Platz fuer die Verschluesselung.
    case "$(fastboot erase userdata 2>&1)" in *OKAY*) true ;; *) false ;; esac || stopp "$(tx "Loeschen fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen." \
                                                              "Erase failed. Do NOT restart the phone, leave the cable plugged in.")" "$(nochmal)" "$(melden)"
    MITTENDRIN=
    tx "  ok: userdata geloescht" "  ok: userdata erased"; geaendert=1; geloescht=1 ;;
  *) tx "  Daten bleiben." "  Data kept." ;;
esac

# --- Neustart ---
echo
[ -n "$geaendert" ] || tx "  Nichts veraendert." "  Nothing changed."
fastboot reboot >/dev/null 2>&1
tx "  Das Telefon startet neu. Der erste Start dauert bis zu 10 Minuten; der Bildschirm kann eine Weile" \
   "  The phone is restarting. The first start takes up to 10 minutes; the screen may stay black but lit"
tx "  schwarz und beleuchtet sein. Bitte nichts druecken." \
   "  for a while. Please do not press anything."
tx "  Geschafft ist es, wenn Android oder die Ersteinrichtung erscheint. Dieses Fenster wird dafuer nicht mehr gebraucht." \
   "  It has worked when Android or the first-time setup appears. This window is no longer needed for that."
tx "  Haengt es nach 15 Minuten immer noch, ist das der naechste Schritt:" \
   "  If it still hangs after 15 minutes, this is the next step:"
if [ -z "$geloescht" ]; then echo "    $(befehl retten.sh)"; tx "  und dort die Daten loeschen." "  and erase the data there."
else echo "    $(befehl zurueck.sh)"; tx "  Das spielt deine Sicherung zurueck. Telefon vorher mit den Tasten in den Bootloader bringen." \
                                         "  It restores your backup. Bring the phone into the bootloader with the keys first."; fi
