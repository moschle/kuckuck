package de.schlenstedt.mp02.nachrichten;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import de.schlenstedt.mp02.ui.Faden;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Richtung;
import java.util.ArrayList;
import java.util.List;

/**
 * Eine Nachricht allein (Punkts ConversationSingleMessage): oben das Datum, darunter die Blase, empfangene weiss gefuellt mit
 * dunkler Schrift, eigene nur als Umriss. Am Ende steht grau die erste Handlung des Menues, das mit runter oder der Mitteltaste kommt.
 */
final class Lesen extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path weg = new Path();
    private final RectF r = new RectF();
    private final float k;
    private final List<String> zeilen = new ArrayList<>();
    private Faden.B b;
    private String handlung = "";
    private float oben, gesamt;
    private int breite = -1;

    Lesen(Context c) { super(c); k = Punkt.scale(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

    void set(Faden.B b, String handlung) { this.b = b; this.handlung = handlung; oben = 0; breite = -1; invalidate(); }

    private float zh() { return 24 * k * 1.15f; }

    private void anordnen() {
        breite = getWidth();
        p.setTextSize(24 * k);
        zeilen.clear();
        Faden.wrap(p, b.text, breite - (b.ich ? 68 : 55) * k, zeilen);
        gesamt = 36 * k + zeilen.size() * zh() + 6 * k + 50 * k;
    }

    /** false: es geht nicht weiter (unten: Menue). */
    boolean blaettern(int d) {
        float ende = Math.max(0, gesamt - getHeight()), neu = Math.max(0, Math.min(ende, oben + d * (getHeight() - 2 * zh())));
        if (neu == oben) return false;
        oben = neu;
        invalidate();
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        if (b == null) return;
        if (getWidth() != breite) anordnen();
        float w = getWidth(), y = -oben, e = 12 * k;
        p.setStyle(Paint.Style.FILL); p.setColor(Punkt.FG); p.setTextSize(16 * k);
        c.drawText(b.wann, b.ich ? w - 15 * k - p.measureText(b.wann) : 15 * k, y + 30 * k, p);
        p.setTextSize(24 * k);
        float tw = 0;
        for (String z : zeilen) tw = Math.max(tw, p.measureText(z));
        float bw = tw + (b.ich ? 33 : 20) * k, bx = b.ich ? w - 5 * k - bw : 5 * k;
        r.set(bx, y + 36 * k, bx + bw, y + 42 * k + zeilen.size() * zh());
        weg.reset();
        weg.addRoundRect(r, b.ich ? new float[]{e, e, 0, 0, e, e, e, e} : new float[]{0, 0, e, e, e, e, e, e}, Path.Direction.CW);
        if (b.ich) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, k)); }
        c.drawPath(weg, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(b.ich ? Punkt.FG : 0xff1e1e1e);
        float ty = y + 38 * k + zh() * 0.8f;
        float tx = bx + (b.ich ? 16 : 10) * k;
        for (String z : zeilen) { c.drawText(z, Richtung.x(p, z, tx, tx + tw), ty, p); ty += zh(); }
        if (oben >= gesamt - getHeight() - 1) { p.setColor(Punkt.DIM); c.drawText(handlung, Punkt.ROW_X * k, getHeight() - 20 * k, p); }
    }
}
