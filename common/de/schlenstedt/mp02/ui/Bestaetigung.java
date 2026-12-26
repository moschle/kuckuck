package de.schlenstedt.mp02.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * Bestaetigung nach Punkts ConfirmationDialog: grauer Grund, ein Haken, der sich zeichnet, darunter der Satz in Zeilengroesse.
 * Verschwindet von selbst. Der Haken ist selbst gezeichnet.
 */
public final class Bestaetigung extends View {
    private static final int GRAU = 0xff343434;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float k;
    private String text = "";
    private float stand;
    private ValueAnimator lauf;
    private final Runnable weg = () -> setVisibility(GONE);

    public Bestaetigung(Context c) {
        super(c);
        k = Punkt.scale(c);
        p.setTypeface(Punkt.FONT);
        setVisibility(GONE);
    }

    /** Zwei Sekunden, wie „Notiz gespeichert“ im Original. */
    public void zeige(String s) {
        text = s;
        setContentDescription(s);
        setVisibility(VISIBLE);
        removeCallbacks(weg);
        postDelayed(weg, 2000);
        if (lauf != null) lauf.cancel();
        lauf = ValueAnimator.ofFloat(0f, 1f);
        lauf.setDuration(400);
        lauf.addUpdateListener(a -> { stand = (float) a.getAnimatedValue(); invalidate(); });
        lauf.start();
    }

    /** Der Satz, solange die Bestaetigung steht, sonst null. */
    public String steht() { return getVisibility() == VISIBLE ? text : null; }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(GRAU);
        float m = getWidth() / 2f, y = getHeight() / 2f - 16 * k;   // Haken 21 x 16 mit 6 Abstand ueber dem Satz
        p.setColor(Punkt.FG); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * k); p.setStrokeCap(Paint.Cap.ROUND);
        float x0 = m - 10 * k, y0 = y - 6 * k, x1 = m - 3 * k, y1 = y, x2 = m + 10 * k, y2 = y - 14 * k;
        float a = Math.min(1, stand / 0.35f), b = Math.max(0, (stand - 0.35f) / 0.65f);
        if (stand > 0) c.drawLine(x0, y0, x0 + (x1 - x0) * a, y0 + (y1 - y0) * a, p);
        if (b > 0) c.drawLine(x1, y1, x1 + (x2 - x1) * b, y1 + (y2 - y1) * b, p);
        p.setStyle(Paint.Style.FILL);
        p.setTextSize(Punkt.ROW_T * k);
        String s = Punkt.fit(p, text, getWidth() - 10 * k);
        c.drawText(s, m - p.measureText(s) / 2, y + 30 * k, p);
    }
}
