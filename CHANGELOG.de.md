# Versionsgeschichte

*English: [CHANGELOG.md](CHANGELOG.md)* · Ausführliche Notizen je Version: [GitHub-Releases](https://github.com/moschle/kuckuck/releases)

| Version | Datum | Kurz |
|---|---|---|
| [2.3.1](https://github.com/moschle/kuckuck/releases/tag/v2.3.1) | 28.12.2026 | Entsperren aus dem Fenster-Assistenten, Karte ohne Netz und Wanderwege, Kontakte mit iCloud, Anrufe und Nachrichten wie bei Punkt, Schnellzugriff |
| [2.2.1](https://github.com/moschle/kuckuck/releases/tag/v2.2.1) | 22.12.2026 | Wichtige Korrektur für `zurueck.sh` (cache), `retten.sh` für ein hängendes MP02 |
| [2.2](https://github.com/moschle/kuckuck/releases/tag/v2.2) | 18.12.2026 | Andere Telefone: eigene Apps im Ordner, Dopplungsfrage, Netzsperre; Prozessorprüfung |
| [2.1.1](https://github.com/moschle/kuckuck/releases/tag/v2.1.1) | 17.12.2026 | Andere Telefone: Statusbalken, Ruhebildschirm wie bei Punkt, Beispieltelefone |
| [2.1](https://github.com/moschle/kuckuck/releases/tag/v2.1) | 17.12.2026 | Chat mit offener Leitung, Rauschfilter, Kontakte überall |
| [2.0.3](https://github.com/moschle/kuckuck/releases/tag/v2.0.3) | 16.12.2026 | Entsperren im Assistenten (experimentell) |
| [2.0.2](https://github.com/moschle/kuckuck/releases/tag/v2.0.2) | 16.12.2026 | Anleitungen zuerst auf Englisch |
| [2.0.1](https://github.com/moschle/kuckuck/releases/tag/v2.0.1) | 16.12.2026 | Absicherung der System-Reparatur, `zurueck.sh` |
| [2.0](https://github.com/moschle/kuckuck/releases/tag/v2.0) | 16.12.2026 | Neuer Name kuckuck, Installer in drei Stufen, Bildschirme wie bei Punkt |
| [1.4](https://github.com/moschle/kuckuck/releases/tag/v1.4) | 14.12.2026 | Einstellungen in Punkts Reihenfolge, TT9 im Punkt-Look, Tickets aus Fotos |
| [1.3](https://github.com/moschle/kuckuck/releases/tag/v.1.3) | 14.12.2026 | Chat (remowashere), Farbschemata, TT9 im Paket |
| [1.2](https://github.com/moschle/kuckuck/releases/tag/v1.2-preview) | 14.12.2026 | Karten und Abfahrten in einer App, alles zweisprachig |
| [1.1](https://github.com/moschle/kuckuck/releases/tag/v1.1-preview) | 14.12.2026 | Zuhause in der Karte, erste Apps zweisprachig |
| [1.0](https://github.com/moschle/kuckuck/releases/tag/v1.0-preview) | 14.12.2026 | Erste Vorschau („MP02 Rebirth“) |

## 2.3.1 – 28.12.2026
- **Neu – Funkprotokoll:** Einstellungen › Anzeige › Funkprotokoll (ab Werk aus) schreibt eine Zeile, wenn sich die Anmeldung im Netz ändert, der Pegel springt oder ein Gespräch beginnt oder endet, für die Fehlersuche bei schlechtem Empfang. Keine Rufnummern, keine Funkzelle, kein Standort; die Datei bleibt auf dem Telefon. Nur im Emulator ausprobiert.
- **Behoben – Ladeanzeige:** Statusmenü und Ruhebildschirm meldeten „Wird aufgeladen“, sobald ein Kabel erkannt war. Jetzt nur, wenn Android wirklich Laden meldet, sonst „Kabel, lädt nicht“; am Rechner oder an einem Netzteil, das das Telefon dafür hält, „Lädt langsam“.
- **Neu – Aktualisieren:** Neue Fassungen der Apps und der Tastatur kommen über das WLAN, ohne Rechner. Statusmenü (Taste hoch) › „kuckuck … ist da“ oder die App „Aktualisieren“. Geladen wird nur auf Knopfdruck, nur im WLAN, ab 50 % Akku und nur, was sich geändert hat; jede Datei wird geprüft, und Android fragt bei jeder App nach. Bricht etwas ab, bleibt die alte Fassung, der nächste Durchgang macht dort weiter. Einmal muss diese Fassung noch vom Rechner aufs Telefon. Das System selbst bleibt am Rechner. An einem MP02 mit 18 Apps gelaufen, die Dateien kamen dabei vom Rechner statt von GitHub.
- **Behoben – Entsperren aus dem Fenster-Assistenten:** „MP02 einrichten.app“ verwies nur auf eine Anleitung, wenn das Telefon noch keine Apps zuließ; das Skript zum Entsperren war nur über das Terminal erreichbar. Jetzt startet es „Jetzt entsperren …“ (`MP02 entsperren.command`). Vor jedem Löschen fragt es weiterhin.
- **Behoben – Entsperren:** Sagt der Bootloader nein, obwohl „OEM-Entsperrung“ an ist, bittet das Skript, sie einmal aus- und wieder einzuschalten, zeigt dann die Antwort des Bootloaders und versucht es nur weiter, wenn du es bestätigst. Vorher hätte es das Telefon im Kreis neu gestartet (nie veröffentlicht). Bleibt das erste Schloss nach einem Versuch zu, hält das Skript an und rät von einem zweiten ab, der das Telefon nur noch einmal löschen würde. An einem betroffenen Telefon noch nicht erprobt.
- **Behoben – Fenster-Assistent:** Er trägt die aufgespielte Version jetzt ins Telefon ein, wie die Fassung im Terminal. Vorher meldete das Statusmenü nie eine neue Version, wenn man nur das Fenster benutzt hatte.
- **Behoben – Fenster-Assistent an anderen Telefonen:** AnkiDroid wird mit Hinweis übersprungen, wenn der Prozessor des Telefons es nicht ausführen kann, wie in der Fassung im Terminal. Die Meldung, die Tastensteuerung ließ sich nicht einschalten, entfällt dort; sie bleibt an anderen Telefonen absichtlich aus.
- **Behoben – Installer:** Der Fenster-Assistent prüft vor dem Aufspielen Sicherung, Akku und `lk2nd.img`, wie die Fassung im Terminal. Eine Sicherung, die sich nicht prüfen lässt, wird beiseitegelegt statt überschrieben. Die Prüfung des Dateisystems wirkt auch an einem deutschen Rechner. Strg+C unterbricht das Zurückspielen des Systems mit BIDE nicht mehr.
- **Geändert – Ruhemodus, Schlafenszeit:** Sind WLAN-Anrufe eingeschaltet, bleibt das WLAN an, damit du erreichbar bist. Bisher ging es immer aus.
- **Behoben – Kontakte:** Kommen plötzlich mehr als drei Karten ohne Namen und Nummer aus iCloud, bleiben sie am Telefon, bis du es bestätigst.
- **Neu – Wecker:** War ein Wecker fällig, während das Telefon aus war, steht nach dem Einschalten „Wecker verpasst“ mit der Uhrzeit da. Ein einmaliger Wecker klingelt nicht mehr einen Tag später.
- **Behoben – Kalender:** Ein Termin ohne Dauer lässt sich verschieben. **Startbildschirm:** „Heute“ und „Morgen“ stimmen auch am Jahreswechsel eines Schaltjahrs.
- **Behoben – Nachrichten, Chat:** Lehnt der eigene Server die Kopie der SMS ab, sagt das Telefon es einmal. Eine Sprachnachricht geht bei Netzabbruch nicht doppelt hinaus (braucht das neue Gateway). **Listen:** Änderungen ohne Netz bleiben erhalten und gehen später hinaus.
- **Behoben – Startbildschirm:** Das Statusmenü (Taste hoch) schob sich nach dem Öffnen zwei- bis dreimal neu herein, sobald sich Empfang oder Akku änderten.
- **Geändert – Einstellungen:** Statt „Keine Berechtigung“ steht da, was hilft: einmal den Installer ausführen.
- **Geändert – Fokus:** Atmen läuft eine feste Zeit, 1 bis 30 Minuten (4/6 in der Liste), und endet dann von selbst. Solange bleibt der Bildschirm an; wer hinausgeht, beendet es. Vorher lief es bis zu vier Stunden weiter, auch bei ausgeschaltetem Bildschirm, und hielt das Telefon wach. Das Tempo stellt man beim Atmen mit 4/6. Der Kreis bewegt sich weicher, füllt sich beim Einatmen und springt beim Tempowechsel nicht mehr.
- **Behoben – Chat:** versucht es ohne Verbindung von selbst wieder.
- **Behoben – Karten:** Wird der Speicher beim Entpacken einer Karte voll, sagt Karten das und gibt den Platz frei. Über den Hotspot eines anderen Telefons werden keine Karten geladen.
- **Behoben – Flugmodus (MP02):** Der Eintrag im Statusmenü öffnete nur Punkts Verbindungsseite. Jetzt schaltet er: Der Helfer bedient dafür Punkts eigene Seite während das Statusmenü stehen bleibt. Dazu darf er seit dieser Fassung Bildschirminhalte lesen; er tut es nur in diesen Sekunden und nur auf Punkts Einstellungsseite. Ohne Helfer, im Gespräch und auf anderen Telefonen öffnet sich weiter die Seite.
- **Behoben – Startbildschirm:** Ist ein Netz von Hand gewählt und gerade nicht da, piept Android immer wieder. Die Meldung dazu fehlte bei uns, man hörte nur den Ton. Jetzt steht sie unter den Benachrichtigungen und öffnet die Netzwahl.
- **Neu – Startbildschirm:** Fehlt noch die SIM-PIN, steht das dort. Der Startbildschirm merkt auch, wenn die Karte im Betrieb gewechselt wird.
- **Neu (MP02, Systemabbild):** `sys/simkarte.sh` behebt, dass Punkts Sperrbildschirm nach der PIN einer Karte fragt, die nicht mehr im Telefon steckt. **Noch auf keinem Gerät gelaufen.**
- **Behoben – Bedienung, alle Apps:** Eine gehaltene Taste führt nur noch eine Ebene weiter und beantwortet keine Rückfrage mehr von selbst. Zurück führt eine Ebene zurück, auf den Eintrag, von dem man kam, auch zwischen zwei Apps. Die Auswahl bleibt stehen, wenn eine Liste neu lädt. Eine Meldung verschwindet mit dem nächsten Druck. Listen, Codes, Tickets, Diktat und Fokus fragen vor dem Löschen oder Beenden einmal mit Nein und Ja, statt ein zweites 0 zu verlangen.
- **Geändert – Rückfragen, alle Apps:** Wo „Ja“ etwas löscht oder verwirft, steht jetzt überall „Nein“ vorn. Punkt macht es je App verschieden.
- **Geändert – Startbildschirm:** Solange ein Gespräch läuft, steht dort „Im Gespräch“; Zurück führt hin. Ein Timer heißt „Timer bis 15:47“ und steht neben dem Wecker.
- **Geändert – Rechner:** Nach dem Ergebnis beginnt eine Ziffer neu, ein Rechenzeichen rechnet weiter. 200+10 % ergibt 220. Auf Deutsch steht ein Komma.
- **Neu – Kontakte:** Eine Nummer lässt sich ändern und löschen. Ein angefangener Kontakt ist nach dem Auflegen noch da.
- **Neu – Wetter, Weltuhr:** 0 löscht den gewählten Ort, nach Rückfrage.
- **Geändert – Wecker:** Wer die Zeit eines ausgeschalteten Weckers ändert, schaltet ihn damit ein. Ein angehaltener Timer zeigt „Angehalten“.
- **Geändert – Diktat, Chat:** Laufende Musik hält für Aufnahme und Wiedergabe an. Im Chat sendet die Anruftaste, im leeren Feld ruft sie an.
- **Behoben – Kalender:** Nach dem Speichern eines Termins tat die Mitteltaste nichts mehr. „05.01“ meint im Dezember den nächsten Januar. Am nächsten Tag öffnet der Kalender auf heute.
- **Behoben – Notizen, Kontakte:** Schlägt das Speichern fehl, bleibt die Eingabe stehen.
- **Behoben:** „80 % geladen“ blieb bei 100 % stehen. Lange Handlungen im Gespräch laufen durch, statt kleiner zu werden. Tickets nennt die Datei, in der kein Code war. Kurze Meldungen decken den ganzen Bildschirm.
- **Behoben – Berechtigungen:** Wer eine Abfrage ablehnt, wird nicht mehr bei jedem Öffnen von Android gefragt; in Diktat kam die Abfrage endlos wieder. Braucht eine App den Zugriff, fragt sie selbst mit Nein und Ja. Telefon, Kontakte und Nachrichten zeigen ohne Zugriff „Zugriff erlauben“ statt einer leeren Liste.
- **Behoben – Nachrichten, Chat:** Eine nicht gesendete SMS steht als Mitteilung am Startbildschirm. Eine Sprachaufnahme im Chat wird nie von selbst gesendet und übersteht eine Unterbrechung.
- **Behoben – Wecker:** Ein schlummernder Wecker ist in der Liste zu sehen und lässt sich dort ausschalten.
- **Behoben – Kalender, Hören, Frage:** Bei der Anmeldung im Kalender übersprang OK das Passwort. Radio ohne Netz sagt sofort „Keine Verbindung“. Eine Frage ohne Netz bleibt im Feld stehen.
- **Neu – Emojis:** 81 neuere Emojis (🙂 🤣 🤔 🥰 🤷 🤝 🧡 …), einfarbig in der Art von Punkts Emojis gezeichnet, in allen eigenen Apps und in der Tafel der Tastatur. Hauttöne werden weggelassen. In fremden Apps fehlen sie auf dem MP02 weiter.
- **Geändert – Karten:** Unter der Karte steht ein Feld mit zwei Zeilen statt des Laufbands: groß das Nächste (Entfernung mit Richtungspfeil, Abfahrt und Linie, Halte bis zum Ausstieg), darunter wohin. Verbindungen lesen sich wie ein Fahrplan: jede Zeile beginnt mit der Uhrzeit, über der gewählten steht, wo es losgeht, darunter Richtung und Ausstieg. In der Auswahl steht über den Zeiten, in wie vielen Minuten es losgeht. Die Schritte eines Fußwegs tragen Pfeile, groß steht die Straße. Auf der Karte sind Fußwege gepunktet, Fahrten durchgezogen, Ein- und Ausstieg ein Ring.
- **Geändert – Karten:** Die Abfahrten einer Haltestelle sind eine Liste wie alle anderen, mit zwei Schriftgrößen: groß, wann und womit, darüber die Haltestelle, darunter Richtung, Verspätung und Gleis; in den übrigen Zeilen Linie und Richtung, rechts die Minuten.
- **Behoben – Karten:** Zu Fuß unterwegs blieb die Karte fast schwarz. Sie kippt nicht mehr, sondern dreht sich in Gehrichtung und rückt näher heran. Fehlt eine Kachel noch, steht dort der gröbere Ausschnitt. Fußwege kommen auf dem MP02 wieder an (der Wegedienst nimmt nur noch TLS 1.3 an, das Android 8.1 nicht spricht; dort rechnet jetzt Transitous).
- **Behoben – Karten:** Fußwege über 30 Minuten werden gefunden (bis vier Stunden). Fernzüge heißen wie am Zug („ICE 1559“ statt „50“). Zu Fuß zählt die Strecke auf dem Weg statt der Luftlinie, die nächste Anweisung kommt auch, wenn man eine Ecke weiträumig nimmt, und auf langen geraden Straßen gilt man nicht mehr fälschlich als abgekommen.
- **Neu – Karten:** Unter dem leeren Suchfeld stehen die letzten zehn Ziele (runter hinein, 0 entfernt eines). Eine gewählte Verbindung steht nach dem Schließen wieder da, bis eine Stunde nach der Ankunft. Die letzten zehn Abfahrtstafeln bleiben ohne Netz lesbar, mit der Uhrzeit, von wann sie sind.
- **Neu – Karten:** Wanderwege. „Wanderwege“ in den Treffern findet markierte Wege weltweit (Waymarked Trails), zeigt sie auf der Karte und sagt unterwegs, wie weit es noch ist. Wer abkommt, spürt es. Die zuletzt geöffneten Wege gehen ohne Netz.
- **Neu – Karten:** Karte ohne Netz. Unter „Karte ohne Netz“ lädt Karten Länder und Gebiete von OpenAndroMaps über WLAN (oder per USB nach `/sdcard/MP02/karten`) und zeichnet daraus, mit Höhenlinien und markierten Wanderwegen. Das spart Daten, und die Karte ist auch im Funkloch da.
- **Geändert – Karten:** Löschen fragt mit Nein und Ja nach, wie in den anderen Apps, statt „Nochmal 0“ zu verlangen. In der Ersteinrichtung liegt der Hinweis nicht mehr auf dem Suchfeld.
- **Geändert – Karten:** Findet die Suche keinen Ort, fragt sie Photon (komoot), das auch Tippfehler versteht. Der Dienst sieht dann Suchtext, IP-Adresse und die Gegend auf etwa einen Kilometer genau.
- **Neu – Bahn:** Fahrten, D-Ticket, BahnCard und Komfort Check-in als Listen, gelesen aus dem unveränderten DB Navigator (muss installiert sein). In Karten steht bei Verbindungen „Ticket kaufen“. Vor jedem Kauf fragt die App nach. Die Ticketkontrolle zeigt das D-Ticket damit direkt aus dem DB Navigator. Nicht im Paket, nur über `einrichten.sh`.
- **Behoben – Bahn:** Beim Auflegen von der Fahrkarte aus drehte sich ein roter Rahmen mit dem Bildschirm. Er gehört zu Androids Lupe, die den Code vergrößert, und bleibt jetzt verdeckt. Nach dem Entsperren blitzt der DB Navigator nicht mehr auf, und der Code rutscht nach den Angaben nicht mehr zur Seite.
- **Geändert – Bahn:** Verbindungen, Fahrkarten, Kauf und Fahrten sind neu gesetzt, je Bildschirm steht eine Sache groß da. Gekauft ist ein Ticket erst mit Bestätigung der Bahn, sonst steht da „Nicht gekauft“. Fahrkarten, die es noch nicht gibt, sind gekennzeichnet. Der DB Navigator selbst ist nirgends mehr zu sehen, von der Fahrkarte nur der Code. Stornieren fragt einmal und nennt den Betrag, der zurückkommt. Codes füllen fast die ganze Breite und stehen mittig, Punkt wechselt zwischen Ticket und BahnCard, und es erscheint nur ein D-Ticket, das heute gilt. Läuft das Telefon auf Englisch, liest die App jetzt auch die englischen Seiten der Bahn.
- **Geändert – Abstände:** Player, Atemkreis, Wetter und Fahrkartenkontrolle haben eine linke Kante, gleichmäßige Abstände und höchstens zwei Größen für den Text; der Atemkreis berührt die Zeile darüber nicht mehr, der Code zur Kontrolle steht mittig. Auf hohen Bildschirmen strecken sich Kalender und Wetter nicht mehr: Unter dem Monat stehen die Termine des gewählten Tags, unter der Kurve die nächsten Tage.
- **Behoben – Nachrichten, Chat:** Die Uhrzeit im Verlauf folgt der Einstellung für 12 oder 24 Stunden.
- **Geändert – Tastatur:** TT9 hat jetzt die Tasten von Punkts eigener Tastatur. Sternchen öffnet die Tafel mit Sonderzeichen, lang die Emojis, auch in Passwortfeldern. Raute schaltet beim Schreiben groß und klein, sonst zwischen Worterkennung, abc und 123; lang wechselt sie die Sprache. 0 ist nur noch das Leerzeichen, zweimal schnell nach einem Wort wird daraus Punkt und Leerzeichen. 1 geht die Satzzeichen durch, Zurück lang löscht den ganzen Text, hoch und runter wählen Vorschläge. Geladene Wörterbücher bleiben beim Update erhalten.
- **Neu – Persisch:** Chat, Nachrichten und Notizen setzen persische Absätze rechtsbündig, gemischte in richtiger Reihenfolge. In TT9 ergibt die 1 im persischen Wort den Halbabstand, wenn gleich weitergeschrieben wird, sonst die Satzzeichen; ی und ک stehen vor den arabischen Formen. Persisch wird in den Einstellungen von TT9 eingeschaltet.
- **Neu – Kontakte mit iCloud:** Abgleich über CardDAV um 0 und 12 Uhr, mit der Anmeldung aus dem Kalender. Schreiben nach iCloud ist ab Werk aus und sichert vorher beide Seiten; am Telefon Zusammengeführtes wird auch dort eine Karte. Suche nach Androids Kontaktsuche.
- **Neu – Kalender:** Termine anlegen, ändern und löschen (CalDAV). Notizen stehen im Termin.
- **Neu – Telefon:** Gespräch wie bei Punkt (Name, darunter die Handlungen), Ablehnen mit Vorlage, „Später erinnern“, Nummer blockieren, Grund am Ende mit „Erneut anrufen“, eigene Seite für die Anrufzeiten.
- **Neu – Nachrichten:** Verlauf, Leseseite und Schreibmenü wie bei Punkt, „Inhalt nutzen“, mehrere Empfänger. Wahlweise eine Kopie der SMS auf dem eigenen Server (ab Werk aus, ohne erkannte Einmalcodes).
- **Neu – Zuhause melden:** kuckuck sagt Home Assistant auf Wunsch, ob du zu Hause bist, erkannt am WLAN (ab Werk aus, braucht den eigenen Server).
- **Neu – Hören:** Wiedergabe- und Pausezeichen, Interpret oder Autor unter dem Titel, schneller Weg zur Wiedergabe und zurück, Musik vom Startbildschirm steuern (lang 4/5/6). „Nächster“ und „Voriger Titel“ am Kopfhörer wechseln bei Musik den Titel.
- **Neu – WLAN-Anmeldung:** WLANs mit Anmeldeseite (Zug, Bibliothek, Hotel). Der Ruhebildschirm meldet „WLAN: Anmeldung nötig“; die Seite erscheint als gewöhnliche Liste und lässt sich mit den Tasten bedienen. AGB werden nie von selbst angenommen, nichts wird gespeichert. Danach wird geprüft, ob das Internet geht. Bisher nur im Emulator gelaufen (Android 8.1 mit WebView 61 wie auf dem MP02), mit nachgestellten Seiten.
- **Geändert – Hören:** 4/6 wechselt Titel oder Kapitel, 1/3 springt 30 s (bisher umgekehrt).
- **Behoben – Hören:** Hörbücher aus Audible (M4B) spielten unter Android 8.1 nicht („Wiedergabefehler“), weil im AAC-Kopf ein Bit falsch gesetzt ist. Hören berichtigt es beim Lesen, die Datei bleibt unverändert.
- **Neu – Hören:** Kapitel in M4B-Hörbüchern: 4/6 springt zum vorigen und nächsten Kapitel, oben stehen Nummer und Name. Die Stelle in der Datei hält jetzt auch, wenn Android die App nach einem Dateiwechsel in der Pause beendet, beim Ausschalten und nach einem Wiedergabefehler; ein zu Ende gehörtes Buch beginnt wieder vorn.
- **Geändert:** Lautstärke überall nur als große Zahl; Einstellungen, Wetter, Chat, Notizen, Wecker und Schlafenszeit näher an Punkts Gestaltung; „Guten Morgen“ zeigt Uhr, Gruß und Wetter, Termine mit runter. Ein einzelner Wecker wird wie bei Punkt ohne Rückfrage gelöscht.
- **Durchsicht:** Der Wecker hält Musik und Klangraum an und bleibt bei einem Anruf still; ein von Apple abgelehntes Passwort wird am Startbildschirm gemeldet statt still zu scheitern; ein Ticket ohne lesbaren Code hält die anderen nicht mehr auf und wird wieder versucht; Chat übernimmt eine neue Serveradresse nur mit eigenem Schlüssel; die Einrichtung öffnet jede App mit Hintergrundarbeit einmal, damit Wecker, Termine und Chat nach einem Neustart ankommen; SMS-Kopie beginnt nach Aus und Ein von vorn.
- **Neu – Schnellzugriff:** * lang zeigt sofort den Code für die Fahrkartenkontrolle, Zurück lang das zuletzt Gehörte. Beides und Zurück zur laufenden Wiedergabe gehen auch bei gesperrtem Telefon.
- **Neu – Chat:** Archiv als eigene Liste, Hinweis bei fehlender Verbindung.
- **Behoben:** Stille beim Titelwechsel auf dem MP02; Bildschirm geht beim Wecken wieder an; ein Druck auf die Mitteltaste löst nur noch einmal aus; zu früh getippte Tasten landen nicht mehr als Ziffer im Text; das MP02 bleibt hochkant.
- **Behoben – „Nicht stören“ am MP02:** Ruhemodus („nur Favoriten“) und Schlafenszeit schalten jetzt wirklich stumm. Android verwirft die Freigabe dafür auf dem MP02; das Umschalten übernimmt der Startbildschirm. Nach einer Neueinrichtung einmal neu starten.
- **Behoben (Entsperren):** An manchen MP02 verweigert der Bootloader `fastboot boot` (und damit lk2nd) mit „unlock device to use this command“, obwohl er `unlocked: yes` meldet: ein zweites Schloss, „critical unlocked“, ist noch zu. `entsperren.sh` zeigt jetzt beide Schlösser, versucht zuerst lk2nd und öffnet das zweite (`fastboot flashing unlock_critical`) nur, wenn der Bootloader wirklich verweigert, wartet nach jedem Löschen, bis „OEM-Entsperrung“ wieder an ist, und `sicher.sh` nennt die Ursache statt „lk2nd startete nicht“. Der Fenster-Assistent prüft dasselbe vor dem Aufspielen und meldet nicht mehr „Aufspielen fehlgeschlagen“, wenn nichts aufgespielt wurde. Das neue `entsperren.sh` lief bisher nur gegen ein nachgestelltes Telefon, als Ganzes an keinem Gerät.
- **Neu (MP02, wählbar, belegt auf einem Gerät):** WLAN-Call. Der Assistent kann vor dem Aufspielen drei Zeilen in die `build.prop` des eigenen `system.img` eintragen (`sys/wlancall.sh`) und schaltet danach die Einstellung ein. Mit deutscher Telekom über WLAN angemeldet und telefoniert, auch nach einem Neustart; braucht WLAN ab etwa −73 dBm. Ins Modem wird nichts geschrieben. Andere Anbieter, Notrufe über WLAN und eine frische Installation aus dem Abbild sind ungeprüft. Wieder aus mit `deinstallieren.sh`. **Von einem so geänderten Abbild ist noch kein Telefon gestartet**; Rückweg: `zurueck.sh`, bei hängendem Start `retten.sh`.
- **Geändert (Assistent, Entsperren, Rückweg, Rettung im Terminal):** Jeder Schritt sagt, was gerade passiert, was am Telefon zu tun ist und wie lange nichts zu sehen sein darf; Pausen zählen herunter. Jeder Fehler sagt, in welchem Zustand das Telefon ist, und nennt den nächsten Befehl mit vollem Pfad. Strg+C sagt, wie es weitergeht. Eine App, die sich nicht aufspielen lässt, wird mit Grund genannt und am Ende noch einmal aufgeführt. Die Schritte beim Entsperren selbst sind unverändert. Anlass war ein Hinweis von quorploop.
- **Behoben (Assistent im Terminal):** Er findet das beigelegte adb und fastboot (`deinstallieren.sh` auch), prüft fastboot, bevor Schritt 4 beginnt, und Strg+C kann das Aufspielen des Systems nicht mehr unterbrechen.
- **Neu:** `unlock.sh`, die englische Fassung von `entsperren.sh` (`--help` erklärt jeden Schritt). `aussehen.sh`: gemeinsames Aussehen für `entsperren.sh`, `zurueck.sh` und den Assistenten im Terminal (Schritte, ✓/!/✕, Drehzeichen, Kästen für Warnungen).
- **Robuster:** Hinweis auf reine Ladekabel beim Warten auf das Telefon; `vdexExtractor` wird aus dem Quelltext gebaut, wenn er fehlt; die Probe-Installation wartet, bis das Telefon zur Ruhe kommt, und hat eine Zeitgrenze.
- **Anleitung:** „Gelernt an einem zweiten MP02“ in ANLEITUNG-SYSTEM.md / SYSTEM-GUIDE.md.
- **Geändert – Anki:** Die Liste zeigt nur die obersten Stapel; ein Stapel mit Unterstapeln öffnet seine eigene Seite, dort lernt „Alle zusammen“ alles darin. Archivstapel sind ausgeblendet.
- **Neu (MP02, experimentell, nur auf ausdrückliche Wahl):** Voller Datenspeicher nach dem Zurücksetzen. Android 8.1 legt /data nach dem Löschen nur mit 1,6 GB statt 13 GB an. `speicher.sh bauen` lässt das Telefon mit seinem eigenen make_f2fs ein leeres Dateisystem in voller Größe erzeugen, `zurueck.sh` spielt es auf die Antwort VOLL hin auf. Auf einem MP02 von Hand gelungen; der Ablauf als Ganzes ist noch an keinem Gerät gelaufen. Ein Werksreset ist keine Abhilfe (ANLEITUNG-SYSTEM.md).
- **Geändert (MP02, Akku):** Der Assistent (Schritt Einstellungen) schaltet drei Dienste von Punkt aus, die nur Akku kosten: den Updater SystemFota (`com.dtinfo.tools`, weckte das Telefon etwa alle 67 Minuten, und ein Update würde das entsperrte System überschreiben), ANT und den Zähler für Punkts alten Startbildschirm. Außerdem schreibt er weniger Protokoll (`persist.log.tag I`). `deinstallieren.sh` schaltet alles wieder ein. An einem MP02 gemessen: der Wecker des Updaters ist danach weg.
- **Geändert – Zurück und Auflegen:** Zurück geht überall genau eine Ebene zurück, auch wenn man die Taste zu lange hält. Im Gespräch legt Zurück nicht mehr auf, es verlässt nur den Bildschirm; beim Klingeln schaltet es den Ton aus. Aus der Karte kommt man auch mit gewählter Verbindung wieder hinaus. In Nachrichten und Chat führt Zurück aus dem Verlauf zur Liste. Vom Startbildschirm öffnet Zurück die Wiedergabe erst nach kurzer Ruhe. Entwürfe und Schlummern überstehen das Auflegen.
- **Neu (MP02, Systemabbild):** `sys/auflegen.sh` (im Repo, nicht im Paket) behebt, dass Punkts System beim Auflegen auch den Startbildschirm von kuckuck beendet.
- **Behoben – andere Telefone:** Der Atemkreis in Fokus ist auf hohen Bildschirmen nicht mehr abgeschnitten; „Guten Morgen“ zeigt auch Termine mit langem Titel, nicht nur deren Uhrzeit.
- **Doku:** README und Website überarbeitet: aktuelle Bildschirmfotos für das MP02 und für 480×640, 640×960 und 720×1280, deutsch und englisch, alle Apps und Funktionen beschrieben.
- **Neu – Akkuprotokoll:** Einstellungen › Anzeige › Akkuprotokoll (ab Werk aus) schreibt eine Zeile je Prozent und beim An- und Abstecken: Stand, Strom, Temperatur, Schirmzeit, Gespräche, Daten und benutzte Apps. Es weckt das Telefon nie, und die Datei bleibt auf dem Telefon (`Android/data/de.schlenstedt.mp02.helfer/files/akku.csv`).
- **Vorbereitet (MP02), noch nicht nutzbar:** Schonendes Laden mit Halt bei 80 %. Die Seite der Apps ist da, bleibt aber unsichtbar: Sie braucht einen kleinen Dienst im Systemabbild, der nicht zu kuckuck gehört und auf keinem Telefon getestet ist. Am Laden ändert sich nichts.
- **Neu (MP02, Akku):** Der Assistent prüft vor dem Vergeben der Berechtigungen auf die BIDE-Startverklemmung. Beim Einschalten nimmt BlackBerrys BIDE-App einen Schnappschuss; trifft er KeyChain, wartet ein Systemthread für immer: das Telefon schläft nie mehr (gemessen: CPU 100 % wach, 1,8 %/h bei dunklem Bildschirm), der Abgleich steht, und danach vergebene Berechtigungen sind beim nächsten Start weg. Findet er sie, fragt der Assistent, ob er Androids Oberfläche einmal neu starten soll (der Bildschirm friert dabei etwa 1,5 Minuten ein; das Telefon selbst startet nicht neu), das löst es bis zum nächsten Einschalten. Ohne Ja sorgt er nur dafür, dass die Berechtigungen gespeichert werden.
- **Neu (MP02, experimentell, nur auf ausdrückliche Wahl):** Schritt 4 kann die BIDE-App aus dem Systemabbild entfernen (`sys/ohnebide.sh`), dann tritt die Verklemmung nicht mehr auf: gemessen 0,9 % CPU wach bei dunklem Bildschirm. Kern-Teil und Systemdienst bleiben. Das Abbild mit BIDE bleibt als `system.img.mitbide` liegen; nach dem Aufspielen beobachtet der Assistent Android 3 Minuten und bietet an, es zurückzuspielen, wenn Android nicht stabil läuft (Daten bleiben). Das Entfernen der App ist an einem MP02 seit dem 22.12.2026 von Hand erprobt. **Ungetestet:** dieser Schritt des Assistenten ist selbst noch an keinem Gerät gelaufen.
- **Geändert – Bedienung aus einem Guss (Beginn):** Die Liste liest hoch/runter, Mitteltaste, Zurück und die Rückfrage jetzt selbst, statt dass jede App das von Hand verdrahtet; ein Druck gilt dabei einmal. Zuerst im Diktat. Nach der UI-Bibliothek [mp02-ui](https://git.brokenpipes.de/mp02/ui) von quorploop (GPLv3), einem Umbau unserer gemeinsamen Bausteine, hier in die bestehende Liste zurückgeholt. Aussehen unverändert wie bei Punkt.

## 2.2.1 – 22.12.2026
- **Behoben (MP02, wichtig):** `zurueck.sh` löschte cache nur. Das MP02 legt cache nicht selbst an, der Start blieb danach beim ersten Punkt-Bild stehen. Jetzt wird cache als ext4 neu angelegt und zurückgelesen.
- **Neu (MP02):** `retten.sh` für ein hängendes MP02: zeigt die Tastenkombination für Fastboot (an einem Gerät beobachtet), liest boot und cache aus, legt cache neu an und löscht auf ausdrücklichen Wunsch userdata. Am echten MP02 so von Hand gelungen; das Skript selbst lief bisher nur gegen eine Attrappe.
- **Geändert:** `entsperren.sh` sichert zusätzlich den Anfang der boot-Partition (`boot-anfang.img`), den lk2nd ausblendet. `mke2fs` liegt dem Paket bei.
- **Wer betroffen ist:** `zurueck.sh` aus 2.0.1 bis 2.2 bitte nicht mehr benutzen. Wer es schon benutzt hat und dessen MP02 normal startet, muss nichts tun. Bleibt das Telefon beim ersten Punkt-Bild stehen: dieses Paket laden und `retten.sh` (am Mac „MP02 retten“) starten. Die Apps sind gegenüber 2.2 unverändert.

## 2.2 – 18.12.2026
- **Neu (andere Telefone, Vorschau, nur im Emulator erprobt):** Die eigenen Apps des Telefons stehen alphabetisch im Ordner Anwendungen; # im Ordner holt eine App ins Menü und wieder heraus.
- **Neu (Installer, andere Telefone):** fragt nach, wenn das Telefon schon eine eigene Musik-, Kalender-, Wecker- oder Wetter-App hat (kuckuck dazu oder nur die vorhandene); erkennt eine Netzsperre für Apps (`restricted_networking_mode`) und hebt sie auf Wunsch auf; merkt sich die bisherige Telefon- und SMS-App. `deinstallieren.sh` macht all das rückgängig.
- **Behoben:** Mitgelieferte fremde Apps werden gegen den Prozessor des Telefons geprüft; AnkiDroid (nur 32 Bit) wird mit Hinweis übersprungen statt mit Fehlermeldung.
- **Geändert:** Hören – Musikalben beginnen bei Titel 1 (#14), Lautstärke mit hoch/runter im Player (#11), beides von remowashere. Verbesserungen am Entsperren (#12) von quorploop.
- MP02: unverändert.
## 2.1.1 – 17.12.2026
- **Neu (andere Telefone):** Statusbalken mit Uhrzeit, WLAN, Empfangspunkten und Akku in den zwei Grautönen; Ruhebildschirm wie bei Punkt (Zahl im Kreis, Glocke vor dem Wecker); wahlweise Wetter oder Weltuhr (Einstellungen › Anzeige › Ruhebildschirm); Hinweise als Zahl im Kreis oder Signalpunkt.
- **Behoben:** keine angeschnittenen Zeilen oben und unten in Listen auf anderen Telefonen.
- **Doku:** Beispieltelefone (ungetestet) im README.

## 2.1 – 17.12.2026
- **Neu:** Chat mit offener Leitung (sofort zustellen, dazwischen schlafen; Schalter unter Töne); Rauschfilter für Sprachnachrichten und Diktat; Kontakte im Chat (Namen, Anruftaste), Kalender (Geburtstage) und Karte (Adresse als Ziel).
- **Geändert (andere Telefone):** schlichter Statusbalken, ruhigerer Ruhebildschirm, Rechner-Befehle im Zeilenraster; „Listen“ heißt auf Englisch „Audio“.
- **Gateway:** Wartezeit einstellbar (`MP02GW_WAIT_MAX`).

## 2.0.3 – 16.12.2026
- **Neu:** Der Assistent bietet das Entsperren des MP02 an (`entsperren.sh`, Skripte aus dem Fork von remowasheres Arbeit) – experimentell, löscht alle Daten.
- **Absicherung:** Firmware muss zur Sicherung passen, nur 1 Byte in `services.jar`, Akku ≥ 70 %, lk2nd-Prüfsumme.

## 2.0.2 – 16.12.2026
- **Geändert:** README und Anleitungen zuerst auf Englisch, Deutsch bleibt.
- **Behoben:** Nachrichten – „Nachricht nicht gesendet“ und „Wird gesendet…“ folgen der Telefonsprache.

## 2.0.1 – 16.12.2026
- **Absicherung:** Die optionale System-Reparatur spielt nur mit vollständiger Sicherung, Akku > 50 %, OEM-Entsperrung und laufendem lk2nd auf.
- **Neu:** `zurueck.sh` spielt die Sicherung zurück und löscht die Daten in einem Schritt.

## 2.0 – 16.12.2026
- **Neu:** Name kuckuck; Installer in drei Stufen (Punkt repariert / Apps nach Wahl / Extras).
- **Geändert:** Jeder Bildschirm mit Punkts Original verglichen; Menüs und Tasten folgen ihm (Rechner, Timer, Wählen, Anrufliste, Nachrichten, Notizen, Listen).
- **Neu:** Wetter-Startseite wie Punkts Weltuhr, 24-Stunden-Kurve mit Regen, 10 Tage; Karte in den Farben des Telefons, Etappen einzeln, Fußweg dreht mit.

## 1.4 – 14.12.2026
- **Geändert:** Einstellungen in Punkts Reihenfolge; TT9-Tastatur im Punkt-Look; pulsierender Punkt statt Ladetexten.
- **Neu:** Verbindungen ab Zuhause ohne GPS; GPS-Starthilfe; Tickets aus einem Bildschirmfoto; Wallet-Tickets frischen sich auf; Weltuhr wieder im Wecker; Anmeldungen am Mac tippen.
- **Behoben:** Standard-Telefon-App bleibt gesetzt.

## 1.3 – 14.12.2026
- **Neu:** Chat über eigene Matrix-Gateway (remowashere, #6, #7); Fenster folgen dem Farbschema (Grün / Schwarz / Hell); TT9 im Paket und als Tastatur gesetzt.

## 1.2 – 14.12.2026
- **Geändert:** Karten und Abfahrten in einer App; alle Apps und der Assistent auf Deutsch und Englisch.

## 1.1 – 14.12.2026
- **Neu:** Zuhause in der Karte (0), geteilte Position, erste Apps zweisprachig.
- **Behoben:** Funde aus der Durchsicht des ganzen Pakets.

## 1.0 – 14.12.2026
- Erste Vorschau: die Punkt-Reparaturen und die neuen Apps, Einrichtungsassistent für den Mac.
