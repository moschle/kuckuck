#!/bin/bash
# Auflegen fuehrt zuverlaessig zum Startbildschirm: behebt einen Fehler in Punkts services.jar (PhoneWindowManager.goHome).
#
# NOCH AUF KEINEM GERAET GELAUFEN. Geprueft: Bauen, Einsetzen ins Abbild und die Wirkung in einem Nachbau im Emulator.
#
# Fehler: goHome() startet den Startbildschirm und beendet danach alle zuletzt benutzten Anwendungen. Ausgenommen sind nur
# Punkts eigener Start und der alte Wecker. Ist ein anderer Start (kuckuck) schon vorn, beendet es ihn gleich mit.
# Aenderung: ein Byte. getRecentTasks(100, 0, ...) wird zu getRecentTasks(100, -8, ...); darin steckt
# RECENT_IGNORE_HOME_STACK_TASKS (8), der Startbildschirm steht also nicht mehr in der Liste. Die anderen Anwendungen
# beendet Punkt weiter wie bisher, und im Gespraech legt Auflegen weiter auf (das geschieht vorher, an anderer Stelle).
#
# Punkts Dateien liegen nicht im Repo: das Skript nimmt services.jar aus dem EIGENEN Abbild und aendert sie dort.
# Voraussetzung: die Installationssperre ist im Abbild schon behoben (services.jar enthaelt classes.dex, kein services.odex).
# Es flasht nichts. Vorher eine Sicherung des Abbilds behalten, danach wie sonst: sys/system_flash.sh
# Braucht: e2fsprogs (debugfs, e2fsck), python3.   Aufruf: auflegen.sh <abbild.img>
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:$PATH
IMG=${1:?Aufruf: auflegen.sh <abbild.img>}
[ -f "$IMG" ] || { echo "FEHLER: $IMG fehlt" >&2; exit 1; }
for w in debugfs e2fsck python3; do command -v $w >/dev/null || { echo "FEHLER: $w fehlt" >&2; exit 1; }; done
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
P=
for p in /framework/services.jar /system/framework/services.jar; do
  debugfs -R "dump $p $W/alt.jar" "$IMG" >/dev/null 2>&1 || true
  [ -s "$W/alt.jar" ] && { P=$p; break; }
done
[ -n "$P" ] || { echo "FEHLER: keine services.jar im Abbild" >&2; exit 1; }
if debugfs -R "ls -l ${P%/*}/oat/arm" "$IMG" 2>/dev/null | grep -q 'services\.'; then
  echo "FEHLER: services.odex/vdex liegen noch im Abbild; zuerst die Installationssperre beheben (entsperren.sh)" >&2; exit 1
fi
ERG=0; python3 -I - "$W/alt.jar" "$W/neu.jar" <<'PY' || ERG=$?
import hashlib, sys, zipfile, zlib
KOPF = bytes.fromhex('13056400'); REST = bytes.fromhex('7240b1015206')   # const/16 v5,100 ... getRecentTasks(v5, v6, v2)
z = zipfile.ZipFile(sys.argv[1])
if 'classes.dex' not in z.namelist(): sys.exit('FEHLER: services.jar ohne classes.dex')
d = bytearray(z.read('classes.dex'))
if d[:8] != b'dex\n037\0': sys.exit('FEHLER: andere dex-Version als erwartet')
if d.count(KOPF + b'\x12\x86' + REST) == 1: print('Schon geaendert, nichts zu tun.'); sys.exit(3)
if d.count(KOPF + b'\x12\x06' + REST) != 1: sys.exit('FEHLER: Stelle in goHome() nicht eindeutig gefunden, andere Firmware?')
i = d.index(KOPF + b'\x12\x06' + REST) + 5
d[i] = 0x86   # const/4 v6, 0 -> const/4 v6, -8
d[12:32] = hashlib.sha1(d[32:]).digest()
d[8:12] = (zlib.adler32(d[12:]) & 0xffffffff).to_bytes(4, 'little')
with zipfile.ZipFile(sys.argv[2], 'w', zipfile.ZIP_DEFLATED) as n:
    for e in z.infolist(): n.writestr(e, bytes(d) if e.filename == 'classes.dex' else z.read(e.filename), zipfile.ZIP_DEFLATED)
print('geaendert an Stelle 0x%x' % i)
PY
[ $ERG = 3 ] && exit 0; [ $ERG = 0 ] || exit $ERG
printf 'u:object_r:system_file:s0\0' > "$W/sel.bin"
cat > "$W/cmd" <<EOF
rm $P
write $W/neu.jar $P
sif $P mode 0100644
sif $P uid 0
sif $P gid 0
ea_set -f $W/sel.bin $P security.selinux
EOF
debugfs -w -f "$W/cmd" "$IMG" >"$W/log" 2>&1 || true
# Pruefen statt hoffen: zuruecklesen, Dateisystem pruefen
debugfs -R "dump $P $W/zurueck.jar" "$IMG" >/dev/null 2>&1 || true
cmp -s "$W/neu.jar" "$W/zurueck.jar" || { echo "FEHLER: services.jar im Abbild stimmt nicht, Abbild NICHT flashen" >&2; cat "$W/log" >&2; exit 1; }
debugfs -R "ea_list $P" "$IMG" 2>/dev/null | grep -q 'system_file' || { echo "FEHLER: SELinux-Etikett fehlt, Abbild NICHT flashen" >&2; exit 1; }
e2fsck -fn "$IMG" >"$W/log" 2>&1 || { echo "FEHLER: Dateisystem fehlerhaft, Abbild NICHT flashen" >&2; cat "$W/log" >&2; exit 1; }
echo "Fertig: $IMG ist geaendert, aber nicht geflasht. Der Stand ist noch auf keinem Geraet gelaufen."
