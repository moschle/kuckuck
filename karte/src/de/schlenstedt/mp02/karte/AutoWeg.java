package de.schlenstedt.mp02.karte;

import android.content.Context;

import org.conscrypt.Conscrypt;
import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;

import de.schlenstedt.mp02.karte.MainActivity.Schritt;
import de.schlenstedt.mp02.ui.Zeichen;

/**
 * Weg fuer das Auto. Zuerst OSRM auf dem Server von OpenStreetMap Deutschland: er nennt Ausfahrten mit ihren Zielen und die
 * Ausfahrt im Kreisel. Der Server verlangt TLS 1.3, das Android 8.1 nicht kann; Conscrypt bringt es mit. Antwortet er nicht,
 * kommt der Weg von Transitous, dort nur mit den Abbiegungen, die am Verlauf zu erkennen sind.
 */
final class AutoWeg {
    static final class Biegung {
        final int art; final String name, zusatz; final double lat, lon, m; final boolean ende;
        String[] schild;          // Tafel an Ausfahrt und Gabelung: Strasse und hoechstens zwei Orte
        int[] spuren;             // Pfeil jeder Fahrspur von links nach rechts, null = unbekannt
        int zufahrt;              // Kreisel: Fahrtrichtung davor in Grad
        double winkel;            // Ausfahrt aus dem Kreisel gegen die Zufahrt, Bogenmass, rechts positiv
        boolean halt;             // Zwischenhalt: danach geht es weiter
        boolean[] richtig;        // auf welcher man hier richtig ist
        Biegung(int art, String name, String zusatz, double lat, double lon, double m) {
            this.art = art; this.name = name; this.zusatz = zusatz; this.lat = lat; this.lon = lon; this.m = m; ende = art == Zeichen.ZIEL;
        }
        Biegung laenger(double dazu) {
            Biegung b = new Biegung(art, name, zusatz, lat, lon, m + dazu);
            b.schild = schild; b.spuren = spuren; b.richtig = richtig; b.winkel = winkel; b.zufahrt = zufahrt; b.halt = halt;
            return b;
        }
    }

    private static final String OSRM = "https://routing.openstreetmap.de/routed-car/route/v1/driving/%s?overview=full&geometries=polyline6&steps=true";
    private static SSLSocketFactory tls;

    final List<double[]> weg = new ArrayList<>();
    final List<Biegung> biegungen = new ArrayList<>();
    final java.util.Set<String> autobahnen = new java.util.LinkedHashSet<>(); // „A115“, in der Reihenfolge des Wegs
    double dauer, dauerHalt; // Sekunden bis zum Ziel und bis zum Halt

    static volatile boolean ohneNetz; // lag es beim letzten null am Netz?

    /** Im Netz-Thread. kurs: Fahrtrichtung in Grad, -1 = steht. null = kein Weg. */
    static AutoWeg hole(Context c, double la, double lo, float kurs, double[] halt, double zla, double zlo) {
        if (kurs >= 0) try { return osrm(c, la, lo, kurs, halt, zla, zlo); } catch (Throwable e) { melde(e); }
        try { return osrm(c, la, lo, -1, halt, zla, zlo); } catch (Throwable e) { melde(e); }   // Throwable: auch eine fehlende Bibliothek
        try {
            if (halt == null) return transitous(la, lo, zla, zlo);
            AutoWeg w = transitous(la, lo, halt[0], halt[1]), v = transitous(halt[0], halt[1], zla, zlo);
            w.weg.addAll(v.weg); w.dauerHalt = w.dauer; w.dauer += v.dauer;
            w.beiHalt();
            int l = w.biegungen.size() - 1;
            w.biegungen.set(l, w.biegungen.get(l).laenger(v.biegungen.get(0).m));
            w.biegungen.addAll(v.biegungen.subList(1, v.biegungen.size()));
            return w;
        } catch (Exception e) { melde(e); ohneNetz = e instanceof java.io.IOException; return null; }
    }

    /** Die Ankunft, die zuletzt kam, ist nur ein Halt. */
    private void beiHalt() { biegungen.get(biegungen.size() - 1).halt = true; }

    private static void melde(Throwable e) { android.util.Log.w("Karten", "Weg fuers Auto: " + e); }

    private static synchronized HttpsURLConnection oeffne(String u) throws Exception {
        if (tls == null) {
            SSLContext s = SSLContext.getInstance("TLS", Conscrypt.newProvider());
            s.init(null, null, null); // null: die Zertifikate prueft weiter das System
            tls = s.getSocketFactory();
        }
        HttpsURLConnection h = (HttpsURLConnection) new URL(u).openConnection();
        h.setSSLSocketFactory(tls);
        h.setRequestProperty("User-Agent", MainActivity.UA);
        h.setConnectTimeout(8000); h.setReadTimeout(15000);
        return h;
    }

    private static AutoWeg osrm(Context c, double la, double lo, float kurs, double[] halt, double zla, double zlo) throws Exception {
        StringBuilder orte = new StringBuilder(punkt(la, lo)).append(';');
        if (halt != null) orte.append(punkt(halt[0], halt[1])).append(';');
        String u = String.format(Locale.ROOT, OSRM, orte + punkt(zla, zlo));
        if (kurs >= 0) u += "&bearings=" + (Math.round(kurs) % 360) + ",60;" + (halt == null ? "" : ";"); // nicht verlangen, auf der Stelle zu wenden
        HttpsURLConnection h = oeffne(u);
        if (h.getResponseCode() != 200) { h.disconnect(); throw new Exception("HTTP " + h.getResponseCode()); }
        JSONObject r = new JSONObject(MainActivity.text(h)).getJSONArray("routes").getJSONObject(0);
        AutoWeg w = new AutoWeg();
        w.dauer = r.optDouble("duration", 0);
        w.weg.addAll(MainActivity.polyline(r.getString("geometry"), 6));
        if (w.weg.size() < 2) throw new Exception("kein Verlauf");
        JSONArray legs = r.getJSONArray("legs");
        for (int e = 0; e < legs.length(); e++) {
            JSONArray st = legs.getJSONObject(e).getJSONArray("steps");
            for (int i = 0; i < st.length(); i++) w.nimm(c, st.getJSONObject(i));
            if (e < legs.length() - 1) { w.dauerHalt = legs.getJSONObject(e).optDouble("duration", 0); w.beiHalt(); }
        }
        return w;
    }

    private static String punkt(double la, double lo) { return String.format(Locale.ROOT, "%.6f,%.6f", lo, la); }

    /** Ein Schritt von OSRM. Wo man nur weiterfaehrt (neuer Name, Einfaedeln), ist nichts zu tun: er geht im vorigen auf. */
    private void nimm(Context c, JSONObject x) throws Exception {
        JSONObject m = x.getJSONObject("maneuver");
        JSONArray ort = m.getJSONArray("location");
        String typ = m.optString("type"), mod = m.optString("modifier"), name = wort(x, "name"), ref = wort(x, "ref").split(";")[0].trim();
        double lat = ort.getDouble(1), lon = ort.getDouble(0), strecke = x.optDouble("distance", 0);
        for (String a : wort(x, "ref").split(";")) if (a.trim().matches("A ?\\d{1,3}")) autobahnen.add(a.replace(" ", ""));
        boolean kreis = typ.contains("roundabout") || typ.contains("rotary"); // auch „exit rotary“: im Kreis bleibt die Ausfahrt stehen
        if (typ.equals("roundabout turn")) kreis = false; // Minikreisel: wie eine Kreuzung
        int n = m.optInt("exit", 0), art = kreis ? Zeichen.KREISEL : MainActivity.art(typ, mod);
        boolean gerade = art == Zeichen.GERADE;
        boolean nichts = typ.equals("depart") || typ.equals("new name") || typ.equals("merge") || typ.equals("notification") || typ.equals("continue") && gerade || typ.equals("turn") && gerade;
        if (nichts && !biegungen.isEmpty()) {
            int l = biegungen.size() - 1;
            biegungen.set(l, biegungen.get(l).laenger(strecke));
            return;
        }
        String[] wohin = ziele(wort(x, "destinations")); String zusatz = null;
        if (name.isEmpty()) name = ref;
        if (kreis) { if (n > 0) zusatz = c.getString(R.string.auto_roundabout, n); }
        else if (typ.equals("off ramp")) {
            String nr = wort(x, "exits").split(";")[0].trim();
            zusatz = nr.isEmpty() ? c.getString(R.string.auto_exit) : c.getString(R.string.auto_exit_no, nr);
        }
        Biegung b = new Biegung(art, name, zusatz, lat, lon, strecke);
        if (wohin.length > 0 && (typ.equals("off ramp") || typ.equals("on ramp") || typ.equals("fork"))) b.schild = wohin;
        if (kreis) {
            int v = biegungen.size() - 1; // „exit roundabout“ gehoert zur Einfahrt davor
            if (typ.startsWith("exit") && v >= 0 && biegungen.get(v).art == Zeichen.KREISEL) {
                double g = m.optInt("bearing_after") - biegungen.get(v).zufahrt;
                biegungen.get(v).winkel = b.winkel = Math.toRadians(((g + 180) % 360 + 360) % 360 - 180);
            } else b.zufahrt = m.optInt("bearing_before");
        }
        if (!kreis) spuren(b, x.optJSONArray("intersections"), mod);
        biegungen.add(b);
    }

    /** Fahrspuren an der Stelle selbst. Sagt die Wahl nichts (eine Spur, oder alle richtig), bleibt es ohne. */
    private static void spuren(Biegung b, JSONArray kreuzungen, String mod) {
        JSONObject k = kreuzungen == null ? null : kreuzungen.optJSONObject(0);
        JSONArray l = k == null ? null : k.optJSONArray("lanes");
        if (l == null || l.length() < 2 || l.length() > 7) return;
        int[] art = new int[l.length()]; boolean[] gut = new boolean[art.length];
        boolean falsch = false, richtig = false;
        for (int i = 0; i < art.length; i++) {
            JSONObject s = l.optJSONObject(i);
            if (s == null) return;
            gut[i] = s.optBoolean("valid");
            if (gut[i]) richtig = true; else falsch = true;
            JSONArray pf = s.optJSONArray("indications");
            String zeigt = pf == null ? "" : pf.optString(0);
            for (int j = 0; gut[i] && pf != null && j < pf.length(); j++) if (pf.optString(j).equals(mod)) zeigt = mod;
            art[i] = MainActivity.art("turn", zeigt); // „none“: geradeaus
        }
        if (falsch && richtig) { b.spuren = art; b.richtig = gut; }
    }

    private static String wort(JSONObject x, String k) { return x.isNull(k) ? "" : x.optString(k, "").trim(); }

    /** „A 115: Magdeburg, Leipzig, Potsdam“ -> A 115 / Magdeburg / Leipzig: die Strasse und hoechstens zwei Orte, wie man sie auf dem Schild sucht. */
    static String[] ziele(String d) {
        List<String> s = new ArrayList<>();
        int p = d.indexOf(':');
        if (p >= 0) {
            for (String t : d.substring(0, p).split(",")) if (!t.trim().isEmpty()) { s.add(t.trim()); break; }
            d = d.substring(p + 1);
        }
        int n = 0;
        for (String t : d.split(",")) {
            t = t.trim();
            if (t.isEmpty() || t.startsWith("-") || n == 2) continue; // „-Zentrum“ ergaenzt nur den Ort davor
            s.add(t); n++;
        }
        return s.toArray(new String[0]);
    }

    private static AutoWeg transitous(double la, double lo, double zla, double zlo) throws Exception {
        AutoWeg w = new AutoWeg();
        List<Schritt> s = new ArrayList<>();
        w.dauer = MainActivity.wegTransitous("CAR", 12 * 3600, la, lo, zla, zlo, w.weg, s);
        for (Schritt x : s) { // eine Kurve derselben Strasse ist kein Abbiegen
            int l = w.biegungen.size() - 1;
            boolean halb = x.art == Zeichen.HALBLINKS || x.art == Zeichen.HALBRECHTS;
            if (l >= 0 && !x.ende && (halb || l > 0) && !x.name.isEmpty() && x.name.equals(w.biegungen.get(l).name)) w.biegungen.set(l, w.biegungen.get(l).laenger(x.m));
            else w.biegungen.add(new Biegung(x.art, x.name, null, x.lat, x.lon, x.m));
        }
        return w;
    }
}
