package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import java.util.Calendar;

/**
 * Helligkeit in zehn Stufen und „Helligkeit nach Tageszeit“. Das MP02 hat keinen Lichtsensor; Tag und Nacht kommen
 * entweder aus dem Sonnenstand (ohne Netz, ohne Ortung, fuer Leipzig gerechnet) oder aus zwei festen Uhrzeiten
 * („Hell ab“, „Dunkel ab“). Beim Einschalten des Bildschirms gilt: tags die gewaehlte Stufe, nachts Stufe 1, nach der
 * Sonne in der Daemmerung hoechstens DAEMMERUNG. Das warme Licht „abends und nachts“ folgt denselben Zeiten.
 * Kostet nur eine Rechnung beim Einschalten des Bildschirms.
 */
final class Hell {
    /** Bildschirmwerte 0–255 der Stufen 1–10; Stufe 1 ist dunkler als Punkt erlaubt (braucht das Framework-Overlay). */
    static final int[] STUFE = {1, 4, 9, 17, 28, 45, 70, 110, 170, 255};
    static final int DAEMMERUNG = 6;
    static final double LAT = 51.34, LON = 12.37;

    // Tag und Nacht: 0 = nach der Sonne, 1 = feste Zeiten (Minuten nach Mitternacht)
    static final String MODUS = "tag_modus", TAG_AB = "tag_ab", NACHT_AB = "nacht_ab";
    static int modus(Context c) { return Einstellungen.p(c).getInt(MODUS, 0); }
    static int tagAb(Context c) { return Einstellungen.p(c).getInt(TAG_AB, 7 * 60); }
    static int nachtAb(Context c) { return Einstellungen.p(c).getInt(NACHT_AB, 21 * 60); }

    static int stufe(Context c) {
        return naechste(Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 110));
    }

    /** Stufe (1–10), deren Wert v am naechsten liegt. */
    static int naechste(int v) {
        int best = 0;
        for (int i = 0; i < STUFE.length; i++) if (Math.abs(STUFE[i] - v) < Math.abs(STUFE[best] - v)) best = i;
        return best + 1;
    }

    static void setze(Context c, int s) {
        s = Math.max(1, Math.min(STUFE.length, s));
        try {
            Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, STUFE[s - 1]);
        } catch (Exception ignored) { }
    }

    /** Tagesstufe fuer „nach Tageszeit“. Fruehere Fassungen hatten fuenf Stufen: die werden einmal umgerechnet. */
    static int tagStufe(Context c) {
        SharedPreferences p = Einstellungen.p(c);
        if (!p.contains("hell_tag10") && p.contains("hell_tag")) {
            int[] alt = {1, 12, 40, 110, 255};
            int a = Math.max(1, Math.min(alt.length, p.getInt("hell_tag", 4)));
            p.edit().putInt("hell_tag10", naechste(alt[a - 1])).remove("hell_tag").apply();
        }
        return p.getInt("hell_tag10", 8);
    }

    static void tagStufe(Context c, int s) { Einstellungen.p(c).edit().putInt("hell_tag10", s).apply(); }

    /** Beim Einschalten des Bildschirms: Stufe nach Tageszeit, falls eingeschaltet. */
    static void auto(Context c) {
        if (!Einstellungen.get(c, Einstellungen.HELL_AUTO)) return;
        int tag = tagStufe(c), s;
        int zeit = zeit(c);
        if (zeit == TAG) s = tag;
        else if (zeit == DAEMMER) s = Math.min(tag, DAEMMERUNG);
        else s = 1;
        if (s != stufe(c)) setze(c, s);
    }

    static final int TAG = 0, DAEMMER = 1, NACHT = 2;

    /** Tag, Daemmerung oder Nacht, jetzt. Feste Zeiten kennen keine Daemmerung. */
    static int zeit(Context c) {
        Calendar n = Calendar.getInstance();
        int min = n.get(Calendar.HOUR_OF_DAY) * 60 + n.get(Calendar.MINUTE);
        if (modus(c) == 1) {
            int a = tagAb(c), b = nachtAb(c);
            if (a == b) return TAG;   // beide Zeiten gleich: es wird nie Nacht
            boolean tag = a <= b ? min >= a && min < b : min >= a || min < b;   // auch ueber Mitternacht
            return tag ? TAG : NACHT;
        }
        double[] sun = sonne(n);
        double h = min / 60.0;
        if (Double.isNaN(sun[0])) return TAG;                                // Polartag/-nacht: nichts verstellen
        if (h >= sun[0] + 0.5 && h <= sun[1] - 0.5) return TAG;
        if (h >= sun[0] - 0.5 && h <= sun[1] + 0.5) return DAEMMER;
        return NACHT;
    }

    /** Ist gerade heller Tag? (Dann gilt eine Handeinstellung als Tagesstufe.) */
    static boolean istTag(Context c) { return zeit(c) == TAG; }

    /** Uhrzeit fuer Minuten nach Mitternacht, im Format des Telefons (24 Stunden oder AM/PM). */
    static String uhr(Context c, int min) {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, min / 60); k.set(Calendar.MINUTE, min % 60);
        return new java.text.SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a", java.util.Locale.getDefault()).format(k.getTime());
    }

    /** Sonnenauf- und -untergang in lokalen Stunden (NOAA-Naeherung, auf wenige Minuten genau). */
    static double[] sonne(Calendar d) {
        int n = d.get(Calendar.DAY_OF_YEAR);
        double g = 2 * Math.PI / 365 * (n - 1);
        double eq = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g) - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g));
        double decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g)
                + 0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g);
        double lat = Math.toRadians(LAT);
        double cosH = Math.cos(Math.toRadians(90.833)) / (Math.cos(lat) * Math.cos(decl)) - Math.tan(lat) * Math.tan(decl);
        if (cosH > 1 || cosH < -1) return new double[]{Double.NaN, Double.NaN};
        double ha = Math.toDegrees(Math.acos(cosH));
        double tz = (d.get(Calendar.ZONE_OFFSET) + d.get(Calendar.DST_OFFSET)) / 60000.0; // Minuten
        double rise = (720 - 4 * (LON + ha) - eq + tz) / 60.0;
        double set = (720 - 4 * (LON - ha) - eq + tz) / 60.0;
        return new double[]{rise, set};
    }
}
