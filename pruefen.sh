#!/bin/bash
# Baut alle eigenen Apps und prueft sie: Java-Compiler mit allen Warnungen + SpotBugs. Ergebnis: pruefung.txt
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
export PATH=$JAVA_HOME/bin:$PATH
M=~/Projects/mp02
SB=$M/extern/spotbugs-4.9.3/bin/spotbugs
JAR=$M/sdk/platforms/android-27/android.jar
LIBS="$M/tickets/libs/zxing-core.jar$(printf ':%s' "$M"/karte/libs/*.jar)"
AUX="$JAR:$LIBS"
LISTE=$M/apps.txt; . $M/release/gemeinsam.sh
APPS=$(namen)   # alle Apps aus apps.txt
: > $M/pruefung.txt
for a in $APPS; do
  (baue "$a" "$M" >/dev/null 2>&1) || echo "BAUFEHLER $a" >> $M/pruefung.txt
done
for a in $APPS; do
  echo "== $a" >> $M/pruefung.txt
  mkdir -p /tmp/lint/$a
  javac -source 8 -target 8 -Xlint:all,-options,-deprecation -encoding UTF-8 \
    -bootclasspath "$M/sdk/lambdastub/out:$JAR" -cp "$LIBS" -d /tmp/lint/$a \
    $(find $M/$a/src $M/$a/build/gen $M/common -name '*.java') 2>&1 | grep -E 'warning|error' >> $M/pruefung.txt
  $SB -textui -effort:max -medium -auxclasspath "$AUX" $M/$a/build/classes 2>/dev/null >> $M/pruefung.txt
done
echo FERTIG >> $M/pruefung.txt
