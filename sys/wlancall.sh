#!/bin/bash
# WLAN-Call (Telefonieren ueber WLAN) fuer das MP02: schreibt drei Zeilen in die build.prop im Systemabbild des EIGENEN Telefons.
# Aufruf: sys/wlancall.sh <system.img>            danach aufspielen (Assistent Schritt 4 oder sys/system_flash.sh)
#         sys/wlancall.sh <system.img> aus        nimmt die Zeilen wieder heraus
# Hintergrund: Modem und Netzbetreiberprofil des MP02 koennen Telefonie ueber WLAN, Punkt hat sie in Android abgeschaltet.
#   persist.data.iwlan.enable=true   Android oeffnet den Datenweg vom Modem ins WLAN (muss ab dem Start gelten)
#   persist.dbg.wfc_avail_ovr=1      Android gibt WLAN-Call frei
#   persist.dbg.volte_avail_ovr=1    dasselbe fuer VoLTE, ohne das meldet sich die Telefonie nicht an
# Diese Werte kann „adb shell“ auf Punkts Firmware nicht setzen, deshalb der Weg ueber das Abbild. Am Modem aendert sich nichts.
# Eingeschaltet wird am Telefon ueber Einstellungen (Assistent: wlancall_einschalten in gemeinsam.sh).
# Belegt: ein MP02 (1. Generation) mit deutscher Telekom, WLAN ab etwa -73 dBm. Andere Anbieter und Notrufe ueber WLAN: ungeprueft.
# NOCH UNGEPRUEFT: Der Start von einem so geaenderten Abbild. Auf dem belegten Geraet kamen die Werte ueber ein
# Startabbild im Arbeitsspeicher hinein, nicht ueber die build.prop. Haengt der Start: retten.sh, dann zurueck.sh.
# Rechte, Besitzer und SELinux-Etikett bleiben wie beim Original. Braucht debugfs (Mac: brew install e2fsprogs).
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/usr/local/opt/e2fsprogs/sbin:/opt/homebrew/bin:/usr/local/bin:/sbin:/usr/sbin:$PATH
IMG=${1:?Aufruf: wlancall.sh <system.img> [aus]}; AUS=${2:-}
command -v debugfs >/dev/null || { echo "debugfs fehlt (Mac: brew install e2fsprogs)"; exit 2; }
P=/build.prop; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
debugfs -R "dump $P $T/alt" "$IMG" >/dev/null 2>&1; [ -s "$T/alt" ] || { echo "$P nicht im Abbild"; exit 1; }
grep -q '^ro.product.device=MP02' "$T/alt" || grep -q 'MP02' "$T/alt" || { echo "Das ist kein Systemabbild eines MP02 – nichts geaendert"; exit 1; }
MODE=$(debugfs -R "stat $P" "$IMG" 2>/dev/null | sed -n 's/.*Mode:  *\([0-7]*\).*/\1/p' | head -1)
grep -vE '^(# kuckuck: WLAN-Call|persist\.data\.iwlan\.enable=|persist\.dbg\.wfc_avail_ovr=|persist\.dbg\.volte_avail_ovr=)' "$T/alt" > "$T/neu" || true
if [ "$AUS" != aus ]; then
  printf '%s\n' '# kuckuck: WLAN-Call' 'persist.data.iwlan.enable=true' 'persist.dbg.wfc_avail_ovr=1' 'persist.dbg.volte_avail_ovr=1' >> "$T/neu"
fi
cmp -s "$T/alt" "$T/neu" && { echo "OK nichts zu tun"; exit 0; }
printf 'u:object_r:system_file:s0\0' > "$T/sel.bin"
debugfs -w -f - "$IMG" >/dev/null 2>&1 <<E2
rm $P
write $T/neu $P
sif $P mode 010${MODE:-0600}
sif $P uid 0
sif $P gid 0
ea_set -f $T/sel.bin $P security.selinux
E2
debugfs -R "dump $P $T/probe" "$IMG" >/dev/null 2>&1; cmp -s "$T/neu" "$T/probe" || { echo "build.prop nicht wie erwartet – NICHT aufspielen"; exit 1; }
e2fsck -fn "$IMG" >/dev/null 2>&1 || { echo "Abbild beschaedigt – NICHT aufspielen"; exit 1; }
if [ "$AUS" = aus ]; then echo "OK WLAN-Call aus $IMG entfernt"; else echo "OK WLAN-Call in $IMG"; fi
