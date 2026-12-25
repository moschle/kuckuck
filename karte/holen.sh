#!/bin/bash
# Holt die Bibliotheken fuer die Karte ohne Netz nach karte/libs (nicht im Repo): Mapsforge 0.25.0 (LGPL 3) und
# AndroidSVG 1.4 (Apache 2.0) aus Maven Central. Jede Datei wird gegen die hier festgehaltene Pruefsumme verglichen.
set -euo pipefail
cd "$(dirname "$0")"; mkdir -p libs
M=https://repo1.maven.org/maven2
hole() { # Datei Adresse Pruefsumme
  if [ ! -f "libs/$1" ]; then curl -sfL -m 60 -o "libs/$1.part" "$2"; mv "libs/$1.part" "libs/$1"; fi
  [ "$(shasum -a 256 "libs/$1" | cut -d' ' -f1)" = "$3" ] || { echo "Pruefsumme falsch: karte/libs/$1 (loeschen und neu bauen)" >&2; exit 1; }
}
hole mapsforge-core.jar $M/org/mapsforge/mapsforge-core/0.25.0/mapsforge-core-0.25.0.jar 72d7782b1d1ccb534060c8be3aee03c2c192f85f78c68e143c056e2b4cb7e383
hole mapsforge-map.jar $M/org/mapsforge/mapsforge-map/0.25.0/mapsforge-map-0.25.0.jar a070a7beaa5e1b32424f4adc1604e74b7aa7949794cd22e6b8cf2bbc13180714
hole mapsforge-map-reader.jar $M/org/mapsforge/mapsforge-map-reader/0.25.0/mapsforge-map-reader-0.25.0.jar f821f519f07e0dcbe46fec01ca4d54ea20749b0b1fd0d806084f3ee017543dd9
hole mapsforge-map-android.jar $M/org/mapsforge/mapsforge-map-android/0.25.0/mapsforge-map-android-0.25.0.jar d929fcae12aa8400de6cb72b9cc960d513e38a8a4d6cd643ea8b5c53bb777802
hole androidsvg.jar $M/com/caverock/androidsvg/1.4/androidsvg-1.4.jar 729c67ef475f19f112d01e4fc8e55b1f23841912f8e5090db27992801a04f79d
