package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.graphics.Canvas;

/**
 * Grosse Zahl wie Punkts Stoppuhr, Timer und Lautstaerke: schwarzer Grund, die Zahl 77 gross und mittig,
 * darunter grau eine gewoehnliche Zeile (was OK tut oder was laeuft), davor auf Wunsch der Zustandspunkt.
 * Zeichnet mit Punkt.zeit; die Zahl wird kleiner, bis sie in die Breite passt.
 */
public class GrosseZahl extends Schirm {
    private String zahl = "", unten;
    private boolean laeuft;

    public GrosseZahl(Context c) { super(c); }

    /** zahl gross, unten (oder null) darunter; laeuft = Zustandspunkt vor der unteren Zeile (laeuft, nimmt auf).
     *  Zeichnet nur neu, wenn sich etwas aendert; darf darum auch aus onDraw einer Unterklasse kommen (laufende Zeit). */
    public void zeige(String zahl, String unten, boolean laeuft) {
        String z = zahl == null ? "" : zahl;
        if (z.equals(this.zahl) && java.util.Objects.equals(unten, this.unten) && laeuft == this.laeuft) return;   // nichts neu: kein Zeichnen
        this.zahl = z; this.unten = unten; this.laeuft = laeuft;
        invalidate();
    }

    public String zahl() { return zahl; }

    @Override protected void onDraw(Canvas c) {
        Punkt.zeit(c, this, p, k, zahl, unten, laeuft);
    }
}
