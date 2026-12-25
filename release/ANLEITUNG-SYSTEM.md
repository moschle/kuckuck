# Entsperren und System-Reparaturen (fortgeschritten)

*English: [SYSTEM-GUIDE.md](SYSTEM-GUIDE.md)*

Diese Reparaturen ändern Punkts System selbst. Wir verteilen keine Punkt-Software; die Skripte bauen die
Änderungen in **die Abbilder deines eigenen Telefons**. Voraussetzung: entsperrter Bootloader, lk2nd,
eine Sicherung von `system.img` und `vendor.img` deines Geräts.

## Voraussetzung für alles: Telefon entsperren

Auch die Apps (Stufe 1) brauchen ein entsperrtes Telefon. Punkts Firmware ist ein `user`-Build
(`ro.build.type=user`) und verweigert `adb install` mit `INSTALL_FAILED_NOT_SUPPORT`: Die Sperre sitzt in
`PackageManagerShellCommand.isAllowed()` in `services.jar`. Der Assistent probiert das gleich zu Beginn mit einer
kleinen App aus und hält mit einem Hinweis auf diese Anleitung an, wenn die Sperre noch aktiv ist.

Den ganzen Weg hat **remowashere** herausgefunden und aufgeschrieben (MIT-Lizenz) – vielen Dank:
**https://github.com/remowashere/punkt-mp02-gen1-unlock**

1. Bootloader entsperren.
2. lk2nd für das MP02: lk2nd 23.1, angepasst mit dem Skript `scripts/patch_lk2nd_dtb.py` aus remowasheres Anleitung.
   Unser `lk2nd.img` ist Byte für Byte identisch mit dem Ergebnis dieses Skripts. Prüfen:
   `shasum -a 256 lk2nd.img` (Mac) bzw. `sha256sum lk2nd.img` (Linux) muss ergeben:
   `2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7`
3. Die Installationssperre in `services.jar` aufheben, wie in der Anleitung beschrieben.

**Eingebaut (experimentell):** `entsperren.sh` (der Assistent bietet es an, wenn die Sperre aktiv ist; auf Englisch: `./unlock.sh`)
geht genau diese Schritte mit Prüfung nach jedem Schritt: OEM-Entsperrung prüfen → Bootloader öffnen:
`fastboot flashing unlock` und, nur wenn der Bootloader lk2nd sonst verweigert, `fastboot flashing unlock_critical` (jedes löscht alle Daten) → Vollsicherung
per lk2nd (`sicherung/`: boot, recovery, system, vendor + Prüfsummen) → Sperre in der **Kopie** deines system patchen
(remowasheres Skripte aus dem Fork `moschle/punkt-mp02-gen1-unlock`, Ordner `unlock/`) → aufspielen → Probe-Installation.
Am Rechner nötig: e2fsprogs (`brew install e2fsprogs`), python3; `vdexExtractor` liegt für Macs mit Apple-Chip bei.
Getestet mit Attrappen und der Sicherung eines echten MP02 (Ergebnis Byte für Byte gleich dem am Gerät gelaufenen
Patch); neu ist nur der automatische Ablauf, bitte berichten. Vor dem Aufspielen prüft es zusätzlich: Firmware passt zur
Sicherung, nur services.jar geändert (1 Byte Code), Akku ≥ 70 %, lk2nd-Prüfsumme. Fällt beim Aufspielen von system Strom
oder Kabel aus oder startet Android nicht, hilft `retten.sh` mit einer Tastenkombination für Fastboot, die erst an einem
MP02 beobachtet ist (siehe „Rettung“). Jede Fehlermeldung nennt den nächsten Befehl zum Abtippen.

Danach den Assistenten starten. Die folgenden Reparaturen (Stufe 2) sind weiterhin freiwillig.

### Gelernt an einem zweiten MP02 (22.12.2026, Firmware EU.02.01.0091)

remowasheres Anleitung geht davon aus, dass `fastboot boot` nach dem Entsperren geht. An diesem Telefon ging es nicht.
Was passierte und was die Skripte jetzt tun:

| Anzeichen | Ursache | Abhilfe |
|---|---|---|
| Telefon lädt, der Mac sieht gar kein Gerät (`system_profiler SPUSBDataType` zeigt kein Telefon) | Reines Ladekabel | Datenkabel nehmen. Die Skripte weisen nach 20 s Warten darauf hin. |
| `lk2nd startete nicht`; von Hand: `fastboot boot lk2nd.img` → `FAILED (remote: 'unlock device to use this command')`, obwohl `fastboot getvar unlocked` `yes` sagt | Der Bootloader hat ein **zweites Schloss**. `fastboot oem device-info` zeigt `Device unlocked: true`, aber `Device critical unlocked: false`. An diesem Telefon brauchte `fastboot boot` beide; an anderen genügte Schloss 1. | `fastboot flashing unlock_critical` (löscht das Telefon noch einmal). `entsperren.sh` zeigt beide Schlösser, versucht zuerst lk2nd und öffnet Schloss 2 nur, wenn der Bootloader wirklich verweigert. |
| `fastboot flashing unlock_critical` → `FAILED (remote: 'oem unlock is not allowed')`, `get_unlock_ability: 0` | „OEM-Entsperrung“ ist wieder aus: **jedes** Löschen (Schloss 1 oder 2) schaltet sie aus | Einstellungen › System › Entwickleroptionen › „OEM-Entsperrung“ an. Das Skript wartet, bis sie an ist. |
| `tools/vdexExtractor` fehlt | Die mitgelieferte Datei war verschwunden (Ursache unbekannt) | `entsperren.sh` bietet an, es zu bauen. Von Hand: `git clone https://github.com/anestisb/vdexExtractor && git -C vdexExtractor checkout 78f283b60ab6991fa27eeaff7d7be16409401c08 && make -C vdexExtractor/src CC=clang CFLAGS="-std=gnu99 -O2 -Wno-error -Wno-everything -c"`, dann `vdexExtractor/bin/vdexExtractor` nach `tools/`. Das eigene `make.sh` scheitert an aktuellem clang (`-Werror`, `-Warray-parameter`). |
| `adb install` hängt direkt nach dem ersten Start des gepatchten Systems ohne jede Meldung | Das Telefon ist nach dem ersten Start noch beschäftigt | Das Skript wartet, bis das Telefon 3 Minuten läuft, dann mit Zeitgrenze, bis zu dreimal. |

Reihenfolge, die lief: Schloss 1 (`unlock`) → Telefon neu einrichten, OEM-Entsperrung an → Schloss 2 (`unlock_critical`) →
neu einrichten, OEM-Entsperrung an → `fastboot boot lk2nd.img` → Sicherung → Patch → `fastboot flash system` → mit
`fastboot fetch system` zurücklesen und Byte für Byte vergleichen (gleich) → Neustart (48 s). Ob sich Schloss 2 vor Schloss 1
öffnen lässt (spart ein Löschen), ist nicht ausprobiert. Der Fenster-Assistent (`MP02 einrichten.app`) prüft jetzt vor dem
Aufspielen ebenfalls, ob lk2nd wirklich läuft, nennt Schloss 2, wenn der Bootloader verweigert, und meldet dann „nichts aufgespielt“ statt „Aufspielen fehlgeschlagen“.

## Stufe 2: Reparaturen

**Nur für Fortgeschrittene.** Ein Fehler kann eine Neustartschleife auslösen. Der Weg in Fastboot ohne laufendes
Android ist erst **an einem einzigen MP02 beobachtet** (siehe „Rettung“ unten); verlass dich nicht darauf.

Darum flasht der Assistent nur, wenn alles für den Rückweg bereitliegt:
- Ordner `sicherung/` neben dem Assistenten mit `system.img`, `vendor.img`, `boot.img` vom unveränderten Telefon
  und `pruefsummen.txt` (gleich nach dem Sichern anlegen: `shasum -a 256 system.img vendor.img boot.img > pruefsummen.txt`)
- Akku mindestens 50 %, Telefon am Kabel
- „OEM-Entsperrung“ an (Entwickleroptionen; nach einem Werksreset steht sie wieder auf aus)

**Rückweg nur mit `zurueck.sh`.** Es spielt boot, system und vendor aus `sicherung/` zurück, löscht in derselben
Fastboot-Sitzung userdata und legt cache neu an. Nur system/vendor zurückzuspielen und die Daten zu behalten, kann
eine Neustartschleife auslösen.

### Rettung: das MP02 hängt beim ersten Punkt-Bild

`retten.sh` ist der Weg, der am 22.12.2026 ein hängendes MP02 wieder zum Starten brachte. Es braucht keine
Sicherung und kein laufendes Android, aber einen entsperrten Bootloader.

1. Kabel abziehen. Ein/Aus und die Punkt-Taste zusammen halten, bis das Telefon neu startet.
2. Sofort Zurück, Runter, Adressbuch und 0 gedrückt halten und dabei das Kabel zum Rechner anstecken.
   Der Rechner sieht das Telefon dann als Fastboot-Gerät (an einem MP02 mit EU.02.01.0091 mehrfach so gelungen).
3. `bash retten.sh` starten. Es liest zuerst nur aus und fragt vor jedem Schreiben.

Was es repariert und warum:
- **cache ohne Dateisystem.** Das MP02 legt cache nicht selbst an. Nach einem bloßen `fastboot erase cache` bleibt
  der Start beim ersten Bild stehen. `retten.sh` legt ein leeres ext4 an und liest es zur Kontrolle zurück.
- **userdata**, nur auf ausdrücklichen Wunsch (löscht alle Daten): Die Partition wird gelöscht, nicht formatiert.
  Android legt sie beim nächsten Start selbst an und verschlüsselt sie. `fastboot format userdata` und
  `fastboot -w` vom Rechner aus nicht verwenden.

Nicht selbst machen: `boot.img` aus `sicherung/` ohne lk2nd flashen. Die Sicherung über lk2nd ist 512 KiB kürzer
als die Partition, weil lk2nd deren Anfang ausblendet; ohne lk2nd landet sie an der falschen Stelle.
Der erste Start danach dauert bis zu 10 Minuten, der Bildschirm kann eine Weile schwarz und beleuchtet sein.

### Voller Datenspeicher nach dem Zurücksetzen (experimentell)

Nach `zurueck.sh` hat ein MP02 nur noch rund **1,6 GB** Datenspeicher statt 13 GB. Das ist ein Fehler in Android 8.1:
Beim Neuanlegen von `/data` wird die Größe in der falschen Einheit übergeben, das Dateisystem belegt deshalb nur ein
Achtel der Partition. Das Telefon läuft damit normal, der Platz fehlt aber.

**Ein Werksreset ist keine Abhilfe.** Danach steht die OEM-Entsperrung auf aus, und der Bootloader verweigert
`fastboot boot` und `fastboot flash`, bis sie in einem laufenden Android wieder eingeschaltet ist.

Der Weg dieses Pakets: Das Telefon baut mit seinem eigenen `make_f2fs` ein leeres Dateisystem in voller Größe,
`zurueck.sh` spielt es nach dem Löschen auf. Es wird nichts von Punkt mitgeliefert, das Werkzeug kommt aus der eigenen Sicherung.

1. **Vorher**, solange Android läuft (USB-Debugging an):
   `bash speicher.sh bauen sicherung/system.img sicherung/userdata-leer.simg`
   Das schreibt eine kleine Temporärdatei nach `/data/local/tmp` und löscht sie wieder. Braucht `debugfs` (e2fsprogs).
2. `zurueck.sh` fragt dann, ob der volle Speicher angelegt werden soll. Nur mit der Antwort `VOLL` geschieht es.
   Passt das Abbild nicht zur Partition oder scheitert das Schreiben, bleibt es beim üblichen Weg mit 1,6 GB.
3. Nach dem ersten Start prüfen: `adb shell df /data` soll rund 13 GB zeigen.

**Stand der Erprobung:** Auf einem MP02 der ersten Generation ist genau dieses Abbild von Hand aufgespielt worden
(löschen, schreiben, zurücklesen, starten); Android hat es angenommen und selbst verschlüsselt, auch nach einem
normalen Neustart blieben 13 GB. `speicher.sh packen` liefert aus derselben Eingabe byteweise dasselbe Abbild.
**`speicher.sh bauen` und die Frage in `zurueck.sh` sind als Ganzes noch an keinem Gerät gelaufen.**

**Wenn der Start danach hängt:** Erst 15 Minuten warten, der erste Start verschlüsselt den Speicher. Nimmt der
Kernel das Dateisystem nicht an, legt Android es selbst neu an, dann sind es wieder 1,6 GB. Bleibt das Telefon
trotzdem hängen, gilt dasselbe wie bei jeder anderen Neustartschleife: Android ist nicht erreichbar, und eine
verlässliche Tastenkombination für den Bootloader gibt es nicht. An einem Gerät hat geholfen: Kabel ab, Ein/Aus
und Punkt-Taste halten, bis es neu startet, dann sofort Zurück, Runter, Adressbuch und 0 halten und das Kabel
anstecken. Am selben Gerät landete derselbe Griff einmal in einem Diagnosemodus (der Rechner zeigt „QHSUSB__BULK“);
heraus kommt man mit Ein/Aus und Punkt-Taste, 10 bis 15 Sekunden. Im Bootloader dann `zurueck.sh` ohne `VOLL`.
Wer dieses Risiko nicht tragen will, lässt den Schritt aus.

| Reparatur | Wirkung | Skript |
|---|---|---|
| Touch-Modus aus | erster Tastendruck wird nicht mehr verschluckt | `overlay/system_build.sh` |
| Doze an | Tiefschlaf bei Ruhe (Punkt hatte ihn ganz abgeschaltet) | `overlay/system_build.sh` |
| Akku-Warnung 20 %, dunkelste Helligkeit | | `overlay/system_build.sh` |
| Sperrbildschirm-Uhr minütlich | statt jede Sekunde | `sys/dexwechsel.sh` (SystemUI) |
| Sperrbildschirm meldet sich nur einmal beim Akkuzähler an | statt immer wieder von neuem, was mit der Zeit bremst. **Noch auf keinem Gerät gelaufen** | `sys/sperrbild.sh` (SystemUI) |
| Sperrbildschirm fragt nicht mehr nach der PIN einer entnommenen SIM-Karte | Punkts System verwirft die Meldung, dass die Karte weg ist. **Noch auf keinem Gerät gelaufen** | `sys/simkarte.sh` (SystemUI) |
| Auflegen führt zuverlässig zum Startbildschirm | Punkts System beendet dabei alle Anwendungen und nahm den Startbildschirm von kuckuck mit. Gelaufen auf einem MP02 der 1. Generation | `sys/auflegen.sh` (services.jar) |
| WLAN-Call (wählbar) | Telefonieren über WLAN, wo das Mobilfunknetz schwach ist; der Assistent fragt vor dem Aufspielen und schaltet die Einstellung danach ein (WLAN bevorzugt). `deinstallieren.sh` schaltet es ab, `zurueck.sh` nimmt es mit dem Abbild zurück. Belegt auf einem MP02 mit deutscher Telekom und WLAN ab etwa −73 dBm; andere Anbieter und Notrufe über WLAN ungeprüft. Für Notfälle einen zweiten Weg bereithalten **Von einem so geänderten Abbild ist noch kein Telefon gestartet.** | `sys/wlancall.sh` |
| Startbild von kuckuck: Eule und Schriftzug, der Kuckucksruf beginnt mit dem ersten Bild | liegt dem Paket bei; der Assistent setzt es vor dem Aufspielen ins `system.img`. Ton: Punkts „Koko“, aus dem eigenen Abbild gelesen (braucht ffmpeg, sonst bleibt es stumm) | `sys/startbild.sh` |
| BIDE entfernen (BlackBerry-Prüfdienst, nur die App; experimentell, an einem MP02 von Hand erprobt; *ungetestet*: Schritt 4 ist noch an keinem Gerät gelaufen) | sein Schnappschuss beim Einschalten verklemmt oft KeyChain, das Telefon schläft dann nie (gemessen: CPU 100 % wach, 1,8 %/h bei dunklem Bildschirm; ohne die App 0,9 % wach). Kern-Teil und Systemdienst bleiben: ohne sie startet Android nicht. Der Assistent fragt in Schritt 4, legt `system.img.mitbide` an (dasselbe System mit BIDE, der Rückweg, behält die Daten) und beobachtet Android nach dem Aufspielen 3 Minuten; ist es nicht stabil, bietet er an, das zurückzuspielen. BIDE nie bei laufendem Android abschalten (`pm disable`): das hat ein MP02 abstürzen lassen | `sys/ohnebide.sh` |
| Ruhemodus schaltet mobile Daten ab | braucht Systemrecht für den Helfer | `patch/system_apps.sh` |

Ablauf: Abbild sichern → Skript baut das geänderte Abbild → `sys/system_flash.sh <abbild>` spielt es per lk2nd auf.

## Sprache · Language

Die eigenen Apps von kuckuck folgen der Sprache des Telefons: Deutsch, wenn das Telefon auf Deutsch steht,
sonst Englisch. Dafür ist kein Eingriff ins System nötig.

Punkts eigene Apps (Einstellungen, Kamera, Musik usw.) sind dagegen nur teilweise übersetzt. Die deutschen Texte
dafür kommen als Übersetzungs-Overlay ins Vendor-Abbild (`overlay/vendor_build.sh`, Texte in `overlay/de.json`).
Dieses Overlay wirkt **nur auf Telefonen, die auf Deutsch stehen** – auf englischen Telefonen bleiben Punkts
Apps englisch, das Overlay ist dort überflüssig. Der Assistent (installer.sh) spielt es nicht auf; es gehört zu
den optionalen System-Reparaturen dieser Anleitung.

*English:* the kuckuck apps follow the phone's language (German or English) without any system change.
The German translation overlay for Punkt's own apps (`overlay/vendor_build.sh`, vendor image) only matters on
phones set to German; on English phones it is not needed. The installer does not flash it.
