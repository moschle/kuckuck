package de.schlenstedt.mp02.chat;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Offene Leitung: fragt die Gateway „gib Bescheid, sobald es Neues gibt“ und wartet. Die Gateway antwortet sofort bei
 * einer neuen Nachricht, sonst nach ihrer Hoechstzeit (bis 10 min). Dazwischen schlaeft das Telefon: kein Wecker,
 * kein Wachhalten; erst das ankommende Paket weckt es. Faellt die Leitung aus, holt ein Wecker sie zurueck (mit
 * wachsender Pause); der 15-Minuten-Auftrag (Melder) bleibt als Netz darunter.
 * Ein-/Ausschalten: Einstellungen › Toene › „Chat sofort zustellen“ (Settings.Global mp02_chat_leitung, Standard an).
 */
public final class Leitung extends Service {
    static final String SCHALTER = "mp02_chat_leitung";
    static final int WARTEN_S = 600;           // erbeten; die Gateway kuerzt auf ihr MP02GW_WAIT_MAX (Standard 60)
    static final String WACH = "de.schlenstedt.mp02.chat.WACH";

    private volatile boolean laeuft;
    private volatile long letzteAntwort;
    private volatile Thread faden;
    private volatile Gw gw;
    private int fehler;
    private android.net.ConnectivityManager.NetworkCallback wlan;   // fuer Zuhause

    @Override public void onCreate() { super.onCreate(); wlan = Zuhause.horchen(this); }

    static boolean an(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), SCHALTER, 1) == 1;
    }

    /** Starten oder (Schalter aus / kein Zugang) beenden. Ohne Hintergrund-Erlaubnis bleibt es still beim Melder. */
    static void pruefeStart(Context c) {
        Intent i = new Intent(c, Leitung.class);
        if (!an(c) || Gw.laden(c) == null) { c.stopService(i); return; }
        try { c.startService(i); } catch (IllegalStateException ignored) { } // nicht von der Akku-Optimierung ausgenommen
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        if (!an(this) || Gw.laden(this) == null) { stopSelf(); return START_NOT_STICKY; }
        boolean wach = WACH.equals(i == null ? null : i.getAction());
        // fehler nur zuruecksetzen, wenn nicht der eigene Wecker neu startet: sonst bliebe die Pause immer bei 30 s
        if (!laeuft) { laeuft = true; if (!wach) fehler = 0; faden = new Thread(this::schleife, "leitung"); faden.start(); }
        else if (wach && SystemClock.elapsedRealtime() - letzteAntwort > (WARTEN_S + 60) * 1000L) {
            Gw g = gw; if (g != null) g.abbrechen(); // Leitung haengt (z. B. still vom Netz getrennt): neu aufbauen
        }
        return START_STICKY;
    }

    private void schleife() {
        PowerManager.WakeLock wl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "chat:leitung");
        long seit = -1;
        while (laeuft && an(this)) {
            Gw gw = this.gw = Gw.laden(this);
            if (gw == null) break;
            wecker(WARTEN_S + 90); // Waechter, falls die Antwort nie kommt
            try {
                long v = gw.warten(Math.max(seit, 0), seit < 0 ? 1 : WARTEN_S);
                wl.acquire(30000);
                letzteAntwort = SystemClock.elapsedRealtime(); fehler = 0;
                if (seit < 0 || v > seit) Melder.pruefen(this);   // auch nach einem Abriss: in der Luecke kann etwas gekommen sein
                seit = v;
            } catch (Exception e) {
                if (!laeuft) break;
                fehler++;
                wecker(Math.min(900, 30 << Math.min(fehler - 1, 5))); // 30 s, 1, 2, 4, 8 min, dann 15 min
                laeuft = false; // der Wecker startet neu
                break;
            } finally {
                if (wl.isHeld()) wl.release();
            }
        }
        laeuft = false;
        if (!an(this)) stopSelf();
    }

    /** Wecker auch im Tiefschlaf (Doze); er startet den Dienst bzw. prueft die Leitung. */
    private void wecker(int sek) {
        AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(this, 1, new Intent(this, Wach.class), PendingIntent.FLAG_UPDATE_CURRENT);
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + sek * 1000L, pi);
    }

    @Override public void onDestroy() {
        laeuft = false;
        Zuhause.weghoeren(this, wlan);
        Gw g = gw; if (g != null) g.abbrechen();
        PendingIntent pi = PendingIntent.getBroadcast(this, 1, new Intent(this, Wach.class), PendingIntent.FLAG_NO_CREATE);
        if (pi != null) ((AlarmManager) getSystemService(ALARM_SERVICE)).cancel(pi);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    /** Wecker: Dienst (wieder) starten oder haengende Leitung neu aufbauen. */
    public static final class Wach extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (!an(c) || Gw.laden(c) == null) { c.stopService(new Intent(c, Leitung.class)); return; } // auch: Schalter aus
            try { c.startService(new Intent(c, Leitung.class).setAction(WACH)); } catch (IllegalStateException ignored) { }
        }
    }
}
