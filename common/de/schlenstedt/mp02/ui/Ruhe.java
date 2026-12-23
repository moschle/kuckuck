package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.text.format.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Ruhebildschirm wie Punkts Startbildschirm: grosse Uhr, Wochentag und Datum, darunter bis zu drei graue Zeilen
 * (was wartet, Netzproblem, Akku, Ruhemodus, naechster Wecker). Die Uhr geht von selbst; die Zeilen setzt die App.
 * MP02: Uhr 77 bei x 5, Grundlinie 120; Wochentag/Datum 24 weiss ab x 225 (87 / 119); Zeilen ab 162, Abstand 32.
 * Andere Telefone: Uhr auf der Ankerlinie, notfalls kleiner, damit Wochentag und Datum daneben passen.
 * Datumsmuster: Schluessel common_idle_date_pattern in den Ressourcen der App (sonst „dd MMM“ / „MMM dd“).
 */
public class Ruhe extends Schirm {
    /** Eine Zeile unter der Uhr; davor hoechstens ein Zeichen. */
    public static final class Zeile {
        public final String text;
        /** Glocke davor (naechster Wecker). */
        public boolean glocke;
        public Zeile(String text) { this.text = text; }
        public static Zeile wecker(String zeit) { Zeile z = new Zeile(zeit); z.glocke = true; return z; }
    }

    private final List<Zeile> zeilen = new ArrayList<>();
    /** Wie weit Wochentag und Datum zu sehen sind (0 bis 1); „Guten Morgen“ laesst sie weg und blendet sie beim Schliessen ein. */
    protected float datumDa = 1;

    public Ruhe(Context c) { super(c); }

    /** Die Zeilen unter der Uhr, in dieser Reihenfolge; es passen meist drei. */
    public void zeilen(List<Zeile> z) { zeilen.clear(); if (z != null) zeilen.addAll(z); invalidate(); }

    /** Die Zeilen, wie sie jetzt gezeichnet werden. Haengen sie vom Zustand der App ab, hier ueberschreiben: dann
     *  genuegt invalidate(), und die Zeilen sind bei jedem Zeichnen frisch. */
    protected List<Zeile> zeilen() { return zeilen; }

    /** Farbe, um den Anteil da (0 bis 1) durchscheinend. */
    protected static int blass(int farbe, float da) { return (farbe & 0x00ffffff) | (Math.round((farbe >>> 24) * da) << 24); }

    private String zeit(Date d) { return new SimpleDateFormat(DateFormat.is24HourFormat(getContext()) ? "H:mm" : "h:mm", Locale.getDefault()).format(d); }
    private static String wochentag(Date d) { String w = new SimpleDateFormat("EEE", Locale.getDefault()).format(d); return w.endsWith(".") ? w.substring(0, w.length() - 1) : w; }
    private String datum(Date d) {
        return new SimpleDateFormat(Punkt.text(getContext(), "common_idle_date_pattern", Punkt.de() ? "dd MMM" : "MMM dd"), Locale.getDefault()).format(d);
    }
    private static String amPm() { return Calendar.getInstance().get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM"; }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        Date jetzt = new Date();
        boolean gestellt = jetzt.getTime() > 1704067200000L;   // ohne Netz steht die Uhr nach dem Start auf 1970: Striche statt 00:00
        String t = gestellt ? zeit(jetzt) : "--:--";
        boolean zwoelf = !DateFormat.is24HourFormat(getContext());
        if (Punkt.MP02) mp02(c, jetzt, t, gestellt, zwoelf); else hoch(c, jetzt, t, gestellt, zwoelf);
        postInvalidateDelayed(60050 - System.currentTimeMillis() % 60000);   // zur vollen Minute neu
    }

    private void mp02(Canvas c, Date jetzt, String t, boolean gestellt, boolean zwoelf) {
        float tiefer = Punkt.tiefer(this, k);
        c.save(); c.translate(0, tiefer);
        p.setColor(Punkt.FG); p.setTextSize(77 * k);
        c.drawText(t, 5 * k, 120 * k, p);
        float rechts = 5 * k + p.measureText(t);
        if (zwoelf) { p.setTextSize(16 * k); c.drawText(amPm(), rechts + 2 * k, 120 * k, p); rechts += 2 * k + p.measureText("PM"); }
        p.setTextSize(24 * k);
        float dx = Math.max(225 * k, rechts + 12 * k);
        p.setColor(blass(Punkt.FG, datumDa));
        if (gestellt) { c.drawText(wochentag(jetzt), dx, 87 * k, p); c.drawText(datum(jetzt), dx, 119 * k, p); }
        darunter(c, 120 * k, getHeight() - tiefer);
        c.restore();
    }

    private void hoch(Canvas c, Date jetzt, String t, boolean gestellt, boolean zwoelf) {
        float B = Punkt.grund(this, k);
        p.setTextSize(Punkt.ROW_T * k);
        float dw = gestellt ? Math.max(p.measureText(wochentag(jetzt)), p.measureText(datum(jetzt))) : 0;
        p.setTextSize(16 * k); float aw = zwoelf ? 2 * k + p.measureText("PM") : 0;
        float g = 77 * k; p.setTextSize(g);
        while (g > 48 * k && Punkt.FOCUS_X + p.measureText(t) + aw + 12 * k + dw > getWidth() - Punkt.FOCUS_X) { g -= 2 * k; p.setTextSize(g); }
        p.setColor(Punkt.FG);
        c.drawText(t, Punkt.FOCUS_X, B, p);
        float rechts = Punkt.FOCUS_X + p.measureText(t);
        if (zwoelf) { p.setTextSize(16 * k); c.drawText(amPm(), rechts + 2 * k, B, p); rechts += aw; }
        p.setTextSize(Punkt.ROW_T * k);
        float dx = Math.min(Math.max(225 * k, rechts + 12 * k), Math.max(rechts + 12 * k, getWidth() - Punkt.FOCUS_X - dw));
        p.setColor(blass(Punkt.FG, datumDa));
        if (gestellt) { c.drawText(wochentag(jetzt), dx, B - 33 * k, p); c.drawText(datum(jetzt), dx, B - 1 * k, p); }
        darunter(c, B, getHeight());
    }

    /** Was unter der Uhr steht (Grundlinie der Uhr: grund, unterer Rand: unten): hier die grauen Zeilen. */
    protected void darunter(Canvas c, float grund, float unten) { reihe(c, grund + 42 * k, unten); }

    private void reihe(Canvas c, float y, float unten) {
        p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
        for (Zeile z : zeilen()) {
            if (y > unten - 4 * k) break;
            if (z.glocke) Zeichen.glocke(c, p, Punkt.FOCUS_X, y, Punkt.ROW_T * k);
            c.drawText(Punkt.fit(p, z.text, getWidth() - Punkt.ROW_X - Punkt.FOCUS_X), Punkt.ROW_X, y, p);
            y += Punkt.ROW_H * k;
        }
    }
}
