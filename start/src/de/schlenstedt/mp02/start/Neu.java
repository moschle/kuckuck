package de.schlenstedt.mp02.start;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Hinweis auf eine neue Version. Einmal in der Woche fragt das Telefon bei GitHub nach der neuesten Ausgabe
 * (eine kleine Abfrage, es wird nichts ueber das Telefon gesendet). Aufspielen: App „Aktualisieren“, sonst am Computer.
 * Die aufgespielte Version schreibt der Assistent beim Einrichten ins Telefon (Einstellung mp02_version).
 */
final class Neu {
    static final String ADRESSE = "https://api.github.com/repos/moschle/kuckuck/releases/latest";
    static final long WOCHE = 7L * 24 * 3600 * 1000;

    /** Nummer der neueren Version, sonst null. */
    static String version(Context c) {
        String hat = null;
        try { hat = Settings.Global.getString(c.getContentResolver(), "mp02_version"); } catch (Exception ignored) { }
        String gibt = c.getSharedPreferences("neu", 0).getString("gibt", null);
        return hat != null && gibt != null && vergleiche(gibt, hat) > 0 ? gibt : null;
    }

    /** Hoechstens einmal in der Woche nachsehen, im Hintergrund; ohne Netz passiert nichts. */
    static void pruefe(Context ctx) {
        final Context c = ctx.getApplicationContext();
        final SharedPreferences sp = c.getSharedPreferences("neu", 0);
        long jetzt = System.currentTimeMillis();
        if (Math.abs(jetzt - sp.getLong("wann", 0)) < WOCHE) return;
        sp.edit().putLong("wann", jetzt).apply();
        new Thread(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(ADRESSE).openConnection();
                h.setConnectTimeout(8000); h.setReadTimeout(8000);
                h.setRequestProperty("Accept", "application/vnd.github+json");
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"))) {
                    for (String z; (z = r.readLine()) != null && sb.length() < 20000; ) sb.append(z);
                }
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"tag_name\"\\s*:\\s*\"[^0-9\"]*([0-9][0-9.]*)").matcher(sb);
                if (m.find()) sp.edit().putString("gibt", m.group(1)).apply();
            } catch (Exception e) {
                sp.edit().putLong("wann", jetzt - WOCHE + 6 * 3600 * 1000).apply();   // kein Netz: in sechs Stunden noch einmal
            }
        }).start();
    }

    static int vergleiche(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? zahl(x[i]) : 0, q = i < y.length ? zahl(y[i]) : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }
    static int zahl(String s) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; } }
}
