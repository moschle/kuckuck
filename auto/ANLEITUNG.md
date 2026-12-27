# Autoansicht testen (Versuch)

Karten und Hören erscheinen auf dem Autoradio: links die Karte, daneben die Musik. Dafür braucht das Telefon zusätzlich die freie App [AARE](https://github.com/prototux/AARE). Sie spricht mit dem Radio wie Android Auto, kommt aber ohne Google auf dem Telefon aus.

**Das ist ein früher Versuch.** Er lief bisher auf einem MP02 mit einem nachgestellten Radio am Computer, aber **noch in keinem Auto**.

## Bitte vorher lesen

- **Dein Radio kann AARE ablehnen.** Viele eingebaute Radios lassen nur Googles eigenes Zertifikat zu. AARE führt eine [Liste geprüfter Autos](https://github.com/prototux/AARE/wiki/Tested-head-units): Von 78 gingen 32, 24 mit Einschränkungen, 22 nicht (Stand 27.12.2026). Kommt dein Radio dort nicht vor, hilft nur Ausprobieren.
- **Über das Kabel kommt nur das Bild, kein Ton.** Für Ton koppelst du das Telefon zusätzlich per Bluetooth mit dem Radio. Ob dein Radio beides zugleich kann, musst du ausprobieren.
- **Karten sagt nichts an.** Abbiegen steht nur auf dem Bildschirm.
- **Verkehr gibt es nur auf deutschen Autobahnen:** Stau, Unfälle und Sperrungen der Autobahn GmbH. In der Stadt kennt Karten keinen Stau.
- **Stell alles im Stand ein** und verlass dich nicht auf den Weg. Es gelten die Schilder.

## Was du brauchst

- ein MP02 mit kuckuck 2.3.3 und einen Computer mit `adb`
- ein Radio mit Android Auto über USB und ein Datenkabel
- eine geladene Karte deiner Gegend: Karten › Karte ohne Netz. Nur daraus kommen Tankstellen, Parkplätze und Cafés
- Internet für den Weg. Karten fragt dafür einen Server von OpenStreetMap Deutschland, ersatzweise Transitous. Diese erfahren Start, Ziel und Fahrtrichtung.

## Aufspielen

1. Lade `aare-1.6.0.apk` von der [Seite von AARE](https://github.com/prototux/AARE/releases/tag/v1.6.0).
2. Spiel die drei Apps auf:

   ```bash
   adb install -r karte.apk
   adb install -r hoeren.apk
   adb install -r aare-1.6.0.apk
   ```

3. Öffne auf dem Telefon einmal Karten und erlaube den Standort, dann einmal Hören.
4. Öffne einmal AARE. Unter „Einrichtung abschließen“ musst du nichts erlauben: Mikrofon, Kontakte, Anrufe, Kalender und Benachrichtigungen braucht dieser Versuch nicht. Auch „Autoaudio“ lässt du aus.

Ziele legst du am Telefon an: Im Auto stehen Zuhause und die letzten Ziele aus Karten.

## Im Auto

1. Steck das Telefon an den USB-Anschluss für Android Auto.
2. Beim ersten Mal steht auf dem Telefon in AARE „Dieser Head Unit vertrauen“. Geh mit den Pfeiltasten darauf, bestätige und steck es noch einmal an.
3. Schließ am Radio den Hinweis „Autoaudio“ und wähle Karten, falls die Startseite nach deiner Karten-App fragt.
4. Schöner sieht es dunkel aus: Apps › Einstellungen › Farben › Dunkel.
5. Tippe links in der Leiste auf Karten und wähle ein Ziel.

Reißt die Verbindung ab, geht die Fahrt nach dem Anstecken weiter, bis zu 30 Minuten lang.

## Bitte melden

Schreib in ein [Issue](https://github.com/moschle/kuckuck/issues/new/choose): Auto, Baujahr und Radio, ob ein Bild kam, ob Ton über Bluetooth lief, ob das eigene Programm des Radios weiterspielte und was nicht stimmte. Lehnt das Radio ab, hilft auch der Wortlaut seiner Meldung. **Lass Fotos weg, auf denen dein Zuhause oder dein Weg zu sehen ist.**

## Zurück zur normalen Fassung

„Aktualisieren“ lässt die Testfassungen in Ruhe. Du bekommst also auch keine neuen Fassungen von Karten und Hören, bis du zurückwechselst: Spiel dafür kuckuck mit dem Assistenten am Computer neu auf. Ziele, Karten und Musik bleiben. AARE entfernst du mit `adb uninstall net.prototux.aare`.

## Noch ungeprüft

Echte Radios, Ton über Bluetooth neben dem Bild, eine echte Fahrt, andere Telefone als das MP02, andere Auflösungen als 800 × 480, kabellose Verbindung, Podcasts im Auto und der Akku bei langer Fahrt.
