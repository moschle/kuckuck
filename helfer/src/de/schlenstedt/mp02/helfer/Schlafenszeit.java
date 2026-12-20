package de.schlenstedt.mp02.helfer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Schlafenszeit des Weckers: der Wecker ruft hier an (nur Apps mit derselben Signatur, siehe Manifest),
 * weil der Helfer die Rechte fuer Funk, Helligkeit und warmes Licht hat.
 *  SCHLAF_AN  (funk, dimmen): Ruhemodus ohne eigenen Nicht-stoeren-Filter (den setzt der Wecker), Helligkeit Stufe 1, warmes Licht.
 *  SCHLAF_AUS: alles zurueck – aber nur, was die Schlafenszeit selbst eingeschaltet hat.
 */
public class Schlafenszeit extends BroadcastReceiver {
    static SharedPreferences st(Context c) { return c.getSharedPreferences("schlafenszeit", Context.MODE_PRIVATE); }

    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        SharedPreferences s = st(c);
        if ("de.schlenstedt.mp02.helfer.SCHLAF_AN".equals(a)) {
            if (s.getBoolean("aktiv", false)) return;
            SharedPreferences.Editor e = s.edit().putBoolean("aktiv", true);
            if (i.getBooleanExtra("funk", false) && !Ruhe.on(c)) { Ruhe.an(c, false); e.putBoolean("ruhe", true); }
            if (i.getBooleanExtra("dimmen", true)) {
                e.putBoolean("dimmen", true).putInt("hell", Hell.stufe(c))
                    .putBoolean("warm", android.provider.Settings.Secure.getInt(c.getContentResolver(), "night_display_activated", 0) == 1);
                Hell.setze(c, 1);
                Warm.setze(c, true);
            }
            e.apply();
        } else if ("de.schlenstedt.mp02.helfer.SCHLAF_AUS".equals(a)) {
            if (!s.getBoolean("aktiv", false)) return;
            if (s.getBoolean("ruhe", false) && Ruhe.on(c)) Ruhe.aus(c);
            if (s.getBoolean("dimmen", false)) {
                Hell.setze(c, s.getInt("hell", 8));
                Warm.setze(c, s.getBoolean("warm", false));
                Warm.auto(c); // eigene Wahl „Warmes Licht“ gilt wieder
                Hell.auto(c);
            }
            s.edit().clear().apply();
        }
    }
}
