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
SKRIPT=zurueck.sh; trap abgebrochen INT   # Strg+C sagt, wie es weitergeht

titel "kuckuck · zurueck zu Punkts System" "kuckuck · Back to Punkt's system" \
      "Spielt deine Sicherung aus sicherung/ zurueck und loescht alle Daten." "Restores your backup from sicherung/ and erases all data."
sicherung_pruefen
[ -f lk2nd.img ] || stopp "$(tx "lk2nd.img fehlt im Ordner. Am Telefon wurde nichts veraendert." "lk2nd.img is missing from the folder. Nothing was changed on the phone.")" \
  "$(tx "Das kuckuck-Paket noch einmal vollstaendig entpacken." "Unpack the kuckuck package again completely.")" "$(nochmal)"
mke2fs_finden || stopp "$(tx "Das Werkzeug mke2fs fehlt auf diesem Rechner. Am Telefon wurde nichts veraendert." \
                           "The tool mke2fs is missing on this computer. Nothing was changed on the phone.")" \
  "Mac: brew install e2fsprogs · Linux: sudo apt install e2fsprogs" "$(nochmal)"

if im_bootloader; then
  ok "Telefon ist schon im Bootloader" "The phone is already in the bootloader"
else
  telefon_warten 20
  ist_mp02 || stopp "$(tx "Das angeschlossene Telefon ist kein MP02. Es wurde nichts veraendert." "The connected phone is not an MP02. Nothing was changed.")" \
    "$(tx "Nur das MP02 anstecken." "Plug in only the MP02.")" "$(nochmal)"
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
  fastboot_warten
fi
bootloader_vorbereiten
noch_einmal() {   # <was fehlschlug>: das System ist jetzt unvollstaendig, also gleich noch einmal
  stopp "$(tx "$1 fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen." "$1 failed. Do NOT restart the phone, leave the cable plugged in.")" \
    "$(tx "Nichts umstecken, am Telefon nichts druecken." "Do not replug anything, do not press anything on the phone.")" \
    "$(tx "Jetzt noch einmal starten: $(befehl zurueck.sh)" "Run this again now: $(befehl zurueck.sh)")" "$(melden)"
}
tx "  Ab jetzt nicht mehr abbrechen. boot, system und vendor zusammen dauern einige Minuten." \
   "  From here on, do not cancel. boot, system and vendor together take a few minutes."
trap '' INT     # mitten im Zurueckspielen kein Strg+C
for p in boot system vendor; do
  laeuft "$(tx "Spiele $p zurueck" "Restoring $p")" fastboot flash "$p" "$SICHERUNG/$p.img" \
    || { log_zeigen; noch_einmal "$(tx "Zurueckspielen von $p" "Restoring $p")"; }
  ok "$p zurueckgespielt ($(zeit "$LAUF_ZEIT"))" "$p restored ($(zeit "$LAUF_ZEIT"))"
done
laeuft "$(tx "Loesche userdata" "Erasing userdata")" fastboot erase userdata \
  || { log_zeigen; noch_einmal "$(tx "Loeschen von userdata" "Erasing userdata")"; }
ok "userdata geloescht" "userdata erased"
tx "  Lege cache neu an …" "  Recreating cache …"
cache_anlegen || noch_einmal "$(tx "Anlegen von cache" "Recreating cache")"
if [ "$VOLL" = 1 ]; then
  speicher_aufspielen
  if [ $? = 2 ]; then
    # Halb geschriebenes Dateisystem nicht stehen lassen: wieder leeren, dann legt Android es selbst an (1,6 GB).
    warn "Schreiben fehlgeschlagen. Loesche userdata erneut, es bleibt beim ueblichen Weg." "Writing failed. Erasing userdata again, keeping the usual way."
    laeuft "$(tx "Loesche userdata" "Erasing userdata")" fastboot erase userdata \
      || { log_zeigen; noch_einmal "$(tx "Loeschen von userdata" "Erasing userdata")"; }
  fi
fi
trap abgebrochen INT
fastboot reboot >/dev/null 2>&1
echo
ok "Fertig: Punkts System ist zurueck." "Done: Punkt's system is back."
erklaer "Der erste Start dauert bis zu 10 Minuten; der Bildschirm kann dabei eine Weile schwarz und beleuchtet sein. Nichts druecken." \
        "The first start takes up to 10 minutes; the screen may stay black but lit for a while. Do not press anything."
erklaer "Du bist fertig, sobald die Ersteinrichtung erscheint. Das Kabel darf dann ab." \
        "You are done as soon as the first-time setup appears. You can unplug the cable then."
erklaer "Steht das Telefon nach 15 Minuten noch beim ersten Punkt-Bild: $(befehl retten.sh)" \
        "If the phone is still on the first Punkt picture after 15 minutes: $(befehl retten.sh)"
echo
