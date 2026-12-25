package de.schlenstedt.mp02.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** Ausgewaehlte Zeile zu breit: wie bei Punkt (marquee) laeuft sie nach einer Pause zweimal durch, dann steht sie gekuerzt. */
public final class Lauftext {
    static final float PX_S = 28f, LUECKE = 40f;
    static final long PAUSE = 1500, TAKT = 50;
    private String text;
    private float weg;
    private int runden;
    private long seit;

    public void neu() { text = null; }

    /** wach: Bildschirm an und sichtbar, sonst steht der Text (spart Akku); weiter zeichnet v neu. */
    public void zeichne(Canvas c, Paint p, String s, float x, float y, float b, float k, boolean wach, View v, Runnable weiter) {
        if (p.measureText(s) <= b) { c.drawText(s, x, y, p); return; }
        long jetzt = SystemClock.uptimeMillis();
        if (!s.equals(text)) { text = s; weg = 0; runden = 0; seit = jetzt + PAUSE; }
        boolean laeuft = runden < 2 && wach;
        if (!laeuft || jetzt < seit) { c.drawText(Punkt.fit(p, s, b), x, y, p); if (laeuft) v.postDelayed(weiter, seit - jetzt); return; }
        float tw = p.measureText(s), luecke = LUECKE * k;
        weg += PX_S * k * Math.min(200, jetzt - seit) / 1000f;
        seit = jetzt;
        if (weg >= tw + luecke) { weg = 0; runden++; seit = jetzt + PAUSE; }
        c.save(); c.clipRect(x, y - Punkt.FOCUS_T * k * 1.2f, x + b, y + Punkt.FOCUS_T * k * 0.4f);
        c.drawText(s, x - weg, y, p);
        if (weg > 0) c.drawText(s, x - weg + tw + luecke, y, p);
        c.restore();
        v.postDelayed(weiter, TAKT);
    }
}
