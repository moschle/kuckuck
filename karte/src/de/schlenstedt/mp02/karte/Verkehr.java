package de.schlenstedt.mp02.karte;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Stau, Unfaelle und Sperrungen auf der Autobahn, von der Autobahn GmbH des Bundes: ohne Konto und Schluessel. Der Dienst
 * erfaehrt nur, nach welcher Autobahn gefragt wird, nicht wo man ist. Strassen in der Stadt kennt er nicht.
 */
final class Verkehr {
    static final int STAU = 0, UNFALL = 1, SPERRUNG = 2;
    private static final String URL = "https://verkehr.autobahn.de/o/autobahn/%s/services/%s";
    private static final double NEBEN = 60; // Meter: so weit neben dem Weg gehoert eine Meldung noch dazu

    final int art, minuten; final double von, bis; // Strecke vom Start des Wegs
    private Verkehr(int art, int minuten, double von, double bis) { this.art = art; this.minuten = minuten; this.von = von; this.bis = bis; }

    /** Im Hintergrund. Meldungen auf dem Weg, nach Strecke sortiert. null = nicht erreichbar. */
    static List<Verkehr> hole(Set<String> autobahnen, Fuehrung f) {
        List<Verkehr> r = new ArrayList<>(); boolean gut = false;
        int n = 0;
        for (String a : autobahnen) {
            if (++n > 8) break;
            for (String dienst : new String[]{"warning", "closure"}) try {
                HttpURLConnection c = (HttpURLConnection) new URL(String.format(URL, a, dienst)).openConnection();
                c.setRequestProperty("User-Agent", "Karten");
                c.setConnectTimeout(8000); c.setReadTimeout(12000);
                if (c.getResponseCode() != 200) { c.disconnect(); continue; }
                JSONArray m = new JSONObject(MainActivity.text(c)).optJSONArray(dienst);
                gut = true;
                for (int i = 0; m != null && i < m.length(); i++) { Verkehr v = lies(m.getJSONObject(i), f); if (v != null) r.add(v); }
            } catch (Exception e) { android.util.Log.w("Karten", "Verkehr " + a + ": " + e); }
        }
        if (!gut) return null;
        Collections.sort(r, (x, y) -> Double.compare(x.von, y.von));
        return r;
    }

    private static Verkehr lies(JSONObject x, Fuehrung f) {
        if (x.optBoolean("future") || x.optString("future").equals("true")) return null;
        int min = 0, art;
        try { min = Integer.parseInt(x.optString("delayTimeValue", "0").trim()); } catch (NumberFormatException e) { }
        JSONArray d = x.optJSONArray("description"); boolean unfall = false;
        for (int i = 0; d != null && i < d.length(); i++) unfall |= d.optString(i).startsWith("- Unfall");
        String anzeige = x.optString("display_type");
        if (anzeige.equals("CLOSURE")) art = SPERRUNG;
        else if (!anzeige.equals("WARNING")) return null; // gesperrte Auffahrten, Lkw-Grenzen: hier nichts zu tun
        else if (unfall) art = UNFALL;
        else if (min > 0) art = STAU;
        else return null;
        JSONObject g = x.optJSONObject("geometry"); JSONArray k = g == null || !g.optString("type").equals("LineString") ? null : g.optJSONArray("coordinates");
        if (k == null || k.length() < 2) return null; // ohne Verlauf ist die Fahrtrichtung nicht zu erkennen
        // Die Linie laeuft in Fahrtrichtung: nur wenn der Weg sie auch so herum faehrt, gilt die Meldung hier
        double erst = -1, letzt = -1; int nah = 0, hin = 0, her = 0; final int PROBEN = 6;
        for (int i = 0; i < PROBEN; i++) {
            JSONArray o = k.optJSONArray(i * (k.length() - 1) / (PROBEN - 1));
            if (o == null) return null;
            double[] l = f.stelle(o.optDouble(1), o.optDouble(0));
            if (!(l[1] <= NEBEN)) continue;
            if (nah++ == 0) erst = l[0]; else if (l[0] > letzt) hin++; else if (l[0] < letzt) her++;
            letzt = l[0];
        }
        return nah < 2 || hin <= her ? null : new Verkehr(art, min, erst, letzt);
    }
}
