package de.schlenstedt.mp02.wecker;

import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.DataInputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Weltuhr und Zeitzone fuer andere Telefone, aufgebaut wie Punkts Weltuhr (am MP02 fotografiert, siehe ABGLEICH.md).
 * Auf dem MP02 laufen Punkts eigene Programme.
 *
 *  Liste:   „Alles loeschen“, „Standort hinzufuegen“, Linie, dann die gewaehlten Orte („Athen 22:58“).
 *  Hinzufuegen: „Auf der Karte auswaehlen“ / „Aus der Liste auswaehlen“.
 *  Karte:   Ausschnitt um den Ort (Land dunkel, Wasser grau), weisser Punkt, darueber „Athen 22:58“, Nachbarorte als Ringe.
 *  Zeitzone (Extra „zone“): ganze Weltkarte, die Zone weiss, unten ihre Kuerzel; hoch/runter wechselt die Zone.
 *
 * Die Landumrisse sind eigene Daten (Natural Earth, gemeinfrei, ueber das npm-Paket world-atlas), keine Bilder von Punkt.
 */
public class Welt extends de.schlenstedt.mp02.ui.Seite {
    /** Name (de|en), Zeitzone, Breite, Laenge. */
    static final Object[][] ORTE = {
        {"Abuja", "Africa/Lagos", 9.06, 7.49}, {"Accra", "Africa/Accra", 5.60, -0.19}, {"Addis Abeba|Addis Ababa", "Africa/Addis_Ababa", 9.03, 38.74},
        {"Amsterdam", "Europe/Amsterdam", 52.37, 4.90}, {"Athen|Athens", "Europe/Athens", 37.98, 23.73}, {"Auckland", "Pacific/Auckland", -36.85, 174.76},
        {"Bangkok", "Asia/Bangkok", 13.76, 100.50}, {"Berlin", "Europe/Berlin", 52.52, 13.40}, {"Buenos Aires", "America/Argentina/Buenos_Aires", -34.60, -58.38},
        {"Delhi", "Asia/Kolkata", 28.61, 77.21}, {"Dubai", "Asia/Dubai", 25.20, 55.27}, {"Duschanbe|Dushanbe", "Asia/Dushanbe", 38.56, 68.79},
        {"Hongkong|Hong Kong", "Asia/Hong_Kong", 22.32, 114.17}, {"Honolulu", "Pacific/Honolulu", 21.31, -157.86}, {"Istanbul", "Europe/Istanbul", 41.01, 28.98},
        {"Jakarta", "Asia/Jakarta", -6.21, 106.85}, {"Johannesburg", "Africa/Johannesburg", -26.20, 28.05}, {"Kairo|Cairo", "Africa/Cairo", 30.04, 31.24},
        {"Kapstadt|Cape Town", "Africa/Johannesburg", -33.92, 18.42}, {"Lagos", "Africa/Lagos", 6.52, 3.38}, {"Lissabon|Lisbon", "Europe/Lisbon", 38.72, -9.14},
        {"London", "Europe/London", 51.51, -0.13}, {"Los Angeles", "America/Los_Angeles", 34.05, -118.24}, {"Madrid", "Europe/Madrid", 40.42, -3.70},
        {"Mexiko-Stadt|Mexico City", "America/Mexico_City", 19.43, -99.13}, {"Moskau|Moscow", "Europe/Moscow", 55.76, 37.62}, {"Mumbai", "Asia/Kolkata", 19.08, 72.88},
        {"Nairobi", "Africa/Nairobi", -1.29, 36.82}, {"New York", "America/New_York", 40.71, -74.01}, {"Paris", "Europe/Paris", 48.86, 2.35},
        {"Peking|Beijing", "Asia/Shanghai", 39.90, 116.40}, {"Reykjavík", "Atlantic/Reykjavik", 64.15, -21.94}, {"Rio de Janeiro", "America/Sao_Paulo", -22.91, -43.17},
        {"Rom|Rome", "Europe/Rome", 41.90, 12.50}, {"San Francisco", "America/Los_Angeles", 37.77, -122.42}, {"São Paulo", "America/Sao_Paulo", -23.55, -46.63},
        {"Seoul", "Asia/Seoul", 37.57, 126.98}, {"Shanghai", "Asia/Shanghai", 31.23, 121.47}, {"Singapur|Singapore", "Asia/Singapore", 1.35, 103.82},
        {"Sydney", "Australia/Sydney", -33.87, 151.21}, {"Teheran|Tehran", "Asia/Tehran", 35.69, 51.39}, {"Tokio|Tokyo", "Asia/Tokyo", 35.68, 139.69},
        {"Toronto", "America/Toronto", 43.65, -79.38}, {"Vancouver", "America/Vancouver", 49.28, -123.12}, {"Warschau|Warsaw", "Europe/Warsaw", 52.23, 21.01},
        {"Wien|Vienna", "Europe/Vienna", 48.21, 16.37}, {"Zürich|Zurich", "Europe/Zurich", 47.37, 8.54}};

    /** Zeitzonen fuer die Zonenkarte: Stunden zur Weltzeit, Kuerzel, eine Zeitzone fuer das Telefon. */
    static final Object[][] ZONEN = {
        {-10.0, "HST", "Pacific/Honolulu"}, {-9.0, "AKST", "America/Anchorage"}, {-8.0, "PST", "America/Los_Angeles"}, {-7.0, "MST", "America/Denver"},
        {-6.0, "CST", "America/Chicago"}, {-5.0, "EST", "America/New_York"}, {-4.0, "AST", "America/Halifax"}, {-3.5, "NST", "America/St_Johns"},
        {-3.0, "BRT, ART", "America/Sao_Paulo"}, {-1.0, "AZOT, CVT", "Atlantic/Azores"}, {0.0, "GMT, WET", "Europe/London"}, {1.0, "CET, WAT", "Europe/Berlin"},
        {2.0, "EET, CAT, SAST", "Europe/Athens"}, {3.0, "MSK, EAT", "Europe/Moscow"}, {3.5, "IRST", "Asia/Tehran"}, {4.0, "GST", "Asia/Dubai"},
        {4.5, "AFT", "Asia/Kabul"}, {5.0, "PKT, TJT", "Asia/Karachi"}, {5.5, "IST", "Asia/Kolkata"}, {6.0, "BST", "Asia/Dhaka"},
        {7.0, "ICT, WIB", "Asia/Bangkok"}, {8.0, "CST, SGT, AWST", "Asia/Shanghai"}, {9.0, "JST, KST", "Asia/Tokyo"}, {9.5, "ACST", "Australia/Darwin"},
        {10.0, "AEST", "Australia/Brisbane"}, {11.0, "SBT", "Pacific/Guadalcanal"}, {12.0, "NZST, FJT", "Pacific/Auckland"}};

    static float[][] land;   // je Umriss: Laenge, Breite, Laenge, Breite …
    static float[][][] zonen;   // je Eintrag von ZONEN: die Umrisse ihrer Laender (Zeitzonengrenzen, timezone-boundary-builder)

    static final int LISTE = 0, WAHL = 1, KARTE = 2, ALLE = 3, FRAGE = 4, ZONE = 5;
    int modus;
    Punkt.Liste liste;
    Karte karte;
    int ort, zone, zurueckZu;
    final StringBuilder such = new StringBuilder();   // Suche wie Punkts Suchfeld: Ziffern nach Tastenbelegung (2 = abc …)
    SharedPreferences sp;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        sp = getSharedPreferences("welt", 0);
        laden(this);
        liste = new Punkt.Liste(this);
        karte = new Karte(this);
        FrameLayout f = new FrameLayout(this);
        f.addView(liste); f.addView(karte);
        setContentView(f);
        if (getIntent().getBooleanExtra("zone", false)) {
            long jetzt = System.currentTimeMillis();
            TimeZone tz = TimeZone.getDefault();
            float h = tz.getRawOffset() / 3600000f;   // Standardzeit, wie in ZONEN (ohne Sommerzeit)
            zone = -1;
            for (int i = 0; i < ZONEN.length; i++) if (tz.getID().equals(ZONEN[i][2])) zone = i;
            if (zone < 0) for (int i = 0; i < ZONEN.length; i++) if (Math.abs((Double) ZONEN[i][0] - h) < 0.01) { zone = i; break; }
            if (zone < 0) zone = 0;
            zeige(ZONE);
        } else zeige(LISTE);
    }

    final android.os.Handler uhr = new android.os.Handler();
    final Runnable takt = new Runnable() { public void run() {
        if (modus == LISTE) { List<Punkt.Item> it = orte(); liste.auffrischen(it); }   // nur die Uhrzeiten, die Auswahl bleibt
        uhr.postDelayed(this, 60000 - System.currentTimeMillis() % 60000 + 50);
    } };
    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); uhr.removeCallbacks(takt); uhr.postDelayed(takt, 60000 - System.currentTimeMillis() % 60000 + 50); }
    @Override protected void onPause() { super.onPause(); uhr.removeCallbacks(takt); }

    String name(int i) { String[] n = ((String) ORTE[i][0]).split("\\|"); return n.length > 1 && !Punkt.de() ? n[1] : n[0]; }
    String zeit(int i) {
        SimpleDateFormat f = new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(this) ? "H:mm" : "h:mm a", Locale.getDefault());
        f.setTimeZone(TimeZone.getTimeZone((String) ORTE[i][1]));
        return f.format(new Date());
    }
    List<Integer> gewaehlt() {
        List<Integer> l = new ArrayList<>();
        for (String s : sp.getString("orte", "").split(",")) try { if (!s.isEmpty()) l.add(Integer.parseInt(s)); } catch (Exception ignored) { }
        return l;
    }
    void speichern(List<Integer> l) { StringBuilder b = new StringBuilder(); for (int i : l) b.append(b.length() > 0 ? "," : "").append(i); sp.edit().putString("orte", b.toString()).apply(); }

    List<Punkt.Item> orte() {
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(Punkt.t("Alles löschen", "Delete all"), null, "alle"));
        it.add(new Punkt.Item(Punkt.t("Standort hinzufügen", "Add location"), null, "neu"));
        for (int i : gewaehlt()) it.add(new Punkt.Item(name(i) + " " + zeit(i), null, i));
        return it;
    }

    int einer = -1;      // dieser Ort soll weg; -1 = alle
    int ausListe = -1;   // Zeile, aus der die Karte geoeffnet wurde: Zurueck fuehrt dorthin

    void zeige(int m) {
        modus = m;
        boolean bild = m == KARTE || m == ZONE;
        karte.setVisibility(bild ? View.VISIBLE : View.GONE);
        liste.setVisibility(bild ? View.GONE : View.VISIBLE);
        List<Punkt.Item> it = new ArrayList<>();
        if (m == LISTE) {
            liste.set(orte(), ausListe >= 0 ? ausListe : 1);
            ausListe = -1;
            liste.trenner = 2;
        } else if (m == WAHL) {
            it.add(new Punkt.Item(Punkt.t("Auf der Karte auswählen", "Select on map"), null, "karte"));
            it.add(new Punkt.Item(Punkt.t("Aus der Liste auswählen", "Select from list"), null, "liste"));
            liste.set(it, 0);
        } else if (m == ALLE) {
            // wie Punkt: oben das Suchfeld („Suchen“), darunter die passenden Orte mit Uhrzeit
            it.add(new Punkt.Item(such.length() == 0 ? Punkt.t("Suchen", "Search") : such.toString(), null, "such"));
            for (int i = 0; i < ORTE.length; i++) if (passt(name(i))) it.add(new Punkt.Item(name(i) + " " + zeit(i), null, i));
            liste.set(it, 0);
        } else if (m == FRAGE) {
            it.add(new Punkt.Item(Punkt.t("Nein", "No"), null, "nein"));
            it.add(new Punkt.Item(Punkt.t("Ja", "Yes"), null, "ja"));
            liste.set(it, 0);
            liste.frage = einer >= 0 ? Punkt.t(name(einer) + " löschen?", "Delete " + name(einer) + "?") : Punkt.t("Alle Standorte löschen?", "Delete all locations?");
        } else karte.invalidate();
        (bild ? karte : liste).requestFocus();
    }

    @Override protected boolean zurueckGehalten() { return modus == ALLE && such.length() > 0; }   // gehalten: Suche leeren

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        boolean hoch = c == KeyEvent.KEYCODE_DPAD_UP, runter = c == KeyEvent.KEYCODE_DPAD_DOWN;
        boolean ok = c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER;
        if (c == KeyEvent.KEYCODE_BACK) {
            if (modus == LISTE || (modus == ZONE && getIntent().getBooleanExtra("zone", false))) finish();
            else if (modus == ALLE && such.length() > 0) { such.setLength(e.getRepeatCount() > 0 ? 0 : such.length() - 1); zeige(ALLE); }
            else zeige(modus == KARTE && ausListe >= 0 ? LISTE : modus == KARTE || modus == ALLE ? WAHL : LISTE);
            return true;
        }
        if (modus == KARTE || modus == ZONE) {
            int n = modus == KARTE ? ORTE.length : ZONEN.length;
            if (hoch || runter) {
                if (modus == KARTE) ort = naechster(ort, runter ? 1 : -1); else zone = (zone + (runter ? 1 : n - 1)) % n;
                karte.invalidate(); return true;
            }
            if (ok && modus == KARTE) { hinzu(ort); return true; }
            if (ok) { zoneSetzen(); return true; }
            return super.onKeyDown(c, e);
        }
        if (modus == ALLE && c >= KeyEvent.KEYCODE_2 && c <= KeyEvent.KEYCODE_9) { such.append((char) ('0' + c - KeyEvent.KEYCODE_0)); zeige(ALLE); return true; }
        if (modus == ALLE && c == KeyEvent.KEYCODE_DEL && such.length() > 0) { such.setLength(such.length() - 1); zeige(ALLE); return true; }
        if (modus == LISTE && c == KeyEvent.KEYCODE_0 && liste.current() != null && liste.current().tag instanceof Integer) { einer = (Integer) liste.current().tag; ausListe = liste.selected(); zeige(FRAGE); return true; }   // 0 loescht, wie in den anderen Apps
        if (hoch) { liste.move(-1); return true; }
        if (runter) { liste.move(1); return true; }
        if (!ok) return super.onKeyDown(c, e);
        Punkt.Item x = liste.current(); Object t = x == null ? null : x.tag;
        if ("alle".equals(t)) { if (!gewaehlt().isEmpty()) { einer = -1; zeige(FRAGE); } }
        else if ("neu".equals(t)) zeige(WAHL);
        else if ("karte".equals(t)) zeige(KARTE);
        else if ("liste".equals(t)) { such.setLength(0); zeige(ALLE); }
        else if ("such".equals(t)) { }
        else if ("ja".equals(t)) { List<Integer> l = new ArrayList<>(); if (einer >= 0) { l = gewaehlt(); l.remove((Integer) einer); } speichern(l); zeige(LISTE); }
        else if ("nein".equals(t)) zeige(LISTE);
        else if (t instanceof Integer && modus == ALLE) hinzu((Integer) t);
        else if (t instanceof Integer) { ort = (Integer) t; ausListe = liste.selected(); zeige(KARTE); }
        return true;
    }

    static final String T9 = "abc def ghi jkl mno pqrs tuv wxyz";
    boolean passt(String n) {
        if (such.length() == 0) return true;
        String k = java.text.Normalizer.normalize(n.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        if (k.length() < such.length()) return false;
        for (int i = 0; i < such.length(); i++) {
            int t = such.charAt(i) - '2';
            String g = T9.split(" ")[t];
            if (g.indexOf(k.charAt(i)) < 0) return false;
        }
        return true;
    }

    /** Naechster Ort nach Laenge (von West nach Ost), wie Punkts Karte. */
    int naechster(int von, int d) {
        Integer[] r = new Integer[ORTE.length];
        for (int i = 0; i < r.length; i++) r[i] = i;
        Arrays.sort(r, (a, b) -> Double.compare((Double) ORTE[a][3], (Double) ORTE[b][3]));
        int p = Arrays.asList(r).indexOf(von);
        return r[(p + d + r.length) % r.length];
    }

    void hinzu(int i) {
        List<Integer> l = gewaehlt();
        if (!l.contains(i)) l.add(i);
        speichern(l);
        zeige(LISTE);
    }

    void zoneSetzen() {
        try { ((AlarmManager) getSystemService(ALARM_SERVICE)).setTimeZone((String) ZONEN[zone][2]); Punkt.toast(this, Punkt.t("Zeitzone gesetzt", "Time zone set")); finish(); }
        catch (Exception e) {   // ohne Systemrecht: Androids eigene Seite fuer Datum und Zeit
            try { startActivity(new Intent(Settings.ACTION_DATE_SETTINGS)); } catch (Exception ignored) { }
        }
    }

    static void laden(Context c) {
        if (land != null) return;
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(c.getAssets().open("land.bin")))) {
            int n = in.readUnsignedShort();
            List<float[]> l = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int m = in.readUnsignedShort();
                float[] p = new float[m * 2];
                float bMax = -90, lMin = 180, lMax = -180;
                for (int j = 0; j < m * 2; j++) p[j] = in.readShort() / 100f;
                for (int j = 0; j < p.length; j += 2) { lMin = Math.min(lMin, p[j]); lMax = Math.max(lMax, p[j]); bMax = Math.max(bMax, p[j + 1]); }
                if (bMax < -55) continue;   // Antarktis zeigt Punkts Karte nicht
                if (lMax - lMin > 300) for (int j = 0; j < p.length; j += 2) if (p[j] < -100) p[j] += 360;   // ueber die Datumsgrenze: Ostspitze anhaengen
                l.add(p);
            }
            land = l.toArray(new float[0][]);
        } catch (Exception e) { land = new float[0][]; }
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(c.getAssets().open("zonen.bin")))) {
            int n = in.readUnsignedShort();
            float[][][] z = new float[n][][];
            for (int i = 0; i < n; i++) {
                in.readShort();
                int m = in.readUnsignedShort();
                z[i] = new float[m][];
                for (int j = 0; j < m; j++) {
                    int q = in.readUnsignedShort();
                    float[] p = new float[q * 2];
                    float bMax = -90;
                    for (int r = 0; r < q * 2; r++) { p[r] = in.readShort() / 100f; if (r % 2 == 1) bMax = Math.max(bMax, p[r]); }
                    z[i][j] = bMax < -55 ? new float[0] : p;   // Antarktis zeigt Punkts Karte nicht
                }
            }
            zonen = z;
        } catch (Exception e) { zonen = new float[0][][]; }
    }

    /** Punkts Weltkarte, am Original ausgemessen: Miller-Projektion, 1,11 Bildpunkte je Laengengrad, Nullmeridian bei x 161,9,
     *  Aequator bei y 135,6, senkrecht 1,072 je Miller-Grad (Uebereinstimmung mit Punkts Bild: 85 %). */
    static float millerY(float br) { return (float) Math.toDegrees(1.25 * Math.log(Math.tan(Math.PI / 4 + 0.4 * Math.toRadians(br)))); }
    static Path welt(float[][] umrisse, float k) {
        Path w = new Path();
        for (float[] u : umrisse) {
            if (u.length < 6) continue;
            for (int j = 0; j < u.length; j += 2) {
                float x = (161.9f + 1.11f * u[j]) * k, y = (135.6f - 1.072f * millerY(u[j + 1])) * k;
                if (j == 0) w.moveTo(x, y); else w.lineTo(x, y);
            }
            w.close();
        }
        return w;
    }

    final class Karte extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;
        Karte(Context c) { super(c); k = Punkt.scale(c); p.setTypeface(Punkt.FONT); setFocusable(true); setDefaultFocusHighlightEnabled(false); }

        /** Umrisse in Bildpunkte: x = (Laenge − l0) · sx, y = (b0 − Breite) · sy. */
        Path pfad(float l0, float b0, float sx, float sy) {
            Path w = new Path();
            for (float[] u : land) {
                for (int j = 0; j < u.length; j += 2) {
                    float x = (u[j] - l0) * sx, y = (b0 - u[j + 1]) * sy;
                    if (j == 0) w.moveTo(x, y); else w.lineTo(x, y);
                }
                w.close();
            }
            return w;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.FILL);
            if (modus == ZONE) {
                // ganze Welt: 85° N bis 60° S, Land grau, die gewaehlte Zone weiss, unten mittig die Kuerzel
                c.drawColor(Punkt.BG);
                c.translate(0, Punkt.tiefer(this, k));   // andere Telefone: Karte auf die Ankerlinie
                p.setColor(0xff5e6b5e); c.drawPath(welt(land, k), p);
                if (zone < zonen.length) { p.setColor(Punkt.FG); c.drawPath(welt(zonen[zone], k), p); }
                String t = (String) ZONEN[zone][1];
                p.setTextSize(Punkt.ROW_T * k);
                c.drawText(t, (w - p.measureText(t)) / 2, 220 * k, p);
                return;
            }
            // Ausschnitt um den Ort: Wasser grau, Land dunkel, Nachbarorte als Ringe, der Ort als weisser Punkt mit Namen und Zeit
            double br = (Double) ORTE[ort][2], la = (Double) ORTE[ort][3];
            // wie Punkt: Wasser dunkel, Land hellgrau, etwa 20 Bildpunkte je Breitengrad
            float sy = 20 * k, sx = sy * (float) Math.cos(Math.toRadians(br)), my = 136 * k;
            float l0 = (float) la - w / 2 / sx, b0 = (float) br + my / sy;
            c.drawColor(0xff2b2b2b);
            p.setColor(0xff6e6e6e); c.drawPath(pfad(l0, b0, sx, sy), p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * k); p.setColor(Punkt.FG);
            for (int i = 0; i < ORTE.length; i++) {
                if (i == ort) continue;
                float x = (float) (((Double) ORTE[i][3] - l0) * sx), y = (float) ((b0 - (Double) ORTE[i][2]) * sy);
                if (x > 0 && x < w && y > 0 && y < h) c.drawCircle(x, y, 4 * k, p);
            }
            p.setStyle(Paint.Style.FILL);
            float x = w / 2, y = my;
            c.drawCircle(x, y, 5 * k, p);
            String t = name(ort) + " " + zeit(ort);
            p.setTextSize(Punkt.ROW_T * k);
            c.drawText(t, x - p.measureText(t) / 2, y - 24 * k, p);
        }
    }
}
