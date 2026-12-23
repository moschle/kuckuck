# kuckuck – eigene Software für das Punkt MP02 (1. Generation)

*English: [README.md](README.md)*

Ziel: die Gestaltung von Punkt behalten (Aufbau, Töne, Taube), Punkts fehlerhafte Apps durch eigene, sparsame ersetzen und neue ergänzen („kuckuck“, früher „MP02 Rebirth“).
Leitregel: so wenig Akkuverbrauch wie möglich – nichts läuft im Hintergrund, was nicht muss.

**Auf dem MP02** (320×240, Emulator-Aufnahmen des aktuellen Stands mit Beispieldaten; unten: Grund- und Signalfarben):

<table>
<tr><td><img src="site/bilder/start.png" width="200" alt="Startbildschirm"><br><sub>Startbildschirm</sub></td><td><img src="site/bilder/menue.png" width="200" alt="Menü"><br><sub>Menü</sub></td><td><img src="site/bilder/telefon.png" width="200" alt="Anrufliste"><br><sub>Anrufliste</sub></td><td><img src="site/bilder/faden.png" width="200" alt="Nachrichten"><br><sub>Nachrichten</sub></td></tr>
<tr><td><img src="site/bilder/kontakte.png" width="200" alt="Kontakte"><br><sub>Kontakte</sub></td><td><img src="site/bilder/uhr.png" width="200" alt="Uhr"><br><sub>Uhr</sub></td><td><img src="site/bilder/wetter.png" width="200" alt="Wetter"><br><sub>Wetter</sub></td><td><img src="site/bilder/karte.png" width="200" alt="Karte"><br><sub>Karte</sub></td></tr>
<tr><td><img src="site/bilder/fahrt.png" width="200" alt="Mit Bus und Bahn"><br><sub>Mit Bus und Bahn</sub></td><td><img src="site/bilder/hoeren.png" width="200" alt="Hören"><br><sub>Hören</sub></td><td><img src="site/bilder/notizen.png" width="200" alt="Notizen"><br><sub>Notizen</sub></td><td><img src="site/bilder/kalender.png" width="200" alt="Kalender"><br><sub>Kalender</sub></td></tr>
<tr><td><img src="site/bilder/farbe_gruen_weiss.png" width="200" alt="Punkt-Grün, Signal weiß"><br><sub>Punkt-Grün, Signal weiß</sub></td><td><img src="site/bilder/farbe_schwarz_bernstein.png" width="200" alt="Schwarz, Bernstein"><br><sub>Schwarz, Bernstein</sub></td><td><img src="site/bilder/farbe_schwarz_blau.png" width="200" alt="Schwarz, Blau"><br><sub>Schwarz, Blau</sub></td><td><img src="site/bilder/farbe_hell.png" width="200" alt="Hell, Signal grün"><br><sub>Hell, Signal grün</sub></td></tr>
</table>

**Auf anderen Android-Tastentelefonen** (720×1280 und 480×640):

<table><tr><td><img src="site/bilder/andere/de_720x1280_ruhe.png" width="150"><br><sub>Ruhebildschirm 720×1280</sub></td><td><img src="site/bilder/andere/de_720x1280_menue.png" width="150"><br><sub>Menü 720×1280</sub></td><td><img src="site/bilder/andere/de_480x640_ruhe.png" width="200"><br><sub>Ruhebildschirm 480×640</sub></td></tr></table>

## Überblick
Versionsgeschichte: [CHANGELOG.de.md](CHANGELOG.de.md) · aktuell: **2.2.1** (22.12.2026)

**Installationsstufen** (Assistent am Mac): 1 · Punkt repariert – Punkts Apps bleiben, nur die Fehler werden behoben · 2 · Apps nach
Wahl – TT9-Tastatur und jede kuckuck-App einzeln, Chat inklusive · 3 · Extras – Gestaltung (wie Punkt oder mit Punkten), Hintergrund- und Signalfarbe. Die Apps lassen sich mit
`deinstallieren.sh` wieder entfernen. Optionale System-Reparatur und Entsperren: nur MP02, siehe „Systemänderungen“.

| Funktion | MP02 | Andere Telefone |
|---|---|---|
| Punkts Fehler behoben (Tasten, Akku, Telefonieren – Liste unten) | ✓ | – (nur Punkt) |
| Neue Apps: Wetter, Karte & Abfahrten, Hören, Diktat, Fokus, Kalender, Tickets, Codes, Anki, Chat | ✓ | ✓ |
| Startbildschirm, Telefon, Kontakte, Nachrichten, Wecker, Notizen, Rechner im Punkt-Design | ✓ | ✓ |
| Satz | Punkts eigener (320×240) | skaliert, Auswahl auf dem Goldenen Schnitt |
| Statusbalken (Uhrzeit, WLAN, Empfang, Akku) | Punkts Statusmenü | ✓ seit 2.1.1 |
| Ruhebildschirm mit Weckerglocke, wahlweise Wetter / Weltuhr | Punkts Aufbau | ✓ seit 2.1.1 |
| Chat mit offener Leitung, Rauschfilter, Kontakte in Chat/Kalender/Karte | ✓ seit 2.1 | ✓ seit 2.1 |
| Farben (Grün / Schwarz / Hell, Signalfarbe) | ✓ | ✓ |
| Entsperren im Assistenten (experimentell) | ✓ seit 2.0.3 | nicht nötig |
| WLAN-Call (Telefonieren über WLAN, wo das Mobilfunknetz schwach ist), wählbar bei der System-Reparatur | ✓ unveröffentlicht – belegt auf einem MP02 mit deutscher Telekom | – (Einstellung des Telefons) |
| Eigene Apps des Telefons im Ordner Anwendungen, # holt eine ins Menü | – (feste Liste) | ✓ seit 2.2 (Vorschau) |
| Installer: fragt nach, wenn das Telefon schon Musik, Kalender, Wecker oder Wetter hat; hebt auf Wunsch eine Netzsperre für Apps auf (deinstallieren.sh stellt sie wieder her) | – | ✓ seit 2.2 (Vorschau) |

**Behobene Punkt-Fehler** (MP02; alle seit den 1.x-Vorschauen; *im Test* = gebaut, am Gerät noch nicht bestätigt)

| Bereich | Fehler | Lösung |
|---|---|---|
| Tasten | Erster Tastendruck verschluckt (Android im Touch-Modus) | Tastenmodus – bestätigt |
| Tasten | Träge Menü-Übergänge | halb so lang – bestätigt |
| Tasten | Keine Helligkeitseinstellung | zehn Stufen |
| Tasten | Automatische Sperre zeigte „Nie“ bei unbekannten Werten | 15–120 s richtig gesetzt – bestätigt |
| Tasten | Lautlos nahm auch die Vibration | vibriert weiter – *im Test* |
| Tasten | Uhr nach Neustart auf 0:00 am 1. Januar | Zeit über WLAN – bestätigt |
| Tasten | Fehlende und falsche deutsche Texte | Übersetzungs-Overlays – bestätigt |
| Akku | Bewegungssensor ~100-mal pro Sekunde wach für eine versteckte Umdreh-Funktion | Sensor schläft – gemessen |
| Akku | Sperrbildschirm-Uhr weckte das Telefon jede Sekunde | einmal pro Minute – bestätigt |
| Akku | Tiefschlaf (Doze) ganz abgeschaltet | an – bestätigt |
| Akku | Akkuwarnung erst bei 15 % | 20 % – bestätigt |
| Akku | GPS-Wachhalter, Update, ANT, eMBMS, Kika, BlackBerry-Prüfdienst liefen umsonst | aus – bestätigt |
| Anrufe | Anrufliste: Telefonbuch je Eintrag abgefragt, Abfragen nie geschlossen | Androids Nummernsuche – *im Test* |
| Anrufe | Lautstärke im Gespräch hinter zweimal Hoch versteckt | hoch/runter direkt – *im Test* |
| Anrufe | USB-C-Headsets nicht fürs Telefonieren angemeldet | Audio-Policy – *im Test* |
| Anrufe | Ohne Näherungssensor blieb der Bildschirm am Ohr an | Bewegungssensor sperrt Bildschirm und Tasten – *im Test* |

**Bekannte Probleme**
- Hören: Auf dem MP02 kann Musik nach einem Titelwechsel stumm bleiben (Offload-Ausgang neu geöffnet). Lösungsvorschlag in #13, in Prüfung.
- Entsperren (2.0.3) ist experimentell: Es löscht alle Daten. Hängt das MP02 danach, hilft `retten.sh` (Fastboot-Tastenkombination, erst an einem Gerät beobachtet).
- Der Chat braucht eine eigene Matrix-Gateway (`server/mp02-gateway`); ohne sie hat er keinen Server.
- Die Beispieltelefone unten sind ungetestet; getestet ist nur das Punkt MP02. Die Neuerungen aus 2.2 für andere Telefone liefen nur im Emulator (480×640 und 640×960), nicht auf einem echten Qin.
- AnkiDroid im Paket ist nur 32 Bit; auf Telefonen ohne 32-Bit-Unterstützung überspringt der Installer es mit Hinweis (AnkiDroid selbst installieren).
- Die Weltuhr auf dem Ruhebildschirm nutzt kuckucks eigene Weltuhr und fehlt deshalb auf dem MP02, wo Punkts Uhr-App läuft.

## Apps
Die eine Liste aller Apps ist `apps.txt` (Ordner, Paketname, Bau, Umfang); alle Skripte lesen sie.
Stand: alle Apps bauen; am Gerät gelaufen sind bisher nur die älteren (siehe `VOR_ORT.md`, Abschnitt „Ungetestet am Gerät“).

| Ordner | App | Zweck |
|---|---|---|
| `start/` | Startbildschirm | Uhr, Menü (Reihenfolge und sichtbare Apps einstellbar), Statusmenü, Benachrichtigungen wie bei Punkt und von Apps – ohne Dauer-Sensor; eigene Apps vor Punkts Apps |
| `telefon/` | Telefon | Standard-Telefon-App: Wählfeld, Anrufliste, Gespräch (hoch/runter = Lautstärke) |
| `kontakte/` | Kontakte | T9-Suche, Favoriten, Kurzwahl 2–9 (gilt auch am Startbildschirm und im Wählfeld) |
| `nachrichten/` | Nachrichten | Standard-SMS-App: Sprechblasen, Entwürfe, Vorlagen; MMS werden nur gemeldet |
| `wecker/` | Wecker | Wecker (Anschwellen, Vorwecken, Schlummern), Timer, Stoppuhr, Schlafenszeit, „Guten Morgen“ |
| `notizen/` | Notizen | einfache .txt-Dateien in `/sdcard/Notizen` |
| `rechner/` | Rechner | Taschenrechner nur mit Tasten (für andere Telefone, ersetzt dort Punkts eigenen) |
| `kalender/` | Kalender | iCloud per CalDAV, Erinnerungen; im Termin `#` = Verbindung dorthin, `5` = Ort auf der Karte |
| `karte/` | Karten | Dunkle Karte, Suche nach Orten und Haltestellen, Fußwege, Verbindungen mit Bus und Bahn auf der Karte (Transitous, Echtzeit), Abfahrtstafeln; GPS nur, solange sie offen ist |
| `wetter/` | Wetter | Jetzt, 24 Stunden, 7 Tage; `0` = Wetter hier |
| `hoeren/` | Hören | Hörbücher (Ordner „Hörbücher“) und Podcasts (`Podcasts/feeds.txt`); Wiedergabe über den Audiochip; neue Folgen nur im WLAN beim Laden |
| `fokus/` | Fokus | Atmen, Meditation, Pomodoro, Klangräume (`/sdcard/Klangraeume`, Schlaf-Timer) – Wartezeit über den Systemwecker |
| `diktat/` | Diktat | Sprachnotizen als .m4a in „Sprachnotizen“ |
| `karten/` | Anki | Karteikarten über AnkiDroid im Hintergrund |
| `tickets/` | Tickets | Wallet-, PDF-Tickets und BahnCard offline zeigen; PDF-Leser nach FOX Gleis Light, MIT (braucht libs/zxing-core.jar, liegt nicht im Repo) |
| `codes/` | Codes | Zwei-Faktor-Codes, ohne Internet |
| `listen/` | Listen | Einkauf, Erledigen – Abgleich über den eigenen Server (nicht im Release-Paket) |
| `frage/` | Claude | Fragen an Claude über den eigenen Server (nicht im Release-Paket) |
| `helfer/` | Helfer | Licht, Ruhe, Lautlos, Farben, Anleitung; Tasten nur beim Klingeln und im Gespräch; **Ersteinrichtung** (eigener Menüeintrag) |
| `common/` | – | gemeinsame Oberfläche (`Punkt`), Eingabe, Netz, Ortung, `Apps` (eigene App zuerst) |
| `overlay/` | Übersetzungen | Deutsche Texte für die Punkt-Apps als feste Overlays im Vendor-Abbild |

## Beispieltelefone
Getestet nur auf dem Punkt MP02. Die anderen sollten laufen (Android 8 oder neuer, Tastatur), sind aber **ungetestet**; Angaben aus den verlinkten Datenblättern.

| Bildschirm | Telefon | Android | Quelle |
|---|---|---|---|
| 320×240 | Punkt MP02 | 8.1 | getestet |
| 480×640 | Dumber Mini (2,8″) | Android-basiert („Dumber OS“) | [techeblog](https://www.techeblog.com/dumber-mini-phone-specs-price-release/) |
| 480×640 | Qin F21 Pro (2,8″) | 11 | [UL Benchmarks](https://benchmarks.ul.com/hardware/phone/Qin+F21+Pro+review) |
| 480×640 | Cat S22 Flip (2,8″) | 11 (Go) | [GSMArena](https://m.gsmarena.com/cat_s22_flip-11141.php) |
| 640×960 | Qin F22 Pro (3,54″) | – | [UL Benchmarks](https://benchmarks.ul.com/hardware/phone/Xiaomi+Qin+F22+Pro+review) |

## Wie die Apps zusammenarbeiten
- **Telefon ↔ Kontakte ↔ Nachrichten:** „Nachricht senden“, „Nummer speichern“, „Kontakt anzeigen“, „Anrufen“ gehen immer zuerst an die eigene App (`common/…/Apps.java`), sonst an Punkts.
- **Kurzwahl:** Kontakte schreibt `Settings.Global mp02_kurz2…9`; Startbildschirm und Wählfeld lesen sie.
- **Gemeinsame Dateien unter `/sdcard/MP02/`:** `wetter.txt` (schreibt Wetter beim Laden), `heute.txt` (schreibt Kalender beim Abgleich) – beide liest „Guten Morgen“ im Wecker; `ort.txt` (letzte Position, schreiben und lesen Karten und Wetter); `zuhause.txt` (Heimatadresse: Karten speichert sie aus dem Menü eines Treffers und führt mit 0 nach Hause).
- **Schlafenszeit (Wecker):** Nicht stören setzt der Wecker selbst; Funk aus und Bildschirm dunkel/warm erledigt der Helfer (Empfänger `Schlafenszeit`, nur für Apps mit derselben Signatur); „Einschlafen mit …“ startet Fokus (Klangraum) oder Hören (Hörbuch) mit Schlaf-Timer.
- **Ersteinrichtung (Helfer):** Der Startbildschirm öffnet sie einmal von selbst, solange `/sdcard/MP02/eingerichtet.txt` fehlt. Jeder Schritt öffnet die vorhandene Stelle: Datum/Uhrzeit und WLAN (Android-Einstellungen), Karten mit Extra `zuhause` (Suche offen, 0 speichert), Wetter, Kalender mit Extra `einrichten` (Anmeldung), DAVx5, Kontakte mit Extra `seite=kurzwahl`, Wecker, AnkiDroid-Anmeldung; zuletzt Farben. Fehlende Apps entfallen; Zurück = später.
- **Kalender → Karten:** Ort des Termins als Ziel einer Verbindung (Ankunft vor Beginn) bzw. als Suche.

## Bauen und Aufspielen
Ohne Gradle: `bash <app>/build.sh` (aapt2 → javac → d8 → zipalign → apksigner).
Benötigt lokal `sdk/` (android-27, build-tools 34) und `sdk/lambdastub/out`.

| Skript | Zweck |
|---|---|
| `einrichten.sh` | alle Apps aus `apps.txt` aufspielen, Rechte, Einstellungen (`STANDARD=1`: auch Standard-Apps setzen und Punkts Apps ausblenden) |
| `installieren.sh`, `langsam.sh` | nur neu aufspielen (schnell bzw. mit 90 s Pause je App) |
| `pruefen.sh` | alle Apps bauen, Compiler-Warnungen und SpotBugs → `pruefung.txt` |
| `release/bauen.sh` | Paket für andere: `release/dist/mp02-rebirth-<version>.zip` |
| `release/installer.sh` | geführter Einrichtungsassistent im Paket |
| `release/deinstallieren.sh` | alles entfernen, Punkts Apps wieder einschalten |
| `release/gemeinsam.sh` | App-Liste lesen, Rechte, Einstellungen – von allen Skripten eingebunden |

## Systemänderungen
**Entsperren ist Pflicht, auch für die Apps.** Punkts Firmware (`ro.build.type=user`) verweigert `adb install` mit
`INSTALL_FAILED_NOT_SUPPORT` – eine Sperre in `PackageManagerShellCommand.isAllowed()` (`services.jar`). Die frühere
Aussage „Stufe 1 braucht kein Entsperren“ war falsch. Den ganzen Weg (Bootloader entsperren, lk2nd 23.1 fürs MP02 über
`scripts/patch_lk2nd_dtb.py`, Sperre in `services.jar` aufheben) hat remowashere dokumentiert (MIT):
https://github.com/remowashere/punkt-mp02-gen1-unlock – unser `lk2nd.img` ist damit Byte für Byte identisch
(SHA-256 `2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7`). Installer und Assistent probieren
die Sperre mit der kleinsten App und halten sonst mit Verweis auf die Anleitung an.
**Experimentell seit 2.0.3:** Der Assistent kann das Entsperren selbst erledigen (`release/entsperren.sh`, Skripte aus dem Fork
[moschle/punkt-mp02-gen1-unlock](https://github.com/moschle/punkt-mp02-gen1-unlock) von remowasheres Arbeit). Es sind dieselben
Schritte, die am echten MP02 geklappt haben; neu ist nur, dass der Assistent sie selbst ausführt – bitte berichten, wie es lief.
Löscht alle Daten. Für den Notfall gibt es `release/retten.sh` (Fastboot-Tastenkombination, erst an einem Gerät beobachtet).

- `services.jar`: Installationssperre aufgehoben (1 Byte).
- Vendor-Abbild: Übersetzungs-Overlays (`overlay/vendor_build.sh`).
- Systemabbild, wählbar: WLAN-Call (`sys/wlancall.sh`). Modem und Netzbetreiberprofil des MP02 können über WLAN telefonieren; Punkt hatte das in Android abgeschaltet. Drei Zeilen in der `build.prop` (`persist.data.iwlan.enable`, `persist.dbg.wfc_avail_ovr`, `persist.dbg.volte_avail_ovr`) und der Schalter für WLAN-Telefonie schalten es ein. Ins Modem wird nichts geschrieben. Belegt: Ein MP02 der ersten Generation mit SIM der deutschen Telekom hat sich über WLAN angemeldet und in beide Richtungen telefoniert, auch nach einem Neustart; das WLAN muss mit etwa −73 dBm oder besser ankommen. Nicht geprüft: andere Anbieter, Notrufe über WLAN, eine frische Installation aus dem Abbild (am Testgerät wurden die Werte von Hand gesetzt). `adb shell` darf diese Werte auf Punkts Firmware nicht setzen, ohne Systemabbild geht es deshalb nicht.
- System-Abbild: BlackBerry-Prüfdienst entfernt (`patch/system_nobide.sh`).
- Sicherung aller Partitionen liegt nur lokal (`backup/`).
