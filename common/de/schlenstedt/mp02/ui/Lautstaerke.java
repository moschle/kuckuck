package de.schlenstedt.mp02.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.view.ViewGroup;

/**
 * Punkts Lautstaerke, ueberall gleich: nichts als die Zahl, 77 gross und mittig. Nie Androids Lautstaerkeanzeige.
 * Beim Hoeren und Sprechen (kurz) mit Punkts 24 hohem grauem Verlauf oben und unten, 2 s nach der letzten Taste wieder weg
 * (SimDialer, volume_layout); in den Einstellungen (seite) als eigene schwarze Seite, die stehen bleibt (phone_volume_layout).
 */
public final class Lautstaerke extends Schirm {
    /** AudioManager.FLAG_SHOW_UI_WARNINGS (versteckt): nur Androids Rueckfrage zum Gehoerschutz, keine Lautstaerkeanzeige. */
    private static final int NUR_WARNUNG = 1 << 10;
    private static final int BT_GESPRAECH = 6;   // AudioSystem.STREAM_BLUETOOTH_SCO
    private static final long DAUER = 2000;

    private final AudioManager audio;
    private final Runnable weg = this::weg;
    private int zahl;
    private boolean raender = true;

    public Lautstaerke(Context c) {
        super(c);
        setFocusable(false);
        setVisibility(GONE);
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    }

    /** Ueber den Inhalt einer Activity gelegt, zunaechst unsichtbar. Nach setContentView aufrufen. */
    public static Lautstaerke ueber(Activity a) {
        Lautstaerke l = new Lautstaerke(a);
        a.addContentView(l, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return l;
    }

    /** Welcher Strom im Gespraech gilt: am Bluetooth-Geraet hat Android dafuer einen eigenen. */
    public static int gespraech(AudioManager a) { return a.isBluetoothScoOn() ? BT_GESPRAECH : AudioManager.STREAM_VOICE_CALL; }

    /** Eine Stufe lauter (1), leiser (-1) oder nur nachsehen (0); gibt den neuen Wert. Wie Punkt nie unter 1, nur Musik geht bis 0. */
    public static int stelle(AudioManager a, int strom, int richtung) {
        int v = a.getStreamVolume(strom), unten = strom == AudioManager.STREAM_MUSIC ? 0 : 1;
        try {
            if (richtung > 0 && v < a.getStreamMaxVolume(strom)) a.adjustStreamVolume(strom, AudioManager.ADJUST_RAISE, NUR_WARNUNG);
            else if (richtung < 0 && v > unten) a.adjustStreamVolume(strom, AudioManager.ADJUST_LOWER, 0);
        } catch (SecurityException ignored) { }   // „Bitte nicht stoeren“ laesst es nicht zu
        return a.getStreamVolume(strom);
    }

    /** Stellen und die Zahl zeigen; sie verschwindet 2 s nach der letzten Taste. */
    public void kurz(int strom, int richtung) {
        raender = true;
        zeige(stelle(audio, strom, richtung));
        removeCallbacks(weg);
        postDelayed(weg, DAUER);
    }

    /** Eigene Seite in den Einstellungen: bleibt stehen, jede Stufe ist mit einem kurzen Ton zu hoeren. */
    public void seite(int strom, int richtung) {
        raender = false;
        int vorher = audio.getStreamVolume(strom), jetzt = stelle(audio, strom, richtung);
        zeige(jetzt);
        if (vorher == jetzt) return;
        try {
            final ToneGenerator t = new ToneGenerator(strom, ToneGenerator.MAX_VOLUME);
            t.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
            postDelayed(t::release, 300);
        } catch (RuntimeException ignored) { }   // kein Ton frei
    }

    private void zeige(int z) { zahl = z; setVisibility(VISIBLE); invalidate(); }

    public boolean zeigt() { return getVisibility() == VISIBLE; }

    public void weg() { removeCallbacks(weg); setVisibility(GONE); }

    @Override protected void onDraw(Canvas c) { zeichne(c, this, p, k, zahl, raender); }

    /** Fuer eigene Ansichten (Gespraech): derselbe Bildschirm. */
    public static void zeichne(Canvas c, android.view.View v, Paint p, float k, int zahl, boolean raender) {
        float w = v.getWidth(), d = Punkt.tiefer(v, k);
        if (!raender) { Punkt.zeit(c, v, p, k, String.valueOf(zahl), null, false); return; }
        c.drawColor(Punkt.BG);
        c.save();
        c.translate(0, d);
        Paint g = new Paint();
        g.setShader(new LinearGradient(0, 0, 0, 24 * k, 0xff1e1e1e, 0x001e1e1e, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, 24 * k, g);
        g.setShader(new LinearGradient(0, 216 * k, 0, 240 * k, 0x001e1e1e, 0xff1e1e1e, Shader.TileMode.CLAMP));
        c.drawRect(0, 216 * k, w, 240 * k, g);
        p.setColor(Punkt.FG); p.setTextSize(77 * k);
        String s = String.valueOf(zahl);
        c.drawText(s, (w - p.measureText(s)) / 2, (24 + 29) * k - p.ascent(), p);
        c.restore();
    }
}
