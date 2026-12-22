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

**Built in (experimental):** `entsperren.sh` (the assistant offers it when the gate is active) runs exactly these steps, checked one
by one: check OEM unlocking → `fastboot flashing unlock` (erases all data) → full backup via lk2nd (`sicherung/`: boot,
recovery, system, vendor + checksums) → patch the gate in the **copy** of your system (remowashere's scripts from the fork
`moschle/punkt-mp02-gen1-unlock`, folder `unlock/`) → flash → test install.
Needed on the computer: e2fsprogs (`brew install e2fsprogs`), python3; `vdexExtractor` is bundled for Apple-silicon Macs.
Tested with stand-ins and the backup of a real MP02 (result byte-identical to the patch that ran on the device); the
automated run is new, so please report how it goes. Before flashing it also checks: firmware matches the backup, only
services.jar changed (1 byte of code), battery ≥ 70 %, lk2nd checksum. If power or the cable fails while system is being
flashed, or Android does not start, there is no known fastboot key on the MP02 – only emergency mode via the board.

Then start the assistant. The following repairs (level 2) remain optional.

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

| Repair | Effect | Script |
|---|---|---|
| Touch mode off | the first key press is no longer swallowed | `overlay/system_build.sh` |
| Doze on | deep sleep when idle (Punkt had switched it off entirely) | `overlay/system_build.sh` |
| Battery warning 20 %, darkest brightness | | `overlay/system_build.sh` |
| Lock screen clock every minute | instead of every second | `sys/dexwechsel.sh` (SystemUI) |
| Lock screen registers with the battery meter only once | instead of again and again, which slows the phone down over time. **Not yet run on any device** | `sys/sperrbild.sh` (SystemUI) |
| kuckuck start screen: owl and lettering, the cuckoo call starts with the first frame | included in the package; the assistant puts it into `system.img` before flashing. Sound: Punkt's "Koko", read from your own image (needs ffmpeg, otherwise silent) | `sys/startbild.sh` |
| Quiet mode switches off mobile data | needs system rights for the Helper | `patch/system_apps.sh` |

Steps: back up the image → a script builds the changed image → `sys/system_flash.sh <image>` flashes it via lk2nd.

## Language

kuckuck's own apps follow the phone's language: German if the phone is set to German, otherwise English. No
system change is needed for that.

Punkt's own apps (Settings, Camera, Music etc.) are only partly translated. The German texts for them come as a
translation overlay in the vendor image (`overlay/vendor_build.sh`, texts in `overlay/de.json`). This overlay only
matters on phones set to German; on English phones Punkt's apps stay English. The installer does not flash it.
