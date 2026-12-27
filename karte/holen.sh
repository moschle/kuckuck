#!/bin/bash
# Holt die Bibliotheken fuer die Karte ohne Netz nach karte/libs (nicht im Repo): Mapsforge 0.25.0 (LGPL 3) und
# AndroidSVG 1.4 (Apache 2.0) aus Maven Central, dazu
# fuer den Autobildschirm Googles Car App Library 1.4.0 mit ihren Teilen (Apache 2.0) aus Googles Maven. Jede Datei wird gegen die hier festgehaltene Pruefsumme verglichen.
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

G=https://dl.google.com/dl/android/maven2/androidx
teil() { # Name Adresse Pruefsumme: aus der .aar zaehlt nur classes.jar (die Teile brauchen hier keine eigenen Ressourcen)
  hole "$1.aar" "$2" "$3"
  [ "libs/$1.jar" -nt "libs/$1.aar" ] || { unzip -qo -p "libs/$1.aar" classes.jar > "libs/$1.jar.part"; mv "libs/$1.jar.part" "libs/$1.jar"; }
}
teil car-app $G/car/app/app/1.4.0/app-1.4.0.aar 1826d15e8a6802c0cbc97f788f2a113fd55dcff67a6b30e881a66b5d90d2c9ab
teil car-projected $G/car/app/app-projected/1.4.0/app-projected-1.4.0.aar 867b445d8833191a02d7fe06ccca1e30beb73b2f98f8733fc4ffb13953039364
teil core $G/core/core/1.7.0/core-1.7.0.aar aaf6734226fff923784f92f65d78a2984dbf17534138855c5ce2038f18656e0b
teil activity $G/activity/activity/1.2.0/activity-1.2.0.aar ac27a810554e47b2122bce1f338934e77b173a5a9267eb35f134b6d34f931bae
teil annotation-experimental $G/annotation/annotation-experimental/1.3.1/annotation-experimental-1.3.1.aar e4d49dc3880b7b7437ea54ce71461e02897faa4e1ecc53e63ecadb1a14c20c9c
teil lifecycle-runtime $G/lifecycle/lifecycle-runtime/2.2.0/lifecycle-runtime-2.2.0.aar 2f866c07a1f33a8c9bb69a9545d4f20b4f0628cd0a155432386d7cb081e1e0bc
teil arch-runtime $G/arch/core/core-runtime/2.1.0/core-runtime-2.1.0.aar dd77615bd3dd275afb11b62df25bae46b10b4a117cd37943af45bdcbf8755852
teil versionedparcelable $G/versionedparcelable/versionedparcelable/1.1.1/versionedparcelable-1.1.1.aar 57e8d93260d18d5b9007c9eed3c64ad159de90c8609ebfc74a347cbd514535a4
hole annotation.jar $G/annotation/annotation/1.2.0/annotation-1.2.0.jar 9029262bddce116e6d02be499e4afdba21f24c239087b76b3b57d7e98b490a36
hole lifecycle-common.jar $G/lifecycle/lifecycle-common/2.2.0/lifecycle-common-2.2.0.jar 63898dabf7cfe5ec5d7ed8b8c2564c1427be876e1496ead95c2703cf59d3734b
hole lifecycle-java8.jar $G/lifecycle/lifecycle-common-java8/2.2.0/lifecycle-common-java8-2.2.0.jar a1ec63c1bb973443cb731d78ec336c5e20e7ee35c89cbb32d36f92c55bb02542
hole arch-common.jar $G/arch/core/core-common/2.1.0/core-common-2.1.0.jar fe1237bf029d063e7f29fe39aeaf73ef74c8b0a3658486fc29d3c54326653889
hole collection.jar $G/collection/collection/1.1.0/collection-1.1.0.jar 632a0e5407461de774409352940e292a291037724207a787820c77daf7d33b72
mkdir -p libs/ganz   # Guava: die Car App Library braucht davon nur ImmutableSet und ImmutableMap, build.sh nimmt nur diese heraus
hole ganz/guava.jar $M/com/google/guava/guava/31.1-android/guava-31.1-android.jar 32ac2ed709d96d278b5d2e3e5cea178fa4939939c525fb647532f013308db309
# Conscrypt (Apache 2.0) spricht TLS 1.3 auch auf Android 8.1; nur Auto nutzt es, fuer den Wegedienst mit Ausfahrten und Kreiseln
teil conscrypt $M/org/conscrypt/conscrypt-android/2.10.0/conscrypt-android-2.10.0.aar ac0f6c1b6ae6625603b8f68bb1dd5b9120115d97f2428e98679bf97c3e520551
