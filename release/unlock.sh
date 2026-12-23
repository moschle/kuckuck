#!/bin/bash
# unlock.sh – English front door for entsperren.sh, the script that unlocks a 1st-generation Punkt MP02.
# Same script, same checks, same order: this only makes every message English and can explain the run first.
#
#   ./unlock.sh          unlock the phone (safe to run again: finished steps are detected and skipped)
#   ./unlock.sh --help   what it does, without touching the phone
#
# The German file and folder names stay as they are, because the other scripts look for them:
#   entsperren.sh  = "unlock"           the script this file runs
#   sicher.sh      = "safe"             safety checks shared with the installer and zurueck.sh
#   zurueck.sh     = "back"             restore Punkt's system from your backup (erases all data)
#   sicherung/     = "backup"           your full backup + pruefsummen.txt ("checksums")
#   arbeit/        = "work"             scratch folder for the patched copy
set -uo pipefail
cd "$(dirname "$0")"

case "${1:-}" in
  -h|--help)
    cat <<'TXT'

  unlock.sh – unlock a Punkt MP02 (1st generation, Android 8.1)

  Punkt's firmware refuses to install your own apps ("INSTALL_FAILED_NOT_SUPPORT").
  This script removes that block on your own phone, in seven checked steps:

    1  Computer   tools present, lk2nd.img is the checked version
    2  Phone      found over a DATA cable, MP02, firmware, battery;
                  if apps can already be installed it stops here: nothing to do
    3  Bootloader shows both locks and opens what is needed:
                    lock 1 "unlocked"           fastboot flashing unlock
                    lock 2 "critical unlocked"  fastboot flashing unlock_critical
                  Lock 2 is only opened if the bootloader refuses to start lk2nd.
                  Each lock it opens ERASES THE PHONE once. After each
                  erase you set the phone up briefly; the script waits and guides you.
    4  lk2nd      starts the helper bootloader (in memory only, nothing flashed)
    5  Backup     boot, recovery, vendor, system -> sicherung/ with checksums
    6  Patch      removes the install block in a COPY of your system (1 byte)
                  and checks that nothing else changed
    7  Flash      writes the patched system (~1 minute), restarts, test-installs an app

  Learnt on a real MP02 (Dec 2026), and handled by the script:
    · Phone charges but is not found  -> charge-only cable. Use a data cable.
    · "lk2nd did not start" / "unlock device to use this command"
                                      -> lock 2 ("critical") is still closed, even though
                                         the bootloader says "unlocked: yes".
    · "oem unlock is not allowed"     -> "OEM unlocking" is off. Every erase switches it
                                         off again; turn it back on in Developer options.

  You need: the phone at 50 % battery or more (70 % for flashing), a data cable,
  e2fsprogs (brew install e2fsprogs), python3.
  Way back to Punkt's system: zurueck.sh (uses sicherung/, erases all data).

TXT
    exit 0 ;;
esac

MP02_SPRACHE=en SKRIPT=unlock.sh exec bash ./entsperren.sh "$@"
