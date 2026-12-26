# Version history

*Deutsch: [CHANGELOG.de.md](CHANGELOG.de.md)* · Full notes per version: [GitHub releases](https://github.com/moschle/kuckuck/releases)

| Version | Date | Summary |
|---|---|---|
| [2.3.1](https://github.com/moschle/kuckuck/releases/tag/v2.3.1) | 28 Dec 2026 | Unlocking from the window assistant, offline maps and hiking trails, contacts with iCloud, calls and messages like Punkt's, quick access |
| [2.2.1](https://github.com/moschle/kuckuck/releases/tag/v2.2.1) | 22 Dec 2026 | Important fix for `zurueck.sh` (cache), `retten.sh` for a hanging MP02 |
| [2.2](https://github.com/moschle/kuckuck/releases/tag/v2.2) | 18 Dec 2026 | Other phones: own apps in the folder, duplicate question, network block; processor check |
| [2.1.1](https://github.com/moschle/kuckuck/releases/tag/v2.1.1) | 17 Dec 2026 | Other phones: status bar, idle screen like Punkt's, example phones |
| [2.1](https://github.com/moschle/kuckuck/releases/tag/v2.1) | 17 Dec 2026 | Chat open line, noise filter, contacts everywhere |
| [2.0.3](https://github.com/moschle/kuckuck/releases/tag/v2.0.3) | 16 Dec 2026 | Unlocking in the assistant (experimental) |
| [2.0.2](https://github.com/moschle/kuckuck/releases/tag/v2.0.2) | 16 Dec 2026 | English documentation first |
| [2.0.1](https://github.com/moschle/kuckuck/releases/tag/v2.0.1) | 16 Dec 2026 | Safety checks for the system repair, `zurueck.sh` |
| [2.0](https://github.com/moschle/kuckuck/releases/tag/v2.0) | 16 Dec 2026 | Renamed kuckuck; three-level installer; screens matched to Punkt's |
| [1.4](https://github.com/moschle/kuckuck/releases/tag/v1.4) | 14 Dec 2026 | Settings in Punkt's order, TT9 in Punkt's look, tickets from photos |
| [1.3](https://github.com/moschle/kuckuck/releases/tag/v.1.3) | 14 Dec 2026 | Chat (remowashere), colour schemes, TT9 in the package |
| [1.2](https://github.com/moschle/kuckuck/releases/tag/v1.2-preview) | 14 Dec 2026 | Maps and Departures in one app; everything bilingual |
| [1.1](https://github.com/moschle/kuckuck/releases/tag/v1.1-preview) | 14 Dec 2026 | Home address in Maps, first apps bilingual |
| [1.0](https://github.com/moschle/kuckuck/releases/tag/v1.0-preview) | 14 Dec 2026 | First preview ("MP02 Rebirth") |

## 2.3.1 – 28 Dec 2026
- **New – Signal log:** Settings › Display › Signal log (off by default) writes one line whenever the network registration changes, the level jumps or a call starts or ends, for tracking down poor reception. No phone numbers, no cell, no location; the file stays on the phone. Tried in the emulator only.
- **Fixed – battery display:** Status menu and idle screen said "Charging" as soon as a cable was detected. Now only when Android reports charging, otherwise "Cable, no charge"; on a computer, or a charger the phone takes for one, "Charging slowly".
- **New – Update:** New versions of the apps and the keyboard arrive over Wi-Fi, without a computer. Status menu (up key) › “kuckuck … is out”, or the app “Update”. It downloads only when you ask, only on Wi-Fi, from 50 % battery, and only what has changed; every file is checked, and Android asks for each app. If something stops, the old version stays and the next run carries on there. This version still has to go on from the computer once. The system itself stays on the computer. Run on one MP02 with 18 apps, with the files coming from a computer instead of GitHub.
- **Fixed – unlocking from the window assistant:** "MP02 einrichten.app" only pointed to a guide when the phone did not accept apps yet; the script that unlocks was reachable from the Terminal only. Now "Unlock now …" starts it (`MP02 entsperren.command`). It still asks before anything is erased.
- **Fixed – unlocking:** If the bootloader refuses although "OEM unlocking" is on, the script asks you to switch it off and on once, then shows the bootloader's answer and only tries on if you confirm. Before, it would have restarted the phone in circles (never released). If the first lock is still closed after one attempt, the script stops and advises against a second one, which would only erase the phone again. Not tried on an affected phone yet.
- **Fixed – window assistant:** It now tells the phone which version is installed, like the Terminal version. Before, the status menu never announced a new version if you had only used the window.
- **Fixed – window assistant on other phones:** AnkiDroid is skipped with a note when the phone's processor cannot run it, like in the Terminal version. The message that key control could not be turned on is gone there; it stays off on other phones on purpose.
- **Fixed – installer:** The window assistant checks your backup, the battery and `lk2nd.img` before flashing, like the Terminal version. A backup that cannot be verified is moved aside instead of overwritten. The file system check also works on a computer set to German. Ctrl+C can no longer interrupt putting the system with BIDE back.
- **Changed – Quiet mode, bedtime:** With Wi-Fi calling turned on, Wi-Fi stays on, so you can still be reached. Before, it was always switched off.
- **Fixed – Contacts:** If more than three cards suddenly arrive from iCloud without a name and number, they stay on the phone until you confirm it.
- **New – Alarms:** If an alarm was due while the phone was off, it says "Missed alarm" with the time after switching on. A one-time alarm no longer rings a day later.
- **Fixed – Calendar:** An event without a duration can be moved. **Home screen:** "Today" and "Tomorrow" are right at the turn of a leap year.
- **Fixed – Messages, Chat:** If your own server rejects the copy of your SMS, the phone tells you once. A voice message is not sent twice when the connection drops (needs the updated gateway). **Lists:** changes made without a network are kept and sent later.
- **Fixed – home screen:** The status menu (up key) slid in again two or three times after opening, whenever signal or battery changed.
- **Changed – Settings:** "No permission" now says what helps: run the kuckuck installer once.
- **Changed – Focus:** Breathing runs for a fixed time, 1 to 30 minutes (4/6 in the list), and then ends by itself. The screen stays on meanwhile; leaving ends it. Before, it went on for up to four hours, even with the screen off, and kept the phone awake. Set the pace with 4/6 while breathing. The circle moves more smoothly, fills as you breathe in and no longer jumps when the pace changes.
- **Fixed – Chat:** without a connection it tries again by itself.
- **Fixed – Maps:** If the storage fills up while a map is being unpacked, Maps says so and frees the space. Maps are not loaded over another phone's hotspot.
- **Fixed – airplane mode (MP02):** The entry in the status menu only opened Punkt's connectivity page. Now it switches: Helper operates Punkt's own page and covers it meanwhile. For this, Helper may now read screen content; it does so only during those seconds and only on Punkt's settings page. Without Helper, during a call and on other phones the page still opens.
- **Fixed – home screen:** If a network was selected by hand and is not available, Android beeps again and again. We did not show the message, so you only heard the sound. It is now among the notifications and opens the network selection.
- **New – home screen:** If the SIM PIN is still missing, it says so. The home screen also notices when the card is swapped while the phone is on.
- **New (MP02, system image):** `sys/simkarte.sh` stops Punkt's lock screen from asking for the PIN of a card that is no longer in the phone. **Not yet run on any device.**
- **Fixed – navigation, all apps:** A held key only goes one level further and no longer answers a question by itself. Back goes one level up, to the entry you came from, also between two apps. The selection stays put when a list reloads. A message disappears with the next key press. Lists, Codes, Tickets, Voice notes and Focus ask once with No and Yes before deleting or ending, instead of requiring a second 0.
- **Changed – confirmations, all apps:** Where “Yes” deletes or discards something, “No” now always comes first. Punkt does this differently from app to app.
- **Changed – home screen:** While a call is in progress it says “In call”; Back takes you there. A timer reads “Timer until 15:47” and appears next to the alarm.
- **Changed – Calculator:** After a result, a digit starts over and an operator carries on. 200+10% gives 220. German shows a decimal comma.
- **New – Contacts:** A number can be edited and deleted. A contact you had started is still there after hanging up.
- **New – Weather, world clock:** 0 deletes the selected place, after asking.
- **Changed – Alarm:** Changing the time of an alarm that is off turns it on. A paused timer says “Paused”.
- **Changed – Dictation, Chat:** Music pauses for recording and playback. In Chat the call key sends, in an empty field it calls.
- **Fixed – Calendar:** After saving an event the centre key did nothing. In December, “05.01” means next January. The next day the calendar opens on today.
- **Fixed – Notes, Contacts:** If saving fails, what you typed stays.
- **Fixed:** “80% charged” stayed on screen at 100%. Long actions during a call scroll instead of shrinking. Tickets names the file that had no code. Short messages cover the whole screen.
- **Fixed – permissions:** If you decline a request, Android no longer asks again every time you open the app; in Dictation the request came back endlessly. If an app needs the access, it asks itself with No and Yes. Phone, Contacts and Messages show "Allow access" without permission instead of an empty list.
- **Fixed – Messages, Chat:** A text message that was not sent shows as a notification on the home screen. A voice recording in Chat is never sent by itself and survives an interruption.
- **Fixed – Alarms:** A snoozing alarm is visible in the list and can be turned off there.
- **Fixed – Calendar, Music, Ask:** When signing in to the calendar, OK skipped the password. Radio without a network says "No connection" at once. A question asked without a network stays in the field.
- **New – Emojis:** 81 newer emojis (🙂 🤣 🤔 🥰 🤷 🤝 🧡 …), drawn in one colour in the manner of Punkt's emojis, in all kuckuck apps and in the keyboard's table. Skin tones are left out. In other apps on the MP02 they are still missing.
- **Changed – Maps:** Below the map there is a field with two lines instead of the ticker: large what comes next (distance with a direction arrow, departure and line, stops until you get off), below it where to. Connections read like a timetable: every line starts with the time, above the selected one stands where it leaves, below it direction and exit. In the list of connections the minutes until departure stand above the times. Walking steps carry arrows, the street is set large. On the map walks are dotted, rides solid, boarding and exit a ring.
- **Changed – Maps:** The departures of a stop are a list like all others, with two type sizes: large when and what, above it the stop, below it direction, delay and platform; the other lines show line and direction, the minutes at the right end.
- **Fixed – Maps:** While walking the map stayed almost black. It no longer tilts; it turns to the walking direction and moves closer. Where a tile is still missing, the coarser cut-out stands in. Walking routes arrive again on the MP02 (the routing service only accepts TLS 1.3, which Android 8.1 does not speak; Transitous calculates there now).
- **Fixed – Maps:** Walks of more than 30 minutes are found (up to four hours). Long-distance trains are named as on the train ("ICE 1559" instead of "50"). On foot the distance along the route counts instead of the straight line, the next instruction also comes when you cut a corner widely, and on long straight streets you are no longer wrongly considered off the route.
- **New – Maps:** Below the empty search field are the last ten destinations (down to enter, 0 removes one). A chosen connection is back after closing the app, until one hour after arrival. The last ten departure boards stay readable without a network, with the time they are from.
- **New – Maps:** Hiking trails. "Hiking trails" in the results finds waymarked trails worldwide (Waymarked Trails), shows them on the map and tells you how much is left as you walk. If you stray, the phone vibrates. Recently opened trails work offline.
- **New – Maps:** Offline map. Under "Offline map", Maps loads countries and regions from OpenAndroMaps over Wi-Fi (or via USB into `/sdcard/MP02/karten`) and draws from them, with contour lines and waymarked hiking trails. This saves data, and the map is there without reception too.
- **Changed – Maps:** Deleting asks with No and Yes, like the other apps, instead of "Press 0 again". During first setup, the hint no longer overlaps the search field.
- **Changed – Maps:** If the search finds no place, it asks Photon (komoot), which also understands typos. The service then sees the search text, the IP address and the area to about one kilometre.
- **New – Trains:** trips, Deutschlandticket, BahnCard and Komfort Check-in as lists, read from the unmodified DB Navigator (must be installed). Connections in Maps offer "Buy ticket". The app asks before every purchase. Ticket check then shows the Deutschlandticket straight from DB Navigator. Not in the package, only through `einrichten.sh`.
- **Fixed – Trains:** When you hung up from a ticket, a red frame turned along with the screen. It belongs to Android's magnifier, which enlarges the code, and now stays covered. DB Navigator no longer flashes up after unlocking, and the code no longer slips aside after the details.
- **Changed – Trains:** connections, fares, purchase and trips are set anew, with one large item per screen. A ticket counts as bought only once Deutsche Bahn confirms it; otherwise the screen says "Not bought". Fares that are not on sale yet are marked. DB Navigator itself is no longer visible anywhere, only the code of a ticket. Cancelling asks once and names the refund. Codes fill almost the full width and are centred, the Punkt key switches between ticket and BahnCard, and only a Deutschlandticket valid today is shown. With the phone set to English, the app now reads the English pages of DB Navigator too.
- **Changed – Spacing:** Player, breathing circle, weather and ticket check have one left edge, even spacing and at most two text sizes; the breathing circle no longer touches the line above, the code for the ticket check is centred. On tall screens calendar and weather no longer stretch: below the month are the events of the selected day, below the curve the next days.
- **Fixed – Messages, Chat:** The time in the thread follows the 12/24-hour setting.
- **Changed – Keyboard:** TT9 now has the keys of Punkt's own keyboard. Star opens the table of symbols, long the emojis, in password fields, too. Hash switches between upper and lower case while you write, otherwise between predictive text, abc and 123; long changes the language. 0 is only the space; twice quickly after a word turns it into a full stop and a space. 1 goes through the punctuation marks, Back held deletes the whole text, up and down select suggestions. Dictionaries already loaded are kept when updating.
- **New – Persian:** Chat, Messages and Notes align Persian paragraphs to the right and keep mixed ones in the right order. In TT9, 1 within a Persian word becomes the half-space if you keep typing, otherwise the punctuation marks; ی and ک come before the Arabic forms. Persian is switched on in the settings of TT9.
- **New – contacts with iCloud:** sync via CardDAV at midnight and noon, using the sign-in from the calendar. Writing to iCloud is off by default and backs up both sides first; contacts merged on the phone become one card there, too. Search uses Android's contact search.
- **New – Calendar:** create, change and delete events (CalDAV). Notes are shown in the event.
- **New – Phone:** in-call screen like Punkt's (name, actions below), reject with a template, "remind me later", block a number, the reason at the end with "call again", a page for the times of each call.
- **New – Messages:** conversation, reading page and writing menu like Punkt's, "use content", several recipients. Optionally a copy of your SMS on your own server (off by default, without recognised one-time codes).
- **New – Report being home:** kuckuck can tell Home Assistant whether you are home, based on your Wi-Fi (off by default, needs your own server).
- **New – Audio:** play and pause symbols, artist or author below the title, quick way to the player and back, control music from the home screen (long 4/5/6). "Next" and "previous track" on headphones change the track for music.
- **New – Wi-Fi sign-in:** networks with a sign-in page (train, library, hotel). The idle screen says "Wi-Fi needs sign-in"; the page appears as an ordinary list and works with the keys. Terms are never accepted by themselves, nothing is stored. Afterwards it checks whether the internet works. So far run only in the emulator (Android 8.1 with WebView 61, as on the MP02), with mock pages.
- **Changed – Audio:** 4/6 changes track or chapter, 1/3 jumps 30 s (it was the other way round).
- **Fixed – Audio:** audiobooks from Audible (M4B) did not play on Android 8.1 ("Playback error") because one bit in their AAC header is wrong. Audio corrects it while reading; the file is not changed.
- **New – Audio:** chapters in M4B audiobooks: 4/6 jumps to the previous and next chapter, number and name are shown at the top. The position within a file now also survives Android ending the app after a file change while paused, switching the phone off, and a playback error; a finished book starts from the beginning again.
- **Changed:** volume is only a large number everywhere; Settings, Weather, Chat, Notes, Alarms and Bedtime are closer to Punkt's design; "Good morning" shows clock, greeting and weather, events with down. A single alarm is deleted without asking, as on Punkt's phone.
- **Review pass:** the alarm pauses music and soundscapes and stays silent during a call; a password rejected by Apple is reported on the home screen instead of failing silently; a ticket without a readable code no longer blocks the others and is tried again; Chat accepts a new server address only together with its own key; setup opens every app with background work once, so alarms, events and chat arrive after a restart; the SMS copy starts over after switching it off and on.
- **New – Quick access:** long * shows the code for a ticket inspection at once, long Back what you last listened to. Both, and Back to the player, also work while the phone is locked.
- **New – Chat:** archive as its own list, a note when there is no connection.
- **Fixed:** silence at track changes on the MP02; the screen comes on again when an alarm rings; one press of the centre key acts only once; keys typed too early no longer end up as digits in the text; the MP02 stays upright.
- **Fixed – Do Not Disturb on the MP02:** quiet mode ("favourites only") and bedtime now really silence the phone. Android drops the permission for it on the MP02, so the home screen does the switching. Restart once after a fresh setup.
- **Fixed (unlocking):** on some MP02s `fastboot boot` (and so lk2nd) is refused with "unlock device to use this command" although the bootloader says `unlocked: yes`: a second lock, "critical unlocked", is still closed. `entsperren.sh` now shows both locks, tries lk2nd first and only opens the second one (`fastboot flashing unlock_critical`) if the bootloader really refuses, waits for "OEM unlocking" to be switched back on after every erase, and `sicher.sh` names the cause instead of "lk2nd did not start". The window assistant checks the same before flashing and no longer says "flashing failed" when nothing was flashed. The new `entsperren.sh` has so far only run against a simulated phone, not as a whole on a device.
- **New (MP02, opt-in, shown on one device):** Wi-Fi calling. The assistant can add three lines to the `build.prop` of your own `system.img` before flashing (`sys/wlancall.sh`) and turns the setting on afterwards. Registered and called over Wi-Fi with Deutsche Telekom, also after a restart; needs Wi-Fi at about −73 dBm or better. Nothing is written to the modem. Other carriers, emergency calls over Wi-Fi and a fresh install from the image are untested. Off again with `deinstallieren.sh`. **No phone has been started from an image changed this way yet**; way back: `zurueck.sh`, and `retten.sh` if the start hangs.
- **Changed (assistant, unlocking, way back, rescue in the Terminal):** every step says what is happening, what to do on the phone and how long it may stay quiet; pauses count down. Every error says what state the phone is in and names the next command with its full path. Ctrl+C says how to carry on. An app that fails to install is named with the reason and listed again at the end. The unlocking steps themselves are unchanged. Prompted by quorploop's report.
- **Fixed (assistant in the Terminal):** it finds the bundled adb and fastboot (`deinstallieren.sh` too), checks for fastboot before step 4 starts, and Ctrl+C can no longer interrupt flashing the system.
- **New:** `unlock.sh`, the English front end for `entsperren.sh` (`--help` explains each step). `aussehen.sh`: shared look for `entsperren.sh`, `zurueck.sh` and the installer (steps, ✓/!/✕, progress spinners, boxes for warnings).
- **More robust:** hint about charge-only cables while waiting for the phone; `vdexExtractor` is built from source if it is missing; the test install waits for the phone to settle and has a time limit.
- **Docs:** "Learnt on a second MP02" in SYSTEM-GUIDE.md / ANLEITUNG-SYSTEM.md.
- **Changed – Anki:** the list shows only the top decks; a deck with subdecks opens its own page, where "All together" learns everything in it. Archive decks are hidden.
- **New (MP02, experimental, only when explicitly chosen):** full data storage after going back. Android 8.1 creates /data with only 1.6 GB instead of 13 GB after an erase. `speicher.sh bauen` has the phone build an empty file system of full size with its own make_f2fs, and `zurueck.sh` flashes it when you answer FULL. Done by hand on one MP02; the procedure as a whole has not yet run on any device. A factory reset does not help (SYSTEM-GUIDE.md).
- **Changed (MP02, battery):** the installer (Settings step) switches off three Punkt services that only cost battery: the updater SystemFota (`com.dtinfo.tools`, woke the phone about every 67 minutes, and an update would overwrite the unlocked system), ANT and the unread counter of Punkt's old home screen. It also logs less (`persist.log.tag I`). `deinstallieren.sh` switches everything back on. Measured on one MP02: the updater's wakeup is gone after the change.
- **Changed – Back and hang-up key:** Back goes exactly one level back everywhere, even when held too long. During a call Back no longer hangs up, it only leaves the screen; while ringing it silences the ringer. Maps can be left again with a connection selected. In Messages and Chat, Back leads from the conversation to the list. On the home screen Back opens the player only after a short rest. Drafts and snooze survive the hang-up key.
- **New (MP02, system image):** `sys/auflegen.sh` (in the repository, not in the package) stops Punkt's system from closing the kuckuck home screen along with the apps when you press the hang-up key.
- **Fixed – other phones:** the breathing circle in Focus is no longer cut off on tall screens; "Good morning" also shows events with long titles, not only their time.
- **Docs:** README and website redone: current screenshots for the MP02 and for 480×640, 640×960 and 720×1280, in German and English, all apps and features described.
- **New – Battery log:** Settings › Display › Battery log (off by default) writes one line per percent and whenever the cable goes in or out: level, current, temperature, screen time, calls, data and the apps used. It never wakes the phone, and the file stays on the phone (`Android/data/de.schlenstedt.mp02.helfer/files/akku.csv`).
- **Prepared (MP02), not usable yet:** gentle charging that stops at 80 %. The app side is in place but stays hidden: it needs a small service in the system image that is not part of kuckuck and has not been tested on any phone. Charging is unchanged.
- **New (MP02, battery):** the assistant checks for the BIDE boot hang before it grants permissions. At power-on BlackBerry's BIDE app takes a snapshot; when that hits KeyChain, a system thread waits forever: the phone never sleeps again (measured: CPU 100 % awake, 1.8 %/h with the screen off), sync stops, and permissions granted afterwards are lost at the next start. If it finds the hang, the assistant asks whether to restart Android's UI once (the screen freezes for about 1.5 minutes; the phone itself does not restart), which clears it until the next power-on. Without a yes it only makes sure the permissions are saved.
- **New (MP02, experimental, only when explicitly chosen):** step 4 can remove the BIDE app from the system image (`sys/ohnebide.sh`), so the hang no longer happens: measured 0.9 % CPU awake with the screen off. Kernel part and system service stay. The image with BIDE is kept as `system.img.mitbide`; after the flash the assistant watches Android for 3 minutes and offers to flash it back if Android is not stable (keeps data). Removing the app was tried by hand on one MP02 since 22 Dec 2026. **Untested:** this installer step itself has not run on a device yet.
- **Changed – one way of operating (start):** the list now reads up/down, the centre key, Back and the confirmation question itself instead of each app wiring them by hand; one press counts once. First in Dictation. After quorploop's UI library [mp02-ui](https://git.brokenpipes.de/mp02/ui) (GPLv3), a rework of our shared components, brought back into the existing list here. The look stays Punkt's.

## 2.2.1 – 22 Dec 2026
- **Fixed (MP02, important):** `zurueck.sh` only erased cache. The MP02 does not create cache itself, so the start then stayed on the first Punkt picture. cache is now recreated as ext4 and read back.
- **New (MP02):** `retten.sh` for a hanging MP02: shows the key combination for fastboot (observed on one device), reads boot and cache, recreates cache and erases userdata only if asked. Done by hand on a real MP02; the script itself has only run against a mock so far.
- **Changed:** `entsperren.sh` also backs up the start of the boot partition (`boot-anfang.img`) that lk2nd hides. `mke2fs` is bundled.
- **Who is affected:** please stop using `zurueck.sh` from 2.0.1 to 2.2. If you already used it and your MP02 starts normally, there is nothing to do. If the phone stays on the first Punkt picture: download this package and run `retten.sh` ("MP02 retten" on a Mac). The apps are unchanged from 2.2.

## 2.2 – 18 Dec 2026
- **New (other phones, preview, tried in the emulator only):** the phone's own apps appear in the Applications folder, alphabetically; # in the folder moves an app into the menu and back.
- **New (installer, other phones):** asks when the phone already has its own music, calendar, alarm or weather app (add kuckuck, or keep only the existing one); detects a network block for apps (`restricted_networking_mode`) and lifts it on request; remembers the previous phone and SMS app. `deinstallieren.sh` undoes all of this.
- **Fixed:** bundled third-party apps are checked against the phone's processor; AnkiDroid (32-bit only) is skipped with a note instead of an install error.
- **Changed:** Audio – music albums start at track 1 (#14); volume with up/down in the player (#11), both by remowashere. Unlocking script improvements (#12) by quorploop.
- MP02: unchanged.
## 2.1.1 – 17 Dec 2026
- **New (other phones):** status bar with time, Wi-Fi, signal dots and battery in the two greys of the design; idle screen like Punkt's (count in a circle, bell before the alarm); optional weather or world clock (Settings › Display › Idle screen); notifications as count in a circle or signal dot.
- **Fixed:** no half-cut rows at the top or bottom of lists on other phones.
- **Docs:** example phones (untested) in the README.

## 2.1 – 17 Dec 2026
- **New:** Chat open line (instant delivery, sleeps in between; switch under Sounds); noise filter for voice messages and Dictation; contacts in Chat (names, call key), Calendar (birthdays) and Maps (address as destination).
- **Changed (other phones):** plain status bar, calmer idle screen, calculator commands on the row grid; "Listen" is now "Audio".
- **Gateway:** wait time adjustable (`MP02GW_WAIT_MAX`).

## 2.0.3 – 16 Dec 2026
- **New:** the assistant offers to unlock the MP02 (`entsperren.sh`, scripts from the fork of remowashere's work) – experimental, erases all data.
- **Safety:** firmware must match the backup, only 1 byte of `services.jar` may change, battery ≥ 70 %, lk2nd checksum.

## 2.0.2 – 16 Dec 2026
- **Changed:** README and guides in English first, German kept.
- **Fixed:** Messages – "Message not sent" and "Sending…" follow the phone's language.

## 2.0.1 – 16 Dec 2026
- **Safety:** the optional system repair only flashes with a complete backup, battery > 50 %, OEM unlocking on and lk2nd running.
- **New:** `zurueck.sh` restores the backup and erases data in one go.

## 2.0 – 16 Dec 2026
- **New:** name kuckuck; installer in three levels (Punkt repaired / apps of your choice / extras).
- **Changed:** every screen checked against Punkt's original; menus and keys follow it (calculator, timer, dialler, call log, messages, notes, lists).
- **New:** Weather start page like Punkt's world clock, 24-hour curve with rain, 10 days; Map in the phone's colours, route legs step by step, walking view turns with you.

## 1.4 – 14 Dec 2026
- **Changed:** Settings in Punkt's order; TT9 keyboard in Punkt's look; pulsing dot instead of loading texts.
- **New:** public-transport routes from home without GPS; GPS start-up help; tickets from a screenshot; wallet tickets refresh; world clock back in Alarms; logins typed on the Mac.
- **Fixed:** default phone app now sticks.

## 1.3 – 14 Dec 2026
- **New:** Chat via your own Matrix gateway (remowashere, #6, #7); windows follow the colour scheme (green / black / light); TT9 included and set as keyboard.

## 1.2 – 14 Dec 2026
- **Changed:** Maps and Departures merged into one app; all apps and the setup assistant in English and German.

## 1.1 – 14 Dec 2026
- **New:** home address in Maps (0), shared location, first apps bilingual.
- **Fixed:** findings from the whole-package review.

## 1.0 – 14 Dec 2026
- First preview: the Punkt fixes and the new apps, setup assistant for the Mac.
