package de.schlenstedt.mp02.karte;

import org.mapsforge.core.model.LatLong;
import org.mapsforge.core.model.Tag;
import org.mapsforge.core.model.Tile;
import org.mapsforge.map.datastore.MapDataStore;
import org.mapsforge.map.datastore.MapReadResult;
import org.mapsforge.map.datastore.PointOfInterest;
import org.mapsforge.map.datastore.Way;
import org.mapsforge.map.reader.MapFile;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tankstellen, Essen, Kaffee und Parken aus den geladenen Kartendateien: ohne Netz, niemand erfaehrt davon. Mit eigenem Leser,
 * damit die Karte beim Suchen weiter gezeichnet wird. Gesucht wird von innen nach aussen oder den Weg entlang, bis genug da ist.
 */
final class Naehe {
    static final int TANKEN = 0, ESSEN = 1, KAFFEE = 2, PARKEN = 3;
    private static final int GENUG = 12, FEIN = 17;           // erst ab Stufe 17 nennen die Dateien alle Orte
    private static final double KORRIDOR = 1000, NAH = 300, WEIT = 150000; // Meter neben dem Weg und den Weg entlang
    private static final long ZEIT = 12000;                     // laenger sucht niemand beim Fahren

    static final class Treffer {
        String name; double lat, lon, m, ab; // m: Luftlinie oder Strecke bis dorthin; ab: Meter neben dem Weg
    }

    /** weg: der Weg voraus ab dem Wagen, null = ringsum. Ergebnis null: hier ist keine Karte geladen. */
    static List<Treffer> suche(File[] dateien, int art, double la, double lo, List<double[]> weg, String ersatz) {
        List<MapDataStore> d = new ArrayList<>();
        try {
            for (File f : dateien) try { d.add(new MapFile(f)); } catch (Exception e) { android.util.Log.w("Karten", "Suche: " + e); }
            return suche(d, art, la, lo, weg, ersatz);
        } finally { for (MapDataStore m : d) m.close(); }
    }

    static List<Treffer> suche(List<MapDataStore> d, int art, double la, double lo, List<double[]> weg, String ersatz) {
        int z = art == PARKEN ? 16 : 14; // Parkplaetze sind Flaechen: dafuer muessen alle Linien gelesen werden, also in kleinen Stuecken
        double w = 1 << z;
        long bis = System.currentTimeMillis() + ZEIT;
        List<Treffer> r = new ArrayList<>(); Set<String> da = new HashSet<>();
        boolean karte = false;
        if (weg == null) {
            int x = (int) MainActivity.lonX(lo, w), y = (int) MainActivity.latY(la, w), max = z == 14 ? 7 : 12;
            for (int ring = 0; ring <= max && System.currentTimeMillis() < bis; ring++) {
                for (int i = -ring; i <= ring; i++) for (int j = -ring; j <= ring; j++)
                    if (Math.max(Math.abs(i), Math.abs(j)) == ring) karte |= lies(d, art, z, x + i, y + j, r, da, ersatz, la, lo, null, null, 0, 0);
                if (ring > 0 && r.size() >= GENUG) break;
            }
        } else {
            double[] s = new double[weg.size()];
            for (int i = 1; i < s.length; i++) s[i] = s[i - 1] + MainActivity.abstand(weg.get(i - 1)[0], weg.get(i - 1)[1], weg.get(i)[0], weg.get(i)[1]);
            // Kacheln in der Reihenfolge, in der man an ihnen vorbeikommt, mit dem Stueck des Wegs, das dort liegt
            Map<Long, int[]> k = new LinkedHashMap<>();
            for (int i = 1; i < s.length && s[i - 1] < WEIT; i++) {
                double l = s[i] - s[i - 1]; int n = Math.max(1, (int) Math.ceil(l / 300));
                for (int j = 0; j <= n; j++) {
                    double t = j / (double) n, a = weg.get(i - 1)[0] + t * (weg.get(i)[0] - weg.get(i - 1)[0]), o = weg.get(i - 1)[1] + t * (weg.get(i)[1] - weg.get(i - 1)[1]);
                    double dy = KORRIDOR / 111320, dx = dy / Math.cos(Math.toRadians(a));
                    int x0 = (int) MainActivity.lonX(o - dx, w), x1 = (int) MainActivity.lonX(o + dx, w), y0 = (int) MainActivity.latY(a + dy, w), y1 = (int) MainActivity.latY(a - dy, w);
                    for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) {
                        int[] e = k.get(((long) x << 32) | y);
                        if (e == null) k.put(((long) x << 32) | y, new int[]{i, i}); else e[1] = i;
                    }
                }
            }
            double fertig = Double.MAX_VALUE; // genug gefunden: nur noch zu Ende lesen, was davor liegen koennte
            for (Map.Entry<Long, int[]> e : k.entrySet()) {
                if (System.currentTimeMillis() > bis || s[e.getValue()[0]] > fertig) break;
                karte |= lies(d, art, z, (int) (e.getKey() >> 32), e.getKey().intValue(), r, da, ersatz, la, lo, weg, s, e.getValue()[0], e.getValue()[1]);
                if (fertig == Double.MAX_VALUE && nah(r).size() >= GENUG) for (Treffer t : nah(r)) fertig = Math.max(fertig == Double.MAX_VALUE ? 0 : fertig, t.m);
            }
        }
        if (!karte) return null;
        if (weg != null && nah(r).size() >= 6) r = nah(r); // genug dicht am Weg: niemand muss weit abbiegen
        Collections.sort(r, (a, b) -> Double.compare(a.m, b.m));
        return r.size() > 2 * GENUG ? new ArrayList<>(r.subList(0, 2 * GENUG)) : r;
    }

    private static List<Treffer> nah(List<Treffer> r) { List<Treffer> n = new ArrayList<>(); for (Treffer t : r) if (t.ab <= NAH) n.add(t); return n; }

    private static boolean lies(List<MapDataStore> d, int art, int z, int x, int y, List<Treffer> r, Set<String> da, String ersatz, double la, double lo, List<double[]> weg, double[] s, int von, int bis) {
        boolean karte = false; int f = FEIN - z;
        Tile grob = new Tile(x, y, (byte) z, 256), ol = new Tile(x << f, y << f, (byte) FEIN, 256), ur = new Tile(((x + 1) << f) - 1, ((y + 1) << f) - 1, (byte) FEIN, 256);
        for (MapDataStore m : d) {
            if (!m.supportsTile(grob)) continue;
            karte = true;
            MapReadResult e;
            try { e = art == PARKEN ? m.readMapData(ol, ur) : m.readPoiData(ol, ur); } catch (RuntimeException fehler) { continue; }
            if (e == null) continue;
            for (PointOfInterest p : e.pois) nimm(art, p.tags, p.position.latitude, p.position.longitude, grob, r, da, ersatz, la, lo, weg, s, von, bis);
            if (art == PARKEN) for (Way g : e.ways) {
                double a = 0, o = 0; LatLong[] q = g.latLongs[0];
                for (LatLong l : q) { a += l.latitude; o += l.longitude; }
                nimm(art, g.tags, a / q.length, o / q.length, grob, r, da, ersatz, la, lo, weg, s, von, bis);
            }
        }
        return karte;
    }

    private static void nimm(int art, List<Tag> tags, double a, double o, Tile kachel, List<Treffer> r, Set<String> da, String ersatz, double la, double lo, List<double[]> weg, double[] s, int von, int bis) {
        boolean passt = false; String name = null, marke = null;
        for (Tag t : tags) {
            switch (t.key) {
                case "amenity": passt |= passt(art, t.value); break;
                case "access": if (t.value.equals("private") || t.value.equals("no") || t.value.equals("acc_no") || t.value.equals("customers") && art == PARKEN) return; break;
                case "name": name = t.value; break;
                case "brand": case "operator": if (marke == null) marke = t.value; break;
            }
        }
        if (!passt) return;
        double w = 1 << kachel.zoomLevel;
        if ((int) MainActivity.lonX(o, w) != kachel.tileX || (int) MainActivity.latY(a, w) != kachel.tileY) return; // kommt mit seiner eigenen Kachel
        Treffer t = new Treffer(); t.lat = a; t.lon = o;
        if (name == null) name = marke;
        if (name != null) { int p = name.indexOf('\r'); if (p > 0) name = name.substring(0, p); name = name.trim(); } // dahinter stehen andere Sprachen
        t.name = name == null || name.isEmpty() ? ersatz : name;
        if (weg == null) t.m = MainActivity.abstand(la, lo, a, o);
        else {
            double fx = Math.cos(Math.toRadians(a)) * 111320, fy = 111320; t.ab = Double.MAX_VALUE;
            for (int i = von; i <= bis; i++) {
                double[] p = weg.get(i - 1), q = weg.get(i);
                double px = (p[1] - o) * fx, py = (p[0] - a) * fy, dx = (q[1] - p[1]) * fx, dy = (q[0] - p[0]) * fy, l2 = dx * dx + dy * dy;
                double k = l2 == 0 ? 0 : Math.max(0, Math.min(1, -(px * dx + py * dy) / l2)), ab = Math.hypot(px + k * dx, py + k * dy);
                if (ab < t.ab) { t.ab = ab; t.m = s[i - 1] + k * (s[i] - s[i - 1]); }
            }
            if (t.ab > KORRIDOR || t.m < 150) return; // zu weit weg, oder man ist schon vorbei
        }
        if (da.add(t.name + "|" + Math.round(a * 1000) + "|" + Math.round(o * 1000))) r.add(t); // Punkt und Flaeche desselben Orts nur einmal
    }

    private static boolean passt(int art, String v) {
        switch (art) {
            case TANKEN: return v.equals("fuel");
            case ESSEN: return v.equals("restaurant") || v.equals("fast_food");
            case KAFFEE: return v.equals("cafe");
            default: return v.equals("parking");
        }
    }
}
