package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.location.Location;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.telephony.CellIdentityGsm;
import android.telephony.CellIdentityLte;
import android.telephony.CellIdentityWcdma;
import android.telephony.CellInfo;
import android.telephony.CellInfoGsm;
import android.telephony.CellInfoLte;
import android.telephony.CellInfoWcdma;
import android.telephony.TelephonyManager;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Einmalige Ortung auf Knopfdruck, zwei Wege gleichzeitig – das erste Ergebnis gilt, danach ist alles aus:
 *  - GPS, falls in Punkts Einstellungen eingeschaltet (draussen; ohne Hilfsdaten dauert der erste Fix bis ~1 min,
 *    auf dem MP02A kann der erste Fix ohne SIM mehrere Minuten brauchen)
 *  - WLAN-Netze und Funkzellen ringsum an beaconDB (freie, gemeinschaftlich gepflegte Datenbank, Nachfolger von
 *    Mozillas Standortdienst) – schnell, auch drinnen, wenn die Netze dort bekannt sind.
 * Nichts laeuft im Hintergrund. Jedes Ergebnis wird fuer die anderen Apps gemerkt (merken/letzte/frisch).
 * Datenschutz: uebertragen werden nur Kennungen der Funknetze ringsum, kein Konto, keine Geraete-ID.
 * Genauigkeit in der Stadt meist 20–150 m (WLAN), nur Funkzelle 0,5–3 km.
 */
public final class Ortung {
    public static final long GPS_TIMEOUT_MS = 6 * 60000L;
    public interface Ergebnis { void da(Location l, String fehler); }

    private Ortung() { }

    /** Startet die Ortung; das Ergebnis kommt im UI-Thread. Rueckgabe: Abbrechen (GPS aus, Zeitlimit weg, kein Ergebnis mehr),
     *  im UI-Thread aufzurufen, z. B. in onPause/onDestroy. */
    public static Runnable finden(final Context ctx, final Ergebnis cb) {
        final Context c = ctx.getApplicationContext();
        final Handler ui = new Handler(Looper.getMainLooper());
        final android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        boolean gps = false;
        try { gps = lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER); } catch (Exception ignored) { }
        String systemProvider = null;
        try {
            if (lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)) systemProvider = android.location.LocationManager.NETWORK_PROVIDER;
            else if (android.provider.Settings.Secure.getInt(c.getContentResolver(), android.provider.Settings.Secure.LOCATION_MODE, 0) >= 2
                && lm.isProviderEnabled("fused")) systemProvider = "fused";
        } catch (Exception ignored) { }
        final boolean[] fertig = {false};
        final int[] offen = {1 + (gps ? 1 : 0) + (systemProvider != null ? 1 : 0)};
        final String[] letzterFehler = {null};
        final android.location.LocationListener[] ll = {null, null};
        final Ergebnis eins = (l, err) -> {
            if (fertig[0]) return;
            offen[0]--;
            if (err != null) letzterFehler[0] = letzterFehler[0] == null || letzterFehler[0].equals(err)
                ? err : letzterFehler[0] + " · " + err;
            if (l == null && offen[0] > 0) return; // der andere Weg laeuft noch
            fertig[0] = true;
            for (android.location.LocationListener listener : ll) if (listener != null) lm.removeUpdates(listener);
            ui.removeCallbacksAndMessages(fertig);
            if (l != null) merken(l);
            cb.da(l, l == null ? letzterFehler[0] : null);
        };
        if (gps) {
            android.util.Log.i("MP02Location", "GPS request started");
            starthilfe(c);
            ll[0] = new android.location.LocationListener() {
                @Override public void onLocationChanged(Location l) { eins.da(l, null); }
                @Override public void onStatusChanged(String s, int i, android.os.Bundle b) { }
                @Override public void onProviderEnabled(String s) { }
                @Override public void onProviderDisabled(String s) { }
            };
            try {
                lm.requestSingleUpdate(android.location.LocationManager.GPS_PROVIDER, ll[0], Looper.getMainLooper());
                ui.postAtTime(() -> {
                    android.util.Log.i("MP02Location", "GPS request timed out without a fix");
                    eins.da(null, Punkt.t("Kein GPS-Empfang", "No GPS reception"));
                }, fertig, android.os.SystemClock.uptimeMillis() + GPS_TIMEOUT_MS);
            } catch (SecurityException | IllegalArgumentException e) { offen[0]--; }
        }
        if (systemProvider != null) {
            final String provider = systemProvider;
            ll[1] = new android.location.LocationListener() {
                @Override public void onLocationChanged(Location l) {
                    if (System.currentTimeMillis() - l.getTime() > 10 * 60000L || l.hasAccuracy() && l.getAccuracy() > 5000f) {
                        return;
                    } else {
                        android.util.Log.i("MP02Location", "Android " + provider + " provider returned a location");
                        eins.da(l, null);
                    }
                }
                @Override public void onStatusChanged(String s, int i, android.os.Bundle b) { }
                @Override public void onProviderEnabled(String s) { }
                @Override public void onProviderDisabled(String s) { }
            };
            try {
                android.util.Log.i("MP02Location", "Android " + provider + " provider requested");
                lm.requestSingleUpdate(provider, ll[1], Looper.getMainLooper());
                ui.postAtTime(() -> {
                    android.util.Log.i("MP02Location", "Android " + provider + " provider timed out");
                    eins.da(null, null);
                }, fertig, android.os.SystemClock.uptimeMillis() + 90000);
            } catch (SecurityException | IllegalArgumentException e) { offen[0]--; }
        }
        netz(c, ui, eins);
        return () -> {
            if (fertig[0]) return;
            fertig[0] = true;
            for (android.location.LocationListener listener : ll) if (listener != null) try { lm.removeUpdates(listener); } catch (Exception ignored) { }
            ui.removeCallbacksAndMessages(fertig);
        };
    }

    /**
     * GPS-Starthilfe: Satellitenbahnen (XTRA) und Uhrzeit aus dem Netz nachladen lassen. Ohne SIM bekommt das MP02 keine
     * Hilfe vom Mobilfunknetz und braucht sonst viele Minuten bis nie fuer den ersten Fix. Hoechstens alle 6 Stunden,
     * nur wenn ohnehin geortet wird (kein Hintergrunddienst). Braucht ACCESS_LOCATION_EXTRA_COMMANDS.
     */
    public static void starthilfe(Context c) {
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences("ortung", Context.MODE_PRIVATE);
            long jetzt = System.currentTimeMillis();
            if (Math.abs(jetzt - sp.getLong("xtra", 0)) < 6 * 3600000L) return;
            android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            boolean a = lm.sendExtraCommand(android.location.LocationManager.GPS_PROVIDER, "force_xtra_injection", null);
            lm.sendExtraCommand(android.location.LocationManager.GPS_PROVIDER, "force_time_injection", null);
            if (a) sp.edit().putLong("xtra", jetzt).apply();
        } catch (Exception ignored) { }
    }

    // ---------- Gemeinsame letzte Position (Karten, Wetter) ----------
    // Eine Ortung nuetzt allen: /sdcard/MP02/ort.txt, eine Zeile „Breite Laenge Genauigkeit(m) Zeit(ms)“.
    // Braucht die Speicher-Berechtigung; fehlt sie, bleibt jede App bei ihrer eigenen Ortung (kein Fehler).

    private static long gemerkt; // letzte Schreibzeit in diesem Prozess: bei laufendem GPS hoechstens einmal je Minute schreiben

    private static java.io.File ortDatei() {
        return new java.io.File(new java.io.File(android.os.Environment.getExternalStorageDirectory(), "MP02"), "ort.txt");
    }

    /** Position fuer die anderen Apps ablegen (hoechstens einmal je Minute). */
    public static void merken(Location l) {
        if (l == null) return;
        long jetzt = android.os.SystemClock.elapsedRealtime();
        if (gemerkt != 0 && jetzt - gemerkt < 60000) return;
        try {
            java.io.File f = ortDatei(), dir = f.getParentFile();
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            java.io.File tmp = new java.io.File(dir, "ort.tmp");
            String s = String.format(java.util.Locale.ROOT, "%.6f %.6f %.0f %d\n", l.getLatitude(), l.getLongitude(),
                l.hasAccuracy() ? l.getAccuracy() : 1000f, l.getTime() > 0 ? l.getTime() : System.currentTimeMillis());
            try (OutputStream o = new java.io.FileOutputStream(tmp)) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
            if (!tmp.renameTo(f)) tmp.delete();
            gemerkt = jetzt;
        } catch (Exception ignored) { }
    }

    /** Zuletzt gemerkte Position, hoechstens altMs alt; sonst null. */
    public static Location letzte(long altMs) {
        try {
            java.io.File f = ortDatei();
            if (!f.canRead() || f.length() > 200) return null;
            byte[] b = new byte[(int) f.length()];
            int n;
            try (InputStream in = new java.io.FileInputStream(f)) { n = in.read(b); }
            if (n <= 0) return null;
            String[] t = new String(b, 0, n, StandardCharsets.UTF_8).trim().split(" ");
            if (t.length < 4) return null;
            long zeit = Long.parseLong(t[3]);
            long alter = System.currentTimeMillis() - zeit;
            if (alter < -60000 || alter > altMs) return null;
            Location l = new Location("mp02");
            l.setLatitude(Double.parseDouble(t[0]));
            l.setLongitude(Double.parseDouble(t[1]));
            l.setAccuracy(Float.parseFloat(t[2]));
            l.setTime(zeit);
            return l;
        } catch (Exception e) { return null; }
    }

    /**
     * Juengste bekannte Position ohne neue Ortung (kostet keinen Strom): Androids letzte Positionen und die gemeinsame Datei.
     * Hoechstens altMs alt und hoechstens ungenau Meter ungenau; sonst null.
     */
    public static Location frisch(Context c, long altMs, float ungenau) {
        Location best = null;
        try {
            android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            for (String p : lm.getProviders(true)) {
                try {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (SecurityException ignored) { }
            }
        } catch (Exception ignored) { }
        Location g = letzte(altMs);
        if (g != null && (best == null || g.getTime() > best.getTime())) best = g;
        if (best == null || System.currentTimeMillis() - best.getTime() > altMs) return null;
        if (best.hasAccuracy() && best.getAccuracy() > ungenau) return null;
        return best;
    }

    private static void netz(final Context c, final Handler ui, final Ergebnis cb) {
        new Thread(() -> {
            Location l = null; String err = null;
            try {
                JSONObject req = new JSONObject().put("considerIp", false);
                JSONArray wifi = new JSONArray();
                WifiManager wm = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
                if (wm != null && wm.isWifiEnabled()) {
                    List<ScanResult> res = wm.getScanResults();
                    long now = android.os.SystemClock.elapsedRealtime() * 1000;
                    boolean alt = res.isEmpty() || now - res.get(0).timestamp > 120_000_000L;
                    if (alt && wm.startScan()) { Thread.sleep(4000); res = wm.getScanResults(); }
                    for (ScanResult r : res) {
                        if (r.SSID != null && r.SSID.endsWith("_nomap")) continue; // Betreiber wollen nicht kartiert werden
                        wifi.put(new JSONObject().put("macAddress", r.BSSID).put("signalStrength", r.level));
                    }
                }
                if (wifi.length() >= 2) req.put("wifiAccessPoints", wifi);
                JSONArray cells = new JSONArray();
                try {
                    TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
                    List<CellInfo> ci = tm.getAllCellInfo();
                    if (ci != null) for (CellInfo i : ci) {
                        if (!i.isRegistered()) continue;
                        if (i instanceof CellInfoLte) {
                            CellIdentityLte id = ((CellInfoLte) i).getCellIdentity();
                            if (id.getCi() == Integer.MAX_VALUE) continue; // Zelle unbekannt
                            cells.put(new JSONObject().put("radioType", "lte").put("mobileCountryCode", id.getMcc()).put("mobileNetworkCode", id.getMnc())
                                .put("locationAreaCode", id.getTac()).put("cellId", id.getCi()));
                        } else if (i instanceof CellInfoWcdma) {
                            CellIdentityWcdma id = ((CellInfoWcdma) i).getCellIdentity();
                            cells.put(new JSONObject().put("radioType", "wcdma").put("mobileCountryCode", id.getMcc()).put("mobileNetworkCode", id.getMnc())
                                .put("locationAreaCode", id.getLac()).put("cellId", id.getCid()));
                        } else if (i instanceof CellInfoGsm) {
                            CellIdentityGsm id = ((CellInfoGsm) i).getCellIdentity();
                            cells.put(new JSONObject().put("radioType", "gsm").put("mobileCountryCode", id.getMcc()).put("mobileNetworkCode", id.getMnc())
                                .put("locationAreaCode", id.getLac()).put("cellId", id.getCid()));
                        }
                    }
                } catch (SecurityException ignored) { }
                if (cells.length() > 0) req.put("cellTowers", cells);
                android.util.Log.i("MP02Location", "Network location: " + wifi.length() + " Wi-Fi access points, " + cells.length() + " registered cells");
                if (wifi.length() < 2 && cells.length() == 0) err = Punkt.text(c, "common_no_wifi_no_cell", "No Wi-Fi and no network in range");
                else {
                    HttpURLConnection h = (HttpURLConnection) new URL("https://api.beacondb.net/v1/geolocate").openConnection();
                    h.setConnectTimeout(10000); h.setReadTimeout(15000);
                    h.setRequestMethod("POST"); h.setDoOutput(true);
                    h.setRequestProperty("Content-Type", "application/json");
                    h.setRequestProperty("User-Agent", "MP02/1.0 (privat)");
                    try (OutputStream o = h.getOutputStream()) { o.write(req.toString().getBytes(StandardCharsets.UTF_8)); }
                    int code = h.getResponseCode();
                    android.util.Log.i("MP02Location", "beaconDB response: HTTP " + code);
                    if (code == 200) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        try (InputStream in = h.getInputStream()) { byte[] b = new byte[4096]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
                        JSONObject r = new JSONObject(out.toString("UTF-8"));
                        l = new Location("beacondb");
                        l.setLatitude(r.getJSONObject("location").getDouble("lat"));
                        l.setLongitude(r.getJSONObject("location").getDouble("lng"));
                        l.setAccuracy((float) r.optDouble("accuracy", 1000));
                        l.setTime(System.currentTimeMillis());
                    } else err = code == 404 ? Punkt.text(c, "common_not_mapped", "This place is not mapped") : Punkt.text(c, "common_locating_unreachable", "Location service unreachable");
                    h.disconnect();
                }
            } catch (Exception e) {
                android.util.Log.i("MP02Location", "Network location failed: " + e.getClass().getSimpleName());
                err = Punkt.text(c, "common_no_connection", "No connection");
            }
            final Location fl = l; final String fe = err;
            ui.post(() -> cb.da(fl, fe));
        }).start();
    }
}
