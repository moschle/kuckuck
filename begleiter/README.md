# kuckuck für den Mac / kuckuck for Mac

Begleit-App: Telefon per Kabel anschließen (USB-Debugging an), Ordner ins Fenster ziehen, fertig.

- **Musik, Hörbücher:** Ordner oder Dateien. Musik wird nach Interpret/Album/Nummer geordnet, Apple Lossless und AIFF werden zu AAC. Dateien mit Kopierschutz bleiben aus.
- **Podcasts und Radio:** Podcast über Namen (Suche im Verzeichnis von Apple), Apple-Podcasts-Link oder Feed-Adresse; Sender über Name und Adresse.
- **D-Ticket:** Bildschirmfoto hineinziehen, wählen oder mit ⌘V einsetzen. Die App prüft Code und Gültigkeit, dann öffnet sich „Tickets“ am Telefon.
- **Zugänge:** WLAN, Kalender (iCloud), AnkiDroid. Passwörter gehen über die Standardeingabe von adb ans Telefon, der Mac speichert sie nicht. Für Anki muss am Telefon die Anmeldung offen sein.
- Ein Klick auf ein Album, Buch, einen Podcast oder Sender fragt, ob er vom Telefon gelöscht werden soll. Ohne „Ja“ wird nichts gelöscht.
- Tasten: hoch/runter, Enter, Esc = zurück.

*Companion app: connect the phone by cable (USB debugging on) and drop folders into the window. Music, audiobooks, podcasts, radio, a ticket screenshot, Wi-Fi and calendar logins. Passwords are never stored on the Mac.*

Bauen / build: `begleiter/build.sh` (Xcode-Werkzeuge, JDK 17, Android-SDK; ab macOS 14, Apple-Chip) → `begleiter/build/kuckuck.app`.
Prüfbau: `build.sh probe`, danach mit `KUCKUCK_GERAET=emulator-…` die Befehle aus `src/Probe.swift`.
