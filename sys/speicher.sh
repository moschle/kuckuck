#!/bin/bash
# Voller Datenspeicher fuer das MP02.
#
# Android 8.1 legt /data nach `fastboot erase userdata` nur mit einem Achtel der Partition an
# (init uebergibt make_f2fs die Groesse in 4096er-Bloecken, make_f2fs liest sie als 512er-Sektoren):
# 1,6 GiB statt 13 GiB. Dieses Skript baut stattdessen ein leeres Dateisystem in voller Groesse,
# und zwar mit dem make_f2fs des Telefons selbst, also demselben Werkzeug mit denselben Optionen.
#
#   speicher.sh bauen <system.img> <ziel.simg>   Android laeuft, USB-Debugging an. Schreibt nur eine
#                                                Temporaerdatei nach /data/local/tmp und loescht sie wieder.
#   speicher.sh packen <roh.simg> <ziel.simg> [Partitionsgroesse in Bytes]
#                                                rechnet nur am Rechner (wird von „bauen“ aufgerufen)
#   speicher.sh pruefen <ziel.simg> <Partitionsgroesse in Bytes>
#                                                passt das Abbild in die Partition? (0 = ja)
#
# Aufgespielt wird das Ergebnis im Bootloader mit `fastboot erase userdata` und
# `fastboot flash userdata <ziel.simg>`. Das macht nicht dieses Skript.
# <system.img> ist die eigene Sicherung des Telefons; daraus stammt make_f2fs. Es wird nichts mitgeliefert.
set -u
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/usr/local/opt/e2fsprogs/sbin:/sbin:/usr/sbin:$PATH
BS=4096
AUFR=""   # Temporaerdateien und -ordner; werden bei jedem Ende entfernt, auch nach stopp
trap '[ -n "$AUFR" ] && rm -rf $AUFR' EXIT
stopp() { echo "  ✕ $1" >&2; exit 1; }

# vorzeichenlose 32-Bit-Zahl (little endian) an Byte $2 der Datei $1
u32() { od -An -tu4 -j "$2" -N 4 "$1" 2>/dev/null | tr -d ' \n'; }
u16() { od -An -tu2 -j "$2" -N 2 "$1" 2>/dev/null | tr -d ' \n'; }
# 32-Bit-Zahl little endian ausgeben
le32() { local v=$1; printf "$(printf '\\%03o\\%03o\\%03o\\%03o' $((v&255)) $((v>>8&255)) $((v>>16&255)) $((v>>24&255)))"; }
le16() { local v=$1; printf "$(printf '\\%03o\\%03o' $((v&255)) $((v>>8&255)))"; }

# Sparse-Abbild $1 lesen: setzt SP_BLK (Blockgroesse), SP_TB (Bloecke gesamt) und gibt je Rohstueck
# „Zielblock Anzahl Dateiversatz“ aus.
sparse_lesen() {
  local f=$1 kopf stueck anzahl i pos=0 off typ n
  [ "$(od -An -tx1 -N 4 "$f" | tr -d ' \n')" = 3aff26ed ] || stopp "$f ist kein Sparse-Abbild."
  kopf=$(u16 "$f" 8); stueck=$(u16 "$f" 10); SP_BLK=$(u32 "$f" 12); SP_TB=$(u32 "$f" 16); anzahl=$(u32 "$f" 20)
  off=$kopf
  for ((i=0; i<anzahl; i++)); do
    typ=$(u16 "$f" "$off"); n=$(u32 "$f" $((off+4)))
    case $typ in
      51905) echo "$pos $n $((off+stueck))"; off=$((off+stueck+n*SP_BLK)); pos=$((pos+n)) ;;   # 0xCAC1 Rohdaten
      51906) [ "$(u32 "$f" $((off+stueck)))" = 0 ] || stopp "Unerwartetes Fuellmuster im Abbild."
             off=$((off+stueck+4)); pos=$((pos+n)) ;;                                          # 0xCAC2 Fuellung
      51907) off=$((off+stueck)); pos=$((pos+n)) ;;                                            # 0xCAC3 Luecke
      51908) off=$((off+stueck+4)) ;;                                                          # 0xCAC4 Pruefsumme
      *) stopp "Unbekanntes Stueck im Sparse-Abbild ($typ)." ;;
    esac
  done
}

# make_f2fs schreibt im Sparse-Modus nur wenige Bloecke und laesst die Verwaltungsbereiche als Luecke.
# Eine Luecke wird beim Aufspielen nicht geschrieben; dort koennten Reste eines alten Dateisystems stehen.
# Darum: alles vom Anfang bis acht Segmente hinter den Beginn des Datenbereichs ausdruecklich schreiben
# (Nullen, wo make_f2fs nichts geschrieben hat) und, wenn Platz ist, die letzten vier Bloecke nullen.
packen() {
  local ein=$1 aus=$2 teil=${3:-0} t main ende z n off ende_bl tb chunks
  [ -s "$ein" ] || stopp "$ein fehlt."
  t=$(mktemp "${TMPDIR:-/tmp}/speicher.XXXXXX") || stopp "Keine Temporaerdatei."
  AUFR="$AUFR $t $t.liste"
  SP_BLK=0; SP_TB=0
  sparse_lesen "$ein" > "$t.liste" || { rm -f "$t" "$t.liste"; exit 1; }
  # sparse_lesen lief in einer Subshell: Kopf noch einmal hier lesen
  SP_BLK=$(u32 "$ein" 12); SP_TB=$(u32 "$ein" 16)
  [ "$SP_BLK" = "$BS" ] || { rm -f "$t" "$t.liste"; stopp "Blockgroesse $SP_BLK statt $BS."; }
  # Block 0 holen und den Superblock lesen (liegt bei Byte 1024)
  read -r z n off < "$t.liste"
  [ "$z" = 0 ] || { rm -f "$t" "$t.liste"; stopp "Abbild beginnt nicht mit Block 0."; }
  dd if="$ein" of="$t" bs=1 skip="$off" count=$BS 2>/dev/null
  [ "$(od -An -tx1 -j 1024 -N 4 "$t" | tr -d ' \n')" = 1020f5f2 ] || { rm -f "$t" "$t.liste"; stopp "Kein f2fs-Dateisystem im Abbild."; }
  [ "$(u32 "$t" $((1024+2180)))" = 1 ] || { rm -f "$t" "$t.liste"; stopp "Dateisystem hat unerwartete Merkmale (erwartet nur „encrypt“)."; }
  [ "$(u32 "$t" $((1024+36)))" = "$SP_TB" ] || { rm -f "$t" "$t.liste"; stopp "Blockzahl im Superblock passt nicht zum Abbild."; }
  main=$(u32 "$t" $((1024+92))); ende_bl=$((main+8*512))
  [ "$ende_bl" -lt "$SP_TB" ] || { rm -f "$t" "$t.liste"; stopp "Dateisystem zu klein."; }
  # Anfangsbereich als Nullen anlegen, dann die Rohstuecke hineinlegen
  dd if=/dev/zero of="$t" bs=$BS count="$ende_bl" 2>/dev/null
  while read -r z n off; do
    [ $((z+n)) -le "$ende_bl" ] || { rm -f "$t" "$t.liste"; stopp "make_f2fs hat ausserhalb des erwarteten Bereichs geschrieben (Block $z)."; }
    dd if="$ein" bs=1 skip="$off" count=$((n*BS)) 2>/dev/null | dd of="$t" bs=$BS seek="$z" conv=notrunc 2>/dev/null
  done < "$t.liste"
  ende=0; tb=$SP_TB; chunks=2
  if [ "$teil" -gt 0 ] && [ $(((SP_TB+4)*BS)) -le "$teil" ]; then ende=1; tb=$((SP_TB+4)); chunks=3; fi
  {
    le32 $((0xed26ff3a)); le16 1; le16 0; le16 28; le16 12; le32 $BS; le32 $tb; le32 $chunks; le32 0
    le16 $((0xCAC1)); le16 0; le32 "$ende_bl"; le32 $((12+ende_bl*BS)); cat "$t"
    le16 $((0xCAC3)); le16 0; le32 $((SP_TB-ende_bl)); le32 12
    if [ $ende = 1 ]; then le16 $((0xCAC1)); le16 0; le32 4; le32 $((12+4*BS)); dd if=/dev/zero bs=$BS count=4 2>/dev/null; fi
  } > "$aus"
  rm -f "$t" "$t.liste"
  echo "  ok: $aus, $SP_TB Bloecke Dateisystem ($((SP_TB*BS/1048576)) MiB)"
}

pruefen() {
  local f=$1 teil=$2 tb
  [ "$(od -An -tx1 -N 4 "$f" 2>/dev/null | tr -d ' \n')" = 3aff26ed ] || return 1
  tb=$(u32 "$f" 16)
  # passt hinein, und fuellt die Partition bis auf hoechstens 1 MiB (sonst gehoert es zu einem anderen Geraet)
  [ $((tb*BS)) -le "$teil" ] && [ $((teil-tb*BS)) -le 1048576 ]
}

bauen() {
  local sys=$1 aus=$2 t kib groesse knoten
  command -v debugfs >/dev/null 2>&1 || { echo "  debugfs fehlt (e2fsprogs)." >&2; exit 2; }
  [ -s "$sys" ] || stopp "$sys fehlt."
  t=$(mktemp -d "${TMPDIR:-/tmp}/speicher.XXXXXX") || stopp "Kein Temporaerordner."
  AUFR="$AUFR $t"
  debugfs -R "dump /bin/make_f2fs $t/mkf" "$sys" >/dev/null 2>&1
  [ -s "$t/mkf" ] || { rm -rf "$t"; stopp "make_f2fs nicht im Systemabbild gefunden."; }
  # Groesse: Partition laut Kernel (KiB), minus 16 KiB fuer den Schluesselblock, auf ganze Bloecke abgerundet
  knoten=$(adb shell 'ls -l /dev/block/bootdevice/by-name/userdata' </dev/null 2>/dev/null | tr -d '\r' | sed 's/.*-> *\/dev\/block\///')
  kib=$(adb shell cat /proc/partitions </dev/null 2>/dev/null | tr -d '\r' | awk -v k="$knoten" '$4==k{print $3}')
  case "$kib" in ''|*[!0-9]*) rm -rf "$t"; stopp "Groesse der Datenpartition nicht lesbar." ;; esac
  groesse=$(( (kib-16)*1024/BS*BS ))
  adb push "$t/mkf" /data/local/tmp/k_mkf >/dev/null 2>&1 || { rm -rf "$t"; stopp "Konnte make_f2fs nicht aufs Telefon legen."; }
  adb shell "cd /data/local/tmp && chmod 755 k_mkf && ./k_mkf -S $groesse -f -O encrypt k_ud.img >/dev/null 2>&1; ls -l k_ud.img" </dev/null >/dev/null 2>&1
  adb pull /data/local/tmp/k_ud.img "$t/roh.simg" >/dev/null 2>&1
  adb shell 'rm -f /data/local/tmp/k_mkf /data/local/tmp/k_ud.img' </dev/null >/dev/null 2>&1
  [ -s "$t/roh.simg" ] || { rm -rf "$t"; stopp "make_f2fs lieferte kein Abbild."; }
  ( packen "$t/roh.simg" "$aus" $((kib*1024)) ) || { rm -rf "$t"; exit 1; }
  rm -rf "$t"
  pruefen "$aus" $((kib*1024)) || stopp "Das Abbild passt nicht zur Partition."
}

case "${1:-}" in
  bauen)   [ $# -eq 3 ] || stopp "Aufruf: speicher.sh bauen <system.img> <ziel.simg>"; bauen "$2" "$3" ;;
  packen)  [ $# -ge 3 ] || stopp "Aufruf: speicher.sh packen <roh.simg> <ziel.simg> [Bytes]"; packen "$2" "$3" "${4:-0}" ;;
  pruefen) [ $# -eq 3 ] || stopp "Aufruf: speicher.sh pruefen <ziel.simg> <Bytes>"; pruefen "$2" "$3" ;;
  *) stopp "Aufruf: speicher.sh bauen|packen|pruefen …" ;;
esac
