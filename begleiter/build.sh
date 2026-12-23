#!/bin/bash
# Baut build/kuckuck.app, die Begleit-App fuer den Mac (ohne Xcode-Projekt).  build.sh probe: Pruefbau build/probe.app
set -euo pipefail
cd "$(dirname "$0")"
SDK=${MP02_SDK:-$HOME/Projects/mp02/sdk}; J=$SDK/platforms/android-27/android.jar
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@17}; export PATH=$JAVA_HOME/bin:$PATH
N=kuckuck; X=(); [ "${1:-}" = probe ] && { N=probe; X=(-D PROBE); }
A=build/$N.app/Contents; rm -rf "build/$N.app"; mkdir -p "$A/MacOS" "$A/Resources" build/telefon
# laeuft auf dem Telefon als Shell: WLAN anlegen, Anmeldung von AnkiDroid fuellen
rm -rf build/telefon/*; javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath "$J" -d build/telefon telefon/*.java
"$SDK"/build-tools/34.0.0/d8 --min-api 26 --lib "$J" --output "$A/Resources/telefon.jar" $(find build/telefon -name "*.class")
swiftc -O -parse-as-library -swift-version 5 -target arm64-apple-macos14 ${X[@]+"${X[@]}"} src/*.swift -o "$A/MacOS/kuckuck"
swift symbol.swift build/kuckuck.iconset && iconutil -c icns build/kuckuck.iconset -o "$A/Resources/kuckuck.icns"
cp ../common/assets/noto_sans_display.ttf "$A/Resources/"
if [ -x /opt/homebrew/bin/adb ]; then cp -L /opt/homebrew/bin/adb "$A/Resources/adb"; fi   # Apache-2.0, fuer Macs ohne adb
cat > "$A/Info.plist" <<P
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleIdentifier</key><string>de.schlenstedt.mp02.$([ $N = probe ] && echo probe || echo begleiter)</string>
<key>CFBundleName</key><string>kuckuck</string><key>CFBundleExecutable</key><string>kuckuck</string>
<key>CFBundleIconFile</key><string>kuckuck</string><key>CFBundlePackageType</key><string>APPL</string><key>CFBundleShortVersionString</key><string>0.1</string><key>CFBundleVersion</key><string>1</string>
<key>LSMinimumSystemVersion</key><string>14.0</string><key>NSHighResolutionCapable</key><true/>
<key>CFBundleDevelopmentRegion</key><string>de</string><key>CFBundleLocalizations</key><array><string>de</string><string>en</string></array>
<key>NSAppTransportSecurity</key><dict><key>NSAllowsArbitraryLoads</key><true/></dict>
</dict></plist>
P
codesign --force --deep -s - "build/$N.app" 2>/dev/null
echo "OK build/$N.app"
