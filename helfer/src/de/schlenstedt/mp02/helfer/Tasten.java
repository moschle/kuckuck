package de.schlenstedt.mp02.helfer;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Systemweite Helfer ohne eigene Rechenarbeit: Android ruft den Dienst nur bei Tastendruck, Fensterwechsel
 * und Akku-Aenderungen auf. Tasten sieht er nur beim Klingeln, im Gespraech (Annehmen-Taste, Lautstaerke) und auf der Sperre (Schnell);
 * auf dem Startbildschirm gehen alle Tasten direkt an Punkt (keine Kuerzel mit # oder * lang mehr).
 * Telefonieren: Bildschirm aus am Ohr, an beim Herunternehmen (Bewegungssensor, nur waehrend des Gespraechs).
 * Laden: bei 80 % einmal kurz vibrieren und Hinweis zeigen, damit der Akku geschont wird.
 */
public class Tasten extends AccessibilityService {
    private static final long HOLD_MS = 500;
    private static final int LIMIT = 80;
    private long downAt;
    private boolean done, told, ganz;
    /** Seit wann das Ladekabel ab ist (Zeit seit Systemstart), 0 = steckt. Kurze Unterbrechungen sind kein neuer Ladevorgang. */
    private long abSeit;
    private AkkuBuch buch;
    private FunkBuch funk = new FunkBuch();
    private boolean dienstDa;
    private static final long NEUER_VORGANG_MS = 5 * 60000L;

    private final BroadcastReceiver akku = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            boolean plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            // Akkumeldungen kommen auch bei jeder Spannungsaenderung: planen nur, wenn Stand, Kabel oder Ladedienst sich geaendert haben
            boolean dienst = Laden.da(c);
            if (buch != null && buch.akku(c, i) | dienst != dienstDa) { dienstDa = dienst; Laden.plan(c); }
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            long jetzt = android.os.SystemClock.elapsedRealtime();
            // told bleibt bei einem kurzen Abbruch stehen: ein Wackelkontakt liess den Hinweis sonst bei jedem Kontakt neu vibrieren
            if (!plugged) { if (abSeit == 0) { abSeit = jetzt; if (told) nm.cancel(2); } return; }
            if (abSeit != 0 && jetzt - abSeit > NEUER_VORGANG_MS) told = ganz = false;
            abSeit = 0;
            if (!Einstellungen.get(c, Einstellungen.LADEN) || dienst) return; // der Dienst haelt selbst an
            if (level >= LIMIT && (!told || level >= 100 && !ganz)) {
                boolean neu = !told;
                told = true; ganz = level >= 100;   // bei 100 % steht nicht mehr „80 % geladen“ da
                if (nm.getNotificationChannel("laden") == null)
                    nm.createNotificationChannel(new NotificationChannel("laden", c.getString(R.string.channel_charging), NotificationManager.IMPORTANCE_DEFAULT));
                nm.notify(2, new Notification.Builder(c, "laden")
                    .setSmallIcon(android.R.drawable.stat_sys_warning)
                    .setContentTitle(c.getString(R.string.charged_percent, ganz ? 100 : LIMIT))
                    .setContentText(c.getString(R.string.unplug_now))
                    .setOnlyAlertOnce(true).setAutoCancel(true).build());
                if (!neu) return;
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am == null || am.getRingerMode() != android.media.AudioManager.RINGER_MODE_SILENT) Ruhe.buzz(c, new long[]{0, 120, 120, 120});
            }
        }
    };

    private final BroadcastReceiver an = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            boolean hell = Intent.ACTION_SCREEN_ON.equals(i.getAction());
            if (buch != null) buch.schirm(hell);
            if (hell) { Hell.auto(c); if (Warm.modus(c) == 2) Warm.auto(c); }
        }
    };

    private final BroadcastReceiver wecker = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { Laden.plan(c); }
    };

    /** MP02: Anzeige bleibt im Hochformat. Schaltet etwas das Mitdrehen ein, geht es sofort wieder aus. */
    private final android.database.ContentObserver drehung = new android.database.ContentObserver(new android.os.Handler()) {
        @Override public void onChange(boolean selbst) { hochformat(); }
    };
    /** Funkprotokoll ein- oder ausgeschaltet: neu anmelden, damit es sofort beginnt oder ganz ruht. */
    private final android.database.ContentObserver funkSchalter = new android.database.ContentObserver(new android.os.Handler()) {
        @Override public void onChange(boolean selbst) { funk = new FunkBuch(); hoere(); }
    };
    /** Anrufe immer, Netz und Pegel nur mit eingeschaltetem Funkprotokoll: Pegelmeldungen kommen oft und kosten sonst grundlos Akku. */
    private void hoere() {
        int was = android.telephony.PhoneStateListener.LISTEN_CALL_STATE;
        if (FunkBuch.an(this)) was |= android.telephony.PhoneStateListener.LISTEN_SERVICE_STATE | android.telephony.PhoneStateListener.LISTEN_SIGNAL_STRENGTHS;
        try { ((android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE)).listen(anruf, was); } catch (Exception ignored) { }
    }
    private void hochformat() {
        if (!de.schlenstedt.mp02.ui.Punkt.MP02) return;
        try {
            android.content.ContentResolver r = getContentResolver();
            if (android.provider.Settings.System.getInt(r, android.provider.Settings.System.ACCELEROMETER_ROTATION, 0) != 0)
                android.provider.Settings.System.putInt(r, android.provider.Settings.System.ACCELEROMETER_ROTATION, 0);
            if (android.provider.Settings.System.getInt(r, android.provider.Settings.System.USER_ROTATION, 0) != 0)
                android.provider.Settings.System.putInt(r, android.provider.Settings.System.USER_ROTATION, 0);
        } catch (Exception ignored) { } // Recht zum Aendern fehlt
    }

    private Schnell schnell;
    private Flug flug;
    private Nachfrage nachfrage;
    private Ohr ohr;
    private Annehmen heben;
    private volatile boolean ringing, offhook;
    /**
     * Ist unsere eigene Telefon-App die Standard-App, bedient sie Annehmen-Taste (kurz/lang) und hoch/runter im Gespraech
     * selbst – dann faengt der Helfer diese Tasten nicht ab (sonst kaeme die Auswahl im Gespraech nie an die Pfeiltasten,
     * und der Lautsprecher wuerde an Telecom vorbei geschaltet). Wird nur beim Wechsel des Anrufzustands geprueft.
     */
    private volatile boolean eigenesTelefon;
    private boolean eigenesTelefon() {
        try {
            android.telecom.TelecomManager t = (android.telecom.TelecomManager) getSystemService(TELECOM_SERVICE);
            return t != null && "de.schlenstedt.mp02.telefon".equals(t.getDefaultDialerPackage());
        } catch (Exception e) { return false; }
    }
    private boolean callHeld; // Annehmen-Taste bis zum Loslassen beim Helfer lassen (sonst schaltet Punkts lange Taste den Lautsprecher wieder um)
    private final android.telephony.PhoneStateListener anruf = new android.telephony.PhoneStateListener() {
        @Override public void onCallStateChanged(int state, String nr) {
            ringing = state == android.telephony.TelephonyManager.CALL_STATE_RINGING;
            offhook = state == android.telephony.TelephonyManager.CALL_STATE_OFFHOOK;
            if (buch != null) buch.ruf(offhook);
            funk.ruf(Tasten.this, offhook);
            if (ringing || offhook) eigenesTelefon = eigenesTelefon();
            if (ringing) heben.klingelt(); else heben.aus();
            if (state == android.telephony.TelephonyManager.CALL_STATE_OFFHOOK && Einstellungen.get(Tasten.this, Einstellungen.OHR)) ohr.start(); else ohr.stop();
            filtern();
        }
        @Override public void onServiceStateChanged(android.telephony.ServiceState st) { funk.dienst(Tasten.this, st); }
        @Override public void onSignalStrengthsChanged(android.telephony.SignalStrength st) { funk.pegel(Tasten.this, st); }
    };

    @Override protected void onServiceConnected() {
        Uhrzeit.start(this);
        buch = new AkkuBuch(((android.os.PowerManager) getSystemService(POWER_SERVICE)).isInteractive());
        registerReceiver(akku, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        IntentFilter schirm = new IntentFilter(Intent.ACTION_SCREEN_ON);
        schirm.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(an, schirm);
        registerReceiver(wecker, new IntentFilter(android.app.AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED));
        for (String s : new String[]{android.provider.Settings.System.ACCELEROMETER_ROTATION, android.provider.Settings.System.USER_ROTATION})
            getContentResolver().registerContentObserver(android.provider.Settings.System.getUriFor(s), false, drehung);
        hochformat();
        ohr = new Ohr(this);
        heben = new Annehmen(this);
        Vorwecker.plan(this);
        getContentResolver().registerContentObserver(android.provider.Settings.Global.getUriFor(FunkBuch.AN), false, funkSchalter);
        hoere();
        schnell = new Schnell(this, this::filtern);
        if (flug == null) flug = new Flug(this);
        if (nachfrage == null) nachfrage = new Nachfrage(this);
        filtern();
    }

    /**
     * Tasten laufen nur dann ueber den Helfer, wenn er sie braucht (Anruf, Gespraech, Sperre: siehe Schnell).
     * Sonst gehen sie direkt an die App: kein Umweg, keine Verzoegerung, und der Sperrbildschirm bekommt den
     * ersten Druck auf die Punkt-Taste selbst (vorher erst beim zweiten).
     */
    private boolean filtert = true;
    private void filtern() {
        boolean soll = ringing || offhook || callHeld || (schnell != null && schnell.noetig()); // Startbildschirm nicht: dort verschluckte der Umweg den ersten Druck
        if (soll == filtert) return;
        android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        if (soll) info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        else info.flags &= ~android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        setServiceInfo(info);
        filtert = soll;
    }

    @Override public void onDestroy() {
        try { unregisterReceiver(akku); } catch (Exception ignored) { }
        try { unregisterReceiver(an); } catch (Exception ignored) { }
        try { unregisterReceiver(wecker); } catch (Exception ignored) { }
        getContentResolver().unregisterContentObserver(drehung);
        getContentResolver().unregisterContentObserver(funkSchalter);
        try { ((android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE)).listen(anruf, android.telephony.PhoneStateListener.LISTEN_NONE); } catch (Exception ignored) { }
        uhr.removeCallbacks(lautWeg); lautWeg();
        if (schnell != null) schnell.ende();
        if (flug != null) flug.ende();
        if (nachfrage != null) nachfrage.ende();
        if (ohr != null) ohr.stop();
        if (heben != null) heben.aus(); // Bewegungssensor nicht weiterlaufen lassen
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        if (schnell != null) schnell.fenster(e.getPackageName());
        if (buch != null) buch.fenster(e.getPackageName());
        filtern();
    }

    @Override public void onInterrupt() { }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        if (ohr != null && ohr.atEar()) { ohr.off(); return true; } // Wange am Ohr: Taste schlucken, Bildschirm gleich wieder aus
        if (schnell != null && schnell.taste(e, ringing || offhook)) return true;
        int k = e.getKeyCode();
        if (offhook && !ringing && (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN)) {   // Tasten am Kopfhoerer
            if (e.getAction() == KeyEvent.ACTION_DOWN) laut(k == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1);
            return true;
        }
        if (eigenesTelefon && !callHeld) return false; // eigene Telefon-App: Tasten gehoeren ihr
        if (k == KeyEvent.KEYCODE_CALL && (ringing || callHeld)) return annehmTaste(e); // Annehmen-Taste: kurz = annehmen, lang = laut annehmen
        if (offhook && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) && Einstellungen.get(this, Einstellungen.LAUT_PFEILE)) {
            // Im Gespraech: hoch/runter = Gespraechslautstaerke direkt (Punkt: erst zweimal hoch)
            if (e.getAction() == KeyEvent.ACTION_DOWN)
                laut(k == KeyEvent.KEYCODE_DPAD_UP ? 1 : -1);
            return true;
        }
        return false;
    }

    /** Punkts Lautstaerkebildschirm ueber einer fremden Telefon-App oder waehrend man im Gespraech woanders ist. */
    private de.schlenstedt.mp02.ui.Lautstaerke lautBild;
    private final Runnable lautWeg = this::lautWeg;
    private void lautWeg() {
        if (lautBild == null) return;
        try { ((android.view.WindowManager) getSystemService(WINDOW_SERVICE)).removeView(lautBild); } catch (Exception ignored) { }
        lautBild = null;
    }
    private void laut(int richtung) {
        AudioManager a = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (lautBild == null) {
            de.schlenstedt.mp02.ui.Lautstaerke l = new de.schlenstedt.mp02.ui.Lautstaerke(this);
            android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(
                android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN,
                android.graphics.PixelFormat.OPAQUE);
            try { ((android.view.WindowManager) getSystemService(WINDOW_SERVICE)).addView(l, lp); lautBild = l; }
            catch (Exception ex) { de.schlenstedt.mp02.ui.Lautstaerke.stelle(a, de.schlenstedt.mp02.ui.Lautstaerke.gespraech(a), richtung); return; }
        }
        lautBild.kurz(de.schlenstedt.mp02.ui.Lautstaerke.gespraech(a), richtung);
        uhr.removeCallbacks(lautWeg);
        uhr.postDelayed(lautWeg, 2000);
    }
    private final android.os.Handler uhr = new android.os.Handler();

    /** Beim Klingeln gehoert die Annehmen-Taste dem Helfer: lang = annehmen mit Lautsprecher, kurz (beim Loslassen) = normal annehmen. */
    private boolean annehmTaste(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) { downAt = e.getEventTime(); done = false; callHeld = true; return true; }
            if (!done && e.getEventTime() - downAt >= HOLD_MS) { done = true; heben.aus(); heben.annehmen(true); }
            return true;
        }
        callHeld = false;
        if (!done && ringing) { done = true; heben.aus(); heben.annehmen(false); }
        return true;
    }
}
