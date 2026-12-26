package de.schlenstedt.mp02.fokus;

import android.content.Context;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Atmen wie auf der Apple Watch: beim Einatmen ein feines Klopfen, beim Ausatmen Ruhe.
 * Es laeuft eine feste Zeit und nur, solange der Kreis zu sehen ist. Das Muster wiederholt der Vibrationsmotor-Dienst selbst
 * und haelt das Telefon dabei wach: Deshalb muss jedes Ende ueber stop() gehen.
 */
final class Atem {
    static final int MAX = 30;    // Minuten: 1 bis 5 einzeln, dann in Fuenferschritten
    static final float IN = 0.4f; // Anteil Einatmen am Atemzug

    static long cycle(int perMin) { return 60000L / perMin; }

    /** Atmet min Minuten lang. Das Ende stellt der Systemwecker (Ende); verlaesst man die Ansicht, endet es sofort (MainActivity.onPause). */
    static void start(Context c, int perMin, int min) {
        long jetzt = System.currentTimeMillis(), end = jetzt + min * 60000L;
        Ende.st(c).edit().clear().putInt("kind", 2).putInt("rate", perMin).putLong("since", jetzt).putLong("end", end)
            .putBoolean("on", true).putString("label", "Atmen").apply();
        ((android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).setExactAndAllowWhileIdle(
            android.app.AlarmManager.RTC_WAKEUP, end, Ende.pi(c));
        klopfen(c);
    }

    /**
     * Neues Tempo mitten im Atmen; das Ende bleibt. Der Beginn rueckt so, dass man an derselben Stelle des Atemzugs
     * bleibt: Der Kreis springt nicht, er wird nur schneller oder langsamer, und das Klopfen rechnet aus demselben Wert.
     */
    static void tempo(Context c, int perMin) {
        android.content.SharedPreferences s = Ende.st(c);
        long jetzt = System.currentTimeMillis(), alt = cycle(s.getInt("rate", 6)), neu = cycle(perMin);
        long t = Math.floorMod(jetzt - s.getLong("since", 0), alt);
        s.edit().putInt("rate", perMin).putLong("since", jetzt - t * neu / alt).apply();
        klopfen(c);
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

    static void stop(Context c) { motor(c).cancel(); }
}
