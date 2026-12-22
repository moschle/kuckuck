# MP02 – Tastenkürzel

*English: [GUIDE.md](GUIDE.md)*

Auch auf dem Telefon: App **Helfer › Tastenkürzel**. Gilt für die eigenen Apps von kuckuck (Startbildschirm, Telefon, Kontakte, Nachrichten, Wecker, Notizen ersetzen Punkts Apps).

**Überall gleich:** Punkt = öffnen/bestätigen bzw. Menü · Zurück = eine Ebene hoch · # = neu bzw. suchen · * = neu laden/abgleichen · Löschen: 0 zweimal, in Nachrichten/Notizen/Kontakten/Wecker 0 bzw. Menü „Löschen“ mit Rückfrage (Nein steht zuerst).

## Ersteinrichtung
Startet nach dem Aufspielen einmal von selbst (danach: Menü › **Ersteinrichtung**). Zehn Schritte, jeder öffnet die vorhandene Stelle: Zeitzone und Uhrzeit · WLAN · Zuhause (Karten: Adresse eintippen, Punkt sucht, 0 speichert) · Wetter-Orte · Kalender (Apple-ID und App-Passwort) · Kontakte- und Kalender-Abgleich (DAVx5, falls installiert) · Kurzwahl · Wecker und Schlafenszeit · Anki (AnkiWeb-Anmeldung, falls installiert) · Farben.
Punkt = öffnen · Zurück oder „Später“ = überspringen · nach der Rückkehr kommt der nächste Schritt. Am Ende steht `/sdcard/MP02/eingerichtet.txt`.

## Startbildschirm
Eigener Startbildschirm, aufgebaut wie der von Punkt.

| Taste | Wirkung |
|---|---|
| Punkt | Menü |
| hoch | Statusmenü (Netz, Akku, Lautlos, Flugmodus, Bluetooth, Wi-Fi, Helfer, Startseite); dort Punkt = schalten, Punkt lang = Einstellungen dazu |
| runter | Benachrichtigungen (verpasste Anrufe, neue Nachrichten, Benachrichtigungen von Apps, nächster Wecker); Punkt öffnet den Eintrag |
| Ziffer, * oder # | Wählen beginnen |
| 0 lang | + für Auslandsnummern |
| 1 lang | Mailbox anrufen |
| 2 bis 9 lang | Kurzwahl (in Kontakte › Nummer › „Kurzwahl festlegen“) |
| # lang | Lautlos an/aus |
| Annehmen-Taste | Anrufliste; während eines Gesprächs: zurück zum Anruf |
| Zurück | während eines Gesprächs: zurück zum Anruf |

**Einstellungen der Startseite** (hoch › Startseite):
- **Menü:** je App *Oben*, *In Anwendungen* oder *Ausgeblendet*. *Verschieben* ändert die Reihenfolge der Apps oben: hoch/runter verschiebt, Punkt beendet. Neu installierte Apps erscheinen in *Anwendungen*.
- **Benachrichtigungen:** je App an oder aus. Selbst installierte Apps sind anfangs an, vorinstallierte aus. Den Zugriff erteilt die Einrichtung; auf dem MP02 gilt er ab dem nächsten Neustart.

## Telefon (Anrufliste und Wählfeld)
Punkt Auswahl zum Anruf (Anrufen, Nachricht senden, Nummer speichern bzw. Kontakt anzeigen, Löschen) · Annehmen-Taste sofort anrufen · Ziffer öffnet das Wählfeld
**Wählfeld:** runter Auswahl (Anrufen, Nachricht senden, Nummer speichern) · Zurück letzte Ziffer löschen, lang = alles · 0 lang + · * lang Pause (,) · # lang Warten (;) · 2–9 lang bei leerem Feld Kurzwahl · Annehmen-Taste bei leerem Feld holt die zuletzt gewählte Nummer

## Im Gespräch
| Taste | Wirkung |
|---|---|
| Annehmen-Taste kurz | annehmen |
| Annehmen-Taste lang | annehmen auf Lautsprecher; im Gespräch: Lautsprecher an/aus |
| Zurück | ablehnen bzw. auflegen |
| hoch / runter | Lautstärke (beim Klingeln: Auswahl Annehmen/Ablehnen/Klingeln aus) |
| Punkt | Auswahl öffnen (Lautsprecher, Stumm, Halten, Anruf hinzufügen, Auflegen), dann hoch/runter und Punkt |
| * lang | stumm an/aus |
| Ziffer, * , # | Tastentöne (z. B. für Ansagen „drücken Sie 1“) |
| ans Ohr (H) | Bildschirm aus, Tasten gesperrt; herunternehmen = wieder an |
| Hochheben (H) | annehmen – nur wenn im Helfer eingeschaltet |

(H) = macht der Helfer. Mit Punkts altem Telefon statt unserem gilt: 2× hoch zeigt die Lautstärke, Annehmen-Taste kurz im Gespräch hält.

## Kontakte
Punkt Kontakt öffnen · Ziffern suchen über die Tastenbuchstaben (2 = abc …), Zurück kürzt die Suche · Annehmen-Taste anrufen · # Nachricht schreiben · Punkt auf einer Nummer: Anrufen, Nachricht senden, Kurzwahl festlegen · oben im Menü: Neuer Kontakt, Meine Nummer, Kurzwahl · im Kontakt oben: Löschen (fragt nach), Favorit, Bearbeiten

## Nachrichten
Punkt Konversation öffnen bzw. Menü zur Nachricht (Antworten, Weiterleiten, Als Notiz speichern, Anrufen, Löschen) · # neue Nachricht bzw. antworten · 0 Konversation löschen (fragt nach) · Annehmen-Taste anrufen
**Schreiben:** Punkt senden · runter am Ende: Menü (Senden an, Als Entwurf speichern, Empfänger bearbeiten, Vorlage) · hoch am Anfang oder Zurück: zurück zu den Nachrichten, der Text bleibt als Entwurf · Vorlagen: 0 löscht eine Vorlage (fragt nach)

## Notizen
Punkt lesen bzw. Menü (Bearbeiten, Als SMS senden, Löschen) · # neue Notiz bzw. bearbeiten · 0 Notiz löschen (fragt nach) · hoch/runter blättern · **Schreiben:** Punkt oder runter am Ende Menü (Speichern, Löschen), Zurück speichert · Dateien: `/sdcard/Notizen/*.txt`

## Hören
Punkt oder 5 Start/Pause · 4/6 30 s zurück/vor · 1/3 Kapitel · 7/9 Tempo · 8 Schlaf-Timer (mehrmals: 15/30/45/60 min) · Podcasts: * neu laden, # Folge laden · Aufruf mit Extra `schlaf` (Minuten) spielt das zuletzt Gehörte mit Schlaf-Timer (Schlafenszeit im Wecker)

## Karten
Karte, Fußwege, Bus und Bahn und Abfahrtstafeln in einer App (früher „Karte“ und „Abfahrten“).
**Karte:** Pfeile verschieben · 1/3 kleiner/größer · 5 oder * zu mir · # Ort oder Haltestelle suchen · 2 Haltestellen (gemerkte und „In der Nähe“) · 0 nach Hause (zu Fuß oder mit Bus und Bahn, wie zuletzt gewählt) · 7 wechselt zwischen zu Fuß und Bus und Bahn · 0 zweimal Weg löschen
**Treffer:** Punkt = Menü: Zu Fuß, Mit Bus und Bahn, Abfahrten hier (bei Haltestellen), Als Zuhause speichern · 0 = gleich als Zuhause speichern
**Bus und Bahn:** Verbindungen vom Standort zum Ziel (Abfahrt, Ankunft, Dauer, Umstiege) · Punkt zeigt die Verbindung auf der Karte: Fußwege gepunktet, Fahrten durchgezogen mit Linie, Halte als Punkte; unten die nächste Anweisung („In 240 m: Haltestelle …“, während der Fahrt „Noch 3 Halte, dann aussteigen“) · auf der Karte 4/6 frühere/spätere Verbindung, 5 Rückfahrt, Punkt Abschnitte · in der Liste 4/6 früher/später, 5 Rückfahrt, * neu
**Fußweg:** Punkt = Weg als Liste · **Tafel:** * oder Punkt neu laden (läuft nur, solange sie zu sehen ist: alle 60 s) · Haltestellen: 0 zweimal entfernen
GPS nur, solange die App offen ist. Die zuletzt bestimmte Position teilen sich Karten und Wetter (`/sdcard/MP02/ort.txt`), das Zuhause alle Apps (`/sdcard/MP02/zuhause.txt`).

## Kalender
hoch/runter Tag · 2/8 Woche · 1/3 Monat · 0 heute · Punkt Tag öffnen · * abgleichen · # im Termin mit Ort: Verbindung dorthin (Karten) · 5 im Termin mit Ort: Ort auf der Karte suchen

## Listen
Punkt öffnen bzw. abhaken · # neuer Eintrag · 0 zweimal Erledigtes entfernen · * neu laden

## Anki
Die Liste zeigt nur die obersten Stapel, rechts die Zahl der Karten für heute. Punkt lernt einen Stapel. Hat er Unterstapel, öffnet Punkt seine Seite: „Alle zusammen“ lernt alles darin, darunter stehen die einzelnen Unterstapel; Zurück führt eine Ebene höher. Stapel namens „Archiv“ oder „Archive“ werden nicht angezeigt, an ihnen ändert sich nichts.
Punkt lernen bzw. Antwort zeigen · 1–4 nochmal/schwer/gut/leicht · * mit AnkiWeb abgleichen

## Fokus
Punkt starten/Pause/weiter · 4/6 Atemtempo bzw. Zeit · 0 zweimal beenden · Zurück: Liste, Timer läuft weiter
**Klangräume** (H): Punkt Klang spielen/stoppen · 4/6 Schlaf-Timer aus/15/30/45/60 min · 0 ausblenden und stoppen · Zurück: Liste, Klang läuft weiter. Eigene Klänge (ogg/mp3/m4a, z. B. Feldaufnahmen) nach `/sdcard/Klangraeume` legen.

## Wecker
\# neuer Wecker · Punkt auf Wecker: an/aus, Bearbeiten, Löschen · Klingeln: hoch/runter Schlummern/Stopp, Punkt wählt, 0 oder Zurück sofort aus
- **Bearbeiten** (je Wecker, sonst „wie Standard“): Anschwellen (aus/15 s/30 s/60 s/2 min), Vorwecken (leiser Gong 5/10/15 min vorher, zweiter auf halbem Weg), Schlummern (5/9/10/15 min, höchstens 1/2/3/5× oder unbegrenzt), Vibration, Weckton aus `/system/media/audio`
- **Einstellungen**: Standard für alle Wecker und das Wecken der Schlafenszeit; „Guten Morgen“ an/aus. Ersetzt „Sanft wecken“ aus dem Helfer.
- **Schlafenszeit**: Zubettgehen und Aufwachen für Mo–Fr und Sa–So (es zählt der Tag des Aufwachens: Fr→Sa gilt als Wochenende, So→Mo als Werktag). Zur Schlafenszeit Nicht stören (Favoriten und Wiederholer kommen durch, Wecker immer), wahlweise WLAN/Daten aus und Bildschirm dunkel und warm über den Helfer, Erinnerung 30 min vorher, „Einschlafen mit …“ Klangraum oder Hörbuch mit Timer. Zur Aufwachzeit klingelt der Wecker, Nicht stören endet.
- **Guten Morgen** nach dem Wecker (bzw. beim ersten Blick aufs Telefon nach der Aufwachzeit): Gruß, Datum, Wetter, erste Termine, Akku · Punkt schließt. Daten aus `/sdcard/MP02/wetter.txt` (schreibt Wetter beim Laden) und `/sdcard/MP02/heute.txt` (schreibt Kalender beim Abgleich).

## Wetter
1/3 Ort wechseln · 0 Wetter hier · * neu laden

## Tickets und Codes
Punkt: Ticket groß und hell · 0 zweimal entfernen · neue Tickets (.pkpass, PDF, Bildschirmfoto) bzw. Codes (codes.txt) in den Download-Ordner legen

Bahntickets aus Mails (nur mit eigenem Server): Der Server sucht im Postfach nach Fahrkarten der Bahn, sobald die App fragt, also beim Öffnen, bei „Neue Tickets holen“ und viermal am Tag. Er liest nur, die Mails bleiben ungelesen. Andere Tickets, die BahnCard oder das Deutschlandticket: PDF oder Bildschirmfoto an sich selbst mailen, Betreff nur „MP02“. Auf dem Telefon liegt kein Mailzugang.

Im Zug: Punkt zeigt die Fahrkarte, noch einmal Punkt die BahnCard, hoch wieder die Fahrkarte. Runter zeigt die Fahrt mit Zügen, Gleisen und reservierten Plätzen (Stand der Buchung). Name und Gültigkeit von BahnCard und Deutschlandticket stehen im Code; die App erinnert 14 bzw. 3 Tage vor dem Ablauf und noch einmal danach.

„Bahn anrufen“ am Ende der Liste zeigt die Buchungsnummer der Bahn und öffnet sie im Telefon. Eine eigene Nummer, etwa den BahnBonus Statusservice, legst du als `bahn_nummer.txt` in den Datenordner des Servers.

BahnCard 25/50: das Ersatzdokument (PDF) aus dem Kundenkonto auf bahn.de dorthin legen (BahnCard → Details und Rechnungen → „Ersatzdokument anzeigen“). Reisen, die über 14 Tage her sind, stehen unter „Ältere Tickets“; gelöscht wird nichts.

## Claude
Punkt senden · hoch/runter blättern · # neue Frage

## Diktat
Punkt aufnehmen bzw. abspielen · Punkt beendet · 5 Pause/weiter · 4/6 10 s zurück/vor · 0 zweimal löschen · Dateien in „Sprachnotizen“ (per USB am Mac)
