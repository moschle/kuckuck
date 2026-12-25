#!/bin/bash
# Setzt das Startbild von kuckuck (Eule, Schriftzug, Ruf ab dem ersten Bild) in das Systemabbild des EIGENEN Telefons.
# Aufruf: sys/startbild.sh <system.img> [bootanimation.zip]   danach: sys/system_flash.sh <system.img>
# Ton: Punkts Klingelton "Koko" (der Kuckucksruf), der im Abbild ohnehin liegt - er wird dort herausgelesen und
# verlaesst das eigene Telefon nicht. Dafuer braucht es ffmpeg (Mac: brew install ffmpeg); fehlt es, bleibt das Startbild stumm.
# Bilder: eigene Arbeit (extern/boot/kuckuck.py, gebaut mit sys/startbild_bauen.sh), liegen fertig bei.
# Rechte, Besitzer und SELinux-Etikett bleiben wie beim Original. Braucht debugfs (Mac: brew install e2fsprogs).
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/usr/local/opt/e2fsprogs/sbin:/opt/homebrew/bin:/usr/local/bin:/sbin:/usr/sbin:$PATH
IMG=$1; S=$(cd "$(dirname "$0")" && pwd); ZIP=${2:-}
[ -n "$ZIP" ] || for z in "$S/bootanimation.zip" "$S/../extern/boot/bootanimation.zip"; do [ -f "$z" ] && ZIP=$z && break; done || true
[ -f "$ZIP" ] || { echo "bootanimation.zip fehlt"; exit 1; }
command -v debugfs >/dev/null || { echo "debugfs fehlt (Mac: brew install e2fsprogs)"; exit 2; }
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; cp "$ZIP" "$T/b.zip"; ZIP="$T/b.zip"; TON="stumm - ffmpeg fehlt (Mac: brew install ffmpeg)"
if command -v ffmpeg >/dev/null; then
  TON="stumm - Koko nicht im Abbild gefunden"
  debugfs -R "dump /media/audio/ringtones/Koko.ogg $T/koko.ogg" "$IMG" >/dev/null 2>&1 || true
  mkdir -p "$T/part0"
  if [ -s "$T/koko.ogg" ] && ffmpeg -loglevel error -y -i "$T/koko.ogg" -t 2.6 -ac 1 -ar 44100 -c:a pcm_s16le -map_metadata -1 -fflags +bitexact -flags:a +bitexact "$T/part0/audio.wav" \
     && (cd "$T" && zip -0 -q -X b.zip part0/audio.wav); then TON="Koko vom Telefon"; fi
fi
[ "$(unzip -Z1 "$ZIP" | sed -n 1p)" = desc.txt ] || { echo "desc.txt steht nicht am Anfang"; exit 1; }
P=/media/bootanimation.zip
debugfs -R "stat $P" "$IMG" >/dev/null 2>&1 || { echo "$P nicht im Abbild"; exit 1; }
debugfs -w -R "rm $P" "$IMG" >/dev/null 2>&1
debugfs -w -R "write $ZIP $P" "$IMG" >/dev/null 2>&1
printf 'u:object_r:system_file:s0\0' > "$T/sel.bin"
debugfs -w -f - "$IMG" >/dev/null 2>&1 <<E
sif $P mode 0100644
sif $P uid 0
sif $P gid 0
ea_set -f $T/sel.bin $P security.selinux
E
# Pruefen statt hoffen: zuruecklesen (debugfs meldet ein misslungenes Schreiben nicht ueber den Rueckgabewert)
debugfs -R "dump $P $T/probe.zip" "$IMG" >/dev/null 2>&1 || true
cmp -s "$ZIP" "$T/probe.zip" || { echo "Startbild im Abbild stimmt nicht – NICHT aufspielen"; exit 1; }
debugfs -R "ea_list $P" "$IMG" 2>/dev/null | grep 'system_file' >/dev/null || { echo "SELinux-Etikett fehlt – NICHT aufspielen"; exit 1; }
e2fsck -fn "$IMG" >/dev/null 2>&1 || { echo "Abbild beschaedigt – NICHT aufspielen"; exit 1; }
echo "OK Startbild in $IMG (Ton: $TON)"
