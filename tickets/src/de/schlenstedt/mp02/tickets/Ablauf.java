package de.schlenstedt.mp02.tickets;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Erinnert einmal vor und einmal nach dem Ablauf von BahnCard (14 Tage vorher) und Deutschlandticket (3 Tage vorher).
 * Liegt die naechste Karte gleichen Namens schon da, bleibt es still. Nur zwischen 9 und 20 Uhr, ohne eigenen Wecker.
 */
final class Ablauf {
    private Ablauf() { }
    private static final int JOB = 2;
    private static final String CH = "ablauf";
    private static final long TAG = 24 * 3600000L;

    static void planen(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js.getPendingJob(JOB) != null) return;
        js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Dienst.class)).setPeriodic(6 * 3600000L).setPersisted(true).build());
    }

    /** 0 = nichts, 1 = laeuft bald ab, 2 = abgelaufen (hoechstens 30 Tage her). */
    static int stufe(boolean bahnCard, long bis, long jetzt) {
        if (jetzt >= bis) return jetzt < bis + 30 * TAG ? 2 : 0;
        return bis - jetzt <= (bahnCard ? 14 : 3) * TAG ? 1 : 0;
    }

    static void pruefen(Context c, long jetzt) {
        if (jetzt < 1_700_000_000_000L) return; // Uhr noch nicht gestellt
        int h = java.time.LocalTime.now().getHour();
        if (h < 9 || h >= 20) return;
        List<Pass> karten = new ArrayList<>();
        File[] fs = PdfImport.dir(c).listFiles();
        if (fs != null) for (File f : fs) { Pass p = Pass.read(f); if (p != null && p.karte()) karten.add(p); }
        android.content.SharedPreferences sp = c.getSharedPreferences("ablauf", Context.MODE_PRIVATE);
        Set<String> alt = sp.getStringSet("erinnert", new HashSet<String>()), neu = new HashSet<>();
        for (Pass p : karten) {
            boolean ersetzt = false;
            for (Pass q : karten) if (q.expires > p.expires && q.bahnCard() == p.bahnCard()) ersetzt = true;
            int s = stufe(p.bahnCard(), p.expires, jetzt);
            for (int i = 1; i <= 2; i++) if (alt.contains(p.title + "|" + p.expires + "|" + i)) neu.add(p.title + "|" + p.expires + "|" + i);
            if (ersetzt || s == 0 || !neu.add(p.title + "|" + p.expires + "|" + s)) continue;
            melden(c, p, s);
        }
        sp.edit().putStringSet("erinnert", neu).commit();
    }

    private static void melden(Context c, Pass p, int s) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(new NotificationChannel(CH, c.getString(R.string.channel_expiry), NotificationManager.IMPORTANCE_DEFAULT));
        String tag = new SimpleDateFormat(c.getString(R.string.date_pattern), Locale.getDefault()).format(new Date(p.expires));
        nm.notify(p.title.hashCode(), new Notification.Builder(c, CH)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(p.title)
            .setContentText(c.getString(s == 1 ? R.string.expires_on : R.string.expired_on, tag))
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), 0))
            .build());
    }

    public static class Dienst extends JobService {
        @Override public boolean onStartJob(final JobParameters p) {
            new Thread(() -> { pruefen(this, System.currentTimeMillis()); jobFinished(p, false); }).start();
            return true;
        }
        @Override public boolean onStopJob(JobParameters p) { return true; }
    }
}
