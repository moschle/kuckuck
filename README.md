# kuckuck – own software for the Punkt MP02 (1st generation)

*Deutsch: [README.de.md](README.de.md)*

Goal: keep Punkt's design (layout, sounds, dove), replace Punkt's buggy apps with our own lean ones and add new
ones ("kuckuck", formerly "MP02 Rebirth"). Guiding rule: as little battery use as possible – nothing runs in the
background that doesn't have to. Also runs as a plain app package on other Android keypad phones (preview).

**Download and website:** https://moschle.github.io/kuckuck/ · releases: https://github.com/moschle/kuckuck/releases
The apps follow the phone's language (English, or German if the phone is set to German); the setup assistant
follows the computer's language. Key shortcuts: [GUIDE.md](GUIDE.md).

**On the MP02** (320×240, emulator screenshots of the current version with sample data; bottom row: background and signal colours):

<table>
<tr><td><img src="site/bilder/en/start.png" width="200" alt="Home screen"><br><sub>Home screen</sub></td><td><img src="site/bilder/en/menue.png" width="200" alt="Menu"><br><sub>Menu</sub></td><td><img src="site/bilder/en/telefon.png" width="200" alt="Call log"><br><sub>Call log</sub></td><td><img src="site/bilder/en/faden.png" width="200" alt="Messages"><br><sub>Messages</sub></td></tr>
<tr><td><img src="site/bilder/en/kontakte.png" width="200" alt="Contacts"><br><sub>Contacts</sub></td><td><img src="site/bilder/en/uhr.png" width="200" alt="Clock"><br><sub>Clock</sub></td><td><img src="site/bilder/en/wetter.png" width="200" alt="Weather"><br><sub>Weather</sub></td><td><img src="site/bilder/en/karte.png" width="200" alt="Map"><br><sub>Map</sub></td></tr>
<tr><td><img src="site/bilder/en/fahrt.png" width="200" alt="By bus and train"><br><sub>By bus and train</sub></td><td><img src="site/bilder/en/hoeren.png" width="200" alt="Audio"><br><sub>Audio</sub></td><td><img src="site/bilder/en/notizen.png" width="200" alt="Notes"><br><sub>Notes</sub></td><td><img src="site/bilder/en/kalender.png" width="200" alt="Calendar"><br><sub>Calendar</sub></td></tr>
<tr><td><img src="site/bilder/en/farbe_gruen_weiss.png" width="200" alt="Punkt green, signal white"><br><sub>Punkt green, signal white</sub></td><td><img src="site/bilder/en/farbe_schwarz_bernstein.png" width="200" alt="Black, amber"><br><sub>Black, amber</sub></td><td><img src="site/bilder/en/farbe_schwarz_blau.png" width="200" alt="Black, blue"><br><sub>Black, blue</sub></td><td><img src="site/bilder/en/farbe_hell.png" width="200" alt="Light, signal green"><br><sub>Light, signal green</sub></td></tr>
</table>

**On other Android keypad phones** (720×1280 and 480×640):

<table><tr><td><img src="site/bilder/andere/en_720x1280_ruhe.png" width="150"><br><sub>Idle screen 720×1280</sub></td><td><img src="site/bilder/andere/en_720x1280_menue.png" width="150"><br><sub>Menu 720×1280</sub></td><td><img src="site/bilder/andere/en_480x640_ruhe.png" width="200"><br><sub>Idle screen 480×640</sub></td></tr></table>

## At a glance
Version history: [CHANGELOG.md](CHANGELOG.md) · latest: **2.2.1** (22 Dec 2026)

**Install levels** (setup assistant on the Mac): 1 · Punkt repaired – Punkt's apps stay, only the bugs are fixed · 2 · Apps of your
choice – TT9 keyboard and every kuckuck app opt-in, chat included · 3 · Extras – design (like Punkt or with dots), background and signal colour. The apps can be removed
again with `deinstallieren.sh`. Optional system repair and unlocking: MP02 only, see "System changes".

| Feature | MP02 | Other phones |
|---|---|---|
| Punkt's bugs fixed (keys, battery, calls – list below) | ✓ | – (Punkt only) |
| New apps: Weather, Maps & departures, Audio, Dictation, Focus, Calendar, Tickets, Codes, Anki, Chat | ✓ | ✓ |
| Home, Phone, Contacts, Messages, Alarms, Notes, Calculator in Punkt's design | ✓ | ✓ |
| Layout | Punkt's own (320×240) | scaled, selection on the golden section |
| Status bar (time, Wi-Fi, signal, battery) | Punkt's status menu | ✓ since 2.1.1 |
| Idle screen with alarm bell, optional weather / world clock | Punkt's layout | ✓ since 2.1.1 |
| Chat open line, noise filter, contacts in Chat/Calendar/Maps | ✓ since 2.1 | ✓ since 2.1 |
| Colours (green / black / light, signal colour) | ✓ | ✓ |
| Unlocking in the assistant (experimental) | ✓ since 2.0.3 | not needed |
| Wi-Fi calling (calls over Wi-Fi where the mobile network is weak), opt-in with the system repair | ✓ unreleased – shown on one MP02 with Deutsche Telekom | – (the phone's own setting) |
| Phone's own apps in the Applications folder, # moves one into the menu | – (fixed list) | ✓ since 2.2 (preview) |
| Installer: asks when the phone already has music, calendar, alarm or weather; lifts a network block for apps on request (undone by deinstallieren.sh) | – | ✓ since 2.2 (preview) |

**Punkt bugs fixed** (MP02; all since the 1.x previews; *testing* = built, not yet confirmed on a device)

| Area | Bug | Fix |
|---|---|---|
| Keys | First key press swallowed (Android in touchscreen mode) | key mode – confirmed |
| Keys | Sluggish menu transitions | half the time – confirmed |
| Keys | No brightness setting | ten levels |
| Keys | Auto lock showed "Never" for unknown values | 15–120 s set properly – confirmed |
| Keys | Silent also switched off vibration | keeps vibrating – *testing* |
| Keys | Clock at 0:00 on 1 January after a restart | time fetched over Wi-Fi – confirmed |
| Keys | Missing and wrong German texts | translation overlays – confirmed |
| Battery | Motion sensor awake ~100×/s for a hidden flip feature | sensor sleeps – measured |
| Battery | Lock screen clock woke the phone every second | once a minute – confirmed |
| Battery | Doze (deep sleep) switched off completely | on – confirmed |
| Battery | Battery warning only at 15 % | 20 % – confirmed |
| Battery | GPS keep-alive, update, ANT, eMBMS, Kika, BlackBerry check service running for nothing | off – confirmed |
| Calls | Call log: phone book queried per entry, queries never closed | Android number lookup – *testing* |
| Calls | Call volume hidden behind pressing up twice | up/down directly – *testing* |
| Calls | USB-C headsets not registered for calls | audio policy – *testing* |
| Calls | No proximity sensor: screen on at the ear | motion sensor locks screen and keys – *testing* |

**Known issues**
- Audio: on the MP02 music can go silent after a track change (offload output reopened). Workaround proposed in #13, under review.
- Unlocking (2.0.3) is experimental: it erases all data. If the MP02 hangs afterwards, `retten.sh` helps (fastboot key combination, observed on one device so far).
- Chat needs your own Matrix gateway (`server/mp02-gateway`); without it the chat has no server.
- Example phones below are untested; only the Punkt MP02 has been tested. The 2.2 features for other phones were tried in the emulator only (480×640 and 640×960), not on a real Qin.
- AnkiDroid in the package is 32-bit only; on phones without 32-bit support the installer skips it with a note (install AnkiDroid yourself).
- The world clock on the idle screen uses kuckuck's own world clock, so it is not available on the MP02, where Punkt's clock app runs.

## Apps
The single list of all apps is `apps.txt` (folder, package name, build, scope); all scripts read it.

| Folder | App | Purpose |
|---|---|---|
| `start/` | Home screen | clock, menu (order and visible apps adjustable), status menu, notifications like Punkt's and from apps – no constant sensor; own apps before Punkt's |
| `telefon/` | Phone | default phone app: dial pad, call log, in-call screen (up/down = volume) |
| `kontakte/` | Contacts | T9 search, favourites, speed dial 2–9 (also on the home screen and in the dial pad) |
| `nachrichten/` | Messages | default SMS app: bubbles, drafts, templates; MMS are only announced |
| `wecker/` | Alarms | alarms (fade in, pre-alarm, snooze), timer, stopwatch, world clock, bedtime, "Good morning" |
| `notizen/` | Notes | plain .txt files in `/sdcard/Notizen` |
| `rechner/` | Calculator | keys-only calculator (for other phones, replaces their own) |
| `kalender/` | Calendar | iCloud via CalDAV, reminders; in an event `#` = connection there, `5` = place on the map |
| `karte/` | Maps | dark map, search for places and stops, walking routes, public transport on the map (Transitous, real time), departure boards; GPS only while open |
| `wetter/` | Weather | places list, 24 hours with rain, 10 days; `0` = weather here |
| `hoeren/` | Audio | audiobooks (folder "Hörbücher") and podcasts (`Podcasts/feeds.txt`); new episodes only on Wi-Fi while charging |
| `fokus/` | Focus | breathing, meditation, pomodoro, soundscapes (`/sdcard/Klangraeume`, sleep timer) |
| `diktat/` | Dictation | voice notes as .m4a in "Sprachnotizen" |
| `karten/` | Anki | flashcards via AnkiDroid in the background |
| `tickets/` | Tickets | show wallet, PDF and BahnCard tickets offline; PDF reading ported from FOX Gleis Light, MIT (needs libs/zxing-core.jar, not in the repo) |
| `codes/` | Codes | two-factor codes, without internet |
| `listen/` | Lists | shopping, to-dos – synced via your own server (not in the release package) |
| `frage/` | Claude | questions to Claude via your own server (not in the release package) |
| `helfer/` | Helper | light, quiet, silent, colours, guide; keys only while ringing and in calls; **first-time setup** |
| `common/` | – | shared UI (`Punkt`, `Zeichen`, full screens on `Schirm`), input, network, location, `Apps` (own app first) |
| `overlay/` | Translations | German texts for Punkt's apps as fixed overlays in the vendor image |

## Example phones
Tested only on the Punkt MP02. The others should work (Android 8 or newer, keypad), but are **untested**; figures from the linked spec pages.

| Screen | Phone | Android | Source |
|---|---|---|---|
| 320×240 | Punkt MP02 | 8.1 | tested |
| 480×640 | Dumber Mini (2.8″) | Android-based "Dumber OS" | [techeblog](https://www.techeblog.com/dumber-mini-phone-specs-price-release/) |
| 480×640 | Qin F21 Pro (2.8″) | 11 | [UL Benchmarks](https://benchmarks.ul.com/hardware/phone/Qin+F21+Pro+review) |
| 480×640 | Cat S22 Flip (2.8″) | 11 (Go) | [GSMArena](https://m.gsmarena.com/cat_s22_flip-11141.php) |
| 640×960 | Qin F22 Pro (3.54″) | – | [UL Benchmarks](https://benchmarks.ul.com/hardware/phone/Xiaomi+Qin+F22+Pro+review) |

## How the apps work together
- **Phone ↔ Contacts ↔ Messages:** "Send message", "Save number", "Show contact", "Call" always go to our own app first (`common/…/Apps.java`), otherwise to Punkt's.
- **Speed dial:** Contacts writes `Settings.Global mp02_kurz2…9`; home screen and dial pad read them.
- **Shared files in `/sdcard/MP02/`:** `wetter.txt` (written by Weather), `heute.txt` (written by Calendar) – both read by "Good morning" in Alarms; `ort.txt` (last position, Maps and Weather); `zuhause.txt` (home address: Maps saves it from a result's menu and goes home with 0).
- **Bedtime (Alarms):** Alarms sets Do not disturb itself; radios off and screen dim/warm is done by the Helper (receiver `Schlafenszeit`, only for apps with the same signature); "Fall asleep with …" starts Focus (soundscape) or Listen (audiobook) with a sleep timer.
- **First-time setup (Helper):** the home screen opens it once by itself while `/sdcard/MP02/eingerichtet.txt` is missing. Each step opens the existing place; missing apps are skipped; Back = later.
- **Calendar → Maps:** the event's place as the destination of a connection (arrival before the start) or as a search.

## Build and install
No Gradle: `bash <app>/build.sh` (aapt2 → javac → d8 → zipalign → apksigner).
Needs a local `sdk/` (android-27, build-tools 34) and `sdk/lambdastub/out`.

| Script | Purpose |
|---|---|
| `einrichten.sh` | install all apps from `apps.txt`, permissions, settings (`STANDARD=1`: also set default apps and hide Punkt's apps) |
| `installieren.sh`, `langsam.sh` | reinstall only (fast, or with a 90 s pause per app) |
| `pruefen.sh` | build all apps, compiler warnings and SpotBugs → `pruefung.txt` |
| `release/bauen.sh` | package for others: `release/dist/mp02-rebirth-<version>.zip` |
| `release/installer.sh` | guided setup assistant in the package |
| `release/deinstallieren.sh` | remove everything, switch Punkt's apps back on |
| `release/zurueck.sh` | way back to Punkt's system from your own backup (restores and erases data in one go) |
| `release/gemeinsam.sh`, `release/sicher.sh` | app list, permissions, settings; safety checks before flashing |

## System changes
**Unlocking is required, even for the apps.** Punkt's firmware (`ro.build.type=user`) refuses `adb install` with
`INSTALL_FAILED_NOT_SUPPORT` – a gate in `PackageManagerShellCommand.isAllowed()` (`services.jar`). The whole way
(unlock the bootloader, lk2nd 23.1 for the MP02 via `scripts/patch_lk2nd_dtb.py`, remove the gate in
`services.jar`) was documented by remowashere (MIT): https://github.com/remowashere/punkt-mp02-gen1-unlock – our
`lk2nd.img` is byte-identical (SHA-256 `2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7`).
Details and warnings: [release/SYSTEM-GUIDE.md](release/SYSTEM-GUIDE.md).
**Experimental since 2.0.3:** the assistant can do the unlocking itself (`release/entsperren.sh`, scripts from the fork
[moschle/punkt-mp02-gen1-unlock](https://github.com/moschle/punkt-mp02-gen1-unlock) of remowashere's work). It uses the same steps that
were done successfully on a real MP02; what's new is that the assistant runs them itself, so please report how it goes.
It erases all data. For emergencies there is `release/retten.sh` (fastboot key combination, observed on one device so far).

- `services.jar`: install gate removed (1 byte).
- Vendor image: translation overlays (`overlay/vendor_build.sh`).
- System image, opt-in: Wi-Fi calling (`sys/wlancall.sh`). The MP02's modem and carrier profile can place calls over Wi-Fi; Punkt had switched it off in Android. Three lines in `build.prop` (`persist.data.iwlan.enable`, `persist.dbg.wfc_avail_ovr`, `persist.dbg.volte_avail_ovr`) plus the Wi-Fi calling setting turn it on. Nothing is written to the modem. What is shown: one first-generation MP02 with a Deutsche Telekom SIM registered over Wi-Fi and made and received calls, also after a restart; the Wi-Fi has to arrive at about −73 dBm or better. Not tested: other carriers, emergency calls over Wi-Fi, a fresh install from the image (on the test phone the values were set by hand). `adb shell` cannot set these values on Punkt's firmware, so there is no way without the system image.
- System image: BlackBerry check service removed (`patch/system_nobide.sh`).
