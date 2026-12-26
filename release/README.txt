kuckuck – Setup
====================

What is this?
New apps and settings for the Punkt MP02. Unofficial, not made by Punkt.
The assistant installs everything onto the phone step by step and asks
before every important change. Takes about 45 minutes.
The apps follow the phone's language (English or German); the assistant
speaks German if your Mac is set to German, otherwise English.

First generation only
On the newer MP02 (MP02A) USB debugging cannot be turned on, owners report,
so nothing can be installed there.

Requirement: an unlocked phone
Punkt's stock firmware does not accept your own apps (message
INSTALL_FAILED_NOT_SUPPORT). First unlock the bootloader, boot lk2nd and
patch out the install gate in services.jar. Guide by remowashere:
https://github.com/remowashere/punkt-mp02-gen1-unlock
The assistant checks this at the start and stops if the gate is still active.
Or let the package do it: choose "Unlock now" when the assistant offers it,
double-click "MP02 entsperren.command", or in the Terminal run ./unlock.sh (./unlock.sh --help
explains every step first). It opens the bootloader (the second lock only if
your phone needs it), makes a backup, patches and tests. Use a data cable: a
charge-only cable charges the phone, but the computer never sees it.

Other Android keypad phones (preview)
kuckuck also runs as a plain app package on other keypad phones with Android
(Android 8 or later, e.g. Qin F21 Pro, Sidephone SP-01, CAT S22 Flip): same
assistant, same steps. It notices that no MP02 is connected and then installs
the apps only – nothing in the system, the phone's settings and its own apps
stay as they are. No unlocking is needed there, just USB debugging. The
layout adapts to the screen width.
Status: checked in an emulated phone (Android 11, 480 × 640), not yet on real
devices – feedback welcome. Not suitable: phones with KaiOS or without Android
(Nokia keypad phones).

How to (Mac)
1. Unpack this folder completely and keep it together.
2. Charge the phone (at least 60 %) and have the cable ready.
3. Double-click “MP02 einrichten” (the program, not the .command file).
4. Follow the windows. You can cancel at any time; starting again
   continues where you left off.
5. Afterwards the first-time setup starts on the phone by itself (time,
   Wi-Fi, home, weather, calendar, speed dial, alarms …), keys only.
   Again any time: menu › First-time setup.

If macOS refuses to open the program
macOS does not know the developer and blocks the first start.
- Right-click (or ctrl-click) “MP02 einrichten” › “Open” › “Open”.
- If there is no “Open”: System Settings › Privacy & Security,
  choose “Open Anyway” at the very bottom.
This is only needed the first time.

If the assistant cannot find the “apps” folder
It then asks for the folder. Simply choose this unpacked folder.

Undo everything
Open “MP02 einrichten” again and choose “Undo everything”
in the first window.

Linux (or if the program does not start at all)
Run “MP02 einrichten.command” or installer.sh in the Terminal.
Undo: deinstallieren.sh
Language of the messages: set MP02_SPRACHE=en or MP02_SPRACHE=de to override.

More
GUIDE.md            – key shortcuts, how to use the phone (German: ANLEITUNG.md)
SYSTEM-GUIDE.md     – optional system repairs, advanced users only (German: ANLEITUNG-SYSTEM.md)
unlock.sh           – unlock the MP02 (English front end for entsperren.sh)
zurueck.sh          – way back to Punkt's system from your own backup (erases all data)
retten.sh           – rescue when the MP02 hangs on the first Punkt picture or keeps restarting
LICENSES.txt        – licences of the bundled third-party programs
