package de.schlenstedt.mp02.karte;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Markierter Wanderweg von Waymarked Trails (Daten: OpenStreetMap): der Verlauf in Stuecken und wie weit es noch ist.
 * Luecken bleiben Luecken: der Rest zaehlt nur bis zum Ende des Stuecks, auf dem man geht. Ohne Android-Klassen ausser JSON.
 */
final class Wanderweg {
    static final double LUECKE = 30;   // ab so vielen Metern Abstand beginnt ein neues Stueck
    static final double GENAU = 3;     // Verlauf auf so viele Meter vereinfacht
    static final double WENDE = 150;   // so weit in die andere Richtung gegangen: dann zaehlt der Rest dorthin

    final long id;
    final String name, anfang;
    final double laenge;                                  // Meter, ohne Varianten
    final List<List<double[]>> stuecke = new ArrayList<>(); // {Breite, Laenge}; zuerst der Hauptweg, dann Varianten

    private double[][] x, y, bis;
    private double fx;
    // wo man ist
    private int stueck = -1;
    private double auf, anker, daneben = Double.NaN;
    private boolean rueckwaerts, war;
    private double[] naechster;

    private Wanderweg(long id, String name, String anfang, double laenge) { this.id = id; this.name = name; this.anfang = anfang; this.laenge = laenge; }

    /** Antwort von /api/v1/details/relation/ID. */
    static Wanderweg vomDienst(JSONObject d) throws JSONException {
        JSONObject r = d.getJSONObject("route");
        JSONArray orte = d.optJSONArray("itinerary");
        String name = d.optString("name", "");
        if (name.isEmpty()) name = d.optString("ref", "");
        List<List<double[]>> haupt = new ArrayList<>(), neben = new ArrayList<>();
        sammle(r, haupt, neben);
        double l = 0;
        for (List<double[]> s : haupt) l += meter(s);
        Wanderweg w = new Wanderweg(d.getLong("id"), name, orte != null && orte.length() > 0 ? orte.getString(0) : "", l);
        for (List<double[]> s : haupt) if (s.size() > 1) w.stuecke.add(einfach(s));
        for (List<double[]> s : neben) if (s.size() > 1) w.stuecke.add(einfach(s));
        if (w.stuecke.isEmpty()) throw new JSONException("kein Verlauf");
        w.rechne();
        return w;
    }

    /** route: main und appendices; linear: ways; split: forward und backward (getrennte Wege je Richtung, hier der Hinweg). */
    private static void sammle(JSONObject o, List<List<double[]>> haupt, List<List<double[]>> neben) throws JSONException {
        JSONObject g = o.optJSONObject("geometry");
        if (g != null) { haenge(haupt, g.getJSONArray("coordinates")); return; }
        for (String k : new String[]{"main", "ways", "forward"}) {
            JSONArray a = o.optJSONArray(k);
            for (int i = 0; a != null && i < a.length(); i++) sammle(a.getJSONObject(i), haupt, neben);
        }
        JSONArray a = o.optJSONArray("appendices");
        for (int i = 0; a != null && i < a.length(); i++) {
            List<List<double[]>> eigen = new ArrayList<>();
            sammle(a.getJSONObject(i), eigen, neben);
            neben.addAll(eigen);
        }
    }

    /** Naechstes Wegstueck (Web-Mercator) anhaengen; passt sein Ende besser an, laeuft es andersherum. */
    private static void haenge(List<List<double[]>> l, JSONArray c) throws JSONException {
        List<double[]> p = new ArrayList<>();
        for (int i = 0; i < c.length(); i++) {
            double mx = c.getJSONArray(i).getDouble(0), my = c.getJSONArray(i).getDouble(1);
            p.add(new double[]{Math.toDegrees(2 * Math.atan(Math.exp(my / 6378137)) - Math.PI / 2), Math.toDegrees(mx / 6378137)});
        }
        if (p.isEmpty()) return;
        List<double[]> s = l.isEmpty() ? null : l.get(l.size() - 1);
        if (s != null) {
            double[] e = s.get(s.size() - 1);
            double vorn = meter(e, p.get(0)), hinten = meter(e, p.get(p.size() - 1));
            if (hinten < vorn && hinten < LUECKE) { java.util.Collections.reverse(p); vorn = hinten; }
            else if (vorn >= LUECKE && s.size() > 1 && l.get(l.size() - 1).size() == ersteLaenge(l)) { // erstes Wegstueck lag verkehrt herum
                double a = meter(s.get(0), p.get(0)), b = meter(s.get(0), p.get(p.size() - 1));
                if (Math.min(a, b) < LUECKE) {
                    java.util.Collections.reverse(s);
                    if (b < a) java.util.Collections.reverse(p);
                    vorn = Math.min(a, b);
                }
            }
            if (vorn < LUECKE) { s.addAll(vorn < 0.5 ? p.subList(1, p.size()) : p); return; }
        }
        l.add(p);
    }

    /** Nur ein Stueck, das noch aus einem einzigen Wegstueck besteht, darf gedreht werden. Das sieht man ihm nicht an,
     *  deshalb gilt es bloss fuer den allerersten Eintrag. */
    private static int ersteLaenge(List<List<double[]>> l) { return l.size() == 1 ? l.get(0).size() : -1; }

    JSONObject json() throws JSONException {
        JSONArray a = new JSONArray();
        for (List<double[]> s : stuecke) {
            JSONArray b = new JSONArray();
            for (double[] p : s) b.put(Math.round(p[0] * 1e5)).put(Math.round(p[1] * 1e5));
            a.put(b);
        }
        return new JSONObject().put("id", id).put("name", name).put("anfang", anfang).put("laenge", laenge).put("stuecke", a);
    }

    static Wanderweg ausDatei(JSONObject o) throws JSONException {
        Wanderweg w = new Wanderweg(o.getLong("id"), o.getString("name"), o.optString("anfang", ""), o.getDouble("laenge"));
        JSONArray a = o.getJSONArray("stuecke");
        for (int i = 0; i < a.length(); i++) {
            JSONArray b = a.getJSONArray(i);
            List<double[]> s = new ArrayList<>();
            for (int j = 0; j + 1 < b.length(); j += 2) s.add(new double[]{b.getLong(j) / 1e5, b.getLong(j + 1) / 1e5});
            if (s.size() > 1) w.stuecke.add(s);
        }
        if (w.stuecke.isEmpty()) throw new JSONException("kein Verlauf");
        w.rechne();
        return w;
    }

    private void rechne() {
        int n = stuecke.size();
        x = new double[n][]; y = new double[n][]; bis = new double[n][];
        fx = Math.cos(Math.toRadians(stuecke.get(0).get(0)[0])) * 111320;
        for (int i = 0; i < n; i++) {
            List<double[]> s = stuecke.get(i);
            int m = s.size();
            x[i] = new double[m]; y[i] = new double[m]; bis[i] = new double[m];
            for (int j = 0; j < m; j++) {
                x[i][j] = s.get(j)[1] * fx; y[i][j] = s.get(j)[0] * Fuehrung.FY;
                if (j > 0) bis[i][j] = bis[i][j - 1] + meter(s.get(j - 1), s.get(j)); // je Breite genau: Wege reichen weit nach Norden
            }
        }
    }

    /** Neuer Standort. true = gerade vom Weg abgekommen (einmal, zum Vibrieren). */
    boolean standort(double lat, double lon, double genau) {
        double f = Math.cos(Math.toRadians(lat)) * 111320 / fx, px = lon * fx * f, py = lat * Fuehrung.FY, min = Double.MAX_VALUE;
        // zweimal durch: erst der kleinste Abstand, dann von allen fast gleich nahen Stellen die, die zur letzten passt
        int bi = -1; double bs = 0, bd = 0, bf = 0; double[] bp = null;
        for (int lauf = 0; lauf < 2; lauf++)
            for (int i = 0; i < x.length; i++)
                for (int j = 0; j + 1 < x[i].length; j++) {
                    double ax = x[i][j] * f, dx = x[i][j + 1] * f - ax, dy = y[i][j + 1] - y[i][j], l2 = dx * dx + dy * dy;
                    double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - y[i][j]) * dy) / l2));
                    double d = Math.hypot(px - ax - t * dx, py - y[i][j] - t * dy);
                    if (lauf == 0) { min = Math.min(min, d); continue; }
                    if (d > min + 15) continue;
                    double s = bis[i][j] + t * (bis[i][j + 1] - bis[i][j]);
                    double fern = stueck < 0 ? i * 1e9 + s : i == stueck ? Math.abs(s - auf) : 1e9 + d;
                    if (bi < 0 || fern < bf) {
                        bi = i; bs = s; bd = d; bf = fern;
                        List<double[]> p = stuecke.get(i);
                        double[] a = p.get(j), b = p.get(j + 1);
                        bp = new double[]{a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])};
                    }
                }
        naechster = bp; daneben = bd;
        boolean vorher = war;
        if (bd > Fuehrung.korridor(genau)) {
            // erst ab dem doppelten Korridor gilt man als abgekommen: GPS schwankt im Wald
            if (vorher && bd > 2 * Fuehrung.korridor(genau)) { war = false; return true; }
            return false;
        }
        if (bi != stueck || !vorher || Math.abs(bs - auf) > 1000) { anker = bs; if (bi != stueck) rueckwaerts = false; } // neu auf dem Weg, oder am Rundweg ueber den Anfang
        else if (bs > anker + WENDE) { rueckwaerts = false; anker = bs; }
        else if (bs < anker - WENDE) { rueckwaerts = true; anker = bs; }
        else if (rueckwaerts ? bs < anker : bs > anker) anker = bs;
        stueck = bi; auf = bs; war = true;
        return false;
    }

    /** Geht man gerade auf dem Weg? */
    boolean aufWeg() { return war; }
    /** Meter bis zum Weg; NaN = noch kein Standort. */
    double daneben() { return daneben; }
    /** Naechste Stelle des Wegs vom letzten Standort aus, sonst der Anfang. */
    double[] naechster() { return naechster != null ? naechster : start(); }
    double[] start() { return stuecke.get(0).get(0); }
    /** Meter bis zum Ende des Stuecks, in der Richtung, in der man geht. */
    double rest() { return stueck < 0 ? laenge : rueckwaerts ? auf : bis[stueck][bis[stueck].length - 1] - auf; }

    static double meter(double[] a, double[] b) {
        return Math.hypot((a[1] - b[1]) * Math.cos(Math.toRadians((a[0] + b[0]) / 2)) * 111320, (a[0] - b[0]) * Fuehrung.FY);
    }

    private static double meter(List<double[]> s) {
        double l = 0;
        for (int i = 1; i < s.size(); i++) l += meter(s.get(i - 1), s.get(i));
        return l;
    }

    /** Douglas-Peucker mit GENAU Metern. */
    private static List<double[]> einfach(List<double[]> s) {
        int n = s.size();
        boolean[] bleibt = new boolean[n];
        bleibt[0] = bleibt[n - 1] = true;
        java.util.ArrayDeque<int[]> stapel = new java.util.ArrayDeque<>();
        stapel.push(new int[]{0, n - 1});
        while (!stapel.isEmpty()) {
            int[] ab = stapel.pop();
            double[] a = s.get(ab[0]), b = s.get(ab[1]);
            double f = Math.cos(Math.toRadians(a[0])) * 111320, dx = (b[1] - a[1]) * f, dy = (b[0] - a[0]) * Fuehrung.FY, l2 = dx * dx + dy * dy, max = GENAU;
            int weit = -1;
            for (int i = ab[0] + 1; i < ab[1]; i++) {
                double px = (s.get(i)[1] - a[1]) * f, py = (s.get(i)[0] - a[0]) * Fuehrung.FY;
                double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, (px * dx + py * dy) / l2)), d = Math.hypot(px - t * dx, py - t * dy);
                if (d > max) { max = d; weit = i; }
            }
            if (weit > 0) { bleibt[weit] = true; stapel.push(new int[]{ab[0], weit}); stapel.push(new int[]{weit, ab[1]}); }
        }
        List<double[]> r = new ArrayList<>();
        for (int i = 0; i < n; i++) if (bleibt[i]) r.add(s.get(i));
        return r;
    }
}
