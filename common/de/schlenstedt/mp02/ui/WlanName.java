package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import java.util.List;

/**
 * Name des verbundenen WLANs ohne Standortrecht. Android 8.1 verdeckt ihn in WifiInfo, nennt dort aber die Nummer des
 * gespeicherten Netzes, und die Liste der gespeicherten Netze ist lesbar. Ab Android 10 geht das nicht mehr (dann null).
 */
public final class WlanName {
    private WlanName() { }

    public static WifiManager wifi(Context c) { return (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE); }

    /** null = nicht verbunden oder nicht zu erfahren. */
    public static String jetzt(Context c) {
        try {
            WifiManager wm = wifi(c);
            if (!wm.isWifiEnabled()) return null;
            WifiInfo i = wm.getConnectionInfo();
            if (i == null || i.getSupplicantState() != SupplicantState.COMPLETED) return null;
            String s = glatt(i.getSSID());
            if (s != null) return s;
            List<WifiConfiguration> l = i.getNetworkId() < 0 ? null : wm.getConfiguredNetworks();
            if (l != null) for (WifiConfiguration w : l) if (w.networkId == i.getNetworkId()) return glatt(w.SSID);
        } catch (Exception ignored) { }
        return null;
    }

    /** Verbunden, egal womit. */
    public static boolean verbunden(Context c) {
        try {
            WifiInfo i = wifi(c).getConnectionInfo();
            return i != null && i.getSupplicantState() == SupplicantState.COMPLETED;
        } catch (Exception e) { return false; }
    }

    /** Android setzt Namen in Anfuehrungszeichen; ohne heisst es verdeckt („&lt;unknown ssid&gt;“) oder Hex. */
    static String glatt(String s) {
        if (s == null || s.isEmpty() || s.startsWith("<") || s.equals("0x")) return null;
        return s.length() > 2 && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
    }
}
