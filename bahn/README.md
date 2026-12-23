# Bahn

Eigene Oberfläche im Punkt-Look für den DB Navigator: Fahrten, D-Ticket, BahnCard, Komfort Check-in, dazu der Kauf einer Verbindung aus Karten. Der DB Navigator läuft unverändert dahinter; `Dienst` (Bedienungshilfe) liest ihn aus und drückt.

## Einrichten
- DB Navigator installieren (Originalsignatur prüfen), dann `bahn/build.sh` und `einrichten.sh`; das schaltet die Bedienungshilfe zusätzlich zum Tastendienst des Helfers ein.
- Von Hand **anhängen**, nicht ersetzen, sonst fällt der Tastendienst aus:
  `settings put secure enabled_accessibility_services de.schlenstedt.mp02.helfer/.Tasten:de.schlenstedt.mp02.bahn/.Dienst`
- Die App nicht zwangsweise beenden (`am force-stop`): Android 8.1 bindet den Dienst danach erst nach einem Neustart wieder.
- Zur Anmeldung öffnet der DB Navigator den Browser (Fennec); die Liste tritt dann zur Seite.

## Regeln
- Kein Kauf ohne Rückfrage: jede Schaltfläche mit kaufen, buchen, zahlen, bestellen oder einlösen fragt vorher (deutsch und englisch), *Nein* steht vorn. Das Ja gilt nur, solange Schaltfläche und Preis dieselben sind. Stehen mehrere Preise da und kein Gesamtpreis, fragt sie ohne Betrag. Auch vor „Reservieren“, „Bestätigen“ und auf Bezahlseiten vor jedem Druck fragt sie: „Ticket kaufen?“
- Als gekauft gilt ein Ticket nur, wenn die Bahn eine Auftragsnummer zeigt (`Seiten.urteil`). Dann steht die neue Fahrt da, und Zurück führt nach Karten. Sonst steht groß *Nicht gekauft* oder, wenn die Bahn nicht antwortet, *Nicht bestätigt*.
- Die Prüfseite überspringt die App: „Weiter zur Zahlung“ ist der einzige Knopf einer Bezahlseite, den sie selbst drückt, und nur bei genau dieser Aufschrift. Gefragt wird einmal, vor dem Kaufknopf. Auf der Zahlungsseite rollt die App selbst bis zu diesem Knopf und zeigt dann Fahrt, Preis, Tarif, Bedingungen und Zahlungsart; OK auf der Zahlungsart zeigt die ganze Seite der Bahn.
- Stornieren steht unter *Weitere Aktionen* einer Fahrt. Jeder Knopf, der wirklich storniert, fragt vorher „Fahrt stornieren?“.
- Verbindungen zeigen nur Verbindungen; hoch am ersten Eintrag lädt frühere, runter am letzten spätere. Angebote stehen nach Preis, ohne Zeitkarten und Abos; was noch nicht verkauft wird, ist grau und nicht wählbar.
- Felder im DB Navigator (etwa bei „Auftrag hinzufügen“) füllt die eigene Eingabeseite `Tippen`; die Liste gibt dafür nie Tasten an den DB Navigator weiter, und gespeichert wird nichts.
- Von selbst drückt der Dienst nichts, das Geld kostet, und nichts außerhalb des DB Navigators.
- D-Ticket und BahnCard kommen immer aus dem DB Navigator: Der Dienst blättert unter „Reisen“ zur Karte, öffnet sie und schiebt den Code in die Mitte des Bildschirms (Fahrten: in die Mitte unter den Reitern). Klappt das binnen 30 Sekunden nicht, nachdem er offen ist, zeigt Tickets die gespeicherte Kopie (Extras `zeige`, `kopie`), mit Hinweis.
- Die Ticketkontrolle (\* lang, `tickets/Kontrolle`) geht für das D-Ticket denselben Weg, sofern Dienst und DB Navigator da sind. Über der Sperre zeigt sich der DB Navigator nicht: Ohne PIN schließt sie vorher auf, mit PIN bleibt es bei der Kopie.
- Gehaltene Tasten zählen einmal.
- Der DB Navigator startet außerhalb der Liste der letzten Apps: Auflegen beendet ihn am MP02 sonst jedes Mal, und ein Kaltstart dauert bis zum Code rund 40 Sekunden.
- Solange der Code zu sehen ist, ist der Bildschirm ganz hell und bleibt an.
- Übergabe aus Karten: Extras `von`, `nach`, `zeit` (planmäßige Abfahrt in Millisekunden), `an` (Ankunft). Fährt ein Zug, zählen nur die Züge, ohne Tram und Bus davor und danach. Passen mehrere Verbindungen, entscheidet die Ankunft, sonst wählt man selbst. Keine Übergabe bei FlixBus und FlixTrain.

## Geprüft (23.12.2026)
- Im Emulator, abgemeldet: Startseite; eine Verbindung aus Karten bis zu den Angeboten mit Preis; Prüfseite; Rückfrage, auch direkt nach dem Rollen; Weg zur Anmeldung und zurück; Texteingabe in zwei Felder mit Fehlermeldung; D-Ticket mit einem Testticket.
- Am MP02, angemeldet: Fahrten; D-Ticket (4 bis 7 Sekunden) und Ticket einer Fahrt, Codes ganz im Bild; BahnCard (rund 12 Sekunden, nur an der gemeldeten Lage geprüft, die Seite sperrt Bildschirmfotos); Ticketkontrolle mit \* lang, offen und über der Sperre ohne PIN, ohne Netz; Zurück und Auflegen; „Ticket kaufen“ aus Karten bis zu den Angeboten mit BahnCard-Rabatt und zurück; von einer Verbindung über die Angebote bis vor den Kaufknopf, mit Preis, Tarif und Zahlungsart; Fahrtenliste mit mehreren Fahrten, eine Fahrt mit Reiseplan und Weiteren Aktionen, Zurück auf dieselbe Fahrt.

## Ungeprüft
Echter Kauf: Die Bestätigung und der Weg danach sind nur an einer nachgebauten Kaufstrecke geprüft. Ebenso offen: die Stornierung (die Seite dafür und die Rückfrage), die Ansicht der ganzen Zahlungsseite, Komfort Check-in während einer Fahrt, Reservieren und Bestätigen, die englische Fassung.
