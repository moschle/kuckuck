#!/bin/bash
# Gemeinsame Einstellungen fuer alle build.sh (wird mit "." eingebunden, nicht direkt aufgerufen).
# Setzt: ROOT, SDK, BT, JAR, LAMBDA (Stub fuer Lambdas), KS/KP/KA (Signaturschluessel, Passwort, Alias).
#
# Anpassbar ueber Umgebungsvariablen:
#   ANDROID_SDK      Android-SDK mit platforms/android-27 und build-tools/34.0.0   (Standard: <repo>/sdk)
#   MP02_WERKSTATT   Hauptordner, dessen sdk/ und Schluessel ein Arbeitsbaum ohne eigene mitbenutzt (Standard: ~/Projects/mp02)
#   BUILD_TOOLS      Version der build-tools                                       (Standard: 34.0.0)
#   JAVA_HOME        JDK 17 (Standard: Homebrew openjdk@17, falls vorhanden, sonst das java im PATH)
#   MP02_KEYSTORE, MP02_KEYPASS, MP02_KEY_ALIAS   Signaturschluessel, siehe common/schluessel.sh
#
# Fehlt der Schluessel, erzeugt common/schluessel.sh beim ersten Bau einen Entwicklungsschluessel (keys/debug.jks).

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [ -z "${JAVA_HOME:-}" ] && [ -d /opt/homebrew/opt/openjdk@17 ]; then export JAVA_HOME=/opt/homebrew/opt/openjdk@17; fi
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
# Arbeitsbaeume neben dem Hauptordner (git worktree) haben kein eigenes sdk/ und keinen Schluessel: dann die des Hauptordners.
WERKSTATT="${MP02_WERKSTATT:-$HOME/Projects/mp02}"
if [ -z "${ANDROID_SDK:-}" ] && [ ! -d "$ROOT/sdk" ] && [ -d "$WERKSTATT/sdk" ]; then ANDROID_SDK="$WERKSTATT/sdk"; fi
SDK="${ANDROID_SDK:-$ROOT/sdk}"
BT="$SDK/build-tools/${BUILD_TOOLS:-34.0.0}"
JAR="$SDK/platforms/android-27/android.jar"
[ -f "$JAR" ] || { echo "android.jar fehlt: $JAR (ANDROID_SDK setzen, siehe README.md)" >&2; exit 1; }
[ -x "$BT/aapt2" ] || { echo "build-tools fehlen: $BT" >&2; exit 1; }

# javac braucht fuer Lambdas java.lang.invoke.LambdaMetafactory, das in android.jar fehlt.
# Ein Stub genuegt zum Uebersetzen; d8 ersetzt die Lambdas ohnehin durch eigene Klassen.
LAMBDA="$SDK/lambdastub/out"
if [ ! -f "$LAMBDA/java/lang/invoke/LambdaMetafactory.class" ]; then
  mkdir -p "$SDK/lambdastub/src/java/lang/invoke" "$LAMBDA"
  cat > "$SDK/lambdastub/src/java/lang/invoke/LambdaMetafactory.java" <<'JAVA'
package java.lang.invoke;

/** Nur zum Uebersetzen (javac), wird nie ausgefuehrt. */
public final class LambdaMetafactory {
    public static final int FLAG_SERIALIZABLE = 1, FLAG_MARKERS = 2, FLAG_BRIDGES = 4;
    private LambdaMetafactory() { }
    public static CallSite metafactory(MethodHandles.Lookup caller, String invokedName, MethodType invokedType,
            MethodType samMethodType, MethodHandle implMethod, MethodType instantiatedMethodType) {
        throw new UnsupportedOperationException();
    }
    public static CallSite altMetafactory(MethodHandles.Lookup caller, String invokedName, MethodType invokedType,
            Object... args) {
        throw new UnsupportedOperationException();
    }
}
JAVA
  javac -source 8 -target 8 -Xlint:-options -bootclasspath "$JAR" -d "$LAMBDA" \
    "$SDK/lambdastub/src/java/lang/invoke/LambdaMetafactory.java" >&2
fi

# Signaturschluessel (KS, KP, KA)
. "$ROOT/common/schluessel.sh"
