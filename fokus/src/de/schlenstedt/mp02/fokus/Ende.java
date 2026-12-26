package de.schlenstedt.mp02.fokus;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Zeitablauf ueber den Systemwecker: waehrend der Wartezeit laeuft nichts, das Telefon schlaeft.
 * Am Ende ein Punkt-Ton (bei Vibrieren-Modus nur Vibration), bei Pomodoro startet die naechste Phase –
 * nach vier Arbeitsphasen und der langen Pause ist Schluss (laeuft nicht endlos weiter).
 */
public class Ende extends BroadcastReceiver {
    // Arten: 0 = Meditation, 1 = Pomodoro, 2 = Atmen (ohne Ton)
    static final String[] TONE = {"/system/media/audio/notifications/Pust.mp3", "/system/media/audio/notifications/Obs.mp3"};

    static SharedPreferences st(Context c) { return c.getSharedPreferences("lauf", Context.MODE_PRIVATE); }

    static PendingIntent pi(Context c) {
        return PendingIntent.getBroadcast(c, 1, new Intent(c, Ende.class), PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Startet eine Phase von ms Laenge. */
    static void start(Context c, int kind, int phase, long ms, String label) {
        long end = System.currentTimeMillis() + ms;
        st(c).edit().putInt("kind", kind).putInt("phase", phase).putLong("end", end).putLong("left", 0)
            .putLong("total", ms).putString("label", label).putBoolean("on", true).apply();
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi(c));
    }

    static void pause(Context c) {
        SharedPreferences s = st(c);
        if (!s.getBoolean("on", false)) return;
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c));
        s.edit().putLong("left", Math.max(0, s.getLong("end", 0) - System.currentTimeMillis())).putBoolean("on", false).apply();
    }

    static void resume(Context c) {
        SharedPreferences s = st(c);
        long left = s.getLong("left", 0);
        if (left <= 0) return;
        long end = System.currentTimeMillis() + left;
        s.edit().putLong("end", end).putLong("left", 0).putBoolean("on", true).apply();
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi(c));
    }

    static void stop(Context c) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c));
        st(c).edit().clear().apply();
    }

    @Override public void onReceive(Context c, Intent i) {
        SharedPreferences s = st(c);
        int kind = s.getInt("kind", 0), phase = s.getInt("phase", 0);
        if (kind == 2) { // Atmen: Zeit um – Klopfen aus, zum Schluss einmal vibrieren (kein Ton)
            Atem.stop(c);
            s.edit().putInt("kind", 0).putBoolean("on", false).putLong("left", 0).putString("label", c.getString(R.string.finished)).apply();
            c.sendBroadcast(new Intent("de.schlenstedt.mp02.fokus.TICK").setPackage(c.getPackageName()));
            signal(c, kind);
            return;
        }
        signal(c, kind);
        if (kind == 1 && phase < 7) {
            // Pomodoro: Arbeit (gerade Phasen) 25 min, Pause 5 min, nach der vierten Arbeit 15 min
            int next = phase + 1;
            boolean work = next % 2 == 0;
            long ms = work ? 25 * 60000L : (next % 8 == 7 ? 15 * 60000L : 5 * 60000L);
            start(c, 1, next, ms, work ? c.getString(R.string.work_n, next / 2 + 1) : c.getString(R.string.pause));
        } else {
            s.edit().putBoolean("on", false).putLong("left", 0).putString("label", c.getString(R.string.finished)).apply();
        }
        c.sendBroadcast(new Intent("de.schlenstedt.mp02.fokus.TICK").setPackage(c.getPackageName()));
    }

    static void signal(Context c, int kind) {
        Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        v.vibrate(VibrationEffect.createWaveform(new long[]{0, 300, 200, 300}, -1));
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
        if (kind < 0 || kind >= TONE.length) return;
        MediaPlayer mp = null;
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
            if (new java.io.File(TONE[kind]).exists()) mp.setDataSource(TONE[kind]);   // Punkts Ton (MP02)
            else mp.setDataSource(c, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION));   // andere Telefone
            mp.setWakeMode(c, PowerManager.PARTIAL_WAKE_LOCK);
            mp.setOnCompletionListener(MediaPlayer::release);
            mp.prepare();
            mp.start();
        } catch (Exception ignored) { if (mp != null) mp.release(); }
    }
}
