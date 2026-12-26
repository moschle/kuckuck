package de.schlenstedt.mp02.ui;

import android.app.Activity;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Die eine Meldung fuer alle Apps: wie bei Punkt allein und mittig auf dem ganzen Bildschirm, 24, weiss, fuer vier Sekunden.
 * Der naechste Tastendruck nimmt sie nur weg und loest sonst nichts aus (das erledigt Seite). Sieht aus wie Liste.status(),
 * braucht aber keine sichtbare Liste: fuer Schreibfelder, Lese- und Bildseiten.
 *
 * Fuer das Gelingen einer Handlung („Notiz gespeichert“) bleibt Punkts Bestaetigung mit dem Haken.
 *
 * Nach Message.show aus quorploops mp02-ui (https://git.brokenpipes.de/mp02/ui, GPLv3); ersetzt die eigenen Meldungs-Ansichten
 * der Apps, die sich in Dauer und im Wegnehmen unterschieden.
 */
public final class Meldung {
    /** So lange steht eine Meldung, wie Liste.status(). */
    public static final long DAUER_MS = Punkt.Liste.HINWEIS_MS;
    private static final Object MARKE = new Object(), HAKEN = new Object();

    private Meldung() { }

    /** Zeigt text ueber dem Inhalt der Activity; eine neue Meldung ersetzt die alte. Leer oder null nimmt sie weg. */
    public static void zeige(Activity a, CharSequence text) { zeige(a, text, false); }

    /** wandert: geht die Activity, solange die Meldung steht, zeigt Seite sie als Fenster weiter (fuer „Gespeichert“ und Schluss). */
    public static void zeige(Activity a, CharSequence text, boolean wandert) {
        if (text == null || text.length() == 0) { weg(a); return; }
        View wurzel = a.findViewById(android.R.id.content);
        if (!(wurzel instanceof FrameLayout)) { Punkt.toastFenster(a, text); return; }
        FrameLayout inhalt = (FrameLayout) wurzel;
        Blatt v = (Blatt) inhalt.findViewWithTag(MARKE);
        if (v == null) {
            v = new Blatt(a);
            v.setTag(MARKE);
            inhalt.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        v.setBackgroundColor(Punkt.BG);
        v.wandert = wandert;
        v.setText(text);
        v.setContentDescription(text);
        v.setVisibility(View.VISIBLE);
        v.bringToFront();
        v.removeCallbacks(v.weg);
        v.postDelayed(v.weg, DAUER_MS);
    }

    /** Eine Handlung ist gelungen („Gespeichert“, „Gelöscht“): Punkts Bestaetigung mit dem Haken, zwei Sekunden, ueber dem
     *  Inhalt der Activity. Geht die Activity vorher, zeigt Seite den Satz als Fenster weiter. */
    public static void gelungen(Activity a, CharSequence text) {
        View wurzel = a.findViewById(android.R.id.content);
        if (!(wurzel instanceof FrameLayout)) { Punkt.toastFenster(a, text); return; }
        weg(a);
        FrameLayout inhalt = (FrameLayout) wurzel;
        Bestaetigung b = (Bestaetigung) inhalt.findViewWithTag(HAKEN);
        if (b == null) {
            b = new Bestaetigung(a);
            b.setTag(HAKEN);
            inhalt.addView(b, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        b.bringToFront();
        b.zeige(text.toString());
    }

    /** Steht in a gerade eine Meldung? */
    public static boolean steht(Activity a) {
        View wurzel = a.findViewById(android.R.id.content);
        View v = wurzel == null ? null : wurzel.findViewWithTag(MARKE);
        return v != null && v.getVisibility() == View.VISIBLE;
    }

    /** Der Text der Meldung, die gerade steht, sonst "". */
    public static CharSequence text(Activity a) {
        View wurzel = a.findViewById(android.R.id.content);
        View v = wurzel == null ? null : wurzel.findViewWithTag(MARKE);
        return v instanceof TextView && v.getVisibility() == View.VISIBLE ? ((TextView) v).getText() : "";
    }

    /** Der Text einer Meldung, die mit der Activity gehen soll, sonst null. */
    static CharSequence wandernd(Activity a) {
        View wurzel = a.findViewById(android.R.id.content);
        View v = wurzel == null ? null : wurzel.findViewWithTag(MARKE);
        return v instanceof Blatt && v.getVisibility() == View.VISIBLE && ((Blatt) v).wandert ? ((Blatt) v).getText() : null;
    }

    /** Der Satz einer Bestaetigung (gelungen), die noch steht, waehrend die Activity schliesst, sonst null. */
    static String gelungenGehend(Activity a) {
        View wurzel = a.findViewById(android.R.id.content);
        View b = wurzel == null ? null : wurzel.findViewWithTag(HAKEN);
        return b instanceof Bestaetigung && a.isFinishing() ? ((Bestaetigung) b).steht() : null;
    }

    /** Nimmt die Meldung sofort weg; true, wenn eine dastand. */
    public static boolean weg(Activity a) {
        View wurzel = a.findViewById(android.R.id.content);
        View v = wurzel == null ? null : wurzel.findViewWithTag(MARKE);
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        v.removeCallbacks(((Blatt) v).weg);
        v.setVisibility(View.GONE);
        return true;
    }

    private static final class Blatt extends TextView {
        final Runnable weg = () -> setVisibility(View.GONE);
        boolean wandert;

        Blatt(Activity a) {
            super(a);
            float k = Punkt.scale(a);
            setTextColor(Punkt.FG);
            setTypeface(Punkt.FONT);
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * k);
            setPadding((int) (Punkt.ROW_X * k), 0, (int) (Punkt.ROW_X * k), 0);
            setGravity(Gravity.CENTER);
        }
    }
}
