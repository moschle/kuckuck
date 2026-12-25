package de.schlenstedt.mp02.helfer;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

/**
 * Schonend laden: bei 80 % anhalten und erst kurz vor dem Wecker voll laden. Das Laden selbst steuert ein kleiner
 * Dienst im System (kuckuck-laden.sh); Apps duerfen das nicht. Der Helfer sagt ihm nur, was gewuenscht ist und wann
 * der Akku voll sein soll. Fehlt der Dienst, zeigt der Helfer davon nichts und es bleibt beim Hinweis ab 80 %.
 */
public class Laden extends BroadcastReceiver {
    /** Setzt der Dienst beim Start auf Androids Startzaehler: nach einem Neustart ohne Dienst passt er nicht mehr. */
    static final String DIENST = "mp02_laden_dienst";
    static final String SCHONEND = "mp02_laden", BIS = "mp02_laden_bis", EINMAL = "mp02_laden_einmal";
    /** Wie im Dienst: Sekunden je Prozent und Reserve fuer die Schlussphase. */
    static final long JE_PROZENT = 120, SCHLUSS = 2700;
    /** Naehere Termine sind Timer oder Schlummern: dafuer lohnt kein Volladen. */
    static final long NAH = 1800;

    static long glob(Context c, String k) { return Settings.Global.getLong(c.getContentResolver(), k, 0); }

    static void setze(Context c, String k, long v) { if (glob(c, k) != v) Settings.Global.putLong(c.getContentResolver(), k, v); }

    static boolean da(Context c) {
        long n = glob(c, Settings.Global.BOOT_COUNT);
        return n > 0 && glob(c, DIENST) == n;
    }

    static boolean schonend(Context c) { return da(c) && glob(c, SCHONEND) == 1; }

    static Intent akku(Context c) { return c.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); }

    static boolean amKabel(Context c) { Intent i = akku(c); return i != null && i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0; }

    /** Bis wann der Akku voll sein soll. naechster und bisher in Sekunden seit 1970, 0 = nichts gestellt. */
    static long bis(long naechster, long bisher, long jetzt) {
        if (naechster == 0) return 0;
        if (naechster - jetzt >= NAH) return naechster;
        return bisher > jetzt ? bisher : 0;
    }

    /** Naechsten Wecker eintragen und den Dienst rechtzeitig wecken lassen. Aufruf bei jeder Aenderung von Akku, Wecker oder Wahl. */
    static void plan(Context c) {
        try {
            if (!da(c)) return;
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = PendingIntent.getBroadcast(c, 8, new Intent(c, Laden.class).setAction("laden"), PendingIntent.FLAG_UPDATE_CURRENT);
            long jetzt = System.currentTimeMillis() / 1000;
            de.schlenstedt.mp02.ui.Weckzeit w = de.schlenstedt.mp02.ui.Weckzeit.lesen(c);
            long alt = glob(c, BIS);
            // solange ein Timer als Naechstes klingelt, nennt Android einen Wecker aus Punkts Uhr nicht: den bekannten behalten
            long bis = w.timer > 0 && w.wecker == 0 && alt > jetzt ? alt : bis(w.wecker / 1000, alt, jetzt);
            if (glob(c, BIS) != bis) { setze(c, BIS, bis); Log.i("kuckuckLaden", "Wecker"); } // Wecker gestellt oder geloescht: Dienst sieht gleich nach
            Intent a = akku(c);
            int stand = a == null ? 0 : a.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, a.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            long ab = bis - (100 - stand) * JE_PROZENT - SCHLUSS;
            if (schonend(c) && amKabel(c) && ab > jetzt) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ab * 1000 + 1000, pi);
            else am.cancel(pi);
        } catch (Exception ignored) { } // Berechtigung fehlt: laedt wie ab Werk
    }

    /** Der Dienst liest das Protokoll mit; diese Zeile weckt ihn. Kurz wach bleiben, damit er zum Zug kommt. */
    static void melde(Context c) {
        try { ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "helfer:laden").acquire(10000); } catch (Exception ignored) { }
        Log.i("kuckuckLaden", "pruefen");
    }

    static void waehle(Context c, String k, long v) { setze(c, k, v); plan(c); melde(c); }

    @Override public void onReceive(Context c, Intent i) { plan(c); melde(c); }
}
