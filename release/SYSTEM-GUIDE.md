# Unlocking and system repairs (advanced)

*Deutsch: [ANLEITUNG-SYSTEM.md](ANLEITUNG-SYSTEM.md)*

These repairs change Punkt's system itself. We do not distribute any Punkt software; the scripts build the
changes into **the images of your own phone**. Requirements: unlocked bootloader, lk2nd, a backup of your
device's `system.img`, `vendor.img` and `boot.img`.

## Required for everything: unlock the phone

Even the apps (level 1) need an unlocked phone. Punkt's firmware is a `user` build (`ro.build.type=user`) and
refuses `adb install` with `INSTALL_FAILED_NOT_SUPPORT`: the gate sits in `PackageManagerShellCommand.isAllowed()`
in `services.jar`. The assistant tries this right at the start with a small app and stops with a pointer to this
guide if the gate is still active.

The whole way was found and written up by **remowashere** (MIT licence) – many thanks:
**https://github.com/remowashere/punkt-mp02-gen1-unlock**

1. Unlock the bootloader.
2. lk2nd for the MP02: lk2nd 23.1, adapted with the script `scripts/patch_lk2nd_dtb.py` from remowashere's guide.
   Our `lk2nd.img` is byte-identical to the output of that script. Check:
   `shasum -a 256 lk2nd.img` (Mac) or `sha256sum lk2nd.img` (Linux) must give:
   `2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7`
3. Remove the install gate in `services.jar` as described in the guide.

**Built in (experimental):** `entsperren.sh` (the assistant offers it when the gate is active; in English: `./unlock.sh`,
`./unlock.sh --help` explains the run) runs exactly these steps, checked one by one: check OEM unlocking → open the bootloader:
`fastboot flashing unlock` and, only if the bootloader otherwise refuses lk2nd, `fastboot flashing unlock_critical` (each erases all data) → full backup via lk2nd (`sicherung/`: boot,
recovery, system, vendor + checksums) → patch the gate in the **copy** of your system (remowashere's scripts from the fork
`moschle/punkt-mp02-gen1-unlock`, folder `unlock/`) → flash → test install.
Needed on the computer: e2fsprogs (`brew install e2fsprogs`), python3; `vdexExtractor` is bundled for Apple-silicon Macs.
Tested with stand-ins and the backup of a real MP02 (result byte-identical to the patch that ran on the device); the
automated run is new, so please report how it goes. Before flashing it also checks: firmware matches the backup, only
services.jar changed (1 byte of code), battery ≥ 70 %, lk2nd checksum. If power or the cable fails while system is being
flashed, or Android does not start, `retten.sh` helps with a key combination for fastboot that has been observed on one
MP02 only (see "Rescue"). Every error message names the next command to type.

Then start the assistant. The following repairs (level 2) remain optional.

### Learnt on a second MP02 (22 Dec 2026, firmware EU.02.01.0091)

remowashere's guide assumes `fastboot boot` works once the bootloader is unlocked. On this phone it did not. What
happened, and what the scripts now do about it:

| Symptom | Cause | Fix |
|---|---|---|
| Phone charges, but the Mac sees no device at all (`system_profiler SPUSBDataType` lists no phone) | Charge-only USB cable | Use a data cable. The scripts point this out after 20 s of waiting. |
| `lk2nd did not start`; by hand: `fastboot boot lk2nd.img` → `FAILED (remote: 'unlock device to use this command')`, although `fastboot getvar unlocked` says `yes` | The bootloader has a **second lock**. `fastboot oem device-info` shows `Device unlocked: true` but `Device critical unlocked: false`. On this phone `fastboot boot` needed both; on others lock 1 has been enough. | `fastboot flashing unlock_critical` (erases the phone once more). `entsperren.sh` shows both locks, tries lk2nd first and only opens lock 2 if the bootloader really refuses. |
| `fastboot flashing unlock_critical` → `FAILED (remote: 'oem unlock is not allowed')`, `get_unlock_ability: 0` | "OEM unlocking" is off again: **every** erase (lock 1 or lock 2) switches it off | Settings › System › Developer options › "OEM unlocking" on. The script waits until it is on. |
| `tools/vdexExtractor` missing | The bundled file had disappeared (cause unknown) | `entsperren.sh` offers to build it. By hand: `git clone https://github.com/anestisb/vdexExtractor && git -C vdexExtractor checkout 78f283b60ab6991fa27eeaff7d7be16409401c08 && make -C vdexExtractor/src CC=clang CFLAGS="-std=gnu99 -O2 -Wno-error -Wno-everything -c"`, then copy `vdexExtractor/bin/vdexExtractor` into `tools/`. Its own `make.sh` fails on current clang (`-Werror`, `-Warray-parameter`). |
| `adb install` hangs without any message right after the first start of the patched system | The phone is still busy after its first start | The script waits until the phone has been up for 3 minutes, then tries with a time limit, up to three times. |

Order that worked: lock 1 (`unlock`) → set the phone up again, OEM unlocking on → lock 2 (`unlock_critical`) → set up again,
OEM unlocking on → `fastboot boot lk2nd.img` → backup → patch → `fastboot flash system` → read back with `fastboot fetch system`
and compare byte for byte (identical) → reboot (48 s). Whether lock 2 can be opened before lock 1, saving one erase,
has not been tried. The window assistant (`MP02 einrichten.app`) now also checks that lk2nd really runs
before flashing, names lock 2 if the bootloader refuses it, and says "nothing was flashed" instead of "flashing failed" when it stops there.

## Level 2: repairs

**Advanced users only.** A mistake can cause a boot loop. The way into fastboot without a running Android has
been **observed on a single MP02 only** (see "Rescue" below); do not rely on it.

That is why the assistant only flashes when everything for the way back is in place:
- a folder `sicherung/` next to the assistant with `system.img`, `vendor.img`, `boot.img` from the unchanged phone
  and `pruefsummen.txt` (create it right after the backup: `shasum -a 256 system.img vendor.img boot.img > pruefsummen.txt`)
- battery at least 50 %, phone on the cable
- "OEM unlocking" on (developer options; after a factory reset it is off again)

**Way back only with `zurueck.sh`.** It restores boot, system and vendor from `sicherung/`, erases userdata and
recreates cache in the same fastboot session. Restoring only system/vendor and keeping the data can cause a
boot loop.

### Rescue: the MP02 hangs on the first Punkt picture

`retten.sh` is the way that got a hanging MP02 to start again on 22 December 2026. It needs no backup and no
running Android, but an unlocked bootloader.

1. Unplug the cable. Hold power and the Punkt key together until the phone restarts.
2. At once hold back, down, address book and 0, and plug in the cable to the computer while holding them.
   The computer then sees the phone as a fastboot device (worked repeatedly on one MP02 with EU.02.01.0091).
3. Run `bash retten.sh`. It only reads at first and asks before every write.

What it repairs and why:
- **cache without a file system.** The MP02 does not create cache itself. After a plain `fastboot erase cache`
  the start stays on the first picture. `retten.sh` creates an empty ext4 and reads it back to check.
- **userdata**, only if you ask for it (erases all data): the partition is erased, not formatted. Android
  recreates and encrypts it on the next start. Do not use `fastboot format userdata` or `fastboot -w` from the
  computer.

Do not do this yourself: flash `boot.img` from `sicherung/` without lk2nd. The backup made via lk2nd is 512 KiB
shorter than the partition because lk2nd hides its start; without lk2nd it lands in the wrong place.
The first start afterwards takes up to 10 minutes; the screen may stay black but lit for a while.

### Full data storage after going back (experimental)

After `zurueck.sh` an MP02 has only about **1.6 GB** of data storage instead of 13 GB. This is a bug in Android 8.1:
when `/data` is recreated, the size is passed in the wrong unit, so the file system covers only one eighth of the
partition. The phone works normally, but the space is missing.

**A factory reset is not a fix.** Afterwards OEM unlocking is off, and the bootloader refuses `fastboot boot` and
`fastboot flash` until it is switched on again in a running Android.

The way of this package: the phone builds an empty file system at full size with its own `make_f2fs`, and
`zurueck.sh` writes it after erasing. Nothing from Punkt is shipped; the tool comes from your own backup.

1. **Beforehand**, while Android is running (USB debugging on):
   `bash speicher.sh bauen sicherung/system.img sicherung/userdata-leer.simg`
   This writes a small temporary file to `/data/local/tmp` and removes it again. Needs `debugfs` (e2fsprogs).
2. `zurueck.sh` then asks whether to create the full storage. It only does so if you answer `FULL`.
   If the image does not fit the partition or writing fails, it keeps the usual way with 1.6 GB.
3. Check after the first start: `adb shell df /data` should show about 13 GB.

**How far this is tested:** On one first-generation MP02 exactly this image was written by hand (erase, write,
read back, start); Android accepted it and encrypted it itself, and 13 GB remained after a normal restart.
`speicher.sh packen` produces byte for byte the same image from the same input.
**`speicher.sh bauen` and the question in `zurueck.sh` have not yet run as a whole on any device.**

**If the start hangs afterwards:** Wait 15 minutes first; the first start encrypts the storage. If the kernel does
not accept the file system, Android recreates it itself, and you are back at 1.6 GB. If the phone still hangs, the
same applies as for any other restart loop: Android cannot be reached, and there is no reliable key combination
for the bootloader. On one device this helped: unplug the cable, hold power and the Punkt key until it restarts,
then at once hold back, down, address book and 0 and plug in the cable. On the same device the same grip once ended
in a diagnostic mode (the computer shows "QHSUSB__BULK"); power and the Punkt key for 10 to 15 seconds get it out.
Then, in the bootloader, run `zurueck.sh` without `FULL`. If you do not want to carry this risk, skip the step.

| Repair | Effect | Script |
|---|---|---|
| Touch mode off | the first key press is no longer swallowed | `overlay/system_build.sh` |
| Doze on | deep sleep when idle (Punkt had switched it off entirely) | `overlay/system_build.sh` |
| Battery warning 20 %, darkest brightness | | `overlay/system_build.sh` |
| Lock screen clock every minute | instead of every second | `sys/dexwechsel.sh` (SystemUI) |
| Lock screen registers with the battery meter only once | instead of again and again, which slows the phone down over time. **Not yet run on any device** | `sys/sperrbild.sh` (SystemUI) |
| Lock screen no longer asks for the PIN of a removed SIM card | Punkt's system discards the message that the card is gone. **Not yet run on any device** | `sys/simkarte.sh` (SystemUI) |
| The hang-up key reliably leads to the home screen | Punkt's system closes all apps on hang-up and took the kuckuck home screen with it. Has run on one first-generation MP02 | `sys/auflegen.sh` (services.jar) |
| kuckuck start screen: owl and lettering, the cuckoo call starts with the first frame | included in the package; the assistant puts it into `system.img` before flashing. Sound: Punkt's "Koko", read from your own image (needs ffmpeg, otherwise silent) | `sys/startbild.sh` |
| Wi-Fi calling (opt-in) | calls over Wi-Fi where the mobile network is weak; the assistant asks before flashing and turns the setting on afterwards (Wi-Fi preferred). `deinstallieren.sh` turns it off, `zurueck.sh` removes it with the image. Shown on one MP02 with Deutsche Telekom and Wi-Fi at about −73 dBm or better; other carriers and emergency calls over Wi-Fi untested. Keep a second way to call for help **No phone has been started from an image changed this way yet.** | `sys/wlancall.sh` |
| Remove BIDE (BlackBerry check service, app only; experimental, tried by hand on one MP02; *untested*: step 4 has not run on a device yet) | its snapshot at power-on often jams KeyChain, and the phone then never sleeps (measured: CPU 100 % awake, 1.8 %/h with the screen off; without the app 0.9 % awake). Kernel part and system service stay: Android does not start without them. The assistant asks in step 4, keeps `system.img.mitbide` (same system with BIDE, the way back, keeps data) and watches Android for 3 minutes after the flash; if it is not stable it offers to flash that back. Never switch BIDE off while Android runs (`pm disable`): that crashed an MP02 | `sys/ohnebide.sh` |
| Quiet mode switches off mobile data | needs system rights for the Helper | `patch/system_apps.sh` |

Steps: back up the image → a script builds the changed image → `sys/system_flash.sh <image>` flashes it via lk2nd.

## Language

kuckuck's own apps follow the phone's language: German if the phone is set to German, otherwise English. No
system change is needed for that.

Punkt's own apps (Settings, Camera, Music etc.) are only partly translated. The German texts for them come as a
translation overlay in the vendor image (`overlay/vendor_build.sh`, texts in `overlay/de.json`). This overlay only
matters on phones set to German; on English phones Punkt's apps stay English. The installer does not flash it.
