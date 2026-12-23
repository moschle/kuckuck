package de.schlenstedt.mp02.diktat;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Diktiergeraet im Stil des Punkt-Menues. Aufnahmen landen als .m4a in /sdcard/Sprachnotizen (per USB am Mac lesbar).
 * Liste: erste Zeile „Neue Aufnahme“, darunter die Aufnahmen (neueste oben). Punkt = aufnehmen bzw. abspielen,
 * 0 = Aufnahme loeschen (mit Rueckfrage). Waehrend der Aufnahme: Punkt = beenden, 5 = Pause/weiter.
 * Akku: Sprachqualitaet (AAC, 16 kHz, mono, 32 kbit/s); der Bildschirm darf ausgehen – die Aufnahme laeuft weiter.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final File DIR = new File(Environment.getExternalStorageDirectory(), "Sprachnotizen");

    Punkt.Liste liste;
    Anzeige anzeige;
    float k;
    final Handler h = new Handler();
    MediaRecorder rec;
    MediaPlayer play;
    File aktuell;
    long start, pausiert, pauseSeit;
    boolean pause;
    File frage; // Rueckfrage „Aufnahme loeschen?“, null = Liste
    int stelle;

    final Runnable tick = new Runnable() {
        @Override public void run() { anzeige.invalidate(); if (rec != null || play != null) h.postDelayed(this, 500); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        k = Punkt.scale(this);
        liste = new Punkt.Liste(this);
        anzeige = new Anzeige(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(anzeige);
        setContentView(root);
        anzeige.setVisibility(View.GONE);
        erlaubnis(true, android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.WRITE_EXTERNAL_STORAGE);   // nicht in onResume: nach „Ablehnen“ kaeme die Abfrage sofort wieder
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        anzeige.invalidate();
        if (rec == null && play == null) fill(liste.selected());
        else h.post(tick);
    }

    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); if (frage != null) fill(stelle); } // Aufnahme laeuft weiter

    @Override protected void onDestroy() { stopRec(); stopPlay(); super.onDestroy(); }

    File[] dateien() {
        File[] f = DIR.listFiles((d, n) -> n.endsWith(".m4a"));
        if (f == null) return new File[0];
        Arrays.sort(f, (a, c) -> Long.compare(c.lastModified(), a.lastModified()));
        return f;
    }

    void fill(int sel) {
        frage = null;
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.new_recording), null, null));
        SimpleDateFormat df = new SimpleDateFormat(getString(R.string.date_time_pattern), Locale.getDefault());
        for (File f : dateien()) it.add(new Punkt.Item(df.format(new Date(f.lastModified())), dauer(f) + " · " + (f.length() / 1024) + " KB", f));
        liste.set(it, sel);
        liste.hint = it.size() > 1 ? getString(R.string.hint_0_delete) : ""; // Tastenhinweis
        liste.invalidate();
    }

    /** Dauer aus der Dateigroesse (32 kbit/s), statt jede Datei zu oeffnen – schneller bei vielen Aufnahmen. */
    static String dauer(File f) { return zeit(f.length() * 8 / 32); }

    static String zeit(long ms) { long s = ms / 1000; return s / 60 + ":" + String.format(Locale.ROOT, "%02d", s % 60); }

    // ---------- Aufnahme ----------

    void startRec() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0 || checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != 0) {
            erbitten(1, android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.WRITE_EXTERNAL_STORAGE); return;
        }
        if (!DIR.exists() && !DIR.mkdirs()) { liste.status(getString(R.string.storage_unreachable)); return; }
        aktuell = new File(DIR, new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date()) + ".m4a");
        try {
            de.schlenstedt.mp02.ui.Ton.nehmen(this);
            rec = new MediaRecorder();
            rec.setAudioSource(de.schlenstedt.mp02.ui.Punkt.rauschfilter(this) ? MediaRecorder.AudioSource.VOICE_COMMUNICATION : MediaRecorder.AudioSource.MIC); // Rauschfilter: Androids Sprachvorverarbeitung (Rauschunterdrueckung, Pegel, Echo)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            rec.setAudioSamplingRate(16000);
            rec.setAudioChannels(1);
            rec.setAudioEncodingBitRate(32000);
            rec.setOutputFile(aktuell.getPath());
            rec.prepare();
            rec.start();
        } catch (Exception e) { if (rec != null) rec.release(); rec = null; de.schlenstedt.mp02.ui.Ton.lassen(this); liste.status(getString(R.string.mic_unavailable)); return; }
        start = SystemClock.elapsedRealtime(); pausiert = 0; pause = false;
        Laeuft.an(this);
        zeige(true);
    }

    void stopRec() {
        if (rec == null) return;
        try { rec.stop(); } catch (Exception e) { liste.status(getString(R.string.too_short)); if (aktuell != null && !aktuell.delete()) aktuell.deleteOnExit(); } // zu kurz: verwerfen
        rec.release(); rec = null;
        de.schlenstedt.mp02.ui.Ton.lassen(this);
        Laeuft.aus(this);
    }

    void pauseRec() {
        if (rec == null) return;
        try {
            if (pause) { rec.resume(); pausiert += SystemClock.elapsedRealtime() - pauseSeit; }
            else { rec.pause(); pauseSeit = SystemClock.elapsedRealtime(); }
            pause = !pause;
        } catch (Exception ignored) { }
        anzeige.invalidate();
    }

    // ---------- Wiedergabe ----------

    void startPlay(File f) {
        stopPlay();
        aktuell = f;
        try {
            play = new MediaPlayer();
            play.setDataSource(f.getPath());
            play.setOnCompletionListener(m -> { stopPlay(); zeige(false); });
            play.prepare();
            de.schlenstedt.mp02.ui.Ton.nehmen(this);
            play.start();
        } catch (Exception e) { stopPlay(); liste.status(getString(R.string.not_playable)); return; }
        zeige(true);
    }

    void stopPlay() { if (play != null) { try { play.release(); } catch (Exception ignored) { } play = null; de.schlenstedt.mp02.ui.Ton.lassen(this); } }

    /** Zeile der zuletzt aufgenommenen oder gehoerten Datei: dort steht die Auswahl danach, nicht wieder auf „Neue Aufnahme“. */
    int wo() {
        File[] f = dateien();
        for (int i = 0; i < f.length; i++) if (f[i].equals(aktuell)) return i + 1;
        return 0;
    }

    void zeige(boolean laufend) {
        anzeige.setVisibility(laufend ? View.VISIBLE : View.GONE);
        liste.setVisibility(laufend ? View.GONE : View.VISIBLE);
        if (laufend) { anzeige.requestFocus(); h.post(tick); } else { liste.requestFocus(); fill(wo()); }
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (anzeige.getVisibility() == View.VISIBLE) {
            if (c == KeyEvent.KEYCODE_5 && e.getRepeatCount() > 0) return true;   // gehalten: nur einmal
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BACK:
                    if (rec != null) stopRec(); else stopPlay();
                    zeige(false); return true;
                case KeyEvent.KEYCODE_5:
                    if (rec != null) pauseRec();
                    else if (play != null) { if (play.isPlaying()) play.pause(); else play.start(); anzeige.invalidate(); }
                    return true;
                case KeyEvent.KEYCODE_4: case KeyEvent.KEYCODE_6:
                    if (play != null) play.seekTo(Math.max(0, play.getCurrentPosition() + (c == KeyEvent.KEYCODE_6 ? 10000 : -10000)));
                    return true;
                default: return super.onKeyDown(c, e);
            }
        }
        if (frage != null) {
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BACK: {
                    boolean ja = c != KeyEvent.KEYCODE_BACK && liste.selected() == 1, weg = ja && frage.delete();
                    fill(stelle);
                    if (ja) liste.status(getString(weg ? R.string.deleted : R.string.delete_failed));
                    return true;
                }
                default: return super.onKeyDown(c, e);
            }
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                Punkt.Item it = liste.current();
                if (it == null) return true;
                if (it.tag == null) startRec(); else startPlay((File) it.tag);
                return true;
            }
            case KeyEvent.KEYCODE_0: {
                Punkt.Item it = liste.current();
                if (it == null || it.tag == null) return true;
                stelle = liste.selected();
                frage = (File) it.tag;
                liste.fragen(getString(R.string.delete_q), null, null);
                return true;
            }
            default: return super.onKeyDown(c, e);
        }
    }

    /** Laufende Aufnahme/Wiedergabe: wie Punkts Stoppuhr (Zeit gross, mittig, darunter der Zustand). */
    final class Anzeige extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Anzeige(Context c) { super(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        @Override protected void onDraw(Canvas c) {
            long ms; String zustand, tasten;
            if (rec != null) {
                ms = (pause ? pauseSeit : SystemClock.elapsedRealtime()) - start - pausiert;
                zustand = getString(pause ? R.string.pause : R.string.recording);
                tasten = getString(R.string.keys_recording);
            } else if (play != null) {
                ms = play.getCurrentPosition();
                zustand = getString(play.isPlaying() ? R.string.playback : R.string.pause) + " · " + zeit(play.getDuration());
                tasten = getString(R.string.keys_playback);
            } else { c.drawColor(Punkt.BG); return; }
            // wie Punkts Stoppuhr: Zeit gross und mittig, darunter grau der Zustand; nimmt es auf, steht davor der Zustandspunkt
            Punkt.zeit(c, this, p, k, zeit(ms), zustand, rec != null && !pause);
        }
    }
}
