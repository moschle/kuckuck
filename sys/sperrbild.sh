#!/bin/bash
# Sperrbildschirm: behebt einen Fehler in Punkts SystemUI (com.android.keyguard.KeyguardStatusView).
#
# NOCH AUF KEINEM GERAET GELAUFEN. Nur das Bauen und Einsetzen ins Abbild ist geprueft.
#
# Fehler: tipsStatusUpdate() laeuft mit jedem Uhrtakt (ab Werk jede Sekunde) und meldet sich jedes Mal neu beim Akkuzaehler an, ohne sich vorher
# abzumelden. Die Liste der Empfaenger waechst, solange der Sperrbildschirm zu sehen ist, und jede Akkumeldung
# geht an alle: das kostet Speicher und Rechenzeit und macht das Telefon mit der Zeit traeger.
# Aenderung: eine Anweisung, removeCallback() vor addCallback(). Sonst bleibt alles gleich.
#
# Punkts Dateien liegen nicht im Repo: das Skript nimmt die SystemUI aus dem EIGENEN Abbild und aendert sie dort.
# Es flasht nichts. Vorher eine Sicherung des Abbilds behalten, danach wie sonst: sys/system_flash.sh
# Braucht: apktool, e2fsprogs (debugfs), java.   Aufruf: sperrbild.sh <abbild.img>
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:$PATH
IMG=${1:?Aufruf: sperrbild.sh <abbild.img>}
HIER=$(cd "$(dirname "$0")" && pwd)
[ -f "$IMG" ] || { echo "FEHLER: $IMG fehlt" >&2; exit 1; }
for w in apktool debugfs java python3; do command -v $w >/dev/null || { echo "FEHLER: $w fehlt" >&2; exit 1; }; done
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
P=
for p in /priv-app/SystemUI/SystemUI.apk /system/priv-app/SystemUI/SystemUI.apk; do
  debugfs -R "dump $p $W/s.apk" "$IMG" >/dev/null 2>&1 || true
  [ -s "$W/s.apk" ] && { P=$p; break; }
done
[ -n "$P" ] || { echo "FEHLER: keine SystemUI.apk im Abbild" >&2; exit 1; }
apktool d -q -r -f -o "$W/d" "$W/s.apk"
ERG=0; python3 - "$W/d" <<'PY' || ERG=$?
import glob, sys
f = glob.glob(sys.argv[1] + '/smali*/com/android/keyguard/KeyguardStatusView.smali')
if len(f) != 1: sys.exit('FEHLER: KeyguardStatusView nicht gefunden, andere Firmware?')
s = open(f[0]).read()
kopf = '.method public tipsStatusUpdate()V'
if s.count(kopf) != 1: sys.exit('FEHLER: tipsStatusUpdate() nicht gefunden, andere Firmware?')
i = s.index(kopf); j = s.index('.end method', i); m = s[i:j]
an = '    invoke-interface {v0, v1}, Lcom/android/systemui/statusbar/policy/BatteryController;->addCallback(Ljava/lang/Object;)V\n'
ab = an.replace('addCallback', 'removeCallback')
if ab in m: print('Schon geaendert, nichts zu tun.'); sys.exit(3)
if m.count(an) != 1: sys.exit('FEHLER: Anmeldung beim Akkuzaehler nicht gefunden, andere Firmware?')
open(f[0], 'w').write(s[:i] + m.replace(an, ab + '\n' + an) + s[j:])
PY
[ $ERG = 3 ] && exit 0; [ $ERG = 0 ] || exit $ERG
apktool b -q -o "$W/neu.apk" "$W/d"
unzip -q -o "$W/neu.apk" classes.dex -d "$W"
# dex-Version wie im Original (037), sonst lehnt Android Teile des Codes womoeglich ab
[ "$(unzip -p "$W/s.apk" classes.dex | head -c 7)" = "$(head -c 7 "$W/classes.dex")" ] || { echo "FEHLER: dex-Version weicht vom Original ab" >&2; exit 1; }
bash "$HIER/dexwechsel.sh" "$P" "$W/classes.dex" "$IMG"
echo "Fertig: $IMG ist geaendert, aber nicht geflasht. Der Stand ist noch auf keinem Geraet gelaufen."
