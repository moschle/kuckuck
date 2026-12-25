#!/bin/bash
# Entfernt BlackBerrys App BIDE aus dem Systemabbild des EIGENEN Telefons (MP02). Experimentell.
# Aufruf: sys/ohnebide.sh <system.img>     danach aufspielen (Assistent Schritt 4 oder sys/system_flash.sh <system.img>)
# Rueckgabe: 0 = entfernt oder schon weg, 1 = Fehler (NICHT aufspielen), 2 = debugfs fehlt (Mac: brew install e2fsprogs)
#
# Warum: BIDE nimmt bei jedem Einschalten einen Schnappschuss (~13 s). Trifft er den Start von KeyChain, haengt der
# Thread android.bg des system_server fuer immer, und mit ihm eine Wachsperre: das Telefon schlaeft nie (gemessen am
# 22.12.2026: CPU 100 % wach, 1,8 %/h mit dunklem Bildschirm; ohne die App 0,9 % wach). Siehe haenger_pruefen in
# release/gemeinsam.sh, das die Verklemmung bis zum naechsten Einschalten loest.
#
# BIDE hat drei Schichten. Nur die App kann weg (geprueft an EU.02.01.0091):
#   Kern   CONFIG_BBSECURE_BIDE=y (bide_thread, /dev/bide) steckt im boot.img – bleibt.
#   HAL    vendor.bbry.hardware.bide@1.0-service: zygote und libminijail melden jeden neuen Prozess dort an. Ohne ihn
#          startet Android nicht – bleibt.
#   App    /priv-app/BlackBerryBide/BlackBerryBide.apk (com.blackberry.bide): sammelt und signiert die Meldungen des
#          Kerns, erneuert ein Zertifikat bei BlackBerry, laedt Telemetrie hoch, loest den Schnappschuss aus. Nichts in
#          system oder vendor braucht sie. Nur diese Datei wird geloescht; der Ordner (lib/arm) bleibt, ohne APK ist er tot.
# Risiko: bisher an EINEM MP02 seit dem 22.12.2026 ohne Auffaelligkeit. Nie BIDE bei laufendem Android abschalten
# (pm disable): das warf ein MP02 in Qualcomms Absturzmodus (Ein-Taste ~15 s).
# Rueckweg: vor der ersten Aenderung liegt <system.img>.mitbide daneben – dasselbe Abbild mit BIDE, samt Entsperrung
# (die Sicherung sicherung/system.img brachte die Installationssperre zurueck). Aufspielen behaelt alle Daten.
set -uo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/usr/local/opt/e2fsprogs/sbin:/opt/homebrew/bin:/usr/local/bin:/sbin:/usr/sbin:$PATH
IMG=${1:-}; APK=/priv-app/BlackBerryBide/BlackBerryBide.apk; ALT="$IMG.mitbide"
[ -f "$IMG" ] || { echo "Abbild fehlt: ${IMG:-?}"; exit 1; }
if ! command -v debugfs >/dev/null || ! command -v e2fsck >/dev/null; then echo "debugfs fehlt (Mac: brew install e2fsprogs)"; exit 2; fi
# e2fsck ohne Schreiben; Androids eigene Abbilder melden immer „Padding at end of inode bitmap is not set“ – harmlos.
# LC_ALL=C: auf einem deutschen Mac fragt e2fsck sonst „Reparieren? nein“, und jeder Fehler ginge als sauber durch.
sauber() {
  local out rc; out=$(LC_ALL=C e2fsck -fn "$1" 2>&1); rc=$?
  [ $rc = 0 ] && return 0
  [ $rc = 4 ] && ! printf '%s\n' "$out" | grep -E "\? no$" | grep -v "Padding at end of inode bitmap is not set" | grep >/dev/null .
}
da() { debugfs -R "stat $2" "$1" 2>/dev/null | grep >/dev/null '^Inode:'; }
# Dateinamen eines Ordners im Abbild, sortiert
liste() { debugfs -R "ls -p $2" "$1" 2>/dev/null | awk -F/ 'NF > 5 && $6 != "." && $6 != ".." {print $6}' | sort; }

sauber "$IMG" || { echo "Abbild hat schon vorher Fehler – NICHT aufspielen"; exit 1; }
debugfs -R "stat /build.prop" "$IMG" 2>/dev/null | grep >/dev/null '^Inode:' || { echo "Kein Systemabbild (keine /build.prop)"; exit 1; }
if ! da "$IMG" "$APK"; then
  if [ -f "$ALT" ]; then echo "OK BIDE schon entfernt (Rueckweg: $ALT)"; else echo "OK BIDE nicht im Abbild"; fi
  exit 0
fi
# Eine Kopie von einem frueheren Lauf (andere Firmware, anderes Telefon) darf nicht als Rueckweg gelten
if [ -f "$ALT" ] && ! cmp -s "$IMG" "$ALT"; then
  mv "$ALT" "$ALT.$(date +%Y%m%d-%H%M%S)" || { echo "Alte Kopie $ALT liess sich nicht umbenennen – nichts geaendert"; exit 1; }
fi
[ -f "$ALT" ] || cp "$IMG" "$ALT" || { echo "Kopie $ALT liess sich nicht anlegen – nichts geaendert"; exit 1; }
da "$ALT" "$APK" || { echo "$ALT hat kein BIDE – nicht das Abbild von vorher; nichts geaendert"; exit 1; }
debugfs -w -R "rm $APK" "$IMG" >/dev/null 2>&1
# Nur diese eine Datei darf fehlen, sonst nichts anders sein
kaputt() { echo "$1 – NICHT aufspielen. Zurueck: cp \"$ALT\" \"$IMG\""; exit 1; }
da "$IMG" "$APK" && kaputt "APK noch im Abbild"
[ "$(liste "$ALT" /priv-app)" = "$(liste "$IMG" /priv-app)" ] || kaputt "Unerwartete Aenderung in /priv-app"
d=$(diff <(liste "$ALT" /priv-app/BlackBerryBide) <(liste "$IMG" /priv-app/BlackBerryBide) | grep '^[<>]' | tr '\n' ' ')
[ "$d" = "< BlackBerryBide.apk " ] || kaputt "Unerwartete Aenderung in /priv-app/BlackBerryBide: $d"
sauber "$IMG" || kaputt "Abbild beschaedigt"
echo "OK BIDE aus $IMG entfernt (Rueckweg mit BIDE: $ALT)"
