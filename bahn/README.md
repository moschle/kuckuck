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
- Von selbst drückt der Dienst nichts, das Geld kostet, und nichts außerhalb des DB Navigators.
- D-Ticket und BahnCard kommen zuerst aus Tickets (Extra `zeige`), sonst aus dem DB Navigator.
- Übergabe aus Karten: Extras `von`, `nach`, `zeit` (planmäßige Abfahrt in Millisekunden). Keine Übergabe bei FlixBus und FlixTrain.

## Geprüft (23.12.2026)
- Im Emulator, abgemeldet: Startseite; eine Verbindung aus Karten bis zu den Angeboten mit Preis; Prüfseite; Rückfrage, auch direkt nach dem Rollen; Weg zur Anmeldung und zurück; D-Ticket mit einem Testticket.
- Am MP02, angemeldet: Fahrten, BahnCard, Angebote mit BahnCard-Rabatt, Zahlungsseite bis vor „Jetzt kaufen“.

## Ungeprüft
Echter Kauf (geprüft bis zur Schaltfläche „Jetzt kaufen“), Komfort Check-in während einer Fahrt, Reservieren und Bestätigen, Ticketcodes im DB Navigator, Verbindungen mit Umstieg, die englische Fassung.

Bekannt: Eingabefelder (etwa bei „Auftrag hinzufügen“) nehmen noch keinen Text an; die Liste tritt dort nur zur Seite, bis im DB Navigator eine neue Seite kommt. Solange gehen die Tasten direkt an den DB Navigator, ohne Rückfrage; auf Bezahlseiten bleibt die Liste deshalb stehen und das Feld gesperrt.
