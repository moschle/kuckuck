# kuckuck für den Mac / kuckuck for Mac

Begleit-App: Telefon per Kabel anschließen (USB-Debugging an), Ordner ins Fenster ziehen, fertig.

- **Musik, Hörbücher:** Ordner oder Dateien. Musik wird nach Interpret/Album/Nummer geordnet, Apple Lossless und AIFF werden zu AAC. Dateien mit Kopierschutz bleiben aus.
- **Podcasts und Radio:** Podcast über Namen (Suche im Verzeichnis von Apple), Apple-Podcasts-Link oder Feed-Adresse; Sender über Name und Adresse.
- **Karten:** Bonus- und Kundenkarten, BahnCard, D-Ticket. Bild hineinziehen, wählen oder mit ⌘V einsetzen, oder die Nummer unter dem Strichcode eintippen; dann öffnet sich „Tickets“ am Telefon. Gelesen werden QR, Aztec, PDF417, Code 128, Code 39, EAN und ITF. Eine Karte ersetzt eine vorhandene gleichen Namens.
- **Zugänge:** WLAN, Kalender (iCloud), AnkiDroid. Passwörter gehen über die Standardeingabe von adb ans Telefon, der Mac speichert sie nicht. Für Anki muss am Telefon die Anmeldung offen sein. Die App setzt den Text direkt in die Felder, nicht über die Tastatur, und drückt „Anmelden“ erst, wenn die E-Mail richtig dort steht. Bei der Bahn geht es genauso mit der Anmeldeseite, die der DB Navigator in Fennec öffnet; geschrieben wird nur, solange die Adresszeile `accounts.bahn.de` zeigt. `open -a kuckuck --args --bahn` öffnet das Fenster gleich mit diesen beiden Feldern.
- Ein Klick auf ein Album, Buch, einen Podcast oder Sender fragt, ob er vom Telefon gelöscht werden soll. Ohne „Ja“ wird nichts gelöscht.
- Tasten: hoch/runter, Enter, Esc = zurück.

*Companion app: connect the phone by cable (USB debugging on) and drop folders into the window. Music, audiobooks, podcasts, radio, loyalty cards and tickets, Wi-Fi and calendar logins. Passwords are never stored on the Mac.*

Bauen / build: `begleiter/build.sh` (Xcode-Werkzeuge, JDK 17, Android-SDK; ab macOS 14, Apple-Chip) → `begleiter/build/kuckuck.app`.
Prüfbau: `build.sh probe`, danach mit `KUCKUCK_GERAET=emulator-…` die Befehle aus `src/Probe.swift`.
