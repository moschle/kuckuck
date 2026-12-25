#!/bin/bash
# SIM-Karte im Betrieb herausnehmen: behebt einen Fehler in Punkts SystemUI (com.android.keyguard.KeyguardUpdateMonitor).
#
# NOCH AUF KEINEM GERAET GELAUFEN. Nur das Bauen und Einsetzen ins Abbild ist geprueft.
#
# Fehler: Wird die Karte entnommen, meldet Android "ABSENT" ohne gueltige Teilnehmernummer. handleSimStateChange() verwirft
# solche Meldungen. Der Sperrbildschirm haelt die alte Karte weiter fuer gesperrt und fragt nach ihrer PIN, obwohl keine Karte da ist.
# Aenderung (wie spaeter in Android selbst): Bei ABSENT gelten alle Karten dieses Fachs als entnommen, und die Meldung geht weiter.
# Andere Meldungen ohne gueltige Nummer werden wie bisher verworfen.
#
# Punkts Dateien liegen nicht im Repo: das Skript nimmt die SystemUI aus dem EIGENEN Abbild und aendert sie dort.
# Es flasht nichts. Vorher eine Sicherung des Abbilds behalten, danach wie sonst: sys/system_flash.sh
# Braucht: apktool, e2fsprogs (debugfs), java.   Aufruf: simkarte.sh <abbild.img>
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:$PATH
IMG=${1:?Aufruf: simkarte.sh <abbild.img>}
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
f = glob.glob(sys.argv[1] + '/smali*/com/android/keyguard/KeyguardUpdateMonitor.smali')
if len(f) != 1: sys.exit('FEHLER: KeyguardUpdateMonitor nicht gefunden, andere Firmware?')
s = open(f[0]).read()
ST = 'Lcom/android/internal/telephony/IccCardConstants$State;'
KM = 'Lcom/android/keyguard/KeyguardUpdateMonitor;'; SD = 'Lcom/android/keyguard/KeyguardUpdateMonitor$SimData;'
kopf = '.method private handleSimStateChange(II' + ST + ')V\n    .locals 5\n'
if s.count(kopf) != 1: sys.exit('FEHLER: handleSimStateChange() nicht gefunden, andere Firmware?')
i = s.index(kopf); j = s.index('.end method', i); m = s[i:j]
if ST + '->ABSENT:' in m: print('Schon geaendert, nichts zu tun.'); sys.exit(3)
alt = '    if-nez v0, :cond_0\n'
if m.count(alt) != 1 or m.count('    :cond_0\n') != 1: sys.exit('FEHLER: Pruefung der Teilnehmernummer nicht gefunden, andere Firmware?')
# Register: v1 = 1 und v2 = 0 braucht die Methode danach noch, frei sind v0, v3 und v4
neu = alt + f"""
    sget-object v0, {ST}->ABSENT:{ST}

    if-eq p3, v0, :karte_weg
"""
weg = f"""    :karte_weg
    iget-object v0, p0, {KM}->mSimDatas:Ljava/util/HashMap;

    invoke-static {{p1}}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v3

    invoke-virtual {{v0, v3}}, Ljava/util/HashMap;->remove(Ljava/lang/Object;)Ljava/lang/Object;

    invoke-virtual {{v0}}, Ljava/util/HashMap;->values()Ljava/util/Collection;

    move-result-object v0

    invoke-interface {{v0}}, Ljava/util/Collection;->iterator()Ljava/util/Iterator;

    move-result-object v0

    :karte_naechste
    invoke-interface {{v0}}, Ljava/util/Iterator;->hasNext()Z

    move-result v3

    if-eqz v3, :cond_0

    invoke-interface {{v0}}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v3

    check-cast v3, {SD}

    iget v4, v3, {SD}->slotId:I

    if-ne v4, p2, :karte_naechste

    iput-object p3, v3, {SD}->simState:{ST}

    goto :karte_naechste

"""
m = m.replace(alt, neu)
# hinter das return-void der verworfenen Meldungen, vor :cond_0
k = m.index('    return-void\n', m.index('invalid subId')) + len('    return-void\n')
m = m[:k] + '\n' + weg + m[k:]
open(f[0], 'w').write(s[:i] + m + s[j:])
PY
[ $ERG = 3 ] && exit 0; [ $ERG = 0 ] || exit $ERG
apktool b -q -o "$W/neu.apk" "$W/d"
unzip -q -o "$W/neu.apk" classes.dex -d "$W"
# dex-Version wie im Original (037), sonst lehnt Android Teile des Codes womoeglich ab
[ "$(unzip -p "$W/s.apk" classes.dex | head -c 7)" = "$(head -c 7 "$W/classes.dex")" ] || { echo "FEHLER: dex-Version weicht vom Original ab" >&2; exit 1; }
bash "$HIER/dexwechsel.sh" "$P" "$W/classes.dex" "$IMG"
echo "Fertig: $IMG ist geaendert, aber nicht geflasht. Der Stand ist noch auf keinem Geraet gelaufen."
