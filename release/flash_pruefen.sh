#!/bin/bash
# Pruefungen vor dem Aufspielen von system.img, fuer den Fenster-Assistenten (dieselben wie Schritt 4 in installer.sh):
# eigene Sicherung vollstaendig und unbeschaedigt, Akku, OEM-Entsperrung, richtiges lk2nd.img, system.img ist repariert.
# Schreibt nichts, weder am Telefon noch am Rechner. Ende 0 = alles in Ordnung, sonst steht der Grund auf stderr.
set -uo pipefail
cd "$(dirname "$0")" || exit 1
exec 1>&2
[ -d tools ] && export PATH="$PWD/tools:$PATH"
. ./gemeinsam.sh
. ./aussehen.sh
. ./sicher.sh
sicherung_pruefen; akku_pruefen; oem_pruefen_android
[ "$(_sha lk2nd.img | cut -d' ' -f1)" = 2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7 ] \
  || stopp "$(tx "lk2nd.img ist nicht die gepruefte Fassung." "lk2nd.img is not the checked version.")"
if cmp -s system.img "$SICHERUNG/system.img"; then
  stopp "$(tx "system.img ist dieselbe Datei wie in der Sicherung, also ohne Reparaturen." "system.img is the same file as in the backup, so it has no repairs.")"
fi
exit 0
