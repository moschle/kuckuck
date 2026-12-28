# Gesprochene Wegführung / Spoken directions

Mit Taste 9 auf der Karte oder im Weg-Menü schaltet man die Ansagen ein und aus. Taste 9 gehalten öffnet die Lautstärke; mit # wählt man dort die Stimme und hört sie mit Punkt zur Probe. Das Zielmenü bietet beide Einstellungen ebenfalls an. Die Einstellung bleibt gespeichert. Während eines laufenden Fuß- oder Autowegs bleibt der Bildschirm bei eingeschalteter Sprachausgabe an. Beim Verlassen der App endet die Ortung und die Sprachausgabe. Manuell geplante Wege werden nicht als gegenwärtiger Standort behandelt.

Press 9 on the map or the route-step list to toggle spoken directions. Hold 9, or select Voice volume in the destination menu, to adjust media volume with up/down and play a sample with OK. Press # in the volume screen or choose Voice in the destination menu to select and preview a voice. The settings are remembered. The display stays awake while spoken walking or driving navigation is active; GPS and speech stop when Maps leaves the foreground. Manually planned routes do not trigger live guidance.

Automatic uses Android's offline text-to-speech voice, when installed, including street names. Phones without an offline voice play Heart in English or Thorsten in German. The named offline voices are Heart, Wren, Everly, Hadley, Bryony, Maeve, Miles, Trevor, Edwin, Hugh and Thorsten. They include approximate distances, turn directions, rerouting and arrival. The text source is [`ansagen.json`](ansagen.json) (English, German); the compressed files are under `assets/ansagen`. No speech request sends text or coordinates to an external service.

## Audio credits

- English: generated locally with [MesmerTools' Paradee Heart v4](https://mesmer.tools/free-tools/tts-generator), Apache-2.0; based on Sahil Mahendrakar's Paradee-8M and hexgrad's Kokoro-82M, both Apache-2.0. Model `v4.pdn`, SHA-256 `c37f44845a56fc5a2e5069b430afac4dd7fa8634dd94a6e701152f34f010c001`.
- Additional English voices: generated locally with MesmerTools' Apache-2.0 Phonon voice release 1, based on [Gradium's Phonon voices](https://huggingface.co/gradium/phonon-voices) (Apache-2.0). The published model filenames and SHA-256 hashes are recorded in [`ansagen-voices.json`](ansagen-voices.json).
- German: generated locally using [Thorsten-Voice Piper-Thorsten-CC0](https://huggingface.co/Thorsten-Voice/Piper-Thorsten-CC0), CC0 1.0, with Piper. Model `de_DE-thorsten_cc0-medium.onnx`.
- The models and engines are not bundled in the APK. The generated clips were compressed and peak-limited for clear playback, then encoded as mono MP3 at 24 kHz / 48 kbps. The source phrases are original navigation instructions.
