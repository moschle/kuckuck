package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import java.io.File;
import java.io.FileWriter;

/**
 * Funkprotokoll fuer die Fehlersuche bei schlechtem Empfang: eine Zeile, wenn sich die Anmeldung im Netz aendert,
 * wenn sich der Pegel deutlich aendert (ab 6 dB, hoechstens einmal je Minute) und am Anfang und Ende jedes Gespraechs.
 * Fragt nichts regelmaessig ab und weckt das Telefon nie: es haengt an den Meldungen, die Android ohnehin schickt.
 * Ab Werk aus. Keine Rufnummern, keine Funkzelle, kein Standort.
 * Datei: Android/data/de.schlenstedt.mp02.helfer/files/funk.csv, ab 1 MB einmal nach funk-alt.csv. Bleibt auf dem Telefon.
 */
final class FunkBuch {
    static final String AN = "mp02_funkbuch";
    static final String KOPF = "zeit;anlass;sprache;daten;netz;art_sprache;art_daten;rsrp;rsrq;gsm;ims;volte;wlancall;flug;netzwahl;gespraech_s;ohne_netz_s\n";
    private static final long GROSS = 1 << 20, RUHE_MS = 60000L;
    private static final int SPRUNG_DB = 6, FEHLT = Integer.MAX_VALUE;

    private String dienst = "";        // letzte geschriebene Anmeldung, zum Vergleich
    private ServiceState ss;
    private int rsrp = FEHLT, rsrq = FEHLT, gsm = 99, rsrpGeschrieben = FEHLT;
    private long pegelZeit, rufSeit, wegSeit;
    private boolean ruf;

    static boolean an(Context c) { return Settings.Global.getInt(c.getContentResolver(), AN, 0) == 1; }

    /** Versteckte Getter (Android 8.1): fehlt einer, bleibt der Wert leer statt dass das Protokoll den Helfer stoert. */
    private static int zahl(Object o, String name, int sonst) {
        try { return (Integer) o.getClass().getMethod(name).invoke(o); } catch (Exception e) { return sonst; }
    }
    private static String ja(Object o, String name) {
        try { return (Boolean) o.getClass().getMethod(name).invoke(o) ? "1" : "0"; } catch (Exception e) { return ""; }
    }
    private static String pegel(int v) { return v == FEHLT || v == 0 ? "" : String.valueOf(v); }

    void dienst(Context c, ServiceState s) {
        ss = s;
        boolean da = s.getState() == ServiceState.STATE_IN_SERVICE || zahl(s, "getDataRegState", 1) == ServiceState.STATE_IN_SERVICE;
        long t = SystemClock.elapsedRealtime();
        String neu = s.getState() + "/" + zahl(s, "getDataRegState", -1) + "/" + s.getOperatorNumeric() + "/"
            + zahl(s, "getRilVoiceRadioTechnology", -1) + "/" + zahl(s, "getRilDataRadioTechnology", -1) + "/" + s.getIsManualSelection();
        if (neu.equals(dienst)) return;
        boolean erste = dienst.isEmpty();
        dienst = neu;
        long ohne = !da || wegSeit == 0 ? 0 : (t - wegSeit) / 1000;
        if (!da && wegSeit == 0) wegSeit = t;
        schreibe(c, erste ? "start" : da ? "dienst" : "netz_weg", 0, ohne);
        if (da) wegSeit = 0;
    }

    void pegel(Context c, SignalStrength s) {
        rsrp = zahl(s, "getLteRsrp", FEHLT); rsrq = zahl(s, "getLteRsrq", FEHLT); gsm = s.getGsmSignalStrength();
        long t = SystemClock.elapsedRealtime();
        if (rsrp == FEHLT || t - pegelZeit < RUHE_MS) return;
        if (rsrpGeschrieben != FEHLT && Math.abs(rsrp - rsrpGeschrieben) < SPRUNG_DB) return;
        schreibe(c, "pegel", 0, 0);
    }

    void ruf(Context c, boolean an) {
        if (an == ruf) return;
        ruf = an;
        long t = SystemClock.elapsedRealtime();
        if (an) { rufSeit = t; schreibe(c, "ruf_an", 0, 0); }
        else schreibe(c, "ruf_ab", (t - rufSeit) / 1000, 0);
    }

    private void schreibe(Context c, String anlass, long rufS, long ohneS) {
        if (!an(c)) return;
        try {
            TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            StringBuilder b = new StringBuilder();
            b.append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date())).append(';').append(anlass).append(';');
            if (ss != null) {
                String netz = ss.getOperatorNumeric();
                b.append(ss.getState()).append(';').append(zahl(ss, "getDataRegState", -1)).append(';').append(netz == null ? "" : netz).append(';')
                    .append(zahl(ss, "getRilVoiceRadioTechnology", -1)).append(';').append(zahl(ss, "getRilDataRadioTechnology", -1)).append(';');
            } else b.append(";;;;;");
            b.append(pegel(rsrp)).append(';').append(pegel(rsrq)).append(';').append(gsm == 99 ? "" : String.valueOf(gsm)).append(';')
                .append(ja(tm, "isImsRegistered")).append(';').append(ja(tm, "isVolteAvailable")).append(';').append(ja(tm, "isWifiCallingAvailable")).append(';')
                .append(Settings.Global.getInt(c.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0)).append(';')
                .append(ss == null ? "" : ss.getIsManualSelection() ? "hand" : "auto").append(';')
                .append(rufS).append(';').append(ohneS).append('\n');
            File f = new File(c.getExternalFilesDir(null), "funk.csv");
            if (f.length() > GROSS) f.renameTo(new File(f.getParentFile(), "funk-alt.csv"));
            boolean leer = !f.exists();
            try (FileWriter w = new FileWriter(f, true)) { w.write((leer ? KOPF : "") + b); }
            pegelZeit = SystemClock.elapsedRealtime(); rsrpGeschrieben = rsrp;
        } catch (Exception ignored) { } // Protokoll darf den Helfer nie stoeren
    }
}
