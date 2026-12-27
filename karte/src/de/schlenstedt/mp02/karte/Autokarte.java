package de.schlenstedt.mp02.karte;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import org.mapsforge.core.model.LatLong;
import org.mapsforge.core.model.Tag;
import org.mapsforge.map.datastore.MapReadResult;
import org.mapsforge.map.datastore.Way;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Die Karte im Auto: nur Strassen, Bahn und Wasser, aus den Kartendateien am Telefon. Keine Kacheln, sondern Linien, die
 * erst nach dem Kippen gezeichnet werden; so bleiben sie bis zum Horizont glatt. Kleine Strassen verschwinden nach hinten
 * zuerst, grosse zuletzt. Fusswege, Haeuser und Grundstuecke fehlen mit Absicht: beim Fahren sind sie nur Unruhe.
 */
final class Autokarte {
    private static final int MEER = 0, LAND = 1, WASSER = 2, FLUSS = 3, BAHN = 4, KLEIN = 5, MITTEL = 6, RAMPE = 7, HAUPT = 8, GROSS = 9, AUTOBAHN = 10;
    static final int GRUND = 0xff0e0f0e, RAND = 0xff050605;
    private static final int[] FARBE = {0xff22282c, GRUND, 0xff22282c, 0xff22282c, 0xff222322, 0xff383a38, 0xff4e504e, 0xff676967, 0xff646664, 0xff7c7e7c, 0xff989a98};
    private static final float[] METER = {0, 0, 0, 14, 2.5f, 7, 9, 7.5f, 11, 12, 15};      // Breite in der Wirklichkeit
    private static final float[] SICHT = {7, 7, 7, 5, 1.1f, 1.9f, 3.2f, 5, 4.8f, 6.6f, 7}; // so viele Kameraabstaende weit
    private static final int BAENDER = 14;   // Stufen des Verblassens
    private static final int EBENEN = 4;    // Tunnel, Boden, Bruecke, Bruecke ueber Bruecke

    /** Eine Linie oder Flaeche; Punkte x, y in Teilen der Kachel. */
    static final class Stueck {
        final int art, ebene; final float breit; final float[][] z; float l = 9, o = 9, r = -9, u = -9;
        Stueck(int art, int ebene, float breit, float[][] z) {
            this.art = art; this.breit = breit; this.ebene = ebene; this.z = z;
            for (float[] a : z) for (int i = 0; i < a.length; i += 2) { l = Math.min(l, a[i]); r = Math.max(r, a[i]); o = Math.min(o, a[i + 1]); u = Math.max(u, a[i + 1]); }
        }
    }

    static List<Stueck> lies(MapReadResult d, int z, int x, int y) {
        List<Stueck> r = new ArrayList<>();
        double w = 1 << z;
        for (Way g : d.ways) {
            int art = -1, ebene = g.layer <= 5 ? 1 : g.layer == 6 ? 2 : 3; // Mapsforge zaehlt ab 5
            boolean halb = false; // Einbahn: meist eine von zwei Fahrbahnen, also nur halb so breit wie die ganze Strasse
            for (Tag t : g.tags) {
                if (t.key.equals("oneway") && !t.value.equals("no")) halb = true;
                if (t.key.equals("access") && t.value.equals("acc_no")) { art = -1; break; } // gesperrt, etwa Baustelle: endet sonst im Nichts
                if (t.key.equals("tunnel")) ebene = 0;
                art = Math.max(art, art(t.key, t.value));
            }
            if (art < 0) continue;
            float[][] p = new float[g.latLongs.length][];
            for (int i = 0; i < p.length; i++) {
                LatLong[] q = g.latLongs[i];
                p[i] = new float[2 * q.length];
                for (int j = 0; j < q.length; j++) {
                    p[i][2 * j] = (float) (MainActivity.lonX(q[j].longitude, w) - x);
                    p[i][2 * j + 1] = (float) (MainActivity.latY(q[j].latitude, w) - y);
                }
            }
            r.add(new Stueck(art, ebene, halb && (art == GROSS || art == HAUPT || art == MITTEL) ? 0.58f : 1, p));
        }
        Collections.sort(r, (a, b) -> a.art - b.art);
        return r;
    }

    private static int art(String k, String v) {
        switch (k) {
            case "natural": return v.equals("sea") ? MEER : v.equals("nosea") ? LAND : v.equals("water") ? WASSER : -1;
            case "waterway": return v.equals("riverbank") ? WASSER : v.equals("river") || v.equals("canal") ? FLUSS : -1;
            case "railway": return v.equals("rail") || v.equals("light_rail") ? BAHN : -1;
            case "highway":
                switch (v) {
                    case "motorway": return AUTOBAHN;
                    case "trunk": case "primary": return GROSS;
                    case "motorway_link": case "trunk_link": case "primary_link": return RAMPE;
                    case "secondary": return HAUPT;
                    case "secondary_link": case "tertiary": case "tertiary_link": return MITTEL;
                    case "residential": case "unclassified": case "living_street": case "road": return KLEIN;
                    default: return -1;
                }
            default: return -1;
        }
    }

    // ---------- Zeichnen ----------
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] fuell = new Path[EBENEN * FARBE.length * BAENDER], raender = new Path[fuell.length];
    private final Streifen streifen = new Streifen();
    private final Path flaeche = new Path();
    private final Bitmap[] zwei = new Bitmap[2]; private int dran; private Bitmap b; private Canvas c; // zwei im Wechsel: eins wird gezeigt, eins gezeichnet
    private float cx, cy, hy, u; private double fern, schaerfe, sinus, cosinus, halbL, halbR, nah, proMeter;
    private double kx, ky, g; // Kachel: linke obere Ecke vom Wagen aus, Kante

    Autokarte() { for (int i = 0; i < fuell.length; i++) { fuell[i] = new Path(); raender[i] = new Path(); } }

    void beginne(int W, int H, float cx, float cy, float hy, float u, double fern, double schaerfe, double sinus, double cosinus, double halbL, double halbR, double hinten, double proMeter) {
        dran ^= 1;
        if (zwei[dran] == null || zwei[dran].getWidth() != W || zwei[dran].getHeight() != H) zwei[dran] = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        b = zwei[dran]; c = new Canvas(b);
        this.cx = cx; this.cy = cy; this.hy = hy; this.u = u; this.fern = fern; this.schaerfe = schaerfe; this.sinus = sinus; this.cosinus = cosinus;
        this.halbL = halbL; this.halbR = halbR; nah = hinten - fern * 0.06;
        for (int i = 0; i < fuell.length; i++) { fuell[i].rewind(); raender[i].rewind(); }
        this.proMeter = proMeter; streifen.lage(cx, cy, hy, fern, schaerfe, nah);
        b.eraseColor(GRUND);
    }

    /** Flaechen sofort, Linien erst sammeln. Erst alle Kacheln mit flaechen = true, dann alle mit false. */
    void kachel(List<Stueck> s, double kx, double ky, double g, boolean flaechen) {
        this.kx = kx; this.ky = ky; this.g = g;
        for (Stueck t : s) if (t.art <= WASSER == flaechen && drin(t)) { if (flaechen) flaeche(t); else for (float[] z : t.z) linie(t, z); }
    }

    private double quer(float x, float y) { return (kx + x * g) * cosinus + (ky + y * g) * sinus; }
    private double tief(float x, float y) { return (kx + x * g) * sinus - (ky + y * g) * cosinus; }
    private float bx(double x, double y) { return (float) (cx + x * schaerfe / (y + fern)); }
    private float by(double y) { return (float) (hy + (cy - hy) * fern / (y + fern)); }

    private boolean drin(Stueck t) {
        int links = 0, rechts = 0, vor = 0, zurueck = 0; double weit = fern * SICHT[t.art], rand = 0.05;
        for (int i = 0; i < 4; i++) {
            float x = i % 2 == 0 ? t.l : t.r, y = i / 2 == 0 ? t.o : t.u;
            double X = quer(x, y), Y = tief(x, y);
            if (X < -(halbL + rand) * (Y + fern)) links++;
            if (X > (halbR + rand) * (Y + fern)) rechts++;
            if (Y > weit) vor++;
            if (Y < nah) zurueck++;
        }
        return links < 4 && rechts < 4 && vor < 4 && zurueck < 4;
    }

    private void flaeche(Stueck t) {
        flaeche.rewind(); flaeche.setFillType(Path.FillType.EVEN_ODD);
        double weit = fern * SICHT[t.art];
        for (float[] z : t.z) {
            int n = z.length / 2; if (n < 3) continue;
            double[] q = new double[2 * n];
            for (int i = 0; i < n; i++) { q[2 * i] = quer(z[2 * i], z[2 * i + 1]); q[2 * i + 1] = tief(z[2 * i], z[2 * i + 1]); }
            q = kappe(kappe(q, nah, 1), weit, -1);
            for (int i = 0; i < q.length; i += 2) { float x = bx(q[i], q[i + 1]), y = by(q[i + 1]); if (i == 0) flaeche.moveTo(x, y); else flaeche.lineTo(x, y); }
            if (q.length > 0) flaeche.close();
        }
        p.setColor(FARBE[t.art]);
        if (t.art == LAND) { p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(1); } else p.setStyle(Paint.Style.FILL); // Kachelkanten schliessen
        c.drawPath(flaeche, p);
    }

    /** Behaelt vom Vieleck, was vor (seite 1) oder hinter (-1) der Linie y = grenze liegt: hinter der Kamera gibt es kein Bild. */
    private static double[] kappe(double[] q, double grenze, int seite) {
        double[] r = new double[2 * q.length + 4]; int n = 0;
        for (int i = 0, v = q.length - 2; i < q.length; v = i, i += 2) {
            boolean a = (q[v + 1] - grenze) * seite >= 0, e = (q[i + 1] - grenze) * seite >= 0;
            if (a != e) { double t = (grenze - q[v + 1]) / (q[i + 1] - q[v + 1]); r[n++] = q[v] + t * (q[i] - q[v]); r[n++] = grenze; }
            if (e) { r[n++] = q[i]; r[n++] = q[i + 1]; }
        }
        return java.util.Arrays.copyOf(r, n);
    }

    /** So weit ist eine Art zu sehen; in der schnellen Ansicht verschwinden kleine Strassen frueher. */
    private double sicht(int art) { return fern * (art == KLEIN && proMeter < 0.5 ? 1.2 : SICHT[art]); }

    /** Stufe des Verblassens in der Tiefe y: die vordere Haelfte der Sichtweite bleibt voll. */
    private int band(int art, double y) { double w = sicht(art); return (int) Math.max(0, Math.min(BAENDER - 1, Math.ceil((y / w - 0.45) / 0.55 * (BAENDER - 1)))); }

    private void linie(Stueck s, float[] z) {
        int art = s.art; double weit = sicht(art), vx = quer(z[0], z[1]), vy = tief(z[0], z[1]);
        streifen.neu(); int band = 0; boolean anfang = true;
        for (int i = 2; i < z.length; i += 2) {
            double x = quer(z[i], z[i + 1]), y = tief(z[i], z[i + 1]), a = 0, e = 1, h = y - vy;
            boolean weg = Math.max(y, vy) < nah || Math.min(y, vy) > weit
                || x < -(halbL + 0.05) * (y + fern) && vx < -(halbL + 0.05) * (vy + fern) || x > (halbR + 0.05) * (y + fern) && vx > (halbR + 0.05) * (vy + fern);
            if (weg) { schliesse(s, band, anfang, true); anfang = true; vx = x; vy = y; continue; }
            if (h != 0) { double t1 = (nah - vy) / h, t2 = (weit - vy) / h; a = Math.max(0, Math.min(t1, t2)); e = Math.min(1, Math.max(t1, t2)); }
            double ya = vy + a * h, ye = vy + e * h;
            if (streifen.leer() && anfang) { streifen.neu(); streifen.punkt(vx + a * (x - vx), ya, false); }
            int n = Math.abs(band(art, ye) - band(art, ya)); n = Math.max(n, 1); // lange Stuecke dort teilen, wo die Farbe wechselt
            for (int j = 1; j <= n; j++) {
                double t = a + (e - a) * j / n, qx = vx + t * (x - vx), qy = vy + t * h; int b = band(art, qy - 0.5 * (e - a) * h / n);
                if (b != band && !streifen.leer()) { double ex = streifen.endeX(), ey = streifen.endeY(); schliesse(s, band, anfang, false); anfang = false; streifen.punkt(ex, ey, false); }
                band = b;
                streifen.punkt(qx, qy, j == n && (i == z.length - 2 || e < 1));
            }
            if (e < 1) { schliesse(s, band, anfang, true); anfang = true; }
            vx = x; vy = y;
        }
        schliesse(s, band, anfang, true);
    }

    private void schliesse(Stueck s, int band, boolean rundA, boolean rundE) {
        if (!streifen.leer()) {
            int k = (s.ebene * FARBE.length + s.art) * BAENDER + band; double halb = METER[s.art] * s.breit * proMeter / 2, mind = s.art >= GROSS ? 0.9 * u : 0.6 * u;
            streifen.in(fuell[k], halb, mind, 0, rundA, rundE);
            if ((s.ebene > 1 || s.art >= MITTEL) && band < BAENDER - 5) streifen.in(raender[k], halb, mind, 1.6 * u, false, false);
        }
        streifen.neu();
    }

    Bitmap fertig() {
        p.setStyle(Paint.Style.FILL);
        // Bruecken ueber der Strasse darunter, je Ebene erst alle Raender, dann alle Fahrbahnen: so bleiben Kreuze lesbar und Einmuendungen offen
        for (int e = 0; e < EBENEN; e++)
            for (int rand = 1; rand >= 0; rand--)
                for (int art = FLUSS; art < FARBE.length; art++)
                    for (int b = BAENDER - 1; b >= 0; b--) {
                        Path q = (rand == 1 ? raender : fuell)[(e * FARBE.length + art) * BAENDER + b];
                        if (q.isEmpty()) continue;
                        double da = 1 - b / (double) (BAENDER - 1) * 0.92;
                        p.setColor(rand == 1 ? misch(GRUND, RAND, da) : misch(GRUND, FARBE[art], e == 0 ? da * 0.4 : da));
                        c.drawPath(q, p);
                    }
        return b;
    }

    static int misch(int a, int b, double t) {
        int r = 0xff;
        for (int s = 16; s >= 0; s -= 8) { int x = a >> s & 255, y = b >> s & 255; r = r << 8 | (int) Math.round(x + (y - x) * t); }
        return r;
    }
}
