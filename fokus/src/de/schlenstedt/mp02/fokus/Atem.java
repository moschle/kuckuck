package de.schlenstedt.mp02.fokus;

import android.content.Context;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Atmen wie auf der Apple Watch: beim Einatmen ein feines Klopfen, beim Ausatmen Ruhe.
 * Das Muster laeuft als Endlosschleife im Vibrationsmotor-Dienst; die App selbst rechnet nichts.
 */
final class Atem {
    static final float IN = 0.4f; // Anteil Einatmen am Atemzug

    static long cycle(int perMin) { return 60000L / perMin; }

    static void start(Context c, int perMin) {
        Ende.st(c).edit().clear().putInt("kind", 2).putInt("rate", perMin).putLong("since", System.currentTimeMillis())
            .putBoolean("on", true).putString("label", "Atmen").apply();
        // Sicherung: vergessenes Atmen endet nach 4 h (praktisch ohne Grenze) (der Vibrationsdienst haelt sonst endlos einen Wachhalter)
        ((android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).setExactAndAllowWhileIdle(
            android.app.AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 240 * 60000L, Ende.pi(c));
        klopfen(c);
        c.startForegroundService(new android.content.Intent(c, Atmung.class));
    }

    static boolean laeuft(Context c) {
        android.content.SharedPreferences s = Ende.st(c);
        return s.getInt("kind", 0) == 2 && s.getBoolean("on", false);
    }

    /** Klopft ab der jetzigen Stelle im Atemzug, wie der Kreis sie zeigt; danach wiederholt sich ein ganzer Atemzug. */
    static void klopfen(Context c) {
        android.content.SharedPreferences s = Ende.st(c);
        long all = cycle(s.getInt("rate", 6)), in = (long) (all * IN);
        long t = Math.floorMod(System.currentTimeMillis() - s.getLong("since", 0), all);
        int taps = (int) Math.max(1, in / 110), rest = t >= in ? 0 : (int) Math.min(taps, (in - t) / 110);
        long[] w = new long[(rest + taps) * 2 + 1];
        long bis = rest * 110L;                                  // Rest dieses Atemzugs
        w[0] = 0;
        for (int i = 0; i < rest; i++) { w[1 + i * 2] = 14; w[2 + i * 2] = 96; }
        w[rest * 2] += Math.max(0, all - t - bis);               // Ausatmen, dann beginnt der ganze Atemzug
        int ab = rest * 2 + 1;
        for (int i = 0; i < taps; i++) { w[ab + i * 2] = 14; w[ab + 1 + i * 2] = 96; }
        w[ab + taps * 2 - 1] += all - taps * 110L;
        motor(c).vibrate(VibrationEffect.createWaveform(w, ab));
    }

    /** Immer derselbe Zugang: Android laesst eine Vibration nur von dem abbrechen, der sie gestartet hat. */
    private static Vibrator motor(Context c) { return (Vibrator) c.getApplicationContext().getSystemService(Context.VIBRATOR_SERVICE); }

    static void stop(Context c) {
        motor(c).cancel();
        if (Atmung.dienst != null) Atmung.dienst.stopSelf();   // noch nicht da: er beendet sich in onStartCommand selbst
    }
}
