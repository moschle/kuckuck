package de.schlenstedt.mp02.karte;

import android.graphics.Path;

/**
 * Macht aus einer Linie auf dem Boden eine Flaeche im gekippten Bild: beide Kanten werden am Boden bestimmt und dann einzeln
 * gekippt. So laeuft jede Strasse stufenlos auf den Horizont zu, mit einer Kante so scharf wie die eines Buchstabens.
 * Boden: x nach rechts, y nach vorn, in Kartenpixeln vom Wagen aus.
 */
final class Streifen {
    float cx, cy, hy; double fern, schaerfe, nah;
    private double[] q = new double[256]; private int n;          // die Linie, gekuerzt und ausgeduennt
    private float[] zurueck = new float[600];

    void lage(float cx, float cy, float hy, double fern, double schaerfe, double nah) { this.cx = cx; this.cy = cy; this.hy = hy; this.fern = fern; this.schaerfe = schaerfe; this.nah = nah; }
    float bx(double x, double y) { return (float) (cx + x * schaerfe / (y + fern)); }
    float by(double y) { return (float) (hy + (cy - hy) * fern / (y + fern)); }

    void neu() { n = 0; }
    boolean leer() { return n < 2; }
    double endeX() { return q[2 * n - 2]; } double endeY() { return q[2 * n - 1]; }
    /** Punkt anhaengen; ist er im Bild kaum vom vorigen zu unterscheiden, ersetzt der letzte Punkt der Linie ihn (letzter = true) oder er entfaellt. */
    void punkt(double x, double y, boolean letzter) {
        if (n > 0) {
            double dx = (x - q[2 * n - 2]) * schaerfe / (y + fern), dy = (y - q[2 * n - 1]) * (cy - hy) * fern / ((y + fern) * (y + fern));
            if (dx * dx + dy * dy < 0.8) { if (letzter && n > 1) { q[2 * n - 2] = x; q[2 * n - 1] = y; } return; }
        }
        if (2 * n + 2 > q.length) q = java.util.Arrays.copyOf(q, 2 * q.length);
        q[2 * n] = x; q[2 * n + 1] = y; n++;
    }

    /** halb: halbe Breite am Boden; mind: halbe Mindestbreite im Bild; rand: so viele Bildpunkte dazu; rund: Enden rund, sonst stumpf. */
    void in(Path p, double halb, double mind, double rand, boolean rundA, boolean rundE) {
        if (n < 2) return;
        if (zurueck.length < 2 * n) zurueck = new float[4 * n];
        double tx = 0, ty = 0; // Richtung des vorigen Stuecks
        for (int i = 0; i < n; i++) {
            double x = q[2 * i], y = q[2 * i + 1], sx, sy;
            if (i < n - 1) { sx = q[2 * i + 2] - x; sy = q[2 * i + 3] - y; double l = Math.hypot(sx, sy); sx /= l; sy /= l; } else { sx = tx; sy = ty; }
            double nx, ny; // nach links, auf Gehrung
            if (i == 0) { nx = -sy; ny = sx; }
            else {
                nx = -sy - ty; ny = sx + tx;
                double l = nx * nx + ny * ny;
                if (l < 0.5) { nx = -sy; ny = sx; } else { double k = Math.min(2 / l, 1.6 / Math.sqrt(l)); nx *= k; ny *= k; }
            }
            double px = schaerfe / (y + fern), tief = (cy - hy) * fern / ((y + fern) * (y + fern)), dick = Math.hypot(nx * px, ny * tief), h = halb;
            if (h * dick < mind) h = Math.min(mind / Math.max(dick, 1e-6), 3 * mind / px);
            h += rand / px;
            if (i == 0 && rundA) kappe(p, x, y, -sx, -sy, h, true);
            double lx = x + nx * h, ly = Math.max(y + ny * h, nah), rx = x - nx * h, ry = Math.max(y - ny * h, nah);
            if (i == 0 && !rundA) p.moveTo(bx(lx, ly), by(ly)); else p.lineTo(bx(lx, ly), by(ly));
            zurueck[2 * i] = bx(rx, ry); zurueck[2 * i + 1] = by(ry);
            if (i == n - 1 && rundE) kappe(p, x, y, sx, sy, h, false);
            tx = sx; ty = sy;
        }
        for (int i = n - 1; i >= 0; i--) p.lineTo(zurueck[2 * i], zurueck[2 * i + 1]);
        p.close();
    }

    private static final double[] BOGEN = {0.866, 0.5, 0.5, 0.866, 0, 1, -0.5, 0.866, -0.866, 0.5};
    /** Halbkreis in Richtung (sx, sy), von der linken zur rechten Seite davon gesehen. */
    private void kappe(Path p, double x, double y, double sx, double sy, double h, boolean anfang) {
        for (int i = 0; i < BOGEN.length; i += 2) {
            double a = BOGEN[i] * h, b = BOGEN[i + 1] * h, ex = x - sy * a + sx * b, ey = Math.max(nah, y + sx * a + sy * b);
            if (anfang && i == 0) p.moveTo(bx(ex, ey), by(ey)); else p.lineTo(bx(ex, ey), by(ey));
        }
    }
}
