package de.schlenstedt.mp02.wecker;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Klingeln auf ganzem Bildschirm, auch gesperrt. Je Wecker (oder Standard): Anschwellen ueber 15 s bis 2 min oder sofort laut,
 * Schlummern 5–15 min mit Hoechstzahl, Vibration. Wie im Original ein graues Blatt, das von unten hereinfaehrt: die Zeit gross,
 * darunter Schlummern / Stopp. OK auf der Zeit nimmt die erste Wahl; Zurueck oder 0 = sofort aus.
 * Nach 10 Minuten hoert es von selbst auf. Nach dem Wecken am Morgen folgt „Guten Morgen“.
 */
public class Alarm extends de.schlenstedt.mp02.ui.Seite {
    static final long HOECHSTENS = 10 * 60000L;
    final Handler h = new Handler();
    MediaPlayer mp;
    long start, rampe;
    String art, ton;
    Anzeige anzeige;
    long zeitpunkt; // so spaet war es beim Klingeln
    int gewaehlt, id;   // gewaehlt: 0 = die Zeit, ab 1 die Wahlen
    Plan.W einst; // wirksame Einstellungen dieses Weckers
    boolean darfSchlummern;
    boolean erledigt; // Schlummern/Stopp gewaehlt: Verlassen des Bildschirms bedeutet nichts mehr

    final Runnable tick = new Runnable() {
        @Override public void run() {
            long t = SystemClock.elapsedRealtime() - start;
            if (t > HOECHSTENS) { aus(); return; }
            float v = rampe <= 0 ? 1f : Math.min(1f, 0.05f + 0.95f * t / rampe);
            if (mp != null) try { mp.setVolume(v, v); } catch (Exception ignored) { }
            anzeige.invalidate();
            h.postDelayed(this, t < rampe ? 1000 : 15000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);   // reicht auf dem MP02 allein nicht: steht deshalb auch im Manifest und als Fenstermerkmal
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        Punkt.fenster(this);
        anzeige = new Anzeige(this);
        setContentView(anzeige);
        laut = de.schlenstedt.mp02.ui.Lautstaerke.ueber(this);
        anzeige.requestFocus();
        ausloesen(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); ausloesen(i); }

    void ausloesen(Intent i) {
        gewaehlt = 0;
        zeitpunkt = System.currentTimeMillis();
        anzeige.herein();
        erledigt = false;
        zuTaste = 0;
        h.removeCallbacks(zu);
        art = i.getStringExtra("art");
        if (art == null) art = "wecker";
        ton = i.getStringExtra("ton");
        id = i.getIntExtra("id", -1);
        einst = Plan.wirksam(this, id);
        android.content.SharedPreferences sp = Plan.sp(this);
        long sch = sp.getLong("schlummer", 0);
        boolean ausSchlummer = sch > 0 && sch <= System.currentTimeMillis() + 60000;
        if (ausSchlummer) sp.edit().remove("schlummer").apply();
        else if (!"timer".equals(art)) sp.edit().putInt("schlummerZahl", 0).apply();
        if ("timer".equals(art)) { sp.edit().putLong("timer", 0).apply(); einst.anschwellen = 30; einst.vibration = 1; einst.schlummer = 0; }
        else if (id >= 0) { // einmaliger Wecker: nach dem Klingeln aus
            List<Plan.W> l = Plan.laden(this);
            for (Plan.W w : l) if (w.id == id && w.tage == 0) w.an = false;
            Plan.speichern(this, l);
        }
        int zahl = sp.getInt("schlummerZahl", 0);
        darfSchlummern = einst.schlummer > 0 && (einst.wiederholen == 0 || zahl < einst.wiederholen);
        rampe = einst.anschwellen * 1000L;
        Plan.planen(this);
        if (mp == null) spielen();
        lauschen(true);
        if (morgens()) Morgenwetter.holen(this); // bis der Wecker aus ist, ist das Wetter da
        vibrieren(einst.vibration == 1);
        start = SystemClock.elapsedRealtime();
        h.removeCallbacks(tick);
        h.post(tick);
    }

    /** Leerer Empfaenger: Der Wecker gibt den Ton nicht her, er will ihn nur von Musik und Klangraum bekommen. */
    final android.media.AudioManager.OnAudioFocusChangeListener fokus = ch -> { };

    /** Laeuft gerade ein Anruf oder klingelt einer? Dann bleibt der Wecker stumm und vibriert nur. */
    boolean imAnruf() {
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE);
            return tm != null && tm.getCallState() != android.telephony.TelephonyManager.CALL_STATE_IDLE;
        } catch (Exception e) { return false; }
    }

    /** Kommt beim Klingeln ein Anruf: Ton aus, damit der Wecker nicht hinter dem Gespraech weiterlaeuft. Schlummern, wenn erlaubt. */
    final android.telephony.PhoneStateListener anruf = new android.telephony.PhoneStateListener() {
        @Override public void onCallStateChanged(int zustand, String nummer) {
            if (zustand == android.telephony.TelephonyManager.CALL_STATE_IDLE || erledigt || isFinishing()) return;
            if (darfSchlummern && !"timer".equals(art)) schlummern();
            else { vibrieren(false); if (mp != null) { try { mp.stop(); } catch (Exception ignored) { } mp.release(); mp = null; } }
        }
    };

    void lauschen(boolean an) {
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE);
            if (tm != null) tm.listen(anruf, an ? android.telephony.PhoneStateListener.LISTEN_CALL_STATE : android.telephony.PhoneStateListener.LISTEN_NONE);
        } catch (Exception ignored) { }
    }

    void spielen() {
        if (imAnruf()) return;
        // Musik und Klangraum halten an: beim Wecker endgueltig (sonst liefe die Einschlafmusik nach dem Aufstehen weiter),
        // beim Timer nur, solange er klingelt
        try {
            ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).requestAudioFocus(fokus, android.media.AudioManager.STREAM_ALARM,
                "timer".equals(art) ? android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT : android.media.AudioManager.AUDIOFOCUS_GAIN);
        } catch (Exception ignored) { }
        Uri[] wahl = {
            ton == null || ton.isEmpty() ? null : Uri.fromFile(new File(ton)),
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)};
        for (Uri u : wahl) {
            if (u == null) continue;
            try {
                mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                mp.setDataSource(this, u);
                // CPU wach halten, solange es klingelt – auch wenn der Bildschirm (z. B. hinter der Sperre) nicht angeht;
                // endet mit release() in still(), spaetestens nach 10 Minuten (HOECHSTENS)
                mp.setWakeMode(this, android.os.PowerManager.PARTIAL_WAKE_LOCK);
                mp.setLooping(true);
                mp.setVolume(0.05f, 0.05f);
                mp.prepare();
                mp.start();
                return;
            } catch (Exception e) { if (mp != null) mp.release(); mp = null; }
        }
    }

    void vibrieren(boolean an) {
        android.os.Vibrator v = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (v == null) return;
        if (an) v.vibrate(android.os.VibrationEffect.createWaveform(new long[]{0, 600, 900}, 0),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        else v.cancel();
    }

    void still() {
        h.removeCallbacks(tick);
        vibrieren(false);
        lauschen(false);
        if (mp != null) { try { mp.stop(); } catch (Exception ignored) { } mp.release(); mp = null; }
        try { ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).abandonAudioFocus(fokus); } catch (Exception ignored) { }
    }

    void aus() {
        erledigt = true;
        still();
        // commit statt apply: Auflegen beendet die Anwendung sofort (Punkts System), ein spaeteres Schreiben ginge verloren
        Plan.sp(this).edit().putInt("schlummerZahl", 0).commit();
        // Morgens nach dem Wecker: „Guten Morgen“ (abschaltbar in der Schlafenszeit)
        if (morgens())
            try { startActivity(new Intent(this, GutenMorgen.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
        finish();
    }

    /** Folgt auf dieses Klingeln „Guten Morgen“? */
    boolean morgens() {
        int stunde = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return !"timer".equals(art) && stunde >= 3 && stunde < 12 && Schlaf.opt(this, Schlaf.GUTEN_MORGEN);
    }

    void schlummern() {
        erledigt = true;
        still();
        android.content.SharedPreferences sp = Plan.sp(this);
        sp.edit().putLong("schlummer", System.currentTimeMillis() + einst.schlummer * 60000L).putInt("schlummerId", id)
            .putString("schlummerArt", art).putInt("schlummerZahl", sp.getInt("schlummerZahl", 0) + 1).commit();   // wie in aus()
        Plan.planen(this);
        finish();
    }

    @Override protected void onDestroy() { still(); super.onDestroy(); }

    /**
     * Start-Taste (Home) waehrend es klingelt: Der Bildschirm waere weg und nicht mehr erreichbar (eigene Aufgabe, nicht in
     * der Uebersicht), es wuerde 10 Minuten weiterklingeln. Darum wie eine Wahl behandeln: schlummern, wenn erlaubt, sonst aus.
     * Kommt nicht, wenn nur der Bildschirm ausgeht oder ein Anruf dazwischenkommt.
     */
    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (erledigt || isFinishing()) return;
        if (darfSchlummern && !"timer".equals(art)) schlummern(); else aus();
    }

    /** Zweite Wahl: beim Timer „Noch einmal“ (gleiche Dauer neu starten), beim Wecker „Stopp“. */
    String[] wahl() {
        String stopp = getString(R.string.stop), schlummern = getString(R.string.snooze);
        if ("timer".equals(art)) return new String[]{stopp, getString(R.string.once_more)};
        return darfSchlummern ? new String[]{schlummern, stopp} : new String[]{stopp};
    }

    void nimm() {
        String w = wahl()[Math.max(0, gewaehlt - 1)];
        if (w.equals(getString(R.string.snooze))) schlummern();
        else if (w.equals(getString(R.string.once_more))) {
            erledigt = true;
            still();
            long d = Plan.sp(this).getLong("timerDauer", 0);
            if (d > 0) { Plan.sp(this).edit().putLong("timer", System.currentTimeMillis() + d).apply(); Plan.planen(this); }
            finish();
        } else aus();
    }

    /** Lautstaerketasten (am Kopfhoerer, an anderen Telefonen): Punkts Zahl statt Androids Anzeige. */
    de.schlenstedt.mp02.ui.Lautstaerke laut;

    /** Taste, die den Alarm gerade beendet. Still ist er sofort, zu geht er erst beim Loslassen: sonst bekaeme der Sperrbildschirm
     *  dahinter das Loslassen ab, und bei der 0 oeffnet Punkt dort die Notrufwahl. */
    int zuTaste;
    final Runnable zu = () -> {
        int c = zuTaste;
        zuTaste = 0;
        if (c == 0 || erledigt || isFinishing()) return;
        if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) nimm(); else aus();
    };

    @Override public boolean onKeyUp(int c, KeyEvent e) {
        if (c == zuTaste) { h.removeCallbacks(zu); zu.run(); }
        return true;
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (zuTaste != 0) return true;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: anzeige.waehle(Math.max(0, Math.min(wahl().length, gewaehlt + (c == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1)))); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_0: // Zurueck und 0: immer aus
                zuTaste = c;
                still();
                h.postDelayed(zu, 5000); // falls das Loslassen nie ankommt
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN: laut.kurz(android.media.AudioManager.STREAM_ALARM, c == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1); return true;
            default: return true; // andere Tasten aendern nichts, damit nichts aus Versehen passiert
        }
    }

    /** Wie der PopDialog des Originals: graues Blatt, 190 hoch; Titel klein, die Zeit gross, darunter die Wahlen. */
    final class Anzeige extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;

        Anzeige(Context c) { super(c); k = Punkt.scale(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        /** Andere Telefone: Ereignis-Bildschirm – Zustand klein mit Punkt, die Uhrzeit gross auf der Ankerlinie, Handlungen darunter. */
        void hoch(Canvas c) {
            float B = Punkt.grund(this, k);
            Punkt.zustandszeile(c, this, p, k, titel(), true);
            p.setColor(Punkt.FG); p.setTextSize(Punkt.FOCUS_T * k);
            c.drawText(new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(getContext()) ? "HH:mm" : "h:mm a", Locale.getDefault()).format(new Date()), Punkt.FOCUS_X, B, p);
            String[] w = wahl();
            float y = B + 56 * k;
            p.setTextSize(Punkt.ROW_T * k);
            for (int i = 0; i < w.length; i++) {
                boolean f = i == Math.max(0, gewaehlt - 1);
                p.setColor(f ? Punkt.FG : Punkt.DIM);
                c.drawText(w[i], f ? Punkt.FOCUS_X : Punkt.ROW_X, y, p);
                y += Punkt.ROW_H * k;
            }
            if (y - Punkt.ROW_H * k < getHeight() - 56 * k)   // niedriger Bildschirm: die Auswahl geht vor
                Punkt.fuss(c, this, p, k, new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date()), getString(R.string.hint_0_back_off));
        }

        @Override protected void onDraw(Canvas c) {
            if (!Punkt.MP02) { c.drawColor(Punkt.BG); hoch(c); return; }
            c.drawColor(Punkt.SCHWARZ);
            float w = getWidth(), h = getHeight();
            c.translate(0, blatt * BLATT_H * k);
            p.setColor(GRAU); c.drawRect(0, h - BLATT_H * k, w, h, p);
            c.clipRect(0, h - BLATT_H * k, w, h);
            c.translate(0, h - 240 * k + shift * Punkt.ROW_H * k);
            // Grundlinien am Original gemessen (Klingeln in Punkts Uhr, 320 x 240)
            String[] wahl = wahl();
            zeile(c, titel(), gewaehlt == 0 ? Punkt.FOCUS_X : Punkt.ROW_X, gewaehlt < 2 ? 78 : 78 - 32 * gewaehlt, false, gewaehlt == 0);
            if (gewaehlt == 0) zeile(c, grosseZeile(), Punkt.FOCUS_X, 122, true, true);
            for (int i = 1; i <= wahl.length; i++) {
                boolean f = i == gewaehlt;
                float y = f ? (i == 1 ? 123 : 132) : gewaehlt == 0 ? 227 + (i - 1) * 32 : i < gewaehlt ? 87 - (gewaehlt - 1 - i) * 32 : 164 + (i - gewaehlt - 1) * 32;
                zeile(c, wahl[i - 1], f ? Punkt.FOCUS_X : Punkt.ROW_X, y, f, f);
            }
        }

        static final int GRAU = 0xff343434, BLATT_H = 190;
        float blatt, shift;   // 1 = Blatt noch unten; shift wie in Punkt.Liste
        android.animation.ValueAnimator lauf;

        /** Das Blatt faehrt von unten herein (250 ms, wie dialog_enter). */
        void herein() {
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(1f, 0f);
            a.setDuration(250); a.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
            a.addUpdateListener(x -> { blatt = (float) x.getAnimatedValue(); invalidate(); });
            blatt = 1; a.start();
        }

        void waehle(int n) {
            if (n == gewaehlt) return;
            if (lauf != null) lauf.cancel();
            lauf = android.animation.ValueAnimator.ofFloat(n > gewaehlt ? 1f : -1f, 0f);
            gewaehlt = n;
            lauf.setDuration(300); lauf.setInterpolator(new android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f));
            lauf.addUpdateListener(x -> { shift = (float) x.getAnimatedValue(); invalidate(); });
            lauf.start();
        }

        String titel() {
            if (einst != null && !einst.name.isEmpty() && !"timer".equals(art)) return einst.name;
            return getString("timer".equals(art) ? R.string.timer_done : "aufwachen".equals(art) ? R.string.wake_up : R.string.ringing);
        }

        /** Beim Wecker die Weckzeit, beim Timer die abgelaufene Dauer. */
        String grosseZeile() {
            if ("timer".equals(art)) return MainActivity.hms(Plan.sp(getContext()).getLong("timerDauer", 0));
            return new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(getContext()) ? "HH:mm" : "h:mm a", Locale.getDefault()).format(new Date(zeitpunkt));
        }

        void zeile(Canvas c, String s, float x, float y, boolean gross, boolean weiss) {
            p.setTextSize((gross ? Punkt.FOCUS_T : Punkt.ROW_T) * k); p.setColor(weiss ? Punkt.FG : 0xff989898);
            c.drawText(Punkt.fit(p, s, getWidth() - x - 5 * k), x, y * k, p);
        }
    }
}
