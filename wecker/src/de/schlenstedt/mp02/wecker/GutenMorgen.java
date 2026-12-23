package de.schlenstedt.mp02.wecker;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Ruhe;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * „Guten Morgen“ nach dem Wecker: Punkts Uhr genau dort, wo sie auch auf dem Ruhebildschirm steht, darueber klein der Gruss,
 * darunter klein das Wetter. Bleibt stehen, bis man ihn schliesst (Punkt, Zurueck oder 0); dann kommt das Datum dazu.
 * Runter zeigt den Tag: Wetter und Termine, eine Zeile je Sache; Zurueck fuehrt wieder zum Gruss.
 * Daten: Morgenwetter (frisch oder /sdcard/MP02/wetter.txt) und /sdcard/MP02/heute.txt, vom Kalender bei jedem Abgleich.
 */
public class GutenMorgen extends de.schlenstedt.mp02.ui.Seite {
    static final String ORDNER = "MP02";
    static final long HOECHSTENS = 4 * 3600000L; // danach ist der Morgen vorbei
    Punkt.Liste liste;
    Gruss gruss;
    long seit;
    boolean geht;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true); // Bildschirm nicht selbst einschalten: erscheint beim ersten Blick aufs Telefon
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        seit = System.currentTimeMillis();
        gruss = new Gruss(this);
        liste = new Punkt.Liste(this);
        liste.setVisibility(View.GONE);
        FrameLayout f = new FrameLayout(this);
        f.addView(gruss); f.addView(liste);
        setContentView(f);
        gruss.requestFocus();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); seit = System.currentTimeMillis(); tag(false); }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        if (Math.abs(System.currentTimeMillis() - seit) > HOECHSTENS) { finish(); return; }
        Morgenwetter.horcher = this::fuellen;
        fuellen();
        Morgenwetter.holen(this);
    }

    @Override protected void onPause() { super.onPause(); Morgenwetter.horcher = null; }

    boolean imTag() { return liste.getVisibility() == View.VISIBLE; }

    void tag(boolean an) {
        liste.setVisibility(an ? View.VISIBLE : View.GONE);
        gruss.setVisibility(an ? View.GONE : View.VISIBLE);
        (an ? liste : gruss).requestFocus();
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (geht) return true;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (imTag()) { if (liste.selected() == 0) tag(false); else liste.move(-1); }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (imTag()) liste.move(1); else tag(true);
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (imTag()) { tag(false); return true; }
                schliessen(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_0:
                schliessen(); return true;
            default: return super.onKeyDown(c, e);
        }
    }

    void schliessen() {
        geht = true;
        tag(false);
        gruss.gehen(() -> { finish(); overridePendingTransition(0, 0); });
    }

    static File datei(String name) { return new File(new File(Environment.getExternalStorageDirectory(), ORDNER), name); }

    static List<String> zeilen(File f) {
        List<String> l = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String s;
            while ((s = r.readLine()) != null && l.size() < 200) l.add(s);
        } catch (Exception ignored) { }
        return l;
    }

    /** Wetter von heute: Lage, Regen und Nacht; leer ohne Daten. */
    List<Punkt.Item> wetter(Morgenwetter w) {
        List<Punkt.Item> l = new ArrayList<>();
        if (w == null) return l;
        l.add(MainActivity.wert(getString(R.string.from_to, w.min.replace("°", ""), w.max.replace("°", "")), w.heute, "wetter"));
        if (w.regen > 0) l.add(MainActivity.wert(getString(R.string.rain), w.regen + " %", "wetter"));
        return l;
    }

    /** Termine von heute aus heute.txt („start\tende\tganztags\tTitel\tOrt“), hoechstens n. */
    List<Punkt.Item> termine(int n) {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long von = k.getTimeInMillis(), bis = von + 86400000L, jetzt = System.currentTimeMillis();
        List<Punkt.Item> l = new ArrayList<>();
        SimpleDateFormat hm = new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a", Locale.getDefault());
        for (String z : zeilen(datei("heute.txt"))) {
            if (z.startsWith("#")) continue;
            String[] t = z.split("\t", -1);
            if (t.length < 4) continue;
            try {
                long s = Long.parseLong(t[0]), e = Long.parseLong(t[1]);
                boolean ganz = "1".equals(t[2]);
                if (s >= bis || e <= von) continue;
                if (!ganz && e <= jetzt) continue; // schon vorbei
                Punkt.Item i = MainActivity.wert(ganz ? getString(R.string.all_day) : hm.format(new Date(s)), t[3], "termin");
                i.kurz = null; // langer Titel: abgeschnitten zeigen statt nur der Uhrzeit
                l.add(i);
                if (l.size() >= n) break;
            } catch (Exception ignored) { }
        }
        return l;
    }

    static int gruss() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h < 11 ? R.string.good_morning : h < 18 ? R.string.good_day : R.string.good_evening;
    }

    void fuellen() {
        Morgenwetter w = Morgenwetter.lesen();
        gruss.wetter(w);
        List<Punkt.Item> it = new ArrayList<>(wetter(w));
        List<Punkt.Item> t = termine(10);
        if (t.isEmpty()) it.add(new Punkt.Item(getString(R.string.no_events_today), null, "termin"));
        it.addAll(t);
        liste.set(it, liste.selected());
    }

    /** Der Gruss: Punkts Uhr an ihrem Platz, darueber der Gruss, darunter eine Zeile Wetter; beides grau, eine linke Kante. */
    static final class Gruss extends Ruhe {
        Morgenwetter w;
        ValueAnimator lauf;

        Gruss(Context c) { super(c); datumDa = 0; }

        void wetter(Morgenwetter neu) { w = neu; invalidate(); }

        /** Gruss und Wetter gehen, das Datum kommt: dann steht der Ruhebildschirm da, ohne dass sich die Uhr bewegt. */
        void gehen(Runnable danach) {
            if (lauf != null) return;
            lauf = ValueAnimator.ofFloat(0, 1).setDuration(270);
            lauf.addUpdateListener(a -> { datumDa = (float) a.getAnimatedValue(); invalidate(); });
            lauf.addListener(new AnimatorListenerAdapter() { @Override public void onAnimationEnd(Animator a) { danach.run(); } });
            lauf.start();
        }

        @Override protected void darunter(Canvas c, float grund, float unten) {
            float x = Punkt.FOCUS_X, b = getWidth() - 2 * x;
            int farbe = blass(Punkt.DIM, 1 - datumDa);
            text(c, getContext().getString(gruss()), x, grund - 76 * k, Punkt.ROW_T, farbe, b);
            if (w == null) return;
            String s = w.jetzt != null ? w.jetzt : getContext().getString(R.string.morning_day_short, w.max, w.heute);
            text(c, s, x, grund + 42 * k, Punkt.ROW_T, farbe, b);
        }
    }
}
