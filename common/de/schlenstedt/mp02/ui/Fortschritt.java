package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.graphics.Canvas;

/**
 * Vorschlag „Punktskala“ als Bildschirm: Fortschritt oder Stand als Reihe von Punkten auf der Ankerlinie
 * (r 4,5, Abstand 15, erreicht weiss, der Rest Punkt.FAINT), darueber weiss was laeuft, darunter grau eine gewoehnliche
 * Zeile („12 von 30“). Solange die Arbeit laeuft, atmet unten der Puls. Nicht fuer Lautstaerke oder Uhrzeit (-> GrosseZahl).
 */
public class Fortschritt extends Schirm {
    private String titel, unten;
    private int wert, max = 10;
    private boolean arbeitet;

    public Fortschritt(Context c) { super(c); }

    /** titel ueber den Punkten, wert von max (5 oder 10), unten eine gewoehnliche Zeile, arbeitet = Puls. */
    public void zeige(String titel, int wert, int max, String unten, boolean arbeitet) {
        this.titel = titel; this.wert = Math.max(0, Math.min(wert, max)); this.max = Math.max(1, max); this.unten = unten; this.arbeitet = arbeitet;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        float w = getWidth(), B = Punkt.grund(this, k);
        text(c, titel, Punkt.FOCUS_X + 3 * k, B - 47 * k, Punkt.ROW_T, Punkt.FG, w - 2 * Punkt.FOCUS_X - 3 * k);
        p.setColor(Punkt.FG);
        Zeichen.punkte(c, p, Punkt.FOCUS_X, B - Punkt.FOCUS_T * k * 0.27f, wert, max, 4.5f * k, 15 * k);
        text(c, unten, Punkt.ROW_X, B + 40 * k, Punkt.ROW_T, Punkt.DIM, w - Punkt.ROW_X - 6);
        if (arbeitet) { Zeichen.puls(c, p, w / 2f, getHeight() - 11 * k, k); postInvalidateDelayed(50); }
    }
}
