#!/bin/bash
# Signaturschluessel fuer alle eigenen APKs und Overlays (wird mit "." eingebunden).
# Setzt KS (Schluesseldatei), KP (Passwort), KA (Alias).
#   MP02_KEYSTORE    eigener Schluessel (.jks)        (Standard: <repo>/keys/debug.jks)
#   MP02_KEYPASS     Passwort dazu                    (Standard: Inhalt von <repo>/keys/keypass)
#   MP02_KEY_ALIAS   Alias im Schluessel              (Standard: mp02)
# Fehlt der Standardschluessel, wird er beim ersten Bau erzeugt (keys/ liegt nicht im Repo, siehe .gitignore).
# Wichtig: Alle Apps und Overlays mit DEMSELBEN Schluessel signieren; Updates gehen nur mit dem Schluessel,
# mit dem eine App zuerst installiert wurde.
ROOT="${ROOT:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
# Private Werkstatt: der Schluessel der installierten Apps liegt in overlay/tools (nie committen)
if [ -z "${MP02_KEYSTORE:-}" ] && [ -f "$ROOT/overlay/tools/overlay.jks" ]; then MP02_KEYSTORE="$ROOT/overlay/tools/overlay.jks"; MP02_KEYPASS="$(cat "$ROOT/overlay/tools/keypass")"; fi
# Arbeitsbaum ohne eigenen Schluessel: der des Hauptordners, damit Updates der installierten Apps weiter gehen
W="${MP02_WERKSTATT:-$HOME/Projects/mp02}"
if [ -z "${MP02_KEYSTORE:-}" ] && [ -f "$W/overlay/tools/overlay.jks" ]; then MP02_KEYSTORE="$W/overlay/tools/overlay.jks"; MP02_KEYPASS="$(cat "$W/overlay/tools/keypass")"; fi
KS="${MP02_KEYSTORE:-$ROOT/keys/debug.jks}"
KA="${MP02_KEY_ALIAS:-mp02}"
if [ -n "${MP02_KEYPASS:-}" ]; then KP="$MP02_KEYPASS"
elif [ -f "$ROOT/keys/keypass" ]; then KP="$(cat "$ROOT/keys/keypass")"
else KP=""; fi
if [ ! -f "$KS" ]; then
  if [ -n "${MP02_KEYSTORE:-}" ]; then echo "Schluessel fehlt: $KS" >&2; exit 1; fi
  mkdir -p "$ROOT/keys"
  if [ -z "$KP" ]; then
    KP="$(head -c 18 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')"
    ( umask 077; printf '%s' "$KP" > "$ROOT/keys/keypass" )
  fi
  echo "Erzeuge Entwicklungsschluessel $KS (nur fuer eigene Builds; nicht weitergeben, nicht einchecken)" >&2
  keytool -genkeypair -keystore "$KS" -storepass "$KP" -keypass "$KP" -alias "$KA" \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=MP02 Rebirth Debug" >/dev/null
fi
[ -n "$KP" ] || { echo "Passwort fuer $KS fehlt (MP02_KEYPASS oder keys/keypass). Entwicklungsschluessel ohne Passwort: keys/debug.jks loeschen, er wird neu erzeugt; damit signierte Apps danach neu installieren." >&2; exit 1; }
