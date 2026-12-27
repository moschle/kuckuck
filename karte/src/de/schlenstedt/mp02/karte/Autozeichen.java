package de.schlenstedt.mp02.karte;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import de.schlenstedt.mp02.ui.Zeichen;

/**
 * Pfeile, Kreisel und Baken fuer den Autobildschirm. Dieselben Richtungen wie Zeichen.richtung, aber fuer grosse Darstellung
 * gebaut: alle Winkel sind Vielfache von 45 Grad, die Spitze ist ein einziger Zug mit Gehrung, Kanten liegen auf ganzen Pixeln.
 */
final class Autozeichen {
    private Autozeichen() { }
    // Kasten 1 x 1, x nach rechts, y nach unten, fuer „links“; „rechts“ ist gespiegelt
    private static final float[] GERADE = {0.5f, 1, 0.5f, 0}, AB = {0.78f, 1, 0.78f, 0.3f, 0.08f, 0.3f}, HALB = {0.68f, 1, 0.68f, 0.56f, 0.2f, 0.08f},
        SCHARF = {0.76f, 1, 0.76f, 0.16f, 0.2f, 0.72f}, UM = {0.8f, 1, 0.8f, 0.14f, 0.26f, 0.14f, 0.26f, 0.82f};
    private static final float SCHENKEL = 0.3f;

    static float strich(float s, float u) { return Math.max(1, Math.round(Math.max(2 * u, 0.09f * s))); }

    /** Zeichen mit Fuss auf grund und Hoehe s. mitte: x ist die Mitte des Gezeichneten, sonst seine linke Kante. winkel: Ausfahrt aus dem Kreisel, 0 = geradeaus, rechts positiv. */
    static void richtung(Canvas c, Paint p, float x, float grund, float s, float u, int art, double winkel, boolean mitte) {
        if (art <= 0) return;
        float w = strich(s, u);
        grund = Math.round(grund);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeJoin(Paint.Join.MITER); p.setStrokeMiter(4);
        if (art == Zeichen.START || art == Zeichen.ZIEL) {
            float r = 0.32f * s, m = mitte ? x : x + r + w / 2;
            if (art == Zeichen.START) p.setStyle(Paint.Style.FILL);
            c.drawCircle(m, grund - 0.42f * s, r, p);
        } else if (art == Zeichen.KREISEL) {
            double a = Math.round(winkel / (Math.PI / 4)) * (Math.PI / 4);
            if (Math.abs(a) > 3) a = -0.75 * Math.PI; // zurueck: neben der Zufahrt hinaus
            float r = 0.2f, dx = (float) Math.sin(a), dy = (float) -Math.cos(a), l = 0.5f - Math.max(r + w / s / 2, -dx * 0.48f + (dx < 0 ? 0.03f : 0));
            float ox = mitte ? Math.round(x - 0.5f * s) : Math.round(x - l * s), o = grund - s;
            float mx = ox + 0.5f * s, my = o + 0.68f * s, lang = 0.5f + 0.18f * Math.max(0, -dy);
            c.drawCircle(mx, my, r * s, p);
            c.drawLine(mx, grund, mx, my + r * s, p);
            zug(c, p, new float[]{mx + dx * r * s, my + dy * r * s, mx + dx * lang * s, my + dy * lang * s}, 0.22f * s, w);
        } else {
            boolean rechts = art == Zeichen.RECHTS || art == Zeichen.HALBRECHTS || art == Zeichen.SCHARF_RECHTS;
            float[] f = art == Zeichen.GERADE ? GERADE : art == Zeichen.LINKS || art == Zeichen.RECHTS ? AB
                : art == Zeichen.HALBLINKS || art == Zeichen.HALBRECHTS ? HALB : art == Zeichen.UMKEHREN ? UM : SCHARF, z = new float[f.length];
            for (int i = 0; i < f.length; i += 2) { z[i] = (rechts ? 1 - f[i] : f[i]) * s; z[i + 1] = grund - s + f[i + 1] * s; }
            float[] sp = spitze(z, SCHENKEL * s, w);
            float l = Math.min(z[0] - w / 2, Math.min(sp[0], Math.min(sp[2], sp[4]))), r = Math.max(z[0] + w / 2, Math.max(sp[0], Math.max(sp[2], sp[4])));
            float weg = mitte ? x - (l + r) / 2 : x - l;
            weg = Math.round(z[0] + weg - w / 2) + w / 2 - z[0]; // Schaft auf ganze Pixel
            for (int i = 0; i < z.length; i += 2) z[i] += weg;
            zug(c, p, z, SCHENKEL * s, w);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Schenkelende, Scheitel, Schenkelende. Der Scheitel liegt so weit zurueck, wie die Gehrung vorsteht. */
    private static float[] spitze(float[] z, float lang, float w) {
        int n = z.length; double dx = z[n - 2] - z[n - 4], dy = z[n - 1] - z[n - 3], l = Math.hypot(dx, dy), k = lang * Math.sqrt(0.5);
        dx /= l; dy /= l;
        double sx = z[n - 2] - dx * 0.71 * w, sy = z[n - 1] - dy * 0.71 * w;
        return new float[]{(float) (sx + k * (-dx - dy)), (float) (sy + k * (-dy + dx)), (float) sx, (float) sy, (float) (sx + k * (-dx + dy)), (float) (sy + k * (-dy - dx))};
    }

    private static void zug(Canvas c, Paint p, float[] z, float lang, float w) {
        float[] s = spitze(z, lang, w); int n = z.length;
        Path d = new Path();
        d.moveTo(z[0], z[1]);
        for (int i = 2; i < n - 2; i += 2) d.lineTo(z[i], z[i + 1]);
        d.lineTo(s[2], s[3]);
        d.moveTo(s[0], s[1]); d.lineTo(s[2], s[3]); d.lineTo(s[4], s[5]);
        c.drawPath(d, p);
    }

    /** Baken wie am Strassenrand: so viele schraege Balken, rechtsbuendig, oben und unten waagerecht, so hoch wie die Ziffern daneben. */
    static void baken(Canvas c, Paint p, float rechts, float grund, float hoch, float u, int n) {
        Path d = new Path();
        float dick = Math.round(5 * u), schraeg = Math.round(8 * u), abst = Math.round(10 * u);
        rechts = Math.round(rechts); grund = Math.round(grund); hoch = Math.round(hoch);
        for (int i = 0; i < n; i++) {
            float x = rechts - i * abst - dick - schraeg;
            d.moveTo(x, grund); d.lineTo(x + dick, grund); d.lineTo(x + dick + schraeg, grund - hoch); d.lineTo(x + schraeg, grund - hoch); d.close();
        }
        p.setStyle(Paint.Style.FILL); c.drawPath(d, p);
    }

    /** Der eigene Wagen: ein liegender Keil in Fahrtrichtung, schwarz umrandet, damit er sich vom weissen Weg loest. */
    static void wagen(Canvas c, Paint p, float x, float y, float u, int hell, int dunkel) {
        Path d = new Path();
        d.moveTo(x, y - 17 * u); d.lineTo(x + 15 * u, y + 11 * u); d.lineTo(x, y + 4 * u); d.lineTo(x - 15 * u, y + 11 * u); d.close();
        p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeWidth(8 * u); p.setColor(dunkel); c.drawPath(d, p);
        p.setStyle(Paint.Style.FILL); p.setColor(hell); c.drawPath(d, p);
    }
}
