package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

/**
 * Warmes Licht ueber Androids eingebautes Nachtlicht. Laut Systemkonfiguration des MP02 ist es vorhanden und wird
 * vom Anzeigechip selbst gerechnet (kein Mehrverbrauch); Punkt zeigt es nur nirgends an.
 * Modi: 0 aus, 1 immer, 2 abends und nachts (dieselben Zeiten wie die Helligkeit nach Tageszeit, siehe Hell.zeit).
 * Waerme in zehn Stufen ueber Androids Spanne 4082–2596 K; Stufe 10 ist die waermste.
 */
final class Warm {
    static final String MODUS = "warm_modus", STUFE = "warm_stufe";
    static final int MAX = 10, K_KALT = 4082, K_WARM = 2596;

    /** Ohne eigene Wahl gilt, was im System steht (z. B. per USB eingeschaltet), damit die Anzeige stimmt. */
    static int modus(Context c) {
        SharedPreferences p = Einstellungen.p(c);
        if (p.contains(MODUS)) return p.getInt(MODUS, 0);
        return Settings.Secure.getInt(c.getContentResolver(), "night_display_activated", 0) == 1 ? 1 : 0;
    }

    /** Stufe 1–10. Fruehere Fassungen hatten drei Stufen (leicht, mittel, stark): die werden einmal umgerechnet. */
    static int stufe(Context c) {
        SharedPreferences p = Einstellungen.p(c);
        if (!p.contains(STUFE) && p.contains("warm_staerke")) {
            int alt = Math.max(0, Math.min(2, p.getInt("warm_staerke", 1)));
            p.edit().putInt(STUFE, new int[]{1, 5, 10}[alt]).remove("warm_staerke").apply();
        }
        return Math.max(1, Math.min(MAX, p.getInt(STUFE, 5)));
    }

    static void stufe(Context c, int s) { Einstellungen.p(c).edit().putInt(STUFE, Math.max(1, Math.min(MAX, s))).apply(); }

    static int kelvin(int s) { return Math.round(K_KALT - (s - 1) * (K_KALT - K_WARM) / (float) (MAX - 1)); }

    static void setze(Context c, boolean an) { schreibe(c, an, stufe(c)); }

    /** Waerme sofort zeigen (beim Einstellen), egal welcher Modus gilt; danach stellt auto() alles zurecht. */
    static void vorschau(Context c, int s) { schreibe(c, true, s); }

    private static void schreibe(Context c, boolean an, int s) {
        // nur schreiben, was sich aendert (jedes Schreiben weckt die Einstellungs-Datenbank und die Farbberechnung)
        try {
            putWenn(c, "night_display_auto_mode", 0);
            putWenn(c, "night_display_color_temperature", kelvin(s));
            putWenn(c, "night_display_activated", an ? 1 : 0);
        } catch (Exception ignored) { }
    }

    private static void putWenn(Context c, String k, int v) {
        if (Settings.Secure.getInt(c.getContentResolver(), k, -1) != v) Settings.Secure.putInt(c.getContentResolver(), k, v);
    }

    /** Beim Einschalten des Bildschirms und nach jeder Aenderung in den Einstellungen. */
    static void auto(Context c) {
        int m = modus(c);
        if (m == 0) setze(c, false);
        else if (m == 1) setze(c, true);
        else setze(c, !Hell.istTag(c));
    }
}
