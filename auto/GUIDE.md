# Testing the car view (trial)

Maps and Audio appear on your car radio: the map on the left, music next to it. The phone also needs the free app [AARE](https://github.com/prototux/AARE). It talks to the radio the way Android Auto does, but needs nothing from Google on the phone.

**This is an early trial.** So far it has run on an MP02 with a simulated radio on a computer, but **not in any car**.

## Please read first

- **Your radio may refuse AARE.** Many factory radios only accept Google's own certificate. AARE keeps a [list of tested cars](https://github.com/prototux/AARE/wiki/Tested-head-units): of 78, 32 worked, 24 worked with limitations and 22 did not (as of 27 December 2026). If your radio is not listed, you can only try it.
- **The cable carries only the picture, not the sound.** For sound, also pair the phone with the radio over Bluetooth. Whether your radio can do both at once is something you need to try.
- **Maps does not speak.** Turns are shown on the screen only.
- **Traffic covers German motorways only:** jams, accidents and closures from Autobahn GmbH. Maps knows nothing about jams in cities.
- **Set everything up while parked** and do not rely on the route. Road signs come first.

## What you need

- an MP02 with kuckuck 2.3.3 and a computer with `adb`
- a radio with Android Auto over USB and a data cable
- a downloaded map of your area: Maps › Offline map. Petrol stations, parking and cafés come only from there
- internet for the route. Maps asks a server run by OpenStreetMap Germany, or Transitous as a backup. They learn your start, destination and heading.

## Installing

1. Download `aare-1.6.0.apk` from the [AARE page](https://github.com/prototux/AARE/releases/tag/v1.6.0).
2. Install the three apps:

   ```bash
   adb install -r karte.apk
   adb install -r hoeren.apk
   adb install -r aare-1.6.0.apk
   ```

3. On the phone, open Maps once and allow location, then open Audio once.
4. Open AARE once. You do not need to allow anything under “Finish setting up”: this trial does not need the microphone, contacts, calls, calendar or notifications. Leave “Car audio” off as well.

You set destinations on the phone: in the car you see Home and your recent destinations from Maps.

## In the car

1. Plug the phone into the USB port for Android Auto.
2. The first time, AARE on the phone shows “Trust this head unit”. Move to it with the arrow keys, confirm and plug the phone in again.
3. On the radio, close the “Car audio” note and choose Maps if the home screen asks for your maps app.
4. It looks better in dark: apps › Settings › Colors › Dark.
5. Tap Maps in the bar on the left and choose a destination.

If the connection drops, the trip continues when you plug the phone back in, for up to 30 minutes.

## Please report

Open an [issue](https://github.com/moschle/kuckuck/issues/new/choose) with: car, year and radio, whether a picture appeared, whether sound worked over Bluetooth, whether the radio's own programme kept playing, and what went wrong. If the radio refuses, its exact message helps too. **Leave out photos that show your home or your route.**

## Back to the normal version

“Update” leaves the test versions alone. That also means no new versions of Maps and Audio until you switch back: to do so, install kuckuck again with the assistant on the computer. Destinations, maps and music stay. Remove AARE with `adb uninstall net.prototux.aare`.

## Not tested yet

Real radios, Bluetooth sound alongside the picture, a real drive, phones other than the MP02, resolutions other than 800 × 480, wireless connection, podcasts in the car and battery life on long drives.
