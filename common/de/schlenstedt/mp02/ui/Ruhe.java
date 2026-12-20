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
        /** Anzahl im Kreis davor (verpasste Anrufe, neue Nachrichten); 0 = kein Kreis. */
        public int kreis;
        /** Glocke davor (naechster Wecker). */
        public boolean glocke;
        /** Zustandspunkt davor (andere Telefone, Einstellung „Signalpunkt“). */
        public boolean punkt;
        public Zeile(String text) { this.text = text; }
        public static Zeile anzahl(int n, String text) { Zeile z = new Zeile(text); z.kreis = n; return z; }
        public static Zeile wecker(String zeit) { Zeile z = new Zeile(zeit); z.glocke = true; return z; }
    }

    private final List<Zeile> zeilen = new ArrayList<>();

    public Ruhe(Context c) { super(c); }

    /** Die Zeilen unter der Uhr, in dieser Reihenfolge; es passen meist drei. */
    public void zeilen(List<Zeile> z) { zeilen.clear(); if (z != null) zeilen.addAll(z); invalidate(); }

    /** Die Zeilen, wie sie jetzt gezeichnet werden. Haengen sie vom Zustand der App ab, hier ueberschreiben: dann
     *  genuegt invalidate(), und die Zeilen sind bei jedem Zeichnen frisch. */
    protected List<Zeile> zeilen() { return zeilen; }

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
        if (gestellt) { c.drawText(wochentag(jetzt), dx, 87 * k, p); c.drawText(datum(jetzt), dx, 119 * k, p); }
        reihe(c, 162 * k, getHeight() - tiefer);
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
        if (gestellt) { c.drawText(wochentag(jetzt), dx, B - 33 * k, p); c.drawText(datum(jetzt), dx, B - 1 * k, p); }
        reihe(c, B + 42 * k, getHeight());
    }

    private void reihe(Canvas c, float y, float unten) {
        p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
        for (Zeile z : zeilen()) {
            if (y > unten - 4 * k) break;
            if (z.glocke) Zeichen.glocke(c, p, Punkt.FOCUS_X, y, Punkt.ROW_T * k);
            else if (z.kreis > 0) Zeichen.kreisRuhe(c, p, Punkt.FOCUS_X - 4 * k, y, Punkt.ROW_T * k, z.kreis, k);
            else if (z.punkt) Zeichen.punkt(c, p, Punkt.FOCUS_X, y, Punkt.ROW_T * k, k);
            c.drawText(Punkt.fit(p, z.text, getWidth() - Punkt.ROW_X - Punkt.FOCUS_X), Punkt.ROW_X, y, p);
            y += Punkt.ROW_H * k;
        }
    }
}
