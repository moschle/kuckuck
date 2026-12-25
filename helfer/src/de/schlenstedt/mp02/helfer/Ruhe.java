package de.schlenstedt.mp02.helfer;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import de.schlenstedt.mp02.ui.Stille;

/**
 * Ruhemodus („Zen“): Daten, WLAN und Bluetooth aus, Android-Stromsparen an – Anrufe und SMS kommen weiter durch.
 * Wahlweise klingeln nur Favoriten (Stern im Telefonbuch) und wer innerhalb von 15 Minuten zweimal anruft;
 * alle anderen Anrufe kommen still an und stehen danach in der Anrufliste.
 * Beim Ausschalten wird der vorherige Zustand wiederhergestellt.
 * Mobile Daten schalten darf nur eine System-App; als normale App bleibt dieser Teil wirkungslos (wird abgefangen).
 * Sind WLAN-Anrufe eingeschaltet, bleibt das WLAN an: wer nur darueber telefonieren kann, waere sonst nicht erreichbar.
 */
final class Ruhe {
    static SharedPreferences st(Context c) { return c.getSharedPreferences("ruhe", Context.MODE_PRIVATE); }

    /** Das gestaffelte Wiedereinschalten; ein neuer Ruhemodus bricht es ab. */
    private static final android.os.Handler FUNK = new android.os.Handler(android.os.Looper.getMainLooper());
    private static long funkBis;

    static boolean on(Context c) { return st(c).getBoolean("an", false); }

    static void toggle(Context c) {
        if (on(c)) aus(c); else an(c);
    }

    static void an(Context c) { an(c, true); }

    /** filtern = false: Nicht-stoeren nicht anfassen (die Schlafenszeit des Weckers setzt es selbst). */
    static void an(Context c, boolean filtern) {
        WifiManager wifi = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
        boolean data = false;
        try { data = tm.isDataEnabled(); } catch (Exception ignored) { }
        FUNK.removeCallbacksAndMessages(null);
        // Gerade erst ausgeschaltet: der Funk ist noch nicht wieder an, gemerkt bleibt, was vorher galt
        if (android.os.SystemClock.uptimeMillis() < funkBis) st(c).edit().putBoolean("an", true).apply();
        else st(c).edit().putBoolean("an", true)
            .putBoolean("wifi", wifi.isWifiEnabled())
            .putBoolean("bt", bt != null && bt.isEnabled())
            .putBoolean("data", data).apply();
        if (!wlanAnrufe(c)) try { wifi.setWifiEnabled(false); } catch (Exception ignored) { }
        try { if (bt != null) bt.disable(); } catch (Exception ignored) { }
        try { tm.setDataEnabled(false); } catch (Exception ignored) { } // nur als System-App wirksam
        sparen(c, true);
        if (filtern) filter(c, true);
        buzz(c, new long[]{0, 60, 90, 60, 90, 60});
    }

    /**
     * WLAN-Anrufe in Androids Einstellungen eingeschaltet? Der Schalter steht in Settings.Global unter wfc_ims_enabled,
     * bei manchen Firmwares mit der Nummer der SIM-Karte dahinter (so auch am MP02, siehe wlancall_einschalten im Assistenten).
     */
    static boolean wlanAnrufe(Context c) {
        try (android.database.Cursor k = c.getContentResolver().query(Settings.Global.CONTENT_URI, new String[]{"name", "value"}, null, null, null)) {
            while (k != null && k.moveToNext()) {
                String n = k.getString(0);
                if (n != null && n.startsWith("wfc_ims_enabled") && "1".equals(k.getString(1))) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    static void aus(Context c) {
        SharedPreferences s = st(c);
        WifiManager wifi = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
        // Funk nacheinander einschalten statt gleichzeitig: drei Funkteile auf einmal sind eine Stromspitze fuer den alten Akku
        final boolean w = s.getBoolean("wifi", true), b = s.getBoolean("bt", false), d = s.getBoolean("data", true);
        final android.os.Handler h = FUNK;
        h.removeCallbacksAndMessages(null);
        funkBis = android.os.SystemClock.uptimeMillis() + 8500;
        if (d) h.postDelayed(() -> { try { tm.setDataEnabled(true); } catch (Exception ignored) { } }, 0);
        if (w) h.postDelayed(() -> { try { wifi.setWifiEnabled(true); } catch (Exception ignored) { } }, 4000);
        if (b && bt != null) h.postDelayed(() -> { try { bt.enable(); } catch (Exception ignored) { } }, 8000);
        sparen(c, false);
        filter(c, false);
        s.edit().putBoolean("an", false).apply();
        buzz(c, new long[]{0, 250});
    }

    /** Android-Stromsparmodus; braucht die per USB vergebene Berechtigung WRITE_SECURE_SETTINGS. */
    static void sparen(Context c, boolean an) {
        try { Settings.Global.putInt(c.getContentResolver(), "low_power", an ? 1 : 0); } catch (Exception ignored) { }
    }

    /** Nicht-stoeren mit Ausnahmen (Favoriten, Wiederholer); geht am MP02 ueber den Startbildschirm, siehe Stille. */
    static void filter(Context c, boolean an) {
        if (!Stille.darf(c)) return;
        SharedPreferences s = st(c);
        if (an && Einstellungen.get(c, Einstellungen.RUHE_FAV)) {
            if (!s.contains("zen_vorher")) s.edit().putInt("zen_vorher", Stille.jetzt(c)).apply();
            Stille.setze(c, android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        } else if (s.contains("zen_vorher")) {
            Stille.setze(c, s.getInt("zen_vorher", android.app.NotificationManager.INTERRUPTION_FILTER_ALL));
            s.edit().remove("zen_vorher").apply();
        }
    }

    static void buzz(Context c, long[] w) {
        ((Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE)).vibrate(VibrationEffect.createWaveform(w, -1));
    }
}
