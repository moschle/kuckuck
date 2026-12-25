package de.schlenstedt.mp02.fokus;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Haelt das Atmen ueber das Ausschalten des Bildschirms hinweg am Laufen: Android bricht dabei jede Vibration einer App ab.
 * Kurz danach klopft es hier im selben Atemzug weiter. Der Dienst rechnet sonst nichts und laeuft nur, solange geatmet wird.
 */
public class Atmung extends Service {
    static Atmung dienst;
    private final Handler h = new Handler();
    private PowerManager.WakeLock wach;
    private final BroadcastReceiver aus = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            wach.acquire(3000);   // bis die Vibration ihren eigenen Wachhalter hat
            h.removeCallbacksAndMessages(null);
            h.postDelayed(() -> { if (Atem.laeuft(Atmung.this)) Atem.klopfen(Atmung.this); else stopSelf(); }, 700);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        dienst = this;
        wach = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fokus:atmen");
        wach.setReferenceCounted(false);
        registerReceiver(aus, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(
            new NotificationChannel("atmen", getString(R.string.breathe), NotificationManager.IMPORTANCE_LOW));
        startForeground(4, new Notification.Builder(this, "atmen").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(getString(R.string.breathe)).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 4, new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT)).build());
        if (!Atem.laeuft(this)) { stopForeground(true); stopSelf(); }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        dienst = null;
        h.removeCallbacksAndMessages(null);
        unregisterReceiver(aus);
        if (wach.isHeld()) wach.release();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
