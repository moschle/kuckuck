package de.schlenstedt.mp02.start;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.SystemClock;

/**
 * WLAN mit Anmeldeseite (Bahn, Bibliothek, Hotel). Android erkennt es selbst und meldet es hier; kein Abfragen, kein Dienst.
 * Das MP02 zeigt Androids eigene Benachrichtigung nicht, und die Anmelde-App dahinter hat Punkt weggelassen. Darum steht es
 * auf dem Ruhebildschirm, im Statusmenue und in den Benachrichtigungen; angemeldet wird in der App „WLAN-Anmeldung“.
 */
final class Anmeldung {
    static final String APP = "de.schlenstedt.mp02.anmeldung";
    /** Laeuft die Anmeldung ab (Bahn, Hotel), merkt Android 8 es nicht von selbst: beim Einschalten nachpruefen lassen, hoechstens so oft. */
    private static final long NACHPRUEFEN = 3 * 60000L;

    private final ConnectivityManager cm;
    private final Runnable neu, zuerst;
    private Network wartet, letztes, gesagt;
    private long geprueft;

    private final ConnectivityManager.NetworkCallback horcher = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) {
            wartet = letztes = n;
            geprueft = SystemClock.elapsedRealtime();
            neu.run();
            if (!n.equals(gesagt)) { gesagt = n; zuerst.run(); }
        }
        /** Angemeldet oder WLAN weg. */
        @Override public void onLost(Network n) { if (n.equals(wartet)) { wartet = null; neu.run(); } }
    };

    /** neu: Anzeige auffrischen; zuerst: einmal je Verbindung, wenn die Anmeldung noetig wird. Beide laufen auf dem Hauptfaden. */
    Anmeldung(Context c, Handler h, Runnable neu, Runnable zuerst) {
        this.neu = neu; this.zuerst = zuerst;
        cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        try {
            cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL).build(), horcher, h);
        } catch (Exception ignored) { }
    }

    boolean noetig() { return wartet != null; }

    void eingeschaltet() {
        long t = SystemClock.elapsedRealtime();
        if (letztes == null || wartet != null || t - geprueft < NACHPRUEFEN) return;
        geprueft = t;
        try { cm.reportNetworkConnectivity(letztes, false); } catch (Exception ignored) { }
    }

    void aus() { try { cm.unregisterNetworkCallback(horcher); } catch (Exception ignored) { } }
}
