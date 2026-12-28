package de.schlenstedt.mp02.wetter;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Wetter im Stil des Punkt-Menues. Daten: Open-Meteo (frei, ohne Konto).
 * Erste Ansicht wie der Punkt-Sperrbildschirm: grosse Temperatur, darunter eine schlichte 24-Stunden-Kurve
 * (weisse Linie = Temperatur, graue Balken = Regenwahrscheinlichkeit). Runter = 7 Tage als Liste, hoch = zurueck.
 * 1/3 = Ort wechseln, 0 = Wetter hier (einmalige Ortung), * = neu laden.
 * Orte stehen in den Einstellungen der App (Voreinstellung Leipzig); neue per Datei Download/orte.txt („Name“ je Zeile).
 * Abgerufen wird nur beim Oeffnen und hoechstens alle 30 Minuten; im Hintergrund laeuft nichts.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    /** Wettercodes (WMO 0–99) als Text: res/values/strings.xml und values-de, Liste wmo; in onCreate geladen. */
    static String[] WMO = new String[100];

    SharedPreferences prefs;
    Punkt.Liste liste, staedte; // liste: 10 Tage · staedte: Startseite wie Punkts Weltuhr (und die Ortssuche)
    Eingabe ortsname;
    Bild bild;
    static final int STAEDTE = 0, DETAIL = 1, TAGE = 2, SUCHE = 3, FRAGE = 4, NAMENSSUCHE = 5;
    int modus = STAEDTE;
    final StringBuilder such = new StringBuilder();
    // Daten fuer die Uebersicht (aus der letzten Antwort)
    double jetzt = Double.NaN, gefuehlt, wind, tMin, tMax;
    int code = -1;
    String auf = "", unter = "";
    double[] stT = new double[0], stR = new double[0]; int[] stP = new int[0]; String[] stH = new String[0];
    final List<String[]> tage = new ArrayList<>(); // ab morgen: {Name, Spanne}
    final List<String[]> orte = new ArrayList<>(); // {Name, lat, lon}
    int ort;
    volatile boolean busy;
    boolean nochmal; // waehrend eines Abrufs anderen Ort gewaehlt: danach diesen laden
    Runnable ortungAus;
    int suchAnfrage;
    boolean suchtOrt;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        WMO = getResources().getStringArray(R.array.wmo);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        prefs = getSharedPreferences("wetter", MODE_PRIVATE);
        liste = new Punkt.Liste(this);
        bild = new Bild(this);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        staedte = new Punkt.Liste(this);
        root.addView(liste);
        root.addView(bild);
        root.addView(staedte);
        ortsname = new Eingabe(this, getString(R.string.search)).gross();
        ortsname.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        ortsname.setOnEditorActionListener((v, a, e) -> { sucheOrt(); return true; });
        root.addView(ortsname);
        setContentView(root);
        bild.setFocusable(true);
        readOrte();
        ort = Math.min(prefs.getInt("ort", 0), orte.size() - 1);
        zeige(STAEDTE);
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        importOrte();
        show();
        vorn = true; versucht.clear();
        if (modus == STAEDTE) { zeige(STAEDTE); ladeNaechste(); } else if ((modus == DETAIL || modus == TAGE) && !orte.isEmpty() && stale()) load();
    }

    // Ortung (GPS bis 90 s) nicht weiterlaufen lassen, wenn die App verlassen wird
    @Override protected void onPause() { super.onPause(); vorn = false; if (ortungAus != null) { ortungAus.run(); ortungAus = null; meldung(""); } if (modus == FRAGE) zeige(STAEDTE); }   // eine offene Rueckfrage gilt beim Verlassen als „Nein“
    @Override protected void onDestroy() { if (ortungAus != null) { ortungAus.run(); ortungAus = null; } super.onDestroy(); }

    /** Zwischenspeicher je Ortsname, damit neue Orte die Reihenfolge nicht durcheinanderbringen. */
    String key() { return orte.isEmpty() ? "" : orte.get(Math.min(ort, orte.size() - 1))[0]; }
    boolean stale() { return System.currentTimeMillis() - prefs.getLong("zeit" + key(), 0) > 30 * 60000L; }

    void saveOrte() {
        JSONArray s = new JSONArray();
        for (String[] o : orte) if (!o[0].equals(HIER)) s.put(new JSONArray().put(o[0]).put(o[1]).put(o[2]));
        prefs.edit().putString("orte", s.toString()).apply();
    }

    /** Neue Orte aus Download/orte.txt (ein Name je Zeile) uebernehmen; die Datei wird danach geloescht. */
    void importOrte() {
        final java.io.File f = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "orte.txt");
        if (!f.canRead()) return;
        new Thread(() -> {
            final List<String[]> neu = new ArrayList<>();
            final List<String> fehlt = new ArrayList<>();
            try {
                List<String> names = java.nio.file.Files.readAllLines(f.toPath(), java.nio.charset.StandardCharsets.UTF_8);
                for (String n : names) if (!n.trim().isEmpty()) { String[] o = findOrt(n.trim()); if (o != null) neu.add(o); else fehlt.add(n.trim()); }
                if (!f.delete()) f.deleteOnExit();
            } catch (Exception ignored) { }
            runOnUiThread(() -> {
                outer:
                for (String[] n : neu) { for (String[] o : orte) if (o[0].equals(n[0])) continue outer; orte.add(n); }
                saveOrte();
                show();
                if (modus == STAEDTE) { zeige(STAEDTE); ladeNaechste(); }
                if (!fehlt.isEmpty()) meldung(getString(R.string.place_not_found, fehlt.get(0)));
            });
        }).start();
    }

    // ---------- Standort ----------

    static final String HIER = "Hier";
    static final String ORTE = "[[\"Leipzig\",51.34,12.37],[\"Zürich\",47.37,8.54]]"; // solange keine eigene Liste gespeichert ist

    /** Wetter am aktuellen Ort: letzte bekannte Position (bis 30 min alt) kostet keinen Strom, sonst eine einzige Ortung. */
    void hier() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Speicher dazu: wetter.txt fuer „Guten Morgen“ und die mit Karte/Abfahrten geteilte Position
            erbitten(1, android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }
        // frische Position (auch von Karte oder Abfahrten gerade erst bestimmt) kostet keinen Strom; fuers Wetter reichen 5 km
        android.location.Location best = de.schlenstedt.mp02.ui.Ortung.frisch(this, 30 * 60000L, 5000f);
        if (best != null) { located(best); return; }
        // Einmalige Ortung: WLAN und Funkzellen, dazu GPS, falls vorhanden und eingeschaltet
        if (ortungAus != null) return; // laeuft schon
        meldung(getString(R.string.locating));
        ortungAus = de.schlenstedt.mp02.ui.Ortung.finden(this, (l, err) -> {
            ortungAus = null;
            if (isDestroyed()) return;
            if (l != null) located(l); else meldung(err);
        });
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        if (r.length > 0 && r[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) hier();
    }

    void located(android.location.Location l) {
        String offen = key();   // der angesehene Ort bleibt, auch wenn die Ortung erst jetzt fertig wird
        for (int i = orte.size() - 1; i >= 0; i--) if (orte.get(i)[0].equals(HIER)) orte.remove(i);
        orte.add(new String[]{HIER, String.format(Locale.ROOT, "%.3f", l.getLatitude()), String.format(Locale.ROOT, "%.3f", l.getLongitude())});
        int hier = orte.size() - 1;
        prefs.edit().putLong("zeit" + HIER, 0).apply();
        for (int i = 0; i < orte.size(); i++) if (orte.get(i)[0].equals(offen)) ort = i;
        show();
        if (modus == STAEDTE) { zeige(STAEDTE); if (staedte.current() != null && "neu".equals(staedte.current().tag)) { wo = orte.get(hier); staedteZeigen(); } }
        load(hier);
    }

    void readOrte() {
        orte.clear();
        try {
            JSONArray a = new JSONArray(prefs.getString("orte", ORTE));
            for (int i = 0; i < a.length(); i++) { JSONArray o = a.getJSONArray(i); orte.add(new String[]{o.getString(0), o.getString(1), o.getString(2)}); }
        } catch (Exception e) { orte.add(new String[]{"Leipzig", "51.34", "12.37"}); }
    }

    static String get(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } finally { c.disconnect(); }
    }

    static String adresse(String[] p) {
        return "https://api.open-meteo.com/v1/forecast?latitude=" + p[1] + "&longitude=" + p[2]
            + "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,precipitation,is_day"
            + "&hourly=temperature_2m,precipitation_probability,precipitation,weather_code"
            + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum,sunrise,sunset"
            + "&forecast_days=10&forecast_hours=25&timezone=auto";
    }

    /** Der eigene Ort fuer wetter.txt: „Hier“, sonst die erste Stadt der Liste (nicht einfach die zuletzt geladene). */
    int heimat() {
        for (int i = 0; i < orte.size(); i++) if (orte.get(i)[0].equals(HIER)) return i;
        return 0;
    }

    void load() { ort = Math.max(0, Math.min(ort, orte.size() - 1)); load(ort); }

    void load(final int i) {
        if (i >= orte.size()) return;
        if (busy) { nochmal = true; return; }
        busy = true;
        nochmal = false;
        meldung(getString(R.string.loading));
        final String[] p = orte.get(i);
        final String o = p[0];
        laedt = o; versucht.add(o);
        final boolean heim = heimat() == i;
        new Thread(() -> {
            String msg = "";
            try {
                String js = get(adresse(p));
                prefs.edit().putString("daten" + o, js).putLong("zeit" + o, System.currentTimeMillis()).apply();
                if (heim) teilen(name(p), js);
            } catch (Exception e) { msg = getString(prefs.contains("daten" + o) ? R.string.no_connection_old_data : R.string.common_no_connection); }
            final String m = msg;
            runOnUiThread(() -> {
                busy = false; laedt = null;
                if (isDestroyed()) return;
                meldung(m); // leer: "Lädt …" verschwindet
                show();
                if (nochmal) { nochmal = false; if (!orte.isEmpty() && stale() && !versucht.contains(key())) load(); }
                if (modus == STAEDTE || modus == SUCHE || modus == FRAGE) ladeNaechste();
                if (modus == STAEDTE) zeige(STAEDTE);
            });
        }).start();
    }

    /**
     * Kurzfassung fuer andere Apps (z. B. „Guten Morgen“ im Wecker): /sdcard/MP02/wetter.txt, je Zeile „Schluessel=Wert“:
     * zeit (ms), ort, jetzt („3°, bedeckt“), jetzt.code (WMO), jetzt.hell (1 = Tag), nacht=JJJJ-MM-TT|Text|min,
     * tag.JJJJ-MM-TT=Text|min|max|Regen-%|Code. Wird nur beim Laden geschrieben, und nur fuer den eigenen Ort (heimat).
     * Gibt den Inhalt zurueck (null bei Fehler), auch wenn die Datei nicht geschrieben werden durfte.
     */
    static String teilen(String ort, String js) {
        String inhalt = null;
        try {
            JSONObject o = new JSONObject(js);
            StringBuilder b = new StringBuilder();
            b.append("zeit=").append(System.currentTimeMillis()).append('\n').append("ort=").append(ort).append('\n');
            JSONObject cur = o.optJSONObject("current");
            if (cur != null) b.append("jetzt=").append(deg(cur.getDouble("temperature_2m"))).append(", ").append(wx(cur.getInt("weather_code"))).append('\n');
            if (cur != null) b.append("jetzt.code=").append(cur.getInt("weather_code")).append('\n'); // WMO-Code, z. B. fuer ein Wetter-Icon
            if (cur != null) b.append("jetzt.hell=").append(cur.optInt("is_day", 1)).append('\n');
            nacht(b, o.optJSONObject("hourly"));
            JSONObject d = o.getJSONObject("daily");
            JSONArray t = d.getJSONArray("time");
            for (int i = 0; i < t.length(); i++)
                b.append("tag.").append(t.getString(i)).append('=').append(wx(d.getJSONArray("weather_code").optInt(i, -1))).append('|')
                    .append(deg(d.getJSONArray("temperature_2m_min").getDouble(i))).append('|')
                    .append(deg(d.getJSONArray("temperature_2m_max").getDouble(i))).append('|')
                    .append(d.getJSONArray("precipitation_probability_max").optInt(i)).append('|')
                    .append(d.getJSONArray("weather_code").optInt(i, -1)).append('\n');
            inhalt = b.toString();
            java.io.File dir = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "MP02");
            if (!dir.isDirectory() && !dir.mkdirs()) return inhalt;
            java.io.File tmp = new java.io.File(dir, "wetter.tmp");
            try (java.io.OutputStream out = new java.io.FileOutputStream(tmp)) { out.write(b.toString().getBytes("UTF-8")); }
            if (!tmp.renameTo(new java.io.File(dir, "wetter.txt"))) tmp.delete();
        } catch (Exception ignored) { } // ohne Speicher-Berechtigung: einfach nicht teilen
        return inhalt;
    }

    /** Die kommende Nacht (20 bis 6 Uhr) aus den Stundenwerten: tiefste Temperatur und die staerkste Wetterlage. */
    static void nacht(StringBuilder b, JSONObject h) throws Exception {
        if (h == null) return;
        JSONArray t = h.getJSONArray("time");
        if (t.length() == 0) return;
        String heute = t.getString(0).substring(0, 10);
        double min = Double.NaN; int code = -1, n = 0;
        for (int i = 0; i < t.length(); i++) {
            String z = t.getString(i); int std = Integer.parseInt(z.substring(11, 13));
            boolean selberTag = z.startsWith(heute);
            if (selberTag ? std < 20 : std > 6) continue;
            double g = h.getJSONArray("temperature_2m").optDouble(i);
            if (Double.isNaN(min) || g < min) min = g;
            code = Math.max(code, h.getJSONArray("weather_code").optInt(i, -1));
            n++;
        }
        if (n >= 6 && !Double.isNaN(min)) b.append("nacht=").append(heute).append('|').append(wx(code)).append('|').append(deg(min)).append('\n');
    }

    static String wx(int code) { return code >= 0 && code < WMO.length && WMO[code] != null && !WMO[code].isEmpty() ? WMO[code] : "–"; }

    /** Anzeigename eines Ortes: der feste Schluessel HIER wird uebersetzt. */
    String name(String[] o) { return HIER.equals(o[0]) ? getString(R.string.here) : o[0]; }
    static String deg(double t) { return Math.round(t) + "°"; }
    static String mmText(double mm) { return (mm < 10 ? String.format(Locale.getDefault(), "%.1f", mm) : String.valueOf(Math.round(mm))) + " mm"; }

    /** Meldung (immer sichtbar) fuer Uebersicht und Liste; Tastenhinweise stehen in liste.hint. */
    void meldung(String s) { liste.status(s); staedte.status(s); bild.invalidate(); }

    /** Alter der Daten, z. B. „Stand 14:05“, von einem anderen Tag „Stand Di. 09:10“; leer ohne Daten. */
    String stand() {
        long t = prefs.getLong("zeit" + key(), 0);
        if (t == 0) return "";
        boolean heute = android.text.format.DateUtils.isToday(t);
        return getString(R.string.as_of, new SimpleDateFormat(heute ? "HH:mm" : "EEE HH:mm", Locale.getDefault()).format(new Date(t)));
    }

    /** Stelle des heutigen Tages (Ortszeit) in den Tageswerten; Fehler, wenn alle Daten aelter sind. */
    static int heute(JSONObject o, JSONArray tage) throws Exception {
        String h = java.time.LocalDate.now(java.time.ZoneOffset.ofTotalSeconds(o.optInt("utc_offset_seconds", 0))).toString();
        for (int i = 0; i < tage.length(); i++) if (tage.getString(i).compareTo(h) >= 0) return i;
        throw new Exception("alt");
    }

    void show() {
        if (orte.isEmpty()) { jetzt = Double.NaN; return; }
        ort = Math.max(0, Math.min(ort, orte.size() - 1));
        List<Punkt.Item> it = new ArrayList<>();
        String js = prefs.getString("daten" + key(), null);
        jetzt = Double.NaN;
        try {
            if (js == null) throw new Exception();
            JSONObject o = new JSONObject(js);
            JSONObject cur = o.getJSONObject("current");
            jetzt = cur.getDouble("temperature_2m");
            gefuehlt = cur.getDouble("apparent_temperature");
            wind = cur.getDouble("wind_speed_10m");
            code = cur.getInt("weather_code");
            // Stundenwerte fuer die Kurve
            JSONObject h = o.getJSONObject("hourly");
            JSONArray ht = h.getJSONArray("time"), hT = h.getJSONArray("temperature_2m"), hP = h.getJSONArray("precipitation_probability");
            int n = ht.length();
            JSONArray hR = h.optJSONArray("precipitation");
            stT = new double[n]; stP = new int[n]; stH = new String[n]; stR = new double[n];
            for (int i = 0; i < n; i++) { stT[i] = hT.getDouble(i); stP[i] = hP.optInt(i); stH[i] = ht.getString(i).substring(11, 13); stR[i] = hR == null ? 0 : hR.optDouble(i, 0); }
            JSONObject d = o.getJSONObject("daily");
            JSONArray dt = d.getJSONArray("time");
            tage.clear();
            int h0 = heute(o, dt);   // ohne Netz am naechsten Tag: gestern faellt weg, „Heute“ ist wirklich heute
            tMin = d.getJSONArray("temperature_2m_min").getDouble(h0);
            tMax = d.getJSONArray("temperature_2m_max").getDouble(h0);
            auf = d.getJSONArray("sunrise").getString(h0).substring(11);
            unter = d.getJSONArray("sunset").getString(h0).substring(11);
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT), out = new SimpleDateFormat("EEEE", Locale.getDefault());
            for (int i = h0; i < dt.length(); i++) {
                String name = i == h0 ? getString(R.string.today) : i == h0 + 1 ? getString(R.string.tomorrow) : out.format(in.parse(dt.getString(i)));
                if (i > h0) tage.add(new String[]{name, deg(d.getJSONArray("temperature_2m_min").getDouble(i)) + " / " + deg(d.getJSONArray("temperature_2m_max").getDouble(i))});
                JSONArray ds = d.optJSONArray("precipitation_sum");
                double mm = ds == null ? 0 : ds.optDouble(i, 0);
                String sub = wx(d.getJSONArray("weather_code").getInt(i)) + " · " + getString(R.string.rain_percent, d.getJSONArray("precipitation_probability_max").optInt(i))
                    + (mm >= 0.1 ? " · " + mmText(mm) : "");
                if (i == 0) sub = (Math.abs(gefuehlt - jetzt) >= 3 ? getString(R.string.feels_like, deg(gefuehlt)) + " · " : "") + getString(R.string.wind_kmh, Math.round(wind)) + " · ↑" + d.getJSONArray("sunrise").getString(0).substring(11) + " ↓" + d.getJSONArray("sunset").getString(0).substring(11) + (mm >= 0.1 ? " · " + mmText(mm) : "");
                it.add(new Punkt.Item(name + " " + deg(d.getJSONArray("temperature_2m_min").getDouble(i)) + " / " + deg(d.getJSONArray("temperature_2m_max").getDouble(i)), sub, null));
            }
            liste.hint = getString(orte.size() > 1 ? R.string.hint_days_places : R.string.hint_days); // Tastenhinweis
        } catch (Exception e) {
            it.add(new Punkt.Item(name(orte.get(ort)), getString(R.string.no_data_yet_load), null));
        }
        liste.set(it, liste.selected());
        liste.invalidate();
        bild.invalidate();
    }

    /**
     * Uebersicht im Stil des Punkt-Sperrbildschirms: Ort grau oben, Temperatur gross, rechts daneben
     * Wetter und Spanne des Tages; darunter die 24-Stunden-Kurve. Nur Weiss und Grau, keine Farben, keine Symbole.
     */
    final class Bild extends android.view.View {
        final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path linie = new android.graphics.Path();
        final float k;
        final float X = Punkt.MP02 ? 20 : Punkt.FOCUS_X;   // linke Kante und Rand rechts, wie Tagesansicht und Player; andere Telefone haben schon einen Rand

        Bild(android.content.Context c) { super(c); k = Punkt.scale(c); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        @Override protected void onDraw(android.graphics.Canvas c) {
            c.drawColor(Punkt.BG);
            float w = getWidth(), h = getHeight(), x = X;
            p.setStyle(android.graphics.Paint.Style.FILL);
            String m = liste.zeile(this);   // frische Meldung, sonst Tastenhinweis (nur mit Tastenhilfe)
            boolean laeuft = m != null && m.endsWith("…");
            p.setTextSize(Punkt.ROW_T * k);
            if (m != null && !laeuft) {   // wie bei Punkt: eine Meldung steht kurz allein und mittig
                p.setColor(Punkt.FG);
                Punkt.mittig(c, p, w, h, k, m, Punkt.FG); return;
            }
            // Zwei Groessen (24 und 77), eine linke Kante: Ort grau, darunter gross die Temperatur wie Punkts Uhr
            p.setColor(Punkt.DIM);
            c.drawText(Punkt.fit(p, laeuft ? m : name(orte.get(ort)) + (System.currentTimeMillis() - prefs.getLong("zeit" + key(), 0) > 180 * 60000L ? " · " + stand() : ""), w - 2 * x), x, 34 * k, p);
            if (Double.isNaN(jetzt)) {
                p.setColor(Punkt.FG);
                if (!busy) c.drawText(getString(R.string.no_data_yet_load_cap), x, h / 2, p);
                return;
            }
            p.setColor(Punkt.FG); p.setTextSize(77 * k);
            String t = Math.round(jetzt) + "°";
            c.drawText(t, x, 106 * k, p);
            float rx = x + p.measureText(t) + 14 * k;
            p.setTextSize(Punkt.ROW_T * k);
            c.drawText(Punkt.fit(p, wx(code), w - rx - x), rx, 73 * k, p);
            p.setColor(Punkt.DIM);
            c.drawText(Punkt.fit(p, deg(tMin) + " / " + deg(tMax), w - rx - x), rx, 105 * k, p);
            float unten = Math.min(h - 14 * k, 148 * k + w * 0.6f);   // hohe Bildschirme: Kurve nicht strecken, darunter die naechsten Tage
            kurve(c, w, 122 * k, unten);
            naechste(c, w, unten + 48 * k, h);
        }

        /** Die naechsten Tage, soweit ganze Zeilen Platz haben: Name grau, Spanne weiss rechts. Auf dem MP02 ist dafuer kein Platz. */
        void naechste(android.graphics.Canvas c, float w, float y, float h) {
            p.setTextSize(Punkt.ROW_T * k);
            for (int i = 0; i < tage.size() && y <= h - 6 * k; i++, y += Punkt.ROW_H * k) {
                String[] t = tage.get(i);
                float b = p.measureText(t[1]);
                p.setColor(Punkt.FG); c.drawText(t[1], w - X - b, y, p);
                p.setColor(Punkt.DIM); c.drawText(Punkt.fit(p, t[0], w - 2 * X - b - 12 * k), X, y, p);
            }
        }

        /** 24 Stunden: Regenbalken grau von unten, Temperatur als duenne weisse Linie, Stunden klein darunter. */
        void kurve(android.graphics.Canvas c, float w, float top, float bottom) {
            // vergangene Stunden seit dem Abruf ueberspringen: die Kurve beginnt immer bei "jetzt"
            long t = prefs.getLong("zeit" + key(), 0);
            int v = t == 0 ? 0 : (int) Math.max(0, Math.min(stT.length, (System.currentTimeMillis() - t) / 3600000L));
            int n = Math.min(stT.length - v, 25);
            if (n < 2) return;
            double[] stT = java.util.Arrays.copyOfRange(MainActivity.this.stT, v, v + n);
            int[] stP = java.util.Arrays.copyOfRange(MainActivity.this.stP, v, v + n);
            double[] stR = MainActivity.this.stR.length >= v + n ? java.util.Arrays.copyOfRange(MainActivity.this.stR, v, v + n) : new double[n];
            String[] stH = java.util.Arrays.copyOfRange(MainActivity.this.stH, v, v + n);
            float dx = (w - 2 * X) / n, x0 = X + dx / 2, x1 = x0 + (n - 1) * dx, lab = 26 * k;   // Balken beginnen an der linken Kante
            float gTop = top, gBot = bottom - lab;
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            int iLo = 0, iHi = 0;
            for (int i = 0; i < n; i++) { if (stT[i] < lo) { lo = stT[i]; iLo = i; } if (stT[i] > hi) { hi = stT[i]; iHi = i; } }
            if (hi - lo < 4) { double m = (hi + lo) / 2; lo = m - 2; hi = m + 2; } // flache Tage nicht aufblasen
            // Regen: Balken je Stunde, Hoehe = Wahrscheinlichkeit
            p.setColor(Punkt.FAINT);
            for (int i = 0; i < n; i++) {
                // Hoehe: Menge (2 mm/h = volle Hoehe), mindestens die Wahrscheinlichkeit; so ist echter Regen immer zu sehen
                float anteil = (float) Math.max(Math.min(1, stR[i] / 2.0), stP[i] / 100.0 * (stR[i] > 0 ? 1 : 0.6));
                if (stR[i] < 0.05 && stP[i] <= 5) continue;
                float bh = Math.max(3 * k, (gBot - gTop) * anteil), x = x0 + i * dx;
                c.drawRect(x - dx * 0.35f, gBot - bh, x + dx * 0.35f, gBot, p);
            }
            // Grundlinie; liegt 0° im Bereich, zusaetzlich eine feine Nulllinie (Frost darunter)
            p.setColor(Punkt.FAINT);
            c.drawRect(x0 - dx * 0.5f, gBot, x1 + dx * 0.5f, gBot + 1, p);
            if (lo < 0 && hi > 0) {
                float y0 = (float) (gBot - (0 - lo) / (hi - lo) * (gBot - gTop));
                p.setColor(Punkt.DIM);
                for (float x = x0 - dx * 0.5f; x < x1 + dx * 0.5f; x += 6 * k) c.drawRect(x, y0, x + 3 * k, y0 + 1, p);
            }
            // Temperaturlinie
            linie.reset();
            for (int i = 0; i < n; i++) {
                float x = x0 + i * dx, y = (float) (gBot - (stT[i] - lo) / (hi - lo) * (gBot - gTop));
                if (i == 0) linie.moveTo(x, y); else linie.lineTo(x, y);
            }
            p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(2 * k); p.setColor(Punkt.FG);
            p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            c.drawPath(linie, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            // Stunden: alle 6 h; der Anfang ist jetzt und bleibt ohne Beschriftung
            p.setColor(Punkt.DIM); p.setTextSize(Punkt.ROW_T * k);
            for (int i = 6; i < n; i += 6) {
                float b = p.measureText(stH[i]);
                c.drawText(stH[i], Math.min(w - X - b, x0 + i * dx - b / 2), bottom, p);
            }
            p.setStrokeWidth(0);
        }
    }

    /** Ort per Name suchen (Open-Meteo-Ortssuche), laeuft im Hintergrund. */
    static String[] findOrt(String name) throws Exception {
        JSONObject r = new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=" + Locale.getDefault().getLanguage() + "&name=" + URLEncoder.encode(name, "UTF-8")));
        JSONArray a = r.optJSONArray("results");
        if (a == null || a.length() == 0) return null;
        JSONObject g = a.getJSONObject(0);
        return new String[]{g.getString("name"), String.valueOf(g.getDouble("latitude")), String.valueOf(g.getDouble("longitude"))};
    }

    // ---------- Seiten: Staedte (wie Weltuhr) · Detail (Temperatur und Kurve) · 10 Tage · Ortssuche ----------

    /** Staedte fuer die Startseite: aktueller Standort zuerst, dann die gespeicherten. */
    List<Integer> reihenfolge() {
        List<Integer> r = new ArrayList<>();
        for (int i = 0; i < orte.size(); i++) if (HIER.equals(orte.get(i)[0])) r.add(i);
        for (int i = 0; i < orte.size(); i++) if (!HIER.equals(orte.get(i)[0])) r.add(i);
        return r;
    }

    /** Kurzzeile einer Stadt aus dem Zwischenspeicher: {Temperatur, „bedeckt · 5° / 10°“}; null ohne Daten. */
    String[] kurz(int i) {
        try {
            JSONObject o = new JSONObject(prefs.getString("daten" + orte.get(i)[0], null));
            JSONObject cur = o.getJSONObject("current"), d = o.getJSONObject("daily");
            int h0 = heute(o, d.getJSONArray("time"));
            return new String[]{deg(cur.getDouble("temperature_2m")), wx(cur.getInt("weather_code")) + " · "
                + deg(d.getJSONArray("temperature_2m_min").getDouble(h0)) + " / " + deg(d.getJSONArray("temperature_2m_max").getDouble(h0))};
        } catch (Exception e) { return null; }
    }

    boolean stale(int i) { return System.currentTimeMillis() - prefs.getLong("zeit" + orte.get(i)[0], 0) > 30 * 60000L; }

    /** Startseite: veraltete Staedte nacheinander laden (eine Anfrage zur Zeit). */
    // Je Durchgang jede Stadt hoechstens einmal; eine fehlgeschlagene wird erst beim naechsten Oeffnen oder mit * wieder versucht
    final java.util.Set<String> versucht = new java.util.HashSet<>();
    boolean vorn;
    String laedt; // Ort, der gerade geholt wird
    String[] weg; // dieser Ort soll weg; null = alle
    Object wo;    // Auswahl auf der Startseite: „alle“, „neu“ oder die Stadt
    void ladeNaechste() {
        if (busy || !vorn) return;
        for (int i : reihenfolge()) if (stale(i) && !versucht.contains(orte.get(i)[0])) { load(i); return; }
    }

    void zeige(int m) {
        if (modus == STAEDTE && staedte.current() != null) wo = staedte.current().tag;
        if (modus == NAMENSSUCHE && m != NAMENSSUCHE) {
            suchAnfrage++;
            suchtOrt = false;
            ortsname.hideKeyboard();
            meldung("");
        }
        boolean selbe = modus == m;
        modus = m;
        boolean l = m == STAEDTE || m == SUCHE || m == FRAGE || m == NAMENSSUCHE;
        staedte.setVisibility(l ? android.view.View.VISIBLE : android.view.View.GONE);
        ortsname.setVisibility(m == NAMENSSUCHE ? android.view.View.VISIBLE : android.view.View.GONE);
        bild.setVisibility(m == DETAIL ? android.view.View.VISIBLE : android.view.View.GONE);
        liste.setVisibility(m == TAGE ? android.view.View.VISIBLE : android.view.View.GONE);
        List<Punkt.Item> it = new ArrayList<>();
        if (m == STAEDTE) staedteZeigen();
        else if (m == SUCHE) {   // wie die Weltuhr: oben „Suchen“ (Ziffern filtern), darunter aktueller Standort und Staedte
            it.add(new Punkt.Item(such.length() == 0 ? getString(R.string.search) : such.toString(), null, "such"));
            if (such.length() == 0) it.add(new Punkt.Item(getString(R.string.here), null, "hier"));
            for (int i = 0; i < STAEDTE_LISTE.length; i++) if (passt(sname(i))) it.add(new Punkt.Item(sname(i), null, i));
            if (selbe) staedte.auffrischen(it, it.size() > 1 ? 1 : 0); else staedte.set(it, it.size() > 1 ? 1 : 0);
            staedte.trenner = -1;
            staedte.requestFocus();
        } else if (m == NAMENSSUCHE) {
            it.add(new Punkt.Item(""));
            staedte.set(it, 0);
            staedte.trenner = -1;
            ortsname.setText("");
            ortsname.aufAuswahl(staedte, 0);
            ortsname.requestFocus();
        } else if (m == FRAGE) {
            it.add(new Punkt.Item(getString(R.string.no), null, "nein"));
            it.add(new Punkt.Item(getString(R.string.yes), null, "ja"));
            staedte.set(it, 0);
            staedte.frage = weg == null ? getString(R.string.delete_all_locations_q) : getString(R.string.delete_place_q, weg[0]);
            staedte.requestFocus();
        } else if (m == DETAIL) {
            show();
            bild.requestFocus();
        } else {
            liste.set(new ArrayList<Punkt.Item>(), 0);
            show();
            liste.requestFocus();
        }
    }

    /** Wie Punkts Weltuhr: Alles loeschen, Standort hinzufuegen, Linie, die Staedte. Die Auswahl bleibt auf ihrem Eintrag. */
    void staedteZeigen() {
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.delete_all), null, "alle"));
        it.add(new Punkt.Item(getString(R.string.add_location), null, "neu"));
        int sel = -1, offen = orte.isEmpty() ? 1 : 2;
        for (int i : reihenfolge()) {
            String[] o = orte.get(i), k = kurz(i);
            if (wo instanceof String[] && ((String[]) wo)[0].equals(o[0])) sel = it.size();
            if (i == ort) offen = it.size();
            boolean kommt = o[0].equals(laedt) || !versucht.contains(o[0]);
            it.add(new Punkt.Item(name(o) + (k == null ? "" : " " + k[0]), k == null ? getString(kommt ? R.string.loading : R.string.common_no_connection) : k[1], o));
        }
        staedte.set(it, "alle".equals(wo) ? 0 : "neu".equals(wo) ? 1 : sel >= 0 ? sel : offen);
        staedte.trenner = 2;
        staedte.requestFocus();
    }

    /** Staedte fuer die Suche (Name de|en, Breite, Laenge): wie die Weltuhr, dazu deutsche Staedte. */
    static final Object[][] STAEDTE_LISTE = {
        {"Amsterdam", 52.37, 4.90}, {"Athen|Athens", 37.98, 23.73}, {"Bangkok", 13.76, 100.50}, {"Barcelona", 41.39, 2.17}, {"Basel", 47.56, 7.59},
        {"Berlin", 52.52, 13.40}, {"Bern", 46.95, 7.45}, {"Bonn", 50.74, 7.10}, {"Bremen", 53.08, 8.80}, {"Brüssel|Brussels", 50.85, 4.35},
        {"Budapest", 47.50, 19.04}, {"Chemnitz", 50.83, 12.92}, {"Dortmund", 51.51, 7.47}, {"Dresden", 51.05, 13.74}, {"Dubai", 25.20, 55.27},
        {"Düsseldorf", 51.23, 6.78}, {"Erfurt", 50.98, 11.03}, {"Essen", 51.46, 7.01}, {"Frankfurt", 50.11, 8.68}, {"Freiburg", 47.99, 7.84},
        {"Genf|Geneva", 46.20, 6.14}, {"Halle (Saale)", 51.48, 11.97}, {"Hamburg", 53.55, 9.99}, {"Hannover", 52.38, 9.73}, {"Hongkong|Hong Kong", 22.32, 114.17},
        {"Istanbul", 41.01, 28.98}, {"Jena", 50.93, 11.59}, {"Kairo|Cairo", 30.04, 31.24}, {"Karlsruhe", 49.01, 8.40}, {"Kiel", 54.32, 10.14},
        {"Köln|Cologne", 50.94, 6.96}, {"Kopenhagen|Copenhagen", 55.68, 12.57}, {"Leipzig", 51.34, 12.37}, {"Lissabon|Lisbon", 38.72, -9.14},
        {"London", 51.51, -0.13}, {"Los Angeles", 34.05, -118.24}, {"Lübeck", 53.87, 10.69}, {"Madrid", 40.42, -3.70}, {"Magdeburg", 52.13, 11.63},
        {"Mailand|Milan", 45.46, 9.19}, {"Mainz", 50.00, 8.27}, {"Mannheim", 49.49, 8.47}, {"Moskau|Moscow", 55.76, 37.62}, {"München|Munich", 48.14, 11.58},
        {"Münster", 51.96, 7.63}, {"New York", 40.71, -74.01}, {"Nürnberg|Nuremberg", 49.45, 11.08}, {"Oslo", 59.91, 10.75}, {"Paris", 48.86, 2.35},
        {"Peking|Beijing", 39.90, 116.40}, {"Potsdam", 52.39, 13.06}, {"Prag|Prague", 50.08, 14.44}, {"Rom|Rome", 41.90, 12.50}, {"Rostock", 54.09, 12.10},
        {"Salzburg", 47.81, 13.06}, {"San Francisco", 37.77, -122.42}, {"Singapur|Singapore", 1.35, 103.82}, {"Stockholm", 59.33, 18.07},
        {"Stuttgart", 48.78, 9.18}, {"Sydney", -33.87, 151.21}, {"Tokio|Tokyo", 35.68, 139.69}, {"Warschau|Warsaw", 52.23, 21.01},
        {"Weimar", 50.98, 11.33}, {"Wien|Vienna", 48.21, 16.37}, {"Wiesbaden", 50.08, 8.24}, {"Zürich|Zurich", 47.37, 8.54}};

    String sname(int i) { String[] n = ((String) STAEDTE_LISTE[i][0]).split("\\|"); return n.length > 1 && !"de".equals(Locale.getDefault().getLanguage()) ? n[1] : n[0]; }

    static final String T9 = "abc def ghi jkl mno pqrs tuv wxyz";
    boolean passt(String n) {
        if (such.length() == 0) return true;
        String k = java.text.Normalizer.normalize(n.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("[^a-z]", "");   // auch ohne Leerzeichen: „New York“ ist 6 3 9 9 6 …
        if (k.length() < such.length()) return false;
        for (int i = 0; i < such.length(); i++) if (T9.split(" ")[such.charAt(i) - '2'].indexOf(k.charAt(i)) < 0) return false;
        return true;
    }

    void stadtHinzu(int i) {
        stadtHinzu(new String[]{sname(i), String.valueOf(STAEDTE_LISTE[i][1]), String.valueOf(STAEDTE_LISTE[i][2])});
    }

    void stadtHinzu(String[] stadt) {
        String n = stadt[0];
        int da = -1;
        for (int j = 0; j < orte.size(); j++) if (orte.get(j)[0].equals(n)) da = j;
        if (da < 0) { orte.add(stadt); saveOrte(); da = orte.size() - 1; }
        ort = da; wo = orte.get(da);
        such.setLength(0);
        zeige(STAEDTE);
        ladeNaechste();
    }

    void sucheOrt() {
        String name = ortsname.getText().toString().trim();
        if (name.isEmpty() || suchtOrt) return;
        int anfrage = ++suchAnfrage;
        suchtOrt = true;
        ortsname.hideKeyboard();
        meldung(getString(R.string.loading));
        new Thread(() -> {
            String[] stadt = null;
            String fehler = "";
            try {
                stadt = findOrt(name);
                if (stadt == null) fehler = getString(R.string.place_not_found, name);
            } catch (Exception e) { fehler = getString(R.string.common_no_connection); }
            final String[] ergebnis = stadt;
            final String meldung = fehler;
            runOnUiThread(() -> {
                if (isDestroyed() || modus != NAMENSSUCHE || anfrage != suchAnfrage) return;
                suchtOrt = false;
                if (ergebnis != null) stadtHinzu(ergebnis); else meldung(meldung);
            });
        }).start();
    }

    @Override protected boolean zurueckGehalten() { return modus == SUCHE && such.length() > 0; }   // gehalten: Suche leeren

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (modus == NAMENSSUCHE && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER) {
            if (!zuviel(e) && e.getAction() == KeyEvent.ACTION_DOWN) sucheOrt();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        boolean ok = c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER;
        if (modus == NAMENSSUCHE) {
            if (c == KeyEvent.KEYCODE_BACK) { zeige(SUCHE); return true; }
            if (ok) { sucheOrt(); return true; }
            return super.onKeyDown(c, e);
        }
        if (modus == STAEDTE || modus == SUCHE || modus == FRAGE) {
            if (c == KeyEvent.KEYCODE_BACK) {
                if (modus == SUCHE && such.length() > 0) { such.setLength(e.getRepeatCount() > 0 ? 0 : such.length() - 1); zeige(SUCHE); }
                else if (modus == STAEDTE) return super.onKeyDown(c, e);
                else zeige(STAEDTE);
                return true;
            }
            if (modus == SUCHE && c >= KeyEvent.KEYCODE_2 && c <= KeyEvent.KEYCODE_9) { such.append((char) ('0' + c - KeyEvent.KEYCODE_0)); zeige(SUCHE); return true; }
            if (c == KeyEvent.KEYCODE_DPAD_UP) { staedte.move(-1); return true; }
            if (c == KeyEvent.KEYCODE_DPAD_DOWN) { staedte.move(1); return true; }
            if (c == KeyEvent.KEYCODE_STAR) { for (String[] o : orte) prefs.edit().putLong("zeit" + o[0], 0).apply(); versucht.clear(); ladeNaechste(); return true; }
            if (c == KeyEvent.KEYCODE_0 && modus == STAEDTE && staedte.current() != null && staedte.current().tag instanceof String[] && orte.contains(staedte.current().tag)) { weg = (String[]) staedte.current().tag; zeige(FRAGE); return true; }   // 0 loescht, wie in den anderen Apps
            if (!ok) return super.onKeyDown(c, e);
            Punkt.Item x = staedte.current(); Object t = x == null ? null : x.tag;
            if ("alle".equals(t)) { if (!orte.isEmpty()) { weg = null; zeige(FRAGE); } }
            else if ("neu".equals(t)) { such.setLength(0); zeige(SUCHE); }
            else if ("such".equals(t)) zeige(NAMENSSUCHE);
            else if ("hier".equals(t)) { zeige(STAEDTE); hier(); }
            else if ("ja".equals(t) && weg != null) { orte.remove(weg); saveOrte(); ort = 0; prefs.edit().putInt("ort", 0).apply(); wo = "neu"; zeige(STAEDTE); }
            else if ("ja".equals(t)) { orte.clear(); saveOrte(); ort = 0; wo = "neu"; zeige(STAEDTE); de.schlenstedt.mp02.ui.Meldung.gelungen(this, Punkt.t("Alles gelöscht", "All deleted")); }
            else if ("nein".equals(t)) zeige(STAEDTE);
            else if (t instanceof Integer && modus == SUCHE) stadtHinzu((Integer) t);
            else if (t instanceof String[] && orte.contains(t)) { ort = orte.indexOf(t); prefs.edit().putInt("ort", ort).apply(); zeige(DETAIL); if (stale()) load(); }
            return true;
        }
        boolean tage = modus == TAGE;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (tage && liste.selected() == 0) zeige(DETAIL); else if (tage) liste.move(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (!tage) zeige(TAGE); else liste.move(1);
                return true;
            case KeyEvent.KEYCODE_BACK:
                zeige(tage ? DETAIL : STAEDTE);
                return true;
            case KeyEvent.KEYCODE_STAR: load(); return true;
            case KeyEvent.KEYCODE_1: case KeyEvent.KEYCODE_3:
                if (orte.size() < 2) return true;
                ort = (ort + (c == KeyEvent.KEYCODE_3 ? 1 : orte.size() - 1)) % orte.size(); wo = orte.get(ort);
                prefs.edit().putInt("ort", ort).apply();
                show();
                if (stale()) load();
                return true;
            default: return super.onKeyDown(c, e);
        }
    }
}
