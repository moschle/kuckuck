package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.media.AudioManager;

/** Fuer Aufnahme und Wiedergabe kurz den Ton uebernehmen: laufende Musik haelt an und spielt danach weiter. */
public final class Ton {
    private static final AudioManager.OnAudioFocusChangeListener WER = x -> { };

    private static AudioManager am(Context c) { return (AudioManager) c.getApplicationContext().getSystemService(Context.AUDIO_SERVICE); }

    public static void nehmen(Context c) { am(c).requestAudioFocus(WER, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT); }

    public static void lassen(Context c) { am(c).abandonAudioFocus(WER); }
}
