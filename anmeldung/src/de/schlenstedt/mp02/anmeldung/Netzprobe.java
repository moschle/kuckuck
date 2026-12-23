package de.schlenstedt.mp02.anmeldung;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.Settings;
import java.net.HttpURLConnection;
import java.net.URL;

/** Fragt wie Android selbst (NetworkMonitor), ob das WLAN ins Internet fuehrt: eine Adresse, die genau 204 antwortet. */
final class Netzprobe {
    static final int KEINE_ANTWORT = 0, OFFEN = 1, ANMELDEN = 2;

    private Netzprobe() { }

    static ConnectivityManager cm(Context c) { return (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE); }

    static Network wlan(Context c) {
        ConnectivityManager cm = cm(c);
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities k = cm.getNetworkCapabilities(n);
            if (k != null && k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !k.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return n;
        }
        return null;
    }

    /** Dieselbe Adresse wie das System; unverschluesselt, denn nur so kann das WLAN auf seine Anmeldeseite umleiten. */
    static String adresse(Context c) {
        String s = null;
        try { s = Settings.Global.getString(c.getContentResolver(), "captive_portal_http_url"); } catch (Exception ignored) { }
        return s != null && s.startsWith("http://") ? s : "http://connectivitycheck.gstatic.com/generate_204";
    }

    /** Nicht auf dem Hauptfaden. */
    static int pruefe(Context c, Network n) {
        HttpURLConnection u = null;
        try {
            u = (HttpURLConnection) n.openConnection(new URL(adresse(c)));
            u.setInstanceFollowRedirects(false);
            u.setConnectTimeout(8000); u.setReadTimeout(8000);
            u.setUseCaches(false);
            return u.getResponseCode() == 204 ? OFFEN : ANMELDEN;
        } catch (Exception e) { return KEINE_ANTWORT; }
        finally { if (u != null) u.disconnect(); }
    }
}
