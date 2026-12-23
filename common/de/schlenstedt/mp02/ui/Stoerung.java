package de.schlenstedt.mp02.ui;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * Meldet, was sonst still ausfiele: ein Abgleich im Hintergrund, der dauerhaft scheitert (Passwort abgelehnt).
 * Eine Meldung je App, ohne Ton; sie verschwindet beim naechsten Erfolg. Voruebergehendes (kein Netz) gehoert nicht hierher.
 */
public final class Stoerung {
    private Stoerung() { }
    private static final String KANAL = "stoerung";
    private static final int NR = 0x570e;

    public static void melden(Context c, String text, Class<?> ziel) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            String name = String.valueOf(c.getApplicationInfo().loadLabel(c.getPackageManager()));
            if (nm.getNotificationChannel(KANAL) == null)
                nm.createNotificationChannel(new NotificationChannel(KANAL, name, NotificationManager.IMPORTANCE_LOW));
            nm.notify(NR, new Notification.Builder(c, KANAL)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(name)
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, ziel).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), 0))
                .build());
        } catch (Exception ignored) { }
    }

    public static void weg(Context c) {
        try { ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(NR); } catch (Exception ignored) { }
    }
}
