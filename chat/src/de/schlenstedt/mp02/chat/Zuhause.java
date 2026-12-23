package de.schlenstedt.mp02.chat;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.SystemClock;
import android.provider.Settings;
import de.schlenstedt.mp02.ui.WlanName;
import org.json.JSONObject;

/**
 * Meldet dem eigenen Server, ob das Telefon zu Hause ist (POST /v1/zuhause); der gibt es an Home Assistant weiter.
 * Zu Hause heisst: mit dem WLAN verbunden, dessen Name in Settings.Global mp02_zuhause steht (leer = aus, Vorgabe).
 * Uebertragen wird nur ja oder nein, kein Ort und kein Netzname.
 *
 * Kein Abfragen: Android sagt der ohnehin laufenden Leitung Bescheid, wenn ein WLAN kommt oder geht. Der
 * 15-Minuten-Auftrag (Melder) sieht zusaetzlich nach, falls das verpasst wurde oder die Leitung aus ist.
 * Weg gilt erst nach drei Minuten ohne das WLAN. Ist WLAN ausgeschaltet (Schlafenszeit, Ruhemodus, Flugmodus),
 * laesst sich nichts sagen, dann bleibt es bei der letzten Meldung.
 */
public final class Zuhause extends JobService {
    static final String SCHALTER = "mp02_zuhause";
    static final String FAELLIG = "de.schlenstedt.mp02.chat.WEG";
    static final int DA = 74, WEG = 75;
    static final long WEG_NACH = 3 * 60_000L, AUFFRISCHEN = 6 * 3600_000L;

    static String netz(Context c) {
        String s = Settings.Global.getString(c.getContentResolver(), SCHALTER);
        return s == null || s.isEmpty() ? null : s;
    }

    /** TRUE/FALSE, oder null: nicht zu sagen. */
    static Boolean jetzt(Context c) {
        String zuhause = netz(c);
        if (zuhause == null || !WlanName.wifi(c).isWifiEnabled()) return null;
        String n = WlanName.jetzt(c);
        if (n == null && WlanName.verbunden(c)) return null;   // Name verdeckt (neueres Android): lieber nichts als falsch
        return zuhause.equals(n);
    }

    static SharedPreferences p(Context c) { return c.getSharedPreferences("zuhause", MODE_PRIVATE); }

    static boolean gemeldet(Context c, boolean da, String url) {
        SharedPreferences p = p(c);
        long alt = System.currentTimeMillis() - p.getLong("zeit", 0);
        return p.contains("da") && p.getBoolean("da", false) == da && url.equals(p.getString("url", "")) && alt >= 0 && alt < AUFFRISCHEN;
    }

    /** Nachsehen und, wenn sich etwas geaendert hat, das Melden anstossen. Mehrfach aufrufen schadet nicht. */
    static void pruefen(Context c) { pruefen(c, false, false); }

    /**
     * verloren: ein WLAN ging gerade weg. WifiInfo nennt es dann oft noch als verbunden, darum nicht fragen; der Wecker sieht nach.
     * faellig: der Wecker nach WEG_NACH ist abgelaufen. Ein Wecker statt JobInfo.setMinimumLatency, denn der Auftrag
     * wuerde im Schlaf des Telefons (Doze) beliebig spaet kommen.
     */
    static void pruefen(Context c, boolean verloren, boolean faellig) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            if (faellig) wecker(c, false);
            if (netz(c) == null) { js.cancel(DA); js.cancel(WEG); wecker(c, false); p(c).edit().clear().apply(); return; }
            Gw gw = Gw.laden(c);
            Boolean da = verloren && WlanName.wifi(c).isWifiEnabled() ? Boolean.FALSE : jetzt(c);
            if (gw == null || da == null) return;
            js.cancel(da ? WEG : DA);
            if (da) wecker(c, false);
            if (gemeldet(c, da, gw.url)) return;
            if (!da && !faellig) { if (js.getPendingJob(WEG) == null) wecker(c, true); return; }
            int nr = da ? DA : WEG;
            if (js.getPendingJob(nr) != null) return;
            js.schedule(new JobInfo.Builder(nr, new ComponentName(c, Zuhause.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                .setBackoffCriteria(30_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
        } catch (Exception e) { android.util.Log.w("Zuhause", e); }
    }

    /** Wecker fuer „weg“ stellen (laeuft er schon, bleibt seine Zeit) oder abstellen. */
    private static void wecker(Context c, boolean an) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        Intent i = new Intent(c, Wach.class).setAction(FAELLIG);
        PendingIntent pi = PendingIntent.getBroadcast(c, 2, i, PendingIntent.FLAG_NO_CREATE);
        if (an && pi == null) am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + WEG_NACH, PendingIntent.getBroadcast(c, 2, i, 0));
        else if (!an && pi != null) { am.cancel(pi); pi.cancel(); }
    }

    @Override public boolean onStartJob(final JobParameters p) {
        new Thread(() -> {
            boolean nochmal = false;
            try { melden(this, p.getJobId() == DA); }
            catch (Gw.Fehler e) { nochmal = e.code >= 500; }   // sonst: falscher Schluessel oder aelterer Server, der Melder fragt wieder
            catch (Exception e) { nochmal = true; }
            jobFinished(p, nochmal);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }

    static synchronized void melden(Context c, boolean soll) throws Exception {
        Boolean da = jetzt(c);
        Gw gw = Gw.laden(c);
        if (gw == null || da == null || da != soll || gemeldet(c, da, gw.url)) return;   // inzwischen anders: dafuer gibt es einen eigenen Auftrag
        gw.json("/v1/zuhause", new JSONObject().put("zuhause", da.booleanValue()));
        p(c).edit().putBoolean("da", da).putString("url", gw.url).putLong("zeit", System.currentTimeMillis()).apply();
    }

    /** Solange die Leitung laeuft: Bescheid bekommen, wenn ein WLAN kommt oder geht. */
    static ConnectivityManager.NetworkCallback horchen(final Context c) {
        ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) { pruefen(c); }
            @Override public void onLost(Network n) { pruefen(c, true, false); }
        };
        try {
            c.getSystemService(ConnectivityManager.class).registerNetworkCallback(
                new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), cb);
            return cb;
        } catch (Exception e) { return null; }
    }

    static void weghoeren(Context c, ConnectivityManager.NetworkCallback cb) {
        if (cb != null) try { c.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(cb); } catch (Exception ignored) { }
    }

    /** Vom Schalter in den Einstellungen (Helfer) und vom Wecker fuer „weg“. */
    public static final class Wach extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { pruefen(c, false, FAELLIG.equals(i.getAction())); }
    }
}
