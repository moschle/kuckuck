package de.schlenstedt.mp02.start;

import android.app.AlarmManager;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.telephony.PhoneStateListener;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.text.format.DateFormat;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Ruhe;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Startbildschirm nach dem Vorbild des Punkt-Launchers (com.android.launcher3 / SimLauncher), gleich aufgebaut:
 *  Ruhe     grosse Uhr (77 px, x 5), rechts Wochentag und Datum (x 225), darunter ab y 134 bis zu drei
 *           Zeilen in 24 px: Benachrichtigungen, Netzproblem, Akku (nur wenn laedt oder knapp).
 *  Punkt    Hauptmenue (Punkt.Liste wie LvListView), hoch = Statusmenue (StatusMenu), runter = Benachrichtigungen.
 *  Tasten   Ziffern, * und # waehlen, lang 0 = "+", lang 1 = Mailbox, lang 2-9 = Kurzwahl (shortcut_N aus Punkts
 *           Einstellungen), Annehmen = Anrufliste, Zurueck im Gespraech = zurueck zum Anruf,
 *           lang * = Fahrkartenkontrolle, lang Zurueck = zuletzt Gehoertes.
 * Besser als das Original: kein Beschleunigungssensor (das Original lief dauernd mit ~100 Hz fuer
 * Umdrehen-zum-Stummschalten), keine Dauer-Dienste; gezeichnet wird nur zur vollen Minute (TIME_TICK)
 * und bei echten Aenderungen, und nur bei eingeschaltetem Bildschirm. Eigene Apps vor Punkts Apps.
 */
public class Start extends de.schlenstedt.mp02.ui.Seite {
    static final int RUHE = 0, MENUE = 1, STATUS = 2, MELDUNGEN = 3;
    static final String TELEFON = "de.schlenstedt.mp02.telefon", NACHRICHTEN = "de.schlenstedt.mp02.nachrichten",
        KONTAKTE = "de.schlenstedt.mp02.kontakte", WECKER = "de.schlenstedt.mp02.wecker",
        NOTIZEN = "de.schlenstedt.mp02.notizen", HELFER = "de.schlenstedt.mp02.helfer", AKTUALISIEREN = "de.schlenstedt.mp02.aktualisieren", SETTINGS = "com.android.settings";

    int ansicht = RUHE;
    Uhr uhr; Kopf kopf; Punkt.Liste liste;
    SharedPreferences prefs;
    TelephonyManager tm;
    final Handler h = new Handler();
    final Handler h2 = new Handler();   // fuer die Netzmeldung: onPause leert h
    int akku = -1, signal = -1, dienst = -1, menueSel;
    boolean laedt, strom, voll, usb, aus, lang;
    int verpassteAnrufe, ungeleseneSms;
    /** Benachrichtigungen der erlaubten Apps (Meldungen), neueste zuerst; ohne Zugriff leer. */
    List<StatusBarNotification> appMeldungen = new ArrayList<>();
    String meldung; long meldungSeit;
    /** Laufende Musik, Hoerbuch, Podcast: Zeile im Ruhebildschirm, Zurueck oeffnet sie, lang 4 / 5 / 6 steuern sie. */
    Wiedergabe musik;
    Anmeldung anmeldung;
    /** Wer sich mit Zurueck aus einer App herausdrueckt, drueckt leicht einmal zu oft. Darum oeffnet Zurueck die Wiedergabe erst,
     *  wenn der Ruhebildschirm (und die Taste) so lange in Ruhe war; jeder Druck davor zaehlt neu. */
    static final long ZURUECK_RUHT = 2500;
    long ruheSeit; // seit wann der Ruhebildschirm steht bzw. wann Zurueck zuletzt ins Leere ging

    // ---------- Ereignisse (nur solange sichtbar registriert) ----------

    final BroadcastReceiver takt = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            switch (a) {
                case Intent.ACTION_SCREEN_OFF: aus = true; if (ansicht != RUHE) zeige(RUHE); return;
                case Intent.ACTION_SCREEN_ON: aus = false; zaehlen(); anmeldung.eingeschaltet(); break;
                case Intent.ACTION_TIME_TICK: case Intent.ACTION_TIME_CHANGED: case Intent.ACTION_TIMEZONE_CHANGED:
                    neuZeichnen(); return;
                case Intent.ACTION_BATTERY_CHANGED: {
                    int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                    int p = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                    boolean v = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0) == BatteryManager.BATTERY_STATUS_FULL;
                    boolean s = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0) == BatteryManager.BATTERY_STATUS_CHARGING;
                    if (l == akku && (p != 0) == laedt && s == strom && v == voll && (p == BatteryManager.BATTERY_PLUGGED_USB) == usb) return; // nur Spannung o. ae.
                    akku = l; laedt = p != 0; strom = s; voll = v; usb = p == BatteryManager.BATTERY_PLUGGED_USB;
                    break;
                }
            }
            if (ansicht == STATUS) status(false); else neuZeichnen();
        }
    };

    final Runnable nachzaehlen = new Runnable() {
        @Override public void run() { zaehlen(); }
    };
    final ContentObserver beobachter = new ContentObserver(h) {
        @Override public void onChange(boolean selbst) { h.removeCallbacks(nachzaehlen); h.postDelayed(nachzaehlen, 800); }
    };
    /** Meldungen: eine Benachrichtigung kam oder ging (kurz sammeln, dann zaehlen). */
    final Runnable gemeldet = new Runnable() {
        @Override public void run() { h.removeCallbacks(nachzaehlen); h.postDelayed(nachzaehlen, 300); }
    };
    final Runnable statusNeu = new Runnable() { @Override public void run() { if (ansicht == STATUS) status(false); } };

    final PhoneStateListener funk = new PhoneStateListener() {
        @Override public void onServiceStateChanged(ServiceState s) {
            int d = s == null ? -1 : s.getState();
            boolean w = ueberWlan();
            if (d == dienst && w == wlanNetz) return;
            dienst = d;
            wlanNetz = w;
            if (ansicht == STATUS) status(false); else neuZeichnen();
        }
        @Override public void onSignalStrengthsChanged(SignalStrength s) {
            int l = s == null ? -1 : s.getLevel();
            if (l == signal) return;
            signal = l;
            if (ansicht == STATUS) status(false);
        }
        @Override public void onCallStateChanged(int s, String nr) { neuZeichnen(); }
    };

    /** Dienststatus immer (selten), Signalstaerke nur im Statusmenue. */
    void funkHoeren(boolean an) {
        int was = !an ? PhoneStateListener.LISTEN_NONE
            : PhoneStateListener.LISTEN_SERVICE_STATE | PhoneStateListener.LISTEN_CALL_STATE | (ansicht == STATUS ? PhoneStateListener.LISTEN_SIGNAL_STRENGTHS : 0);
        try { tm.listen(funk, was); } catch (Exception ignored) { }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        prefs = getSharedPreferences("start", MODE_PRIVATE);
        Wahl.uebernehmen(this);
        tm = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
        uhr = new Uhr(this);
        liste = new Punkt.Liste(this);
        kopf = new Kopf(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(uhr);
        root.addView(liste);
        root.addView(kopf);
        setContentView(root);
        musik = new Wiedergabe(this, () -> { if (ansicht == MELDUNGEN) meldungen(false); else neuZeichnen(); });
        anmeldung = new Anmeldung(this, h2,
            () -> { if (ansicht == STATUS) status(false); else if (ansicht == MELDUNGEN) meldungen(false); else neuZeichnen(); },
            () -> { if (anmeldenNoetig() && !aus && !imAnruf() && ((PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) Punkt.toast(this, getString(R.string.wifi_sign_in)); });
        zeige(RUHE);
        // Ohne diese Rechte blieben Zaehler (verpasste Anrufe, neue SMS) und Kurzwahl still leer. Die Einrichtung vergibt sie;
        // falls nicht, genau einmal fragen (nicht bei jedem Start – der Startbildschirm darf nie in einer Abfrage haengen).
        if (!prefs.getBoolean("rechteGefragt", false)) {
            List<String> fehlt = new ArrayList<>();
            for (String r : new String[]{android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.READ_SMS,
                    android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.CALL_PHONE, android.Manifest.permission.READ_PHONE_STATE})
                if (checkSelfPermission(r) != PackageManager.PERMISSION_GRANTED) fehlt.add(r);
            prefs.edit().putBoolean("rechteGefragt", true).apply();
            if (!fehlt.isEmpty()) try { requestPermissions(fehlt.toArray(new String[0]), 1); fragt = true; } catch (Exception ignored) { }
        }
        if (!fragt) ersteinrichtung(); // sonst nach der Abfrage (nie zwei Fenster uebereinander)
    }

    boolean fragt;

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { zaehlen(); ersteinrichtung(); }

    /**
     * Ersteinrichtung am Telefon (App Helfer): genau einmal von selbst zeigen, solange /sdcard/MP02/eingerichtet.txt fehlt.
     * Die Datei schreibt die Ersteinrichtung am Ende; spaeter jederzeit ueber den eigenen Eintrag im Menue erreichbar.
     */
    void ersteinrichtung() {
        if (prefs.getBoolean("einrichtungGezeigt", false)) return;
        prefs.edit().putBoolean("einrichtungGezeigt", true).apply();
        try {
            if (new java.io.File(new java.io.File(android.os.Environment.getExternalStorageDirectory(), "MP02"), "eingerichtet.txt").exists()) return;
        } catch (Exception ignored) { }
        try {
            startActivity(new Intent().setClassName("de.schlenstedt.mp02.helfer", "de.schlenstedt.mp02.helfer.Ersteinrichtung")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { } // Helfer fehlt: Startbildschirm laeuft wie immer
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        for (String a : new String[]{Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_BATTERY_CHANGED,
                Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_AIRPLANE_MODE_CHANGED,
                AudioManager.RINGER_MODE_CHANGED_ACTION, WifiManager.WIFI_STATE_CHANGED_ACTION,
                BluetoothAdapter.ACTION_STATE_CHANGED, "android.net.wifi.WIFI_AP_STATE_CHANGED", "android.intent.action.SIM_STATE_CHANGED"})
            f.addAction(a);
        registerReceiver(takt, f);
        if (anmeldung != null) anmeldung.eingeschaltet();   // unter Android 8 kommt ACTION_SCREEN_ON, bevor takt wieder angemeldet ist
        try { getContentResolver().registerContentObserver(CallLog.Calls.CONTENT_URI, true, beobachter); } catch (Exception ignored) { }
        try { getContentResolver().registerContentObserver(Uri.parse("content://sms"), true, beobachter); } catch (Exception ignored) { }
        Meldungen.beobachter = gemeldet;
        ruheSeit = SystemClock.uptimeMillis();
        musik.an();
        aus = !((PowerManager) getSystemService(POWER_SERVICE)).isInteractive();
        dienst = -1;
        funkHoeren(true);
        zaehlen();
        if (ansicht == MENUE) menue(); else if (ansicht == STATUS) status(false); else if (ansicht == MELDUNGEN) meldungen(false);
        uhr.invalidate();
    }

    @Override protected void onDestroy() { if (anmeldung != null) anmeldung.aus(); super.onDestroy(); }

    /** Das WLAN verlangt eine Anmeldung, und die App dafuer ist da. */
    boolean anmeldenNoetig() { return anmeldung != null && anmeldung.noetig() && start(Anmeldung.APP) != null; }

    @Override protected void onPause() {
        super.onPause();
        unregisterReceiver(takt);
        getContentResolver().unregisterContentObserver(beobachter);
        if (Meldungen.beobachter == gemeldet) Meldungen.beobachter = null;
        musik.aus();
        funkHoeren(false);
        h.removeCallbacksAndMessages(null);
    }

    /** Home-Taste: zurueck zur Uhr, Menue beim naechsten Mal wieder oben (wie das Original). */
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (i.getBooleanExtra("bleib", false)) return; menueSel = 0; zeige(RUHE); }

    void zeige(int a) {
        if (a == RUHE && ansicht != RUHE) ruheSeit = SystemClock.uptimeMillis();
        if (a != MENUE) imOrdner = false;
        ansicht = a;
        uhr.setVisibility(a == RUHE ? View.VISIBLE : View.GONE);
        Punkt.balkenOhneUhr = a == RUHE; getWindow().getDecorView().invalidate(); // Uhrzeit oben nur, wo keine grosse Uhr steht
        liste.setVisibility(a == RUHE ? View.GONE : View.VISIBLE);
        kopf.setVisibility(a == MELDUNGEN ? View.VISIBLE : View.GONE);
        liste.hint = "";
        liste.status("");
        liste.grund = 0;
        if (a == MENUE) menue();
        else if (a == STATUS) status(true);
        else if (a == MELDUNGEN) meldungen(true);
        if (!isFinishing()) funkHoeren(true);
        (a == RUHE ? uhr : liste).requestFocus();
    }

    void neuZeichnen() {
        if (aus) return;
        if (ansicht == RUHE) uhr.invalidate(); else if (ansicht == MELDUNGEN) kopf.invalidate();
    }

    /** Kurze Rueckmeldung (wie die Toasts des Originals), im Ruhebildschirm als oberste Zeile. */
    void hinweis(String s) {
        if (ansicht == RUHE) {
            meldung = s; meldungSeit = SystemClock.uptimeMillis();
            uhr.invalidate();
            h.postDelayed(new Runnable() { @Override public void run() { uhr.invalidate(); } }, 3100);
        } else liste.status(s); // immer sichtbar, auch ohne Tastenhilfe
    }

    // ---------- Hauptmenue ----------

    /**
     * Alle Apps mit Startbildschirm-Eintrag, wie in den Einstellungen der Startseite gewaehlt (Wahl): oben die
     * angehefteten in ihrer Reihenfolge, alle anderen sichtbaren im Ordner „Anwendungen“ (wie beim MP02A), A–Z.
     */
    void menue() {
        List<Wahl.App> apps = Wahl.apps(this);
        Set<String> da = Wahl.pakete(apps);
        Map<String, Wahl.App> nach = new HashMap<>();
        for (Wahl.App a : apps) nach.put(a.pkt, a);
        List<Punkt.Item> oben = new ArrayList<>(), rest = new ArrayList<>();
        for (String p : Wahl.oben(this, da)) { Wahl.App a = nach.get(p); oben.add(new Punkt.Item(a.name, null, a.start)); }
        for (Wahl.App a : apps) if (Wahl.ORDNER.equals(Wahl.zustand(this, a.pkt, da))) rest.add(new Punkt.Item(a.name, null, a.start));
        if (imOrdner) { liste.set(rest, ordnerSel); return; }
        if (!rest.isEmpty()) oben.add(new Punkt.Item(getString(R.string.applications), null, "ordner"));
        liste.set(oben, menueSel);
    }

    boolean imOrdner;
    int ordnerSel;

    // ---------- Statusmenue (StatusMenu des Originals) ----------

    /** Reihenfolge wie im Original: [USB] [Tethering] Netzwerk, Batterie, Lautlos, Flugzeugmodus, Bluetooth; neu: Wi-Fi, Helfer, Startseite. */
    void status(boolean anfang) {
        final String AN = getString(R.string.turn_on), AUS = getString(R.string.turn_off);
        List<Punkt.Item> it = new ArrayList<>();
        String neu = Neu.version(this);
        if (neu != null) it.add(new Punkt.Item(getString(R.string.new_version, neu), getString(start(AKTUALISIEREN) != null ? R.string.new_version_get : R.string.new_version_how), "neu"));
        Neu.pruefe(this);
        if (usb) it.add(new Punkt.Item(getString(R.string.usb_connection), getString(usbSync() ? R.string.sync_mode : R.string.charge_only), "usb"));
        if (tetheringErlaubt()) {
            boolean t = hotspot();
            it.add(new Punkt.Item(getString(t ? R.string.tethering_on : R.string.tethering_off), t ? AUS : AN, "tether"));
        }
        it.add(new Punkt.Item(getString(R.string.network_percent, flugmodus() ? 0 : Math.max(0, signal) * 25), netzTipp(), "netz"));
        int a = akku >= 0 ? akku : ((BatteryManager) getSystemService(BATTERY_SERVICE)).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        int echt = a;
        a = Punkt.akkuAnzeige(this, echt);
        boolean haelt = laedt && !strom && Punkt.schonend(this); // Kabel steckt, das schonende Laden hat angehalten
        it.add(new Punkt.Item(getString(R.string.battery_is, a), getString(voll || laedt && !strom && a == 100 ? R.string.full : haelt || !laedt ? R.string.not_charging
            : !strom ? R.string.plugged_not_charging : usb ? R.string.charging_slowly : R.string.charging), "akku"));
        boolean still = ((AudioManager) getSystemService(AUDIO_SERVICE)).getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
        it.add(new Punkt.Item(getString(still ? R.string.silent_on : R.string.silent_off), still ? AUS : AN, "lautlos"));
        boolean flug = flugmodus();
        it.add(new Punkt.Item(getString(flug ? R.string.airplane_on : R.string.airplane_off), flug ? AUS : AN, "flug"));
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        if (bt != null) {
            boolean b = bt.isEnabled();
            it.add(new Punkt.Item(getString(b ? R.string.bluetooth_on : R.string.bluetooth_off), b ? AUS : AN, "bt"));
        }
        WifiManager wm = wifi();
        if (anmeldenNoetig()) it.add(new Punkt.Item(getString(R.string.wifi_no_internet), getString(R.string.sign_in), "anmelden"));
        if (wm != null) {
            boolean w = wm.isWifiEnabled();
            it.add(new Punkt.Item(getString(w ? R.string.wifi_on : R.string.wifi_off), w ? AUS : AN, "wlan"));
        }
        if (start(HELFER) != null) it.add(new Punkt.Item(getString(R.string.helper), null, "helfer"));
        it.add(new Punkt.Item(getString(R.string.home_screen), null, "startseite"));
        it.replaceAll(Start::zustandOben);
        Punkt.Item jetzt = liste.current();
        Object vorher = anfang || jetzt == null ? "akku" : jetzt.tag; // Original: Fokus startet auf der Batterie
        int sel = 0;
        for (int i = 0; i < it.size(); i++) if (it.get(i).tag.equals(vorher)) sel = i;
        // Neue Werte (Empfang, Akku, WLAN) sind kein neuer Bildschirm: sonst schoebe sich das Menue nach dem Oeffnen mehrmals neu herein
        if (anfang) liste.set(it, sel); else liste.auffrischen(it, sel);
        liste.grund = Punkt.SCHWARZ;   // status_menu.xml: schwarz
    }

    /** Wie im Original: gewaehlt steht der Zustand klein und weiss oben, darunter gross, was OK tut; sonst nur der Zustand. */
    static Punkt.Item zustandOben(Punkt.Item x) {
        if (x.sub == null) return x;
        Punkt.Item n = new Punkt.Item(x.sub, null, x.tag);
        n.ueber = x.text; n.zustand = true;
        return n;
    }

    void schalte(String k) {
        String m = null;
        try {
            switch (k) {
                case "lautlos": m = lautlos(); break;
                case "flug": flugUmschalten(); break;
                case "bt": {
                    BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
                    if (bt == null) break;
                    boolean an = bt.isEnabled();
                    if (an ? bt.disable() : bt.enable()) m = getString(an ? R.string.bluetooth_off : R.string.bluetooth_on);
                    else einstellung(k);
                    break;
                }
                case "wlan": {
                    WifiManager wm = wifi();
                    boolean an = wm.isWifiEnabled();
                    if (wm.setWifiEnabled(!an)) m = getString(an ? R.string.wifi_off : R.string.wifi_on);
                    else einstellung(k);
                    break;
                }
                case "tether": {
                    boolean an = hotspot();
                    if (hotspotSetzen(!an)) m = getString(an ? R.string.tethering_off : R.string.tethering_on);
                    else einstellung(k); // braucht Systemrechte: dann Punkts Tethering-Einstellungen
                    break;
                }
                case "akku": return;
                case "anmelden": oeffne(start(Anmeldung.APP)); return;
                default: einstellung(k); return; // netz, usb, helfer, startseite
            }
        } catch (Exception e) { einstellung(k); return; }
        if (ansicht == RUHE) { if (m != null) hinweis(m); }
        else { status(false); h.postDelayed(statusNeu, 700); } // WLAN/Bluetooth brauchen einen Moment
    }

    /** Lange Punkt-Taste im Statusmenue (Original: Bluetooth, Tethering) bzw. Rueckfall, wenn Schalten nicht erlaubt ist. */
    boolean einstellung(String k) {
        switch (k) {
            case "netz": return oeffne(komp("com.android.phone", "com.android.phone.MobileNetworkSettings"), new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            case "akku": return oeffne(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));
            case "lautlos": return oeffne(new Intent(Settings.ACTION_SOUND_SETTINGS));
            case "flug": return oeffne(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            case "bt": return oeffne(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            case "anmelden": return oeffne(start(Anmeldung.APP));
            case "wlan": return oeffne(new Intent(Settings.ACTION_WIFI_SETTINGS));
            case "tether": return oeffne(komp(SETTINGS, "com.android.settings.Settings$TetheringSettingsActivity"),
                komp(SETTINGS, "com.android.settings.TetherSettings"), new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            case "usb": return oeffne(komp(SETTINGS, "com.android.settings.OptionUsbDiffActivity").putExtra("other", usbSync() ? "Sync mode" : "Charging"));
            case "neu": return oeffne(start(AKTUALISIEREN));
            case "helfer": return oeffne(start(HELFER));
            case "startseite": startActivity(new Intent(this, Einstellungen.class)); return true;
        }
        return false;
    }

    /** Wie das Original: an -> aus; aus -> vibrieren oder still je nach "Beim Klingeln vibrieren". */
    String lautlos() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) {
            am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
            return getString(R.string.silent_off);
        }
        boolean vib = Settings.System.getInt(getContentResolver(), "vibrate_when_ringing", 0) == 1;
        try { am.setRingerMode(vib ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_SILENT); }
        catch (SecurityException e) { am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE); } // ohne Bitte-nicht-stoeren-Zugriff
        return getString(R.string.silent_on);
    }

    boolean flugmodus() { return Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1; }

    /** Was gerade zu sehen ist: der Helfer laesst es stehen, solange er Punkts Seite bedient. */
    private android.graphics.Bitmap bild() {
        View v = getWindow().getDecorView();
        if (v.getWidth() == 0) return null;
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(v.getWidth(), v.getHeight(), android.graphics.Bitmap.Config.RGB_565);
        v.draw(new android.graphics.Canvas(b));
        return b;
    }

    /** Schalten darf nur das System: der Helfer bedient dafuer Punkts Seite (Flug). Ohne Helfer oder im Gespraech oeffnet sich die Seite selbst. */
    void flugUmschalten() {
        // nur das MP02 hat Punkts Seite; anderswo waere das Bild fuer die Nachricht an den Helfer auch zu gross
        if (!Punkt.MP02 || imAnruf()) { einstellung("flug"); return; }
        sendOrderedBroadcast(new Intent("de.schlenstedt.mp02.helfer.FLUG").setPackage(HELFER).putExtra("an", !flugmodus()).putExtra("bild", bild()), null,
            new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) { if (getResultCode() != RESULT_OK) einstellung("flug"); }
            }, h2, RESULT_CANCELED, null, null);
    }

    WifiManager wifi() { return (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE); }

    boolean hotspot() {
        try { return (Boolean) WifiManager.class.getMethod("isWifiApEnabled").invoke(wifi()); }
        catch (Throwable t) { return false; }
    }

    boolean hotspotSetzen(boolean an) {
        try {
            Object r = WifiManager.class.getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class).invoke(wifi(), null, an);
            return Boolean.TRUE.equals(r);
        } catch (Throwable t) { return false; }
    }

    /** Punkt blendet Tethering per Systemeinstellung aus (persist.vendor.oem.function.tethering). */
    boolean tetheringErlaubt() {
        String v = sysProp("persist.vendor.oem.function.tethering");
        return v == null || v.isEmpty() || v.equals("enabled");
    }

    static String sysProp(String k) {
        try { return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, k); }
        catch (Throwable t) { return null; }
    }

    boolean usbSync() { return Settings.System.getInt(getContentResolver(), "plugged_int_usb", 0) != 0; }

    String netzTipp() {
        String op = null;
        try { op = tm.getNetworkOperatorName(); } catch (Exception ignored) { }
        if (flugmodus() || op == null || op.isEmpty()) return getString(R.string.not_available);
        String t = netzTyp();
        return t == null || t.equals(op) ? op : op + " " + t;
    }

    String netzTyp() {
        try {
            NetworkInfo ni = ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) return null;
            if (ni.getType() == ConnectivityManager.TYPE_WIFI) return "Wi-Fi";
            if (ni.getType() != ConnectivityManager.TYPE_MOBILE) return null;
            switch (ni.getSubtype()) {
                case TelephonyManager.NETWORK_TYPE_GPRS: case TelephonyManager.NETWORK_TYPE_EDGE: case TelephonyManager.NETWORK_TYPE_CDMA:
                case TelephonyManager.NETWORK_TYPE_1xRTT: case TelephonyManager.NETWORK_TYPE_IDEN: return "2G";
                case TelephonyManager.NETWORK_TYPE_LTE: return "4G";
                case TelephonyManager.NETWORK_TYPE_UNKNOWN: return null;
                default: return "3G";
            }
        } catch (Exception e) { return null; }
    }

    // ---------- Benachrichtigungen (NotificationList des Originals) ----------

    List<Punkt.Item> eintraege() {
        List<Punkt.Item> it = new ArrayList<>();
        if (anmeldenNoetig()) it.add(zustandOben(new Punkt.Item(getString(R.string.wifi_no_internet), getString(R.string.sign_in), "anmelden")));
        if (verpassteAnrufe > 0) it.add(new Punkt.Item(anrufeText(), null, "anrufe"));
        if (ungeleseneSms > 0) it.add(new Punkt.Item(smsText(), null, "sms"));
        // Apps: gewaehlt stehen App und Zeit darueber und der Text darunter, sonst die App rechts in der Zeile
        for (StatusBarNotification s : appMeldungen) {
            Punkt.Item m = new Punkt.Item(Meldungen.titel(s), Meldungen.text(s), "app:" + s.getKey());
            String app = Wahl.name(this, s.getPackageName());
            m.ueber = app + " · " + wann(s.getPostTime());
            m.rechts = app;
            it.add(m);
        }
        if (musik.da()) {
            Punkt.Item m = new Punkt.Item(musik.titel(), musik.wer().isEmpty() ? null : musik.wer(), "musik");
            m.wiedergabe = musik.spielt() ? 1 : 2;
            it.add(m);
        }
        de.schlenstedt.mp02.ui.Weckzeit w = de.schlenstedt.mp02.ui.Weckzeit.lesen(this);
        for (long t : new long[]{w.timer, w.wecker}) {
            if (t == 0) continue;
            String z = new SimpleDateFormat(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a", Locale.getDefault()).format(new Date(t));
            it.add(new Punkt.Item(getString(t == w.timer ? R.string.timer_until : R.string.alarm_at, z), tagVon(t), t == w.timer ? "timer" : "wecker"));
        }
        return it;
    }

    String anrufeText() { return getResources().getQuantityString(R.plurals.missed_calls, verpassteAnrufe, verpassteAnrufe); }
    String smsText() { return getResources().getQuantityString(R.plurals.new_messages, ungeleseneSms, ungeleseneSms); }

    /** Heute nur die Uhrzeit, sonst der Tag. */
    String wann(long t) {
        Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
        b.setTimeInMillis(t);
        if (a.get(Calendar.YEAR) != b.get(Calendar.YEAR) || a.get(Calendar.DAY_OF_YEAR) != b.get(Calendar.DAY_OF_YEAR)) return tagVon(t);
        return new SimpleDateFormat(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a", Locale.getDefault()).format(new Date(t));
    }

    /** Alles, was wartet: verpasste Anrufe, neue SMS und je App-Benachrichtigung eins. */
    int wartend() { return verpassteAnrufe + ungeleseneSms + appMeldungen.size(); }

    String tagVon(long t) {
        Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
        b.setTimeInMillis(t);
        // Kalendertage, nicht 365 je Jahr: sonst stand am 31.12. eines Schaltjahres fuer den 1.1. „Heute“
        Calendar m = (Calendar) b.clone();
        for (Calendar x : new Calendar[]{a, m}) { x.set(Calendar.HOUR_OF_DAY, 12); x.set(Calendar.MINUTE, 0); x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0); }
        int d = (int) Math.round((m.getTimeInMillis() - a.getTimeInMillis()) / 86400000.0);
        if (d == 0) return getString(R.string.today);
        if (d == 1) return getString(R.string.tomorrow);
        return new SimpleDateFormat(getString(R.string.long_date_pattern), Locale.getDefault()).format(new Date(t));
    }

    /** oeffnen: Auswahl oben; sonst nachgeladen, die Auswahl bleibt bei ihrer Meldung. */
    void meldungen(boolean oeffnen) {
        List<Punkt.Item> it = eintraege();
        if (it.isEmpty()) { if (ansicht == MELDUNGEN) zeige(RUHE); return; }
        if (oeffnen) { liste.set(it, 0); kopf.invalidate(); return; }
        Punkt.Item vor = liste.current();
        int sel = liste.selected();
        if (vor != null) for (int i = 0; i < it.size(); i++) if (it.get(i).tag != null && it.get(i).tag.equals(vor.tag)) sel = i;
        liste.auffrischen(it, sel);
        kopf.invalidate();
    }

    void oeffneMeldung(String k) {
        switch (k) {
            case "anmelden": oeffne(start(Anmeldung.APP)); break;
            case "anrufe": anrufliste(); break;
            case "musik": musik.oeffne(); break;
            case "sms": Intent neue = start(NACHRICHTEN); if (neue != null) neue.putExtra("liste", true); oeffne(neue, komp("com.android.mms", "com.android.mms.ui.ConversationListMain"), start("com.android.mms")); break;
            case "timer": case "wecker": oeffne(start(WECKER), komp("com.android.deskclock", "com.android.deskclock.AlarmMain"), new Intent(AlarmClock.ACTION_SHOW_ALARMS)); break;
            default:
                if (k.startsWith("app:") && !Meldungen.oeffne(this, k.substring(4)) && Meldungen.finde(k.substring(4)) != null) hinweis(getString(R.string.app_not_installed));
                zaehlen();
        }
    }

    /**
     * Nur beim Zurueckkehren, beim Einschalten, wenn sich Anrufliste/SMS aendern und wenn eine Benachrichtigung
     * kommt oder geht (Meldungen); kein eigener Dauerdienst.
     * Zaehlt im Hintergrund (Abfragen an andere Prozesse), damit die Rueckkehr zur Uhr nicht stockt.
     */
    void zaehlen() {
        final Context c = getApplicationContext();
        new Thread(() -> {
            final int a = anzahl(c, CallLog.Calls.CONTENT_URI, CallLog.Calls.TYPE + "=" + CallLog.Calls.MISSED_TYPE + " AND " + CallLog.Calls.NEW + "=1");
            final int n = anzahl(c, Uri.parse("content://sms/inbox"), "read=0");
            final List<StatusBarNotification> m = Meldungen.aktuell(c);
            runOnUiThread(() -> {
                if (a == verpassteAnrufe && n == ungeleseneSms && gleich(m, appMeldungen)) return;
                verpassteAnrufe = a; ungeleseneSms = n; appMeldungen = m;
                if (ansicht == MELDUNGEN) meldungen(false);
                neuZeichnen();
            });
        }).start();
    }

    /** Dieselben Benachrichtigungen in derselben Fassung? (Eine aktualisierte behaelt ihren Schluessel, aendert die Zeit.) */
    static boolean gleich(List<StatusBarNotification> a, List<StatusBarNotification> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++)
            if (!a.get(i).getKey().equals(b.get(i).getKey()) || a.get(i).getPostTime() != b.get(i).getPostTime()) return false;
        return true;
    }

    static int anzahl(Context ctx, Uri u, String wo) {
        try (Cursor c = ctx.getContentResolver().query(u, new String[]{"_id"}, wo, null, null)) { return c == null ? 0 : c.getCount(); }
        catch (Exception e) { return 0; }
    }

    // ---------- Starten, Waehlen ----------

    static Intent komp(String p, String c) { return new Intent(Intent.ACTION_MAIN).setClassName(p, c); }

    Intent start(String p) {
        try { return getPackageManager().getApplicationInfo(p, 0).enabled ? getPackageManager().getLaunchIntentForPackage(p) : null; }
        catch (Exception e) { return null; }
    }

    /** Dieselbe Absicht, aber an die eigene App gerichtet, falls sie sie annimmt; sonst null. */
    Intent eigen(Intent i, String p) {
        Intent j = new Intent(i).setPackage(p);
        try { return getPackageManager().resolveActivity(j, 0) != null ? j : null; } catch (Exception e) { return null; }
    }

    /** Erste Absicht, die klappt; fehlende (null) werden uebersprungen. */
    boolean oeffne(Intent... kandidaten) {
        for (Intent i : kandidaten) {
            if (i == null) continue;
            try { startActivity(new Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
            catch (Exception ignored) { }
        }
        hinweis(getString(R.string.app_not_installed));
        return false;
    }

    void waehle(String nummer) {
        Intent d = new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", nummer, null)).putExtra("fromActivity", "Launcher3");
        oeffne(eigen(d, TELEFON), d);
    }

    void anrufen(Uri u) {
        Intent c = new Intent(Intent.ACTION_CALL, u);
        try { startActivity(new Intent(eigen(c, TELEFON) != null ? eigen(c, TELEFON) : c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { if ("tel".equals(u.getScheme())) waehle(u.getSchemeSpecificPart()); }
    }

    void anrufliste() {
        Intent v = new Intent(Intent.ACTION_VIEW).setType(CallLog.Calls.CONTENT_TYPE);
        oeffne(eigen(v, TELEFON), komp("com.android.dialer", "com.android.dialer.app.calllog.CallLogActivity"), v);
    }

    boolean imAnruf() {
        try { return tm.getCallState() != TelephonyManager.CALL_STATE_IDLE; } catch (Exception e) { return false; }
    }

    /** Zurueck zum Gespraech: unsere Telefon-App zeigt bei CALL_BUTTON waehrend eines Anrufs den Gespraechsbildschirm. */
    void zumAnruf() {
        Intent c = new Intent("android.intent.action.CALL_BUTTON");
        oeffne(eigen(c, TELEFON), c);
    }

    /** Wie das Original: Broadcast an Punkts Einstellungen; ohne Empfaenger direkt die Mailbox anrufen. */
    void mailbox() {
        Intent b = new Intent("launcher.intent.action.CALL_VOICEMAIL").setPackage(SETTINGS);
        try { if (!getPackageManager().queryBroadcastReceivers(b, 0).isEmpty()) { sendBroadcast(b); return; } }
        catch (Exception ignored) { }
        anrufen(Uri.parse("voicemail:"));
    }

    void neueNachricht(String nummer) {
        Intent s = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + (nummer == null ? "" : Uri.encode(nummer))));
        oeffne(eigen(s, NACHRICHTEN), s);
    }

    void neuerKontakt() {
        Intent n = new Intent(Intent.ACTION_INSERT).setType(ContactsContract.RawContacts.CONTENT_TYPE);
        oeffne(eigen(n, KONTAKTE), n);
    }

    /**
     * Kurzwahl lang 2-9: Punkts Einstellung shortcut_N ("Typ/..."): 0 anrufen, 1 SMS, 2 neue SMS, 3 neue Notiz,
     * 4 neuer Kontakt, 5 Mailbox, 6 App, 7 Bluetooth, 8 WLAN, 9 Tethering. Ohne Eintrag: Kurzwahl der eigenen Kontakte-App
     * (Settings.Global mp02_kurzN, dieselbe wie im Waehlfeld).
     */
    void kurzwahl(int n) {
        if (n == 1) { mailbox(); return; }
        String s = null;
        try { s = Settings.System.getString(getContentResolver(), "shortcut_" + n); } catch (Exception ignored) { }
        if (s == null || s.isEmpty()) {
            // Kurzwahl aus der eigenen Kontakte-App (Kontakt › Nummer › „Kurzwahl festlegen“ schreibt Settings.Global mp02_kurzN)
            String nr = null;
            try { nr = Settings.Global.getString(getContentResolver(), "mp02_kurz" + n); } catch (Exception ignored) { }
            if (nr == null || nr.isEmpty()) nr = prefs.getString("kurz" + n, "");
            if (nr.isEmpty()) waehle(String.valueOf(n)); else anrufen(Uri.fromParts("tel", nr, null));
            return;
        }
        switch (s.charAt(0)) {
            case '0': { String nr = kontaktNummer(s); if (nr.isEmpty()) waehle(String.valueOf(n)); else anrufen(Uri.fromParts("tel", nr, null)); break; }
            case '1': neueNachricht(kontaktNummer(s)); break;
            case '2': neueNachricht(null); break;
            case '3': oeffne(new Intent("saveNote"), start(NOTIZEN)); break;
            case '4': neuerKontakt(); break;
            case '5': mailbox(); break;
            case '6': { String[] t = s.split("/"); if (t.length >= 3) oeffne(komp(t[1], t[2])); break; }
            case '7': schalte("bt"); break;
            case '8': schalte("wlan"); break;
            case '9': schalte("tether"); break;
            default: waehle(String.valueOf(n));
        }
    }

    /** Wie im Original: die Zahl hinter dem letzten "/" ist die raw_contact_id. */
    String kontaktNummer(String s) {
        try {
            long id = Long.parseLong(s.substring(s.lastIndexOf('/') + 1).trim());
            try (Cursor c = getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                    ContactsContract.Data.RAW_CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                    new String[]{String.valueOf(id), ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE}, null)) {
                if (c != null && c.moveToFirst()) return c.getString(0) == null ? "" : c.getString(0);
            }
        } catch (Exception ignored) { }
        return "";
    }

    // ---------- Tasten ----------

    static char ziffer(int c) {
        if (c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) return (char) ('0' + c - KeyEvent.KEYCODE_0);
        if (c == KeyEvent.KEYCODE_STAR) return '*';
        if (c == KeyEvent.KEYCODE_POUND) return '#';
        return 0;
    }

    /** Lang 4 / 5 / 6 gehoert der Musik, solange welche laeuft oder kurz angehalten ist; die Kurzwahl darauf ruht so lange.
     *  Nicht im Gespraech und nicht bei gesperrtem Telefon. */
    boolean musikTaste(int c) {
        return (c == KeyEvent.KEYCODE_4 || c == KeyEvent.KEYCODE_5 || c == KeyEvent.KEYCODE_6) && musikFrei();
    }
    boolean musikFrei() {
        return musik.da() && !imAnruf() && !((android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked();
    }

    static boolean punkt(int c) { return c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER; }

    @Override protected boolean zurueckGehalten() { return ansicht == RUHE; }   // gehalten: onKeyLongPress, damit das Loslassen nichts oeffnet

    @Override protected boolean okGehalten() { return true; }

    int hingefuehrt;   // Pfeiltaste, die gerade in eine andere Ansicht gefuehrt hat

    /** Auf dem Startbildschirm bleibt eine Meldung ein eigenes Fenster: die Tasten darunter wirken sofort. */
    @Override protected boolean meldetSelbst() { return false; }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (c == KeyEvent.KEYCODE_HOME) return true;
        if (e.getRepeatCount() == 0) { lang = false; hingefuehrt = 0; }
        else if (c == hingefuehrt) return true;   // gehalten: ein Druck fuehrt nur eine Ebene weiter, danach blaettert er nicht
        if (ansicht != RUHE && musikTaste(c)) { if (e.getRepeatCount() == 0) e.startTracking(); return true; } // lang: onKeyLongPress
        if (ansicht != RUHE) return listenTaste(c, e);
        if (punkt(c)) { if (e.getRepeatCount() == 0) zeige(MENUE); return true; }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: if (e.getRepeatCount() == 0) { hingefuehrt = c; zeige(STATUS); } return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (e.getRepeatCount() == 0 && !eintraege().isEmpty()) { hingefuehrt = c; zeige(MELDUNGEN); } return true;
            case KeyEvent.KEYCODE_CALL: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_F1: case KeyEvent.KEYCODE_F3:
                if (e.getRepeatCount() == 0) e.startTracking();
                return true;
        }
        if (ziffer(c) != 0) { if (e.getRepeatCount() == 0) e.startTracking(); return true; } // kurz oder lang: onKeyUp/onKeyLongPress
        return super.onKeyDown(c, e);
    }

    boolean listenTaste(int c, KeyEvent e) {
        if (punkt(c)) {
            if (e.getRepeatCount() > 0) return true;
            if (ansicht == STATUS) { e.startTracking(); return true; } // kurz = schalten, lang = Einstellungen
            Punkt.Item it = liste.current();
            if (it == null) return true;
            if (ansicht == MENUE && "ordner".equals(it.tag)) { menueSel = liste.selected(); imOrdner = true; ordnerSel = 0; menue(); return true; }
            if (ansicht == MENUE) { if (imOrdner) ordnerSel = liste.selected(); else menueSel = liste.selected(); oeffne((Intent) it.tag); }
            else oeffneMeldung((String) it.tag);
            return true;
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (ansicht == MELDUNGEN && liste.selected() == 0) { if (e.getRepeatCount() == 0) { hingefuehrt = c; zeige(RUHE); } return true; } // wie das Original
                liste.move(-1); bewegt(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); bewegt(); return true;
            case KeyEvent.KEYCODE_BACK:
                if (ansicht == MENUE && imOrdner) { imOrdner = false; menue(); return true; }   // aus dem Ordner zurueck ins Menue
                zeige(RUHE); return true;
            case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN: case KeyEvent.KEYCODE_VOLUME_MUTE: return super.onKeyDown(c, e);   // Musik laeuft auch hier weiter
        }
        return true;
    }

    void bewegt() {
        if (ansicht == MENUE) { if (imOrdner) ordnerSel = liste.selected(); else menueSel = liste.selected(); }
        if (ansicht == MELDUNGEN) kopf.invalidate();
    }

    @Override public boolean onKeyLongPress(int c, KeyEvent e) {
        if (musikTaste(c)) {
            lang = true; // beim Loslassen nicht waehlen
            if (c == KeyEvent.KEYCODE_5) musik.pauseOderWeiter(); else musik.titel(c == KeyEvent.KEYCODE_6);
            return true;
        }
        if (ansicht == STATUS && punkt(c)) {
            lang = true;
            Punkt.Item it = liste.current();
            if (it != null) einstellung((String) it.tag);
            return true;
        }
        if (ansicht != RUHE) return false;
        lang = true;
        switch (c) {
            case KeyEvent.KEYCODE_POUND: hinweis(lautlos()); return true; // neu: lang # schaltet lautlos (Original: nichts)
            case KeyEvent.KEYCODE_CALL: return true;
            // Schnellzugriff, auf der Sperre dieselben Tasten (Helfer, Schnell)
            case KeyEvent.KEYCODE_STAR: if (!imAnruf()) oeffne(komp("de.schlenstedt.mp02.tickets", "de.schlenstedt.mp02.tickets.Kontrolle")); return true;
            case KeyEvent.KEYCODE_BACK: if (!imAnruf()) { Intent z = musik.zuletzt(); if (z != null) oeffne(z); } return true;
            case KeyEvent.KEYCODE_F3: neuerKontakt(); return true;
            case KeyEvent.KEYCODE_F1: { // Original: Pigeon (Signal); sonst neue SMS
                Intent p = start("org.thoughtcrime.securesms");
                if (p != null) oeffne(p); else neueNachricht(null);
                return true;
            }
        }
        char z = ziffer(c);
        if (z == '0') { waehle("+"); return true; }
        if (z >= '1' && z <= '9') { kurzwahl(z - '0'); return true; }
        return super.onKeyLongPress(c, e);
    }

    @Override public boolean onKeyUp(int c, KeyEvent e) {
        boolean kurz = e.isTracking() && !e.isCanceled() && !lang;
        if (ansicht == STATUS && punkt(c)) {
            Punkt.Item it = liste.current();
            if (kurz && it != null) schalte((String) it.tag);
            return true;
        }
        if (ansicht != RUHE || !kurz) return super.onKeyUp(c, e);
        switch (c) {
            case KeyEvent.KEYCODE_CALL: if (imAnruf()) zumAnruf(); else anrufliste(); return true;
            case KeyEvent.KEYCODE_BACK: // zurueck zu dem, was laeuft: erst das Gespraech, dann die Musik
                if (imAnruf()) zumAnruf();
                else if (e.getDownTime() - ruheSeit < ZURUECK_RUHT) ruheSeit = SystemClock.uptimeMillis();
                else if (musikFrei()) musik.oeffne();
                return true;
            case KeyEvent.KEYCODE_F1: oeffne(start(NACHRICHTEN), komp("com.android.mms", "com.android.mms.ui.ConversationListMain")); return true;
            case KeyEvent.KEYCODE_F3: oeffne(start(KONTAKTE), komp("com.android.contacts", "com.android.contacts.activities.SimcomPeopleActivity"), start("com.android.contacts")); return true;
        }
        char z = ziffer(c);
        if (z != 0) { waehle(String.valueOf(z)); return true; }
        return super.onKeyUp(c, e);
    }

    // ---------- Ruhebildschirm (idle_screen.xml) ----------

    String wochentag(Date d) {
        String w = new SimpleDateFormat("EEE", Locale.getDefault()).format(d);
        return w.endsWith(".") ? w.substring(0, w.length() - 1) : w;
    }

    String datum(Date d) { return new SimpleDateFormat(getString(R.string.common_idle_date_pattern), Locale.getDefault()).format(d); }

    String zeit(Date d) { return new SimpleDateFormat(DateFormat.is24HourFormat(this) ? "H:mm" : "h:mm", Locale.getDefault()).format(d); }

    /** Ruhebildschirm (idle_screen.xml) auf Grundlage von Ruhe (common/): grosse Uhr, Wochentag und Datum zeichnet Ruhe; hier nur die Zeilen
     *  darunter, bei jedem Zeichnen frisch aus dem Zustand (uhr.invalidate() genuegt). */
    final class Uhr extends Ruhe {
        Uhr(Context c) { super(c); }

        /** Wie das Original: Benachrichtigungen, Netzproblem, Akku nur wenn er laedt oder knapp ist. */
        @Override protected List<Ruhe.Zeile> zeilen() {
            List<Ruhe.Zeile> z = new ArrayList<>();
            if (meldung != null && SystemClock.uptimeMillis() - meldungSeit < 3000) z.add(new Ruhe.Zeile(meldung));
            if (imAnruf()) z.add(new Ruhe.Zeile(getString(tm.getCallState() == TelephonyManager.CALL_STATE_RINGING ? R.string.incoming_call : R.string.in_call)));   // Zurueck fuehrt hin
            String hinweis = null;
            // Arten: verpasste Anrufe, neue SMS und jede App-Benachrichtigung fuer sich
            int arten = (verpassteAnrufe > 0 ? 1 : 0) + (ungeleseneSms > 0 ? 1 : 0) + appMeldungen.size();
            if (arten > 1) // neu: bei nur einer Art steht sie direkt da
                hinweis = getString(R.string.n_notifications, wartend());
            else if (verpassteAnrufe > 0) hinweis = anrufeText();
            else if (ungeleseneSms > 0) hinweis = smsText();
            else if (!appMeldungen.isEmpty()) {
                StatusBarNotification s = appMeldungen.get(0);
                hinweis = Wahl.name(Start.this, s.getPackageName()) + ": " + Meldungen.titel(s);
            }
            if (hinweis != null) z.add(new Ruhe.Zeile(hinweis)); // wie Punkt (notification_summy): nur Text, die Zahl steht im Satz
            if (musik.da()) z.add(new Ruhe.Zeile(musik.zeile()));
            if (anmeldenNoetig()) z.add(new Ruhe.Zeile(getString(R.string.wifi_sign_in)));
            String n = netzHinweis();
            if (n != null) z.add(new Ruhe.Zeile(n));
            int akku = Start.this.akku < 0 ? -1 : Punkt.akkuAnzeige(Start.this, Start.this.akku);
            boolean schonend = Punkt.schonend(Start.this), haelt = laedt && !strom && schonend;
            // schonend: 100 % stehen schon ab echten 80 %, „vollstaendig geladen“ erst, wenn das Laden wirklich haelt
            if (voll || laedt && akku == 100 && (haelt || !schonend || Start.this.akku == 100)) z.add(new Ruhe.Zeile(getString(R.string.fully_charged)));
            else if (laedt && !haelt && akku >= 0) // ein erkanntes Kabel heisst noch nicht, dass Strom fliesst
                z.add(new Ruhe.Zeile(getString(!strom ? R.string.plugged_percent : usb ? R.string.charging_slowly_percent : R.string.charging_percent, akku)));
            else if (akku >= 0 && akku <= 5) z.add(Math.min(2, z.size()), new Ruhe.Zeile(getString(R.string.very_low_battery, akku)));
            else if (akku >= 0 && akku <= 10) z.add(Math.min(2, z.size()), new Ruhe.Zeile(getString(R.string.low_battery, akku)));
            if (z.size() < 3 && ((AudioManager) getSystemService(AUDIO_SERVICE)).getRingerMode() != AudioManager.RINGER_MODE_NORMAL)
                z.add(new Ruhe.Zeile(getString(R.string.silent_on))); // neu: es gibt keine Statusleiste
            if (!Punkt.MP02) ruhig(z, Punkt.ruheHinweise(Start.this)); // andere Telefone: die hohe Seite ruhig fuellen
            return z;
        }

        /** Andere Telefone: bis zu drei graue Zeilen unter der Uhr – naechster Wecker, Wetter jetzt (aus /sdcard/MP02/wetter.txt). */
        void ruhig(List<Ruhe.Zeile> z, int stufe) {
            if (stufe >= 1 && z.size() < 3) {
                long w = de.schlenstedt.mp02.ui.Weckzeit.lesen(Start.this).wecker;
                if (w > 0 && w - System.currentTimeMillis() < 24 * 3600000L)
                    z.add(Ruhe.Zeile.wecker(zeit(new Date(w)))); // wie Punkts Statusmenue: Glocke, dann die Weckzeit
            }
            if (stufe == 3 && z.size() < 4) { // Weltuhr: je Ort eine Zeile („Tokio 22:54“), bis vier Zeilen voll sind
                List<String> b = new ArrayList<>();
                try (android.database.Cursor cu = getContentResolver().query(android.net.Uri.parse("content://de.schlenstedt.mp02.wecker.welt"), null, null, null, null)) {
                    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(DateFormat.is24HourFormat(Start.this) ? "H:mm" : "h:mm a", Locale.getDefault());
                    while (cu != null && cu.moveToNext()) {
                        f.setTimeZone(java.util.TimeZone.getTimeZone(cu.getString(1)));
                        b.add(cu.getString(0) + " " + f.format(new Date()));
                    }
                } catch (Exception ignored) { }
                for (String o : b) if (z.size() < 4) z.add(new Ruhe.Zeile(o));
            }
            if (stufe == 2 && z.size() < 3) {
                java.io.File f = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "MP02/wetter.txt");
                if (f.isFile() && System.currentTimeMillis() - f.lastModified() < 6 * 3600000L) {
                    try {
                        String ort = null, jetzt = null;
                        for (String l : new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").split("\n")) {
                            if (l.startsWith("ort=")) ort = l.substring(4);
                            else if (l.startsWith("jetzt=")) jetzt = l.substring(6);
                        }
                        if (jetzt != null) z.add(new Ruhe.Zeile(ort != null && !ort.isEmpty() && !ort.startsWith("@") ? jetzt + " · " + ort : jetzt));
                    } catch (Exception ignored) { }
                }
            }
        }
    }

    boolean wlanNetz;
    /** Anrufe ueber WLAN: die SIM ist dann ueber WLAN im Netz (IWLAN), Telefon und SMS gehen auch ohne Mobilfunk. */
    boolean ueberWlan() {
        try { return tm.getDataNetworkType() == TelephonyManager.NETWORK_TYPE_IWLAN; } catch (Exception e) { return false; }
    }

    String netzHinweis() {
        if (flugmodus()) return getString(R.string.airplane_mode);
        int sim;
        try { sim = tm.getSimState(); } catch (Exception e) { return null; }
        if (sim == TelephonyManager.SIM_STATE_ABSENT) return getString(R.string.no_sim);
        if (sim == TelephonyManager.SIM_STATE_PIN_REQUIRED || sim == TelephonyManager.SIM_STATE_PUK_REQUIRED) return getString(R.string.sim_locked);
        if (sim != TelephonyManager.SIM_STATE_READY) return null;
        int d = dienst;
        if (d < 0) try { ServiceState s = tm.getServiceState(); if (s != null) d = s.getState(); } catch (Exception ignored) { }
        if (d < 0 || d == ServiceState.STATE_IN_SERVICE) return null;
        if (ueberWlan()) return null;
        return getString(d == ServiceState.STATE_OUT_OF_SERVICE ? R.string.no_service : R.string.no_signal);
    }

    /** Kleine Uhr ueber der Benachrichtigungsliste (im Original die Kopfzeile, in die die grosse Uhr schrumpft). */
    final class Kopf extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;

        Kopf(Context c) { super(c); k = Punkt.scale(c); p.setTypeface(Punkt.FONT); }

        @Override protected void onDraw(Canvas c) {
            // eine App-Benachrichtigung traegt gewaehlt eine weisse Zeile ueber sich (App · Zeit): die Uhr eine Zeile hoeher
            Punkt.Item gew = liste.current();
            int ueber = gew != null && gew.ueber != null ? 1 : 0;
            float y = (Punkt.kopf(liste.getHeight() / k) - (liste.selected() + 1 + ueber) * Punkt.ROW_H + Punkt.ROW_H * 0.72f) * k;
            if (y < 20 * k) return;
            Date d = new Date();
            p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
            // wie bei Punkt: links die Uhrzeit, rechts das Datum
            c.drawText(zeit(d), Punkt.ROW_X, y, p);
            String r = datum(d);
            c.drawText(r, getWidth() - 6 * k - p.measureText(r), y, p);
        }
    }
}
