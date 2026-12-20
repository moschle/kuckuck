package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * Grundlage der ganzen Bildschirme (GrosseZahl, Ruhe, Fortschritt): eine Ansicht, die sich selbst zeichnet, im Punkt-Stil (Schrift, Farben, Schriftgroessen-Faktor k). Tasten wertet die App aus und ruft die
 * Methoden der Ansicht auf, wie bei Punkt.Liste.
 */
public abstract class Schirm extends View {
    protected final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    protected final float k;

    protected Schirm(Context c) {
        super(c);
        k = Punkt.scale(c);
        Punkt.farben(c);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        p.setTypeface(Punkt.FONT);
    }

    /** Text in Groesse size (Punkte, wird mit k multipliziert) und Farbe, auf die Breite b gekuerzt. Gibt das rechte Ende zurueck. */
    protected float text(Canvas c, String s, float x, float y, float size, int farbe, float b) {
        if (s == null || s.isEmpty()) return x;
        p.setTextSize(size * k); p.setColor(farbe);
        String t = Punkt.fit(p, s, b);
        c.drawText(t, x, y, p);
        return x + p.measureText(t);
    }

    /** Waagrecht mittig gesetzter Text. */
    protected void mittig(Canvas c, String s, float y, float size, int farbe) {
        if (s == null || s.isEmpty()) return;
        p.setTextSize(size * k); p.setColor(farbe);
        String t = Punkt.fit(p, s, getWidth() - 2 * Punkt.FOCUS_X);
        c.drawText(t, (getWidth() - p.measureText(t)) / 2, y, p);
    }
}
