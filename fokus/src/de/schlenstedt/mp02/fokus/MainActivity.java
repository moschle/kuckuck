package de.schlenstedt.mp02.fokus;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fokus: Atmen, Meditation, Pomodoro und Klangraeume. Liste wie im Punkt-Menue.
 * Klangraeume: Punkt spielt/stoppt, 4/6 Schlaf-Timer (aus/15/30/45/60 min), 0 stoppt, Zurueck = Liste (Klang laeuft weiter).
 * Liste: hoch/runter, Punkt starten; 4/6 aendert die Dauer des Atmens bzw. die eigene Zeit.
 * Laufend: Punkt = Pause/weiter, 0 = beenden, Zurueck = Liste (laeuft weiter).
 * Atmen: 4/6 Tempo, der Bildschirm bleibt an; Punkt, Zurueck und jedes Verlassen beenden es.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final int ATMEN = 0, MED10 = 1, MED20 = 2, POMO = 3, EIGEN = 4, KLANG = 5;
    float k;
    int custom = 15, rate = 6, atemMin = 1;
    long tempoBis; // bis dahin steht statt Ein-/Ausatmen das eben geaenderte Tempo da
    boolean list = true;
    Runnable ja, nein; // Rueckfrage offen: was Ja und was Nein (oder Zurueck) tut; null = keine
    boolean klang; // Liste zeigt die Klangraeume
    int klangMin = 30, selHaupt;
    SharedPreferences einst;
    Punkt.Liste liste;
    Screen view;
    final Handler h = new Handler();
    final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!list && !Atem.laeuft(MainActivity.this)) view.invalidate(); // beim Atmen zeichnet die Ansicht im eigenen Takt (Screen.bild)
            h.postDelayed(this, 1000);
        }
    };
    final BroadcastReceiver rx = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { anlassen(); view.invalidate(); if (list) { if (ja == null) fill(liste.selected()); } } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        k = Punkt.scale(this);
        einst = getSharedPreferences("einst", MODE_PRIVATE);
        custom = einst.getInt("custom", 15);
        rate = einst.getInt("rate", 6);
        atemMin = einst.getInt("atemMin", 1);
        if (Atem.laeuft(this)) stopAll();   // Rest eines Atmens, das nicht mehr zu Ende kam (App beendet oder ersetzt)
        klangMin = einst.getInt("klangMin", 30);
        liste = new Punkt.Liste(this);
        view = new Screen(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(view);
        setContentView(root);
        fill(running() ? einst.getInt("eintrag", 0) : 0);   // Auswahl auf dem, was laeuft
        show(!running());
        aufruf(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); aufruf(i); }

    /**
     * Von aussen: „klangraum“ (+ „minuten“) aus der Schlafenszeit des Weckers startet den zuletzt gehoerten Klangraum
     * (sonst den ersten) mit Schlaf-Timer; „klangraeume“ (aus der Mitteilung) oeffnet nur die Liste.
     */
    void aufruf(Intent i) {
        if (i == null) return;
        if (i.getBooleanExtra("klangraum", false)) {
            i.removeExtra("klangraum"); // nicht noch einmal beim Drehen/Neuaufbau
            int min = i.getIntExtra("minuten", klangMin);
            List<java.io.File> l = Klang.liste();
            if (l.isEmpty()) { zuKlang(); liste.status(getString(R.string.no_sounds_in_folder)); return; }
            String letzter = einst.getString("klangLetzter", ""), pfad = l.get(0).getPath();
            for (java.io.File f : l) if (f.getPath().equals(letzter)) pfad = letzter;
            Klang.start(this, pfad, min);
            zuKlang();
            liste.status(Klang.name(new java.io.File(pfad)) + (min > 0 ? " · " + getString(R.string.off_after_min, min) : ""));
        } else if (i.getBooleanExtra("klangraeume", false)) zuKlang();
    }

    void zuKlang() {
        // Klaenge liegen in /sdcard/Klangraeume: Erlaubnis einmal erfragen (sonst bliebe die Liste ohne Erklaerung leer)
        erbitten(1, android.Manifest.permission.READ_EXTERNAL_STORAGE);
        if (!list) show(true);
        if (!klang) selHaupt = liste.selected();
        klang = true; ja = null;
        fill(0);
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) { if (list && klang) fill(liste.selected()); }

    String timerText() { return klangMin == 0 ? getString(R.string.no_timer) : getString(R.string.off_after_min, klangMin); }

    boolean running() { SharedPreferences s = Ende.st(this); return s.getBoolean("on", false) || s.getLong("left", 0) > 0; }

    void fill(int select) {
        List<Punkt.Item> it = new ArrayList<>();
        Object bisher = klang && liste.current() != null ? liste.current().tag : null;
        if (klang) {
            String l = Klang.laeuft;
            if (l != null) {
                long rest = Klang.ende > 0 ? Math.max(1, (Klang.ende - System.currentTimeMillis() + 59999) / 60000) : 0;
                it.add(new Punkt.Item(getString(R.string.stop), Klang.name(new java.io.File(l)) + " · " + (rest > 0 ? getString(R.string.min_left, rest) : getString(R.string.no_timer)), "stopp"));
            }
            for (java.io.File f : Klang.liste())
                it.add(new Punkt.Item(Klang.name(f), (f.getPath().equals(l) ? getString(R.string.playing_prefix) : "") + timerText() + " · 4/6", f.getPath()));
            if (it.isEmpty()) it.add(new Punkt.Item(getString(R.string.no_sounds), getString(R.string.no_sounds_sub), null));
            // „Stopp“ kommt oben dazu oder faellt weg: die Auswahl bleibt auf demselben Klang
            for (int i = 0; bisher != null && i < it.size(); i++) if (bisher.equals(it.get(i).tag)) select = i;
            liste.set(it, select);
            liste.hint = getString(R.string.hint_sounds);
            return;
        }
        it.add(new Punkt.Item(getString(R.string.breathe), getString(R.string.own_time_sub, atemMin), null));
        it.add(new Punkt.Item(getString(R.string.meditation_n, 10)));
        it.add(new Punkt.Item(getString(R.string.meditation_n, 20)));
        it.add(new Punkt.Item(getString(R.string.pomodoro), null, null));
        it.add(new Punkt.Item(getString(R.string.own_time), getString(R.string.own_time_sub, custom), null));
        it.add(new Punkt.Item(getString(R.string.soundscapes), Klang.laeuft != null ? getString(R.string.playing_name, Klang.name(new java.io.File(Klang.laeuft))) : null, null));
        liste.set(it, select);
        liste.hint = "";
    }

    void show(boolean showList) {
        list = showList;
        liste.setVisibility(list ? View.VISIBLE : View.GONE);
        view.setVisibility(list ? View.GONE : View.VISIBLE);
        ja = null;
        anlassen();
        if (list) { fill(liste.selected()); if (running()) liste.status(getString(Ende.st(this).getBoolean("on", false) ? R.string.still_running : R.string.pause)); }
        view.invalidate();
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        view.invalidate();
        if (list && ja == null) fill(liste.selected());   // inzwischen kann ein Klang zu Ende sein
        registerReceiver(rx, new IntentFilter("de.schlenstedt.mp02.fokus.TICK"));
        h.post(tick);
    }

    @Override protected void onPause() {
        super.onPause();
        if (ja != null) nein.run();
        if (Atem.laeuft(this)) { stopAll(); show(true); }   // Startbildschirm, Anruf, Bildschirm aus: Atmen endet mit der Ansicht
        unregisterReceiver(rx);
        h.removeCallbacks(tick);
    }

    void stopAll() { Atem.stop(this); Ende.stop(this); anlassen(); }

    /** Der Bildschirm bleibt an, solange geatmet wird, und nur dann. */
    void anlassen() {
        if (Atem.laeuft(this)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /** Rueckfrage mit Nein und Ja ueber dem ganzen Bildschirm. */
    void frage(int text, Runnable j, Runnable n) {
        liste.setVisibility(View.VISIBLE); view.setVisibility(View.GONE); list = true;
        liste.fragen(getString(text), null, null);
        ja = j; nein = n;
    }

    void begin() {
        final int sel = liste.selected();
        if (sel == KLANG) { zuKlang(); return; }
        if (running()) {   // laeuft schon: zeigen; etwas anderes nur nach Rueckfrage
            if (sel == einst.getInt("eintrag", -1)) show(false);
            else frage(R.string.replace_q, () -> { ja = null; begin(sel); }, () -> { ja = null; fill(sel); });
            return;
        }
        begin(sel);
    }

    void begin(int sel) {
        stopAll();
        einst.edit().putInt("eintrag", sel).apply();
        fill(sel);
        switch (sel) {
            case ATMEN: Atem.start(this, rate, atemMin); break;
            case MED10: Ende.start(this, 0, 0, 10 * 60000L, getString(R.string.meditation)); Ende.signal(this, 0); break;
            case MED20: Ende.start(this, 0, 0, 20 * 60000L, getString(R.string.meditation)); Ende.signal(this, 0); break;
            case POMO: Ende.start(this, 1, 0, 25 * 60000L, getString(R.string.work_n, 1)); break;
            default: Ende.start(this, 0, 0, custom * 60000L, getResources().getQuantityString(R.plurals.n_minutes, custom, custom)); Ende.signal(this, 0); break;
        }
        show(false);
    }

    void tempo(int d) {
        rate = Math.max(3, Math.min(12, rate + d));
        einst.edit().putInt("rate", rate).apply();
        if (!Atem.laeuft(this)) return;
        Atem.tempo(this, rate);
        tempoBis = System.currentTimeMillis() + 1500;
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        SharedPreferences s = Ende.st(this);
        if (ja != null) {
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: (liste.selected() == 1 ? ja : nein).run(); return true;
                case KeyEvent.KEYCODE_BACK: nein.run(); return true;
                default: return super.onKeyDown(c, e);
            }
        }
        if (list && klang) {
            Punkt.Item it = liste.current();
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
                case KeyEvent.KEYCODE_4: case KeyEvent.KEYCODE_6: {
                    int[] t = Klang.TIMER;
                    int j = 0;
                    for (int x = 0; x < t.length; x++) if (t[x] == klangMin) j = x;
                    klangMin = t[(j + (c == KeyEvent.KEYCODE_6 ? 1 : t.length - 1)) % t.length];
                    einst.edit().putInt("klangMin", klangMin).apply();
                    Klang.timer(this, klangMin);
                    fill(liste.selected());
                    liste.status(timerText());
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_5:
                    if (it == null || it.tag == null) return true;
                    if ("stopp".equals(it.tag) || it.tag.equals(Klang.laeuft)) { Klang.stop(this); liste.status(getString(R.string.fading_out)); }
                    else { Klang.start(this, (String) it.tag, klangMin); liste.status(it.text + " · " + timerText()); liste.postDelayed(() -> fill(liste.selected()), 600); }
                    return true;
                case KeyEvent.KEYCODE_0: Klang.stop(this); liste.status(getString(R.string.fading_out)); return true;
                case KeyEvent.KEYCODE_BACK: klang = false; fill(selHaupt); return true;
                default: return super.onKeyDown(c, e);
            }
        }
        if (list) {
            int sel = liste.selected();
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
                case KeyEvent.KEYCODE_4: case KeyEvent.KEYCODE_6: {
                    int d = c == KeyEvent.KEYCODE_6 ? 1 : -1;
                    if (sel == EIGEN) custom = Math.max(1, Math.min(180, custom + d * (custom > 10 || (custom == 10 && d > 0) ? 5 : 1)));
                    else if (sel == ATMEN) atemMin = Math.max(1, Math.min(Atem.MAX, atemMin + d * (atemMin > 5 || (atemMin == 5 && d > 0) ? 5 : 1)));
                    einst.edit().putInt("custom", custom).putInt("atemMin", atemMin).apply();
                    fill(sel);
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: begin(); return true;
                default: return super.onKeyDown(c, e);
            }
        }
        boolean breath = s.getInt("kind", 0) == 2;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_5:
                if (breath) { stopAll(); show(true); }
                else if (s.getBoolean("on", false)) Ende.pause(this);
                else if (s.getLong("left", 0) > 0) Ende.resume(this);
                else show(true);
                break;
            case KeyEvent.KEYCODE_4: if (breath) tempo(-1); break;
            case KeyEvent.KEYCODE_6: if (breath) tempo(1); break;
            case KeyEvent.KEYCODE_0: {
                final int sel = einst.getInt("eintrag", 0);
                if (running()) frage(R.string.end_q, () -> { stopAll(); ja = null; fill(sel); show(true); }, () -> { ja = null; fill(sel); show(false); });
                else { stopAll(); show(true); }
                break;
            }
            case KeyEvent.KEYCODE_BACK: if (breath) stopAll(); show(true); break;
            default: return super.onKeyDown(c, e);
        }
        view.invalidate();
        return true;
    }

    /**
     * Laufende Ansicht wie Punkts Timer: grosse Zeit, darunter eine Zeile.
     * Atmen: Der Kreis liegt in einer eigenen Ansicht, die nur so gross ist wie er selbst. Sie allein wird im Takt neu
     * gezeichnet; die Zeile oben nur, wenn sich an ihr etwas aendert.
     */
    final class Screen extends ViewGroup {
        // Jedes zweite Bild des Bildschirms, also 30 in der Sekunde: Der Rand des Kreises wandert hoechstens 2 Punkte
        // je Bild (12 Atemzuege), meist unter einem; mehr Bilder saehe man nicht, sie kosteten nur Strom.
        static final int BILD = 20;
        static final int BLENDE = 240;   // ms: so lange blendet die Zeile vor und nach dem Wechsel Ein-/Ausatmen
        static final int ANFANG = 600;   // ms: so lange blendet der Kreis beim Oeffnen ein
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), strich = new Paint(Paint.ANTI_ALIAS_FLAG), flaeche = new Paint(Paint.ANTI_ALIAS_FLAG);
        final SharedPreferences lauf;
        final View kreis;
        final String sEin, sAus;
        String sMin = "", sTempo = "";
        float rMin, rMax, radGezeichnet = -1, minBreite;
        int textGezeichnet = -1, tempoIn = -1;
        long minIn = -1, beginn;
        boolean sichtbar, laeuft;
        // Stelle im Atemzug, von stand() gerechnet
        float f;          // 0 = leer, 1 = voll
        boolean ein, tempoText;
        int r, textAlpha;
        long min;

        /** Der Takt: prueft 30-mal in der Sekunde, ob es etwas zu zeichnen gibt. Steht, sobald nicht geatmet wird oder nichts zu sehen ist. */
        final Runnable bild = new Runnable() {
            @Override public void run() {
                laeuft = false;
                if (!sichtbar || lauf.getInt("kind", 0) != 2 || !lauf.getBoolean("on", false)) return;
                stand();
                // an den Umkehrpunkten steht der Kreis fast: erst ab 0,4 Punkten Weg neu zeichnen
                if (Math.abs(radius() - radGezeichnet) >= 0.4f || android.os.SystemClock.uptimeMillis() - beginn < ANFANG + 2 * BILD) kreis.invalidate();
                if (textStand() != textGezeichnet) Screen.super.invalidate();
                laeuft = true;
                postOnAnimationDelayed(this, BILD);
            }
        };

        Screen(Context c) {
            super(c);
            setDefaultFocusHighlightEnabled(false); setWillNotDraw(false);
            p.setTypeface(Punkt.FONT);
            strich.setStyle(Paint.Style.STROKE); flaeche.setStyle(Paint.Style.FILL);
            lauf = Ende.st(c);
            sEin = getString(R.string.breathe_in); sAus = getString(R.string.breathe_out);
            kreis = new View(c) { @Override protected void onDraw(Canvas cv) { kreis(cv, getWidth() / 2f); } };
            addView(kreis);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l, h = b - t;
            float oben = 50 * k, unten = h - (Punkt.MP02 ? 18 * k : 0); // Luft zur Zeile darueber und zum Rand
            rMax = Math.min((unten - oben) / 2f, w * 0.4f) - 2 * k;     // hohe Bildschirme: die Breite begrenzt; 2 fuer den Strich
            rMin = 12 * k;
            int cx = w / 2, cy = Math.round((oben + unten) / 2f), halb = (int) Math.ceil(rMax + 2 * k) + 1;
            kreis.layout(cx - halb, cy - halb, cx + halb, cy + halb);
        }

        /** Alles neu (Aufrufe aus der Activity): Zeile, Kreis, und der Takt laeuft an, falls geatmet wird. */
        @Override public void invalidate() {
            super.invalidate();
            if (kreis == null) return;
            kreis.invalidate();
            takt();
        }

        @Override public void onVisibilityAggregated(boolean zuSehen) {
            super.onVisibilityAggregated(zuSehen);
            sichtbar = zuSehen;
            if (zuSehen) takt(); else { removeCallbacks(bild); laeuft = false; }
        }

        void takt() {
            if (laeuft) return;
            beginn = android.os.SystemClock.uptimeMillis();
            removeCallbacks(bild);
            bild.run();
        }

        /** Stelle im Atemzug aus denselben Werten, aus denen Atem.klopfen rechnet. */
        void stand() {
            long jetzt = System.currentTimeMillis();
            r = lauf.getInt("rate", 6);
            long all = Atem.cycle(r), in = (long) (all * Atem.IN), t = Math.floorMod(jetzt - lauf.getLong("since", 0), all);
            ein = t < in;
            // Einatmen: weich an, weich aus. Ausatmen: laesst zuerst rascher los und laeuft lang aus, wie die Luft selbst.
            if (ein) f = (float) (0.5 - 0.5 * Math.cos(Math.PI * t / in));
            else f = (float) (0.5 + 0.5 * Math.cos(Math.PI * Math.pow((double) (t - in) / (all - in), 0.8)));
            long seit = ein ? t : t - in, bis = ein ? in - t : all - t;
            textAlpha = (int) Math.min(255, 255 * Math.min(seit, bis) / BLENDE);
            tempoText = jetzt < tempoBis;
            min = Math.max(1, (lauf.getLong("end", 0) - jetzt + 59999) / 60000);
        }

        float radius() { return rMin + f * (rMax - rMin); }

        /** Aendert sich diese Zahl, ist die Zeile oben neu zu zeichnen. */
        int textStand() { return (tempoText ? 1 << 20 | r : (ein ? 1 << 19 : 0) | textAlpha) | (int) min << 21; }

        void text(Canvas c, String s, float x, float y, float size, int col) {
            p.setTextSize(size * k); p.setColor(col); p.setStyle(Paint.Style.FILL);
            c.drawText(s, x, y, p);
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            SharedPreferences s = lauf;
            if (s.getInt("kind", 0) == 2) { breath(c); return; }
            boolean on = s.getBoolean("on", false);
            long left = on ? Math.max(0, s.getLong("end", 0) - System.currentTimeMillis()) : s.getLong("left", 0);
            long total = Math.max(1, s.getLong("total", 1));
            long sec = (left + 999) / 1000;
            // wie Punkts laufender Timer: Zeit 77 mittig auf Schwarz, darunter grau eine Zeile (was laeuft bzw. der Zustand)
            String state = on ? s.getString("label", "") : getString(left > 0 ? R.string.pause : R.string.finished);
            Punkt.zeit(c, this, p, k, String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60), state, on);
        }

        /** Zeile ueber dem Kreis: links Ein-/Ausatmen (blendet am Wechsel), rechts der Rest; nach 4/6 kurz das Tempo. */
        void breath(Canvas c) {
            stand();
            textGezeichnet = textStand();
            float rand = Punkt.MP02 ? 20 : Punkt.FOCUS_X, y = 30 * k;
            if (tempoText) {
                if (r != tempoIn) { sTempo = getString(R.string.breaths_per_min, r); tempoIn = r; }
                text(c, sTempo, rand, y, Punkt.ROW_T, Punkt.DIM);
                return;
            }
            if (min != minIn) { sMin = getString(R.string.min_left, min); minIn = min; p.setTextSize(Punkt.ROW_T * k); minBreite = p.measureText(sMin); }
            text(c, sMin, getWidth() - rand - minBreite, y, Punkt.ROW_T, Punkt.DIM);
            p.setAlpha((Punkt.DIM >>> 24) * textAlpha / 255);
            c.drawText(ein ? sEin : sAus, rand, y, p);
        }

        /**
         * Der Kreis: ein feiner fester Ring zeigt, wie weit der Atem reicht. Darin waechst der Ring des Atems, wird dabei
         * kraeftiger und fuellt sich leicht; voll liegt er auf dem festen Ring. Nur Abstufungen von Punkt.FG.
         */
        void kreis(Canvas c, float m) {
            if (lauf.getInt("kind", 0) != 2) return;
            stand();
            float rad = radius(), da = Math.min(1f, (android.os.SystemClock.uptimeMillis() - beginn) / (float) ANFANG);
            strich.setColor(Punkt.FAINT); strich.setAlpha((int) ((Punkt.FAINT >>> 24) * da)); strich.setStrokeWidth(k);
            c.drawCircle(m, m, rMax, strich);
            flaeche.setColor(Punkt.FG); flaeche.setAlpha((int) (36 * f * da));
            c.drawCircle(m, m, rad, flaeche);
            strich.setColor(Punkt.FG); strich.setAlpha((int) (255 * da)); strich.setStrokeWidth((1.5f + 1.5f * f) * k);
            c.drawCircle(m, m, rad, strich);
            radGezeichnet = rad;
        }
    }
}
