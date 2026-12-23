package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.content.Intent;
import android.net.TrafficStats;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.provider.Settings;
import java.io.File;
import java.io.FileWriter;
import java.util.HashMap;
import java.util.Map;

/**
 * Akkuprotokoll: eine Zeile, wenn sich der Akkustand um ein Prozent aendert oder das Kabel an- oder abgeht.
 * Weckt das Telefon nie und fragt nichts regelmaessig ab: es haengt an Meldungen, die der Helfer ohnehin bekommt
 * (Akku, Bildschirm, Fensterwechsel), und zaehlt dazwischen nur im Speicher mit. Ab Werk aus.
 * Datei: Android/data/de.schlenstedt.mp02.helfer/files/akku.csv, ab 1 MB einmal nach akku-alt.csv. Bleibt auf dem Telefon.
 */
final class AkkuBuch {
    static final String AN = "mp02_akkubuch";
    static final String KOPF = "zeit;anlass;prozent;kabel;status;mv;grad;ma;vergangen_s;wach_s;schirm_s;gespraech_s;kb;apps\n";
    private static final long GROSS = 1 << 20;

    private int stand = -1, kabel = -1;
    private long seit, wachSeit, schirmSeit, schirm, rufSeit, ruf, appSeit, bytes;
    private String app;
    private final Map<String, Long> apps = new HashMap<>();

    static boolean an(Context c) { return Settings.Global.getInt(c.getContentResolver(), AN, 0) == 1; }

    AkkuBuch(boolean schirmAn) { neu(); if (schirmAn) schirm(true); }

    private void neu() {
        seit = SystemClock.elapsedRealtime(); wachSeit = SystemClock.uptimeMillis();
        if (schirmSeit != 0) schirmSeit = seit;
        if (rufSeit != 0) rufSeit = seit;
        if (appSeit != 0) appSeit = seit;
        schirm = ruf = 0; apps.clear();
        bytes = verkehr();
    }

    private static long verkehr() { return Math.max(0, TrafficStats.getTotalRxBytes()) + Math.max(0, TrafficStats.getTotalTxBytes()); }

    private void appBis(long t) {
        if (appSeit != 0 && app != null) { Long v = apps.get(app); apps.put(app, (v == null ? 0 : v) + t - appSeit); }
        appSeit = 0;
    }

    void schirm(boolean an) {
        long t = SystemClock.elapsedRealtime();
        if (schirmSeit != 0) schirm += t - schirmSeit;
        appBis(t);
        schirmSeit = an ? t : 0; appSeit = an ? t : 0;
    }

    void fenster(CharSequence paket) {
        if (paket == null || paket.toString().equals(app)) return;
        long t = SystemClock.elapsedRealtime();
        appBis(t);
        app = paket.toString();
        if (schirmSeit != 0) appSeit = t;
    }

    void ruf(boolean an) {
        if (an == (rufSeit != 0)) return;
        long t = SystemClock.elapsedRealtime();
        if (!an) ruf += t - rufSeit;
        rufSeit = an ? t : 0;
    }

    /** Bei jeder Akkumeldung; true, wenn sich Stand oder Kabel geaendert haben (nicht nur Spannung oder Temperatur). */
    boolean akku(Context c, Intent i) {
        int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        int k = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if (l == stand && k == kabel) return false;
        String anlass = stand < 0 ? "start" : k != kabel ? k != 0 ? "kabel_an" : "kabel_ab" : "stand";
        stand = l; kabel = k;
        if (an(c)) schreibe(c, i, anlass);
        neu();
        return true;
    }

    private void schreibe(Context c, Intent i, String anlass) {
        try {
            long t = SystemClock.elapsedRealtime();
            long s = schirm + (schirmSeit != 0 ? t - schirmSeit : 0), r = ruf + (rufSeit != 0 ? t - rufSeit : 0);
            if (appSeit != 0) { appBis(t); appSeit = t; }
            int ma = ((BatteryManager) c.getSystemService(Context.BATTERY_SERVICE)).getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) / 1000;
            StringBuilder b = new StringBuilder();
            b.append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date()))
                .append(';').append(anlass).append(';').append(stand).append(';').append(kabel)
                .append(';').append(i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)).append(';').append(i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0))
                .append(';').append(i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f).append(';').append(ma)
                .append(';').append((t - seit) / 1000).append(';').append((SystemClock.uptimeMillis() - wachSeit) / 1000)
                .append(';').append(s / 1000).append(';').append(r / 1000).append(';').append(Math.max(0, verkehr() - bytes) / 1024).append(';');
            String komma = "";
            for (Map.Entry<String, Long> e : apps.entrySet())
                if (e.getValue() >= 1000) { b.append(komma).append(e.getKey()).append('=').append(e.getValue() / 1000); komma = ","; }
            File f = new File(c.getExternalFilesDir(null), "akku.csv");
            if (f.length() > GROSS) f.renameTo(new File(f.getParentFile(), "akku-alt.csv"));
            boolean leer = !f.exists();
            try (FileWriter w = new FileWriter(f, true)) { w.write((leer ? KOPF : "") + b.append('\n')); }
        } catch (Exception ignored) { } // Protokoll darf den Helfer nie stoeren
    }
}
