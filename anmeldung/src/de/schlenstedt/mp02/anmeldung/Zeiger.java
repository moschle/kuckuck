package de.schlenstedt.mp02.anmeldung;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Ring ueber der Seite, der sich mit den Tasten bewegt. Weiss mit dunklem Rand, damit er auf jedem Grund zu sehen ist. */
final class Zeiger extends View {
    float x = -1, y = -1;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Zeiger(Context c) { super(c); p.setStyle(Paint.Style.STROKE); setVisibility(GONE); }

    void hin(float nx, float ny) {
        x = Math.max(2, Math.min(getWidth() - 2, nx)); y = Math.max(2, Math.min(getHeight() - 2, ny));
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (x < 0) { x = getWidth() / 2f; y = getHeight() / 2f; }
        p.setStrokeWidth(6); p.setColor(0xff000000); c.drawCircle(x, y, 11, p);
        p.setStrokeWidth(3); p.setColor(0xffffffff); c.drawCircle(x, y, 11, p);
    }
}
