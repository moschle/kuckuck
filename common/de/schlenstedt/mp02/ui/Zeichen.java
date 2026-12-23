package de.schlenstedt.mp02.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Die Zeichen des Punkt-Stils, alle selbst gezeichnet (Punkts eigene Bilder werden nicht verwendet).
 * Jedes Zeichen nimmt die Farbe, die der Pinsel gerade hat (die Farbe seiner Zeile), ausser dem Zustandspunkt,
 * dem Puls und den leeren Teilen (Punkt.AKZENT bzw. Punkt.FAINT). Masse in Punkten des MP02, k = Punkt.scale().
 * Alle Methoden stellen Stil, Strichbreite und Farbe des Pinsels wieder her.
 */
public final class Zeichen {
    private Zeichen() { }

    /** Arten der Pfeile: eingehend (nach rechts unten), ausgehend (nach rechts oben), verpasst (Knick). */
    public static final int EIN = 1, AUS = 2, VERPASST = 3;
    /** Auswahlkreis: leer oder ausgewaehlt. */
    public static final int LEER = 1, AN = 2;

    /** Pfeil im Kasten s x s, Unterkante = Grundlinie. Strich 1,7, eckige Enden. */
    public static void pfeil(Canvas c, Paint p, float x, float grund, float s, float k, int art) {
        Paint.Style st = p.getStyle(); float sw = p.getStrokeWidth(); Paint.Cap cap = p.getStrokeCap();
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.7f * k); p.setStrokeCap(Paint.Cap.SQUARE);
        float o = grund - s, u = grund - 1 * k, r = x + s, h = s * 0.5f;
        if (art == EIN) { c.drawLine(x, o, r, u, p); c.drawLine(r, u, r - h, u, p); c.drawLine(r, u, r, u - h, p); }
        else if (art == AUS) { c.drawLine(x, u, r, o, p); c.drawLine(r, o, r - h, o, p); c.drawLine(r, o, r, o + h, p); }
        else { float m = x + s * 0.45f; c.drawLine(x, o + s * 0.25f, m, u - s * 0.1f, p); c.drawLine(m, u - s * 0.1f, r, o, p); c.drawLine(r, o, r - h * 0.9f, o, p); c.drawLine(r, o, r, o + h * 0.9f, p); }
        p.setStyle(st); p.setStrokeWidth(sw); p.setStrokeCap(cap);
    }

    /** Richtungen eines Wegs (Karten): geradeaus, abbiegen, umkehren; START = Punkt (hier bin ich), ZIEL = Ring (wie auf der Karte). */
    public static final int GERADE = 1, LINKS = 2, RECHTS = 3, HALBLINKS = 4, HALBRECHTS = 5, SCHARF_LINKS = 6, SCHARF_RECHTS = 7,
        UMKEHREN = 8, START = 9, ZIEL = 10, KREISEL = 11;
    // Linienzuege im Kasten 1 x 1 (x nach rechts, y nach unten), jeweils fuer „links“; „rechts“ ist gespiegelt
    private static final float[] R_GERADE = {0.5f, 1f, 0.5f, 0.04f}, R_AB = {0.8f, 1f, 0.8f, 0.3f, 0.06f, 0.3f},
        R_HALB = {0.68f, 1f, 0.68f, 0.56f, 0.2f, 0.08f}, R_SCHARF = {0.76f, 1f, 0.76f, 0.16f, 0.2f, 0.72f},
        R_UM = {0.8f, 1f, 0.8f, 0.14f, 0.26f, 0.14f, 0.26f, 0.82f};

    /** Richtungspfeil im Kasten s x s, Unterkante = Grundlinie: ein Strich vom Standpunkt unten in die neue Richtung, Spitze am Ende.
     *  Strich wie pfeil() (1,7), bei grossen Zeichen staerker. */
    public static void richtung(Canvas c, Paint p, float x, float grund, float s, float k, int art) {
        if (art <= 0) return;
        Paint.Style st = p.getStyle(); float sw = p.getStrokeWidth(); Paint.Cap cap = p.getStrokeCap(); Paint.Join jn = p.getStrokeJoin();
        float w = Math.max(1.7f * k, s * 0.1f), o = grund - s;
        p.setStrokeWidth(w); p.setStrokeCap(Paint.Cap.SQUARE); p.setStrokeJoin(Paint.Join.MITER);
        if (art == START) { p.setStyle(Paint.Style.FILL); c.drawCircle(x + s / 2, grund - s * 0.36f, s * 0.26f, p); }
        else if (art == ZIEL) { p.setStyle(Paint.Style.STROKE); c.drawCircle(x + s / 2, grund - s * 0.36f, s * 0.3f, p); }
        else {
            p.setStyle(Paint.Style.STROKE);
            boolean rechts = art == RECHTS || art == HALBRECHTS || art == SCHARF_RECHTS;
            float[] f = art == GERADE || art == KREISEL ? R_GERADE : art == LINKS || art == RECHTS ? R_AB
                : art == HALBLINKS || art == HALBRECHTS ? R_HALB : art == UMKEHREN ? R_UM : R_SCHARF;
            int n = f.length / 2;
            Path d = new Path();
            float ax = 0, ay = 0, bx = 0, by = 0;
            for (int i = 0; i < n; i++) {
                float px = x + (rechts ? 1 - f[i * 2] : f[i * 2]) * s, py = o + f[i * 2 + 1] * s;
                if (art == KREISEL && i == 0) py = o + 0.62f * s;   // der Strich beginnt am Kreis
                if (i == 0) d.moveTo(px, py); else d.lineTo(px, py);
                ax = bx; ay = by; bx = px; by = py;
            }
            c.drawPath(d, p);
            // Spitze: zwei Schenkel vom Ende zurueck, je 40 Grad zur Seite
            double a = Math.atan2(ay - by, ax - bx); float l = s * 0.34f;
            for (int i = -1; i <= 1; i += 2) c.drawLine(bx, by, bx + (float) Math.cos(a + i * 0.7) * l, by + (float) Math.sin(a + i * 0.7) * l, p);
            if (art == KREISEL) c.drawCircle(x + s / 2, o + 0.8f * s, s * 0.18f, p);
        }
        p.setStyle(st); p.setStrokeWidth(sw); p.setStrokeCap(cap); p.setStrokeJoin(jn);
    }

    /** Breite von wiedergabe() fuer eine Zeile der Schriftgroesse size (beide Zeichen gleich breit, der Text daneben springt nicht). */
    public static float wiedergabeBreite(float size) { return size * 0.58f; }

    /** Zustand der Wiedergabe: Dreieck = laeuft, zwei Balken = Pause. Gefuellt, so hoch wie die Ziffern der Zeile, Unterkante auf der Grundlinie. */
    public static void wiedergabe(Canvas c, Paint p, float x, float grund, float size, boolean laeuft) {
        Paint.Style st = p.getStyle(); p.setStyle(Paint.Style.FILL);
        float h = size * 0.7f, b = wiedergabeBreite(size), o = grund - h;
        if (laeuft) {
            Path d = new Path();
            d.moveTo(x, o); d.lineTo(x + b, o + h / 2); d.lineTo(x, grund); d.close();
            c.drawPath(d, p);
        } else {
            float s = b * 0.34f;
            c.drawRect(x, o, x + s, grund, p);
            c.drawRect(x + b - s, o, x + b, grund, p);
        }
        p.setStyle(st);
    }

    /** Auswahlkreis rechts in der Zeile, Mitte bei x = w - 21 und mitte: LEER = Ring, AN = gefuellt; immer weiss, auch in grauen Zeilen.
     *  Wie bei Punkt, an dessen Bildern normal_checkbox/checked_checkbox gemessen: Durchmesser 14 im Feld 16 x 16, Strich 2.
     *  (Die Dateien heissen dort „checkbox“, zeigen aber Kreise; ein Kaestchen mit Haken gibt es bei Punkt nicht.) */
    public static void haken(Canvas c, Paint p, float w, float mitte, int art, float k) {
        Paint.Style st = p.getStyle(); float sw = p.getStrokeWidth();
        int farbe = p.getColor(); p.setColor(Punkt.FG);
        float cx = w - 21 * k, r = 7 * k;
        if (art == AN) {
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, mitte, r, p);
        } else {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * k);
            c.drawCircle(cx, mitte, r - k, p);
        }
        p.setStyle(st); p.setStrokeWidth(sw); p.setColor(farbe);
    }

    /** Breite, die kreis() fuer n belegt (ohne Abstand davor). */
    public static float kreisBreite(int n, float k) { return (n > 50 ? 42 : 24) * k; }

    /** Anzahl im Kreis ueber der gewaehlten Zeile, Masse aus Punkts Anrufliste (call_log_count_background):
     *  Kreis 24, Strich 1, Zahl 16; ueber 50 steht „50+“ in einem 42 breiten Oval. */
    public static void kreis(Canvas c, Paint p, float x, float grund, int n, float k) {
        Paint.Style st = p.getStyle(); float sw = p.getStrokeWidth(), ts = p.getTextSize();
        String z = n > 50 ? "50+" : String.valueOf(n);
        float b = kreisBreite(n, k), m = grund - 8 * k, h = 0.5f * k;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(k);
        c.drawRoundRect(x + h, m - 12 * k + h, x + b - h, m + 12 * k - h, 12 * k, 12 * k, p);
        p.setStyle(Paint.Style.FILL); p.setTextSize(16 * k); c.drawText(z, x + (b - p.measureText(z)) / 2, m + 16 * k * 0.36f, p);
        p.setStyle(st); p.setStrokeWidth(sw); p.setTextSize(ts);
    }

    /** Zustandspunkt in der Signalfarbe (klingelt, laeuft, nimmt auf, ungelesen), links vor einer Zeile der Schriftgroesse size. */
    public static void punkt(Canvas c, Paint p, float x, float grundlinie, float size, float k) {
        int alt = p.getColor(); Paint.Style st = p.getStyle();
        p.setStyle(Paint.Style.FILL); p.setColor(Punkt.AKZENT);
        c.drawCircle(x + 4.5f * k, grundlinie - size * 0.27f, 4.5f * k, p);
        p.setColor(alt); p.setStyle(st);
    }

    /** Der pulsierende Punkt: Zeichen fuer „arbeitet“, ueberall statt „Laedt …“. Aufrufer zeichnet alle 50 ms neu. */
    public static void puls(Canvas c, Paint p, float x, float y, float k) {
        double t = (android.os.SystemClock.uptimeMillis() % 1200) / 1200.0;
        float a = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * t)); // 0..1, weich
        int alt = p.getColor(); Paint.Style st = p.getStyle();
        p.setStyle(Paint.Style.FILL);
        p.setColor((Punkt.AKZENT & 0x00ffffff) | ((int) (70 + 185 * a) << 24));
        c.drawCircle(x, y, (2.5f + 2.0f * a) * k, p);
        p.setColor(alt); p.setStyle(st);
    }

    /** Glocke vor der Weckzeit (Ruhebildschirm), Zeilenhoehe h, Unterkante auf der Grundlinie. */
    public static void glocke(Canvas c, Paint p, float x, float grund, float h) {
        Paint.Style st = p.getStyle(); p.setStyle(Paint.Style.FILL);
        float hh = h * 0.62f, b = hh * 0.86f, o = grund - hh, mx = x + b / 2;
        Path g = new Path();
        g.moveTo(mx - b * 0.08f, o + hh * 0.08f);
        g.cubicTo(mx - b * 0.34f, o + hh * 0.12f, mx - b * 0.34f, o + hh * 0.5f, mx - b * 0.38f, o + hh * 0.66f);
        g.lineTo(mx - b * 0.5f, o + hh * 0.8f); g.lineTo(mx + b * 0.5f, o + hh * 0.8f); g.lineTo(mx + b * 0.38f, o + hh * 0.66f);
        g.cubicTo(mx + b * 0.34f, o + hh * 0.5f, mx + b * 0.34f, o + hh * 0.12f, mx + b * 0.08f, o + hh * 0.08f);
        g.close(); c.drawPath(g, p);
        c.drawCircle(mx, o + hh * 0.05f, b * 0.08f, p);
        c.drawRoundRect(new RectF(mx - b * 0.14f, o + hh * 0.88f, mx + b * 0.14f, o + hh), b * 0.1f, b * 0.1f, p);
        p.setStyle(st);
    }

    /** Breite einer Punktskala mit max Punkten vom Radius r und Abstand abst (Mitte zu Mitte). */
    public static float punkteBreite(int max, float r, float abst) { return max <= 0 ? 0 : (max - 1) * abst + 2 * r; }

    /**
     * Vorschlag „Punktskala“: Stand oder Fortschritt als Reihe von Punkten, ab x, Mitte bei mitteY.
     * Bis wert in der Farbe des Pinsels, danach Punkt.FAINT. Gross: r 4,5, Abstand 15; in Zeilen: r 3, Abstand 9.
     */
    public static void punkte(Canvas c, Paint p, float x, float mitteY, int wert, int max, float r, float abst) {
        int alt = p.getColor(); Paint.Style st = p.getStyle(); p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < max; i++) { p.setColor(i < wert ? alt : Punkt.FAINT); c.drawCircle(x + r + i * abst, mitteY, r, p); }
        p.setColor(alt); p.setStyle(st);
    }

    /** Wie punkte, aber nur der Punkt aktiv (0-basiert) in der Farbe des Pinsels, alle anderen Punkt.FAINT: Position in einer Reihe. */
    public static void punktAktiv(Canvas c, Paint p, float x, float mitteY, int aktiv, int max, float r, float abst) {
        int alt = p.getColor(); Paint.Style st = p.getStyle(); p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < max; i++) { p.setColor(i == aktiv ? alt : Punkt.FAINT); c.drawCircle(x + r + i * abst, mitteY, r, p); }
        p.setColor(alt); p.setStyle(st);
    }

    // ---- Zustandszeichen fuer andere Telefone (Statusbalken im Rand); auf dem MP02 gibt es keinen Statusbalken ----

    /** Akku: ohne Rand, eine runde Kapsel – Punkt.FAINT, darin der Ladestand in Punkt.DIM. Rechtsbuendig bis rechts, Grundlinie y, Groesse h. */
    public static void akku(Canvas c, Paint p, float rechts, float y, float h, int prozent) {
        int alt = p.getColor(); Paint.Style st = p.getStyle(); p.setStyle(Paint.Style.FILL);
        float hh = h * 0.62f, bb = hh * 2.1f, l = rechts - bb, o = y - hh * 1.05f, rr = hh / 3;
        RectF ganz = new RectF(l, o, rechts, o + hh);
        p.setColor(Punkt.FAINT); c.drawRoundRect(ganz, rr, rr, p);
        p.setColor(Punkt.DIM);
        if (prozent > 0) { c.save(); c.clipRect(l, o, l + bb * Math.min(100, prozent) / 100f, o + hh); c.drawRoundRect(ganz, rr, rr, p); c.restore(); }
        p.setColor(alt); p.setStyle(st);
    }

    /** Netz: vier Punkte in einer Reihe, empfangene Staerke (0..4) in Punkt.DIM, die uebrigen in Punkt.FAINT. */
    public static void netz(Canvas c, Paint p, float rechts, float y, float h, int stufe) {
        int alt = p.getColor(); Paint.Style st = p.getStyle(); p.setStyle(Paint.Style.FILL);
        float r = h * 0.17f, abst = r * 2.9f, my = y - h * 0.36f;
        for (int i = 3; i >= 0; i--) { p.setColor(i < stufe ? Punkt.DIM : Punkt.FAINT); c.drawCircle(rechts - r - (3 - i) * abst, my, r, p); }
        p.setColor(alt); p.setStyle(st);
    }

    /** WLAN: Punkt und zwei Boegen mit runden Enden; Staerke 0..3, erreichte Boegen in Punkt.DIM, der Rest in Punkt.FAINT. */
    public static void wlan(Canvas c, Paint p, float rechts, float y, float h, int stufe) {
        int alt = p.getColor(); Paint.Style st = p.getStyle(); Paint.Cap cap = p.getStrokeCap(); float sw = p.getStrokeWidth();
        float s = h * 0.1f, mx = rechts - h * 0.6f, my = y - h * 0.05f;
        p.setStyle(Paint.Style.FILL); p.setColor(Punkt.DIM); c.drawCircle(mx, my - s * 0.6f, s * 0.75f, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s); p.setStrokeCap(Paint.Cap.ROUND);
        for (int b = 1; b <= 2; b++) {
            float rad = b * h * 0.36f;
            p.setColor(b <= Math.min(2, stufe) ? Punkt.DIM : Punkt.FAINT);
            c.drawArc(new RectF(mx - rad, my - s * 0.6f - rad, mx + rad, my - s * 0.6f + rad), 225, 90, false, p);
        }
        p.setColor(alt); p.setStyle(st); p.setStrokeCap(cap); p.setStrokeWidth(sw);
    }
}
