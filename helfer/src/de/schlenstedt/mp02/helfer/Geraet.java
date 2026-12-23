package de.schlenstedt.mp02.helfer;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import java.util.TimeZone;
import android.os.StatFs;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Einstellungen des Telefons im Punkt-Stil, fuer ANDERE Telefone (auf dem MP02 oeffnen dieselben Menuepunkte Punkts
 * eigene Einstellungen). Seiten: netz (WLAN, Bluetooth), ton (Klingelton, Nachrichtenton, Weckton, Lautstaerken),
 * zeit (automatisch, 24 Stunden), info (Modell, Android, Speicher, Akku).
 * Was eine App nicht selbst schalten darf (Netze waehlen, Hotspot, Flugmodus, Uhr von Hand), oeffnet die Seite des Telefons.
 * Tasten: hoch/runter · Punkt-Taste schaltet oder oeffnet · links/rechts aendert die Lautstaerke · Zurueck.
 */
public class Geraet extends de.schlenstedt.mp02.ui.Seite {
    Punkt.Liste liste;
    de.schlenstedt.mp02.ui.Lautstaerke lautseite;   // Punkts Seite: nur die Zahl, hoch/runter stellt
    String seite = "netz";
    int tonArt;                       // beim Auswaehlen eines Tons: RingtoneManager.TYPE_…
    List<String[]> toene;             // Titel, Uri
    int merk;
    Ringtone probe;

    static String t(String d, String e) { return Punkt.t(d, e); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        String s = getIntent().getStringExtra("seite");
        if (s != null) seite = s;
        liste = new Punkt.Liste(this);
        liste.grund = Punkt.SCHWARZ;   // wie Punkts Einstellungen
        setContentView(liste);
        lautseite = de.schlenstedt.mp02.ui.Lautstaerke.ueber(this);
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); fill(liste.selected()); }
    @Override protected void onPause() { super.onPause(); still(); }

    void still() { try { if (probe != null) probe.stop(); } catch (Exception ignored) { } probe = null; }

    String an(boolean b) { return b ? t("an", "on") : t("aus", "off"); }

    WifiManager wifi() { return (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE); }
    AudioManager audio() { return (AudioManager) getSystemService(Context.AUDIO_SERVICE); }
    int global(String k) { return Settings.Global.getInt(getContentResolver(), k, 0); }

    String tonName(int art) {
        try {
            Uri u = RingtoneManager.getActualDefaultRingtoneUri(this, art);
            if (u == null) return t("keiner", "none");
            Ringtone r = RingtoneManager.getRingtone(this, u);
            return r == null ? "" : r.getTitle(this);
        } catch (Exception e) { return ""; }
    }

    String laut(int strom) { return audio().getStreamVolume(strom) + " " + t("von", "of") + " " + audio().getStreamMaxVolume(strom); }

    void fill(int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        switch (seite) {
            case "netz": {
                boolean w = false, bt = false;
                try { w = wifi().isWifiEnabled(); } catch (Exception ignored) { }
                try { BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter(); bt = a != null && a.isEnabled(); } catch (Exception ignored) { }
                it.add(new Punkt.Item("WLAN", an(w), "wlan"));
                it.add(new Punkt.Item(t("WLAN-Netze", "Wi-Fi networks"), null, "i:" + Settings.ACTION_WIFI_SETTINGS));
                it.add(new Punkt.Item("Bluetooth", an(bt), "bt"));
                it.add(new Punkt.Item(t("Bluetooth-Geräte", "Bluetooth devices"), null, "i:" + Settings.ACTION_BLUETOOTH_SETTINGS));
                it.add(new Punkt.Item(t("Mobilfunk", "Mobile network"), null, "i:" + Settings.ACTION_DATA_ROAMING_SETTINGS));
                it.add(new Punkt.Item(t("Flugmodus und Hotspot", "Airplane mode and hotspot"), null, "i:" + Settings.ACTION_WIRELESS_SETTINGS));
                break;
            }
            case "ton":
                it.add(new Punkt.Item(t("Klingelton", "Ringtone"), tonName(RingtoneManager.TYPE_RINGTONE), "t" + RingtoneManager.TYPE_RINGTONE));
                it.add(new Punkt.Item(t("Nachrichtenton", "Message tone"), tonName(RingtoneManager.TYPE_NOTIFICATION), "t" + RingtoneManager.TYPE_NOTIFICATION));
                it.add(new Punkt.Item(t("Weckton", "Alarm tone"), tonName(RingtoneManager.TYPE_ALARM), "t" + RingtoneManager.TYPE_ALARM));
                // Namen wie Punkts Töne: Telefonlautstaerke (Klingeln) und Anruflautstaerke (im Gespraech)
                it.add(new Punkt.Item(t("Telefonlautstärke", "Phone volume"), laut(AudioManager.STREAM_RING), "l" + AudioManager.STREAM_RING));
                it.add(new Punkt.Item(t("Anruflautstärke", "Call volume"), laut(AudioManager.STREAM_VOICE_CALL), "l" + AudioManager.STREAM_VOICE_CALL));
                it.add(new Punkt.Item(t("Lautstärke Wecker", "Alarm volume"), laut(AudioManager.STREAM_ALARM), "l" + AudioManager.STREAM_ALARM));
                it.add(new Punkt.Item(t("Lautstärke Medien", "Media volume"), laut(AudioManager.STREAM_MUSIC), "l" + AudioManager.STREAM_MUSIC));
                break;
            case "tonwahl":
                for (int i = 0; i < toene.size(); i++) it.add(new Punkt.Item(toene.get(i)[0], null, "w" + i));
                break;
            case "zeit":
                it.add(new Punkt.Item(t("Uhrzeit automatisch", "Automatic time"), an(global(Settings.Global.AUTO_TIME) == 1), "g:" + Settings.Global.AUTO_TIME));
                it.add(new Punkt.Item(t("Zeitzone automatisch", "Automatic time zone"), an(global(Settings.Global.AUTO_TIME_ZONE) == 1), "g:" + Settings.Global.AUTO_TIME_ZONE));
                {   // wie Punkts „Zeitzone UTC+1“: oeffnet die Zonenkarte
                    int o = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000;
                    it.add(new Punkt.Item(t("Zeitzone", "Time zone"), "UTC" + (o < 0 ? "−" : "+") + Math.abs(o) / 60 + (o % 60 != 0 ? ":" + Math.abs(o % 60) : ""), "zone"));
                }
                it.add(new Punkt.Item(t("24 Stunden", "24-hour clock"), an(android.text.format.DateFormat.is24HourFormat(this)), "24"));
                it.add(new Punkt.Item(t("Von Hand stellen", "Set by hand"), null, "i:" + Settings.ACTION_DATE_SETTINGS));
                break;
            default: {
                String frei = "";
                try { StatFs f = new StatFs(android.os.Environment.getDataDirectory().getPath()); frei = String.format(java.util.Locale.getDefault(), "%.1f GB", f.getAvailableBytes() / 1e9); } catch (Exception ignored) { }
                String v = "";
                try { v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
                it.add(new Punkt.Item(Build.MODEL, Build.MANUFACTURER, "info"));
                it.add(new Punkt.Item("Android " + Build.VERSION.RELEASE, t("Sicherheitsstand ", "Security patch ") + Build.VERSION.SECURITY_PATCH, "info"));
                it.add(new Punkt.Item("kuckuck " + v, null, "info"));
                it.add(new Punkt.Item(t("Speicher frei", "Free storage"), frei, "info"));
                it.add(new Punkt.Item(t("Akku", "Battery"), Punkt.akku(this), "info"));
                it.add(new Punkt.Item(t("Alle Einstellungen des Telefons", "All phone settings"), null, "i:" + Settings.ACTION_SETTINGS));
            }
        }
        sel = Math.max(0, Math.min(sel, it.size() - 1));
        if (seite.equals(gezeigt)) liste.auffrischen(punktWerte(it), sel); else liste.set(punktWerte(it), sel);
        gezeigt = seite;
        liste.invalidate();
    }

    String gezeigt;   // Seite, die gerade steht: neue Werte frischen sie nur auf

    void toeneLaden(int art) {
        toene = new ArrayList<>();
        try {
            RingtoneManager m = new RingtoneManager(this);
            m.setType(art);
            Cursor c = m.getCursor();
            while (c.moveToNext()) toene.add(new String[]{c.getString(RingtoneManager.TITLE_COLUMN_INDEX), m.getRingtoneUri(c.getPosition()).toString()});
        } catch (Exception ignored) { }
    }

    /** Zeile des Tons, der gerade gilt. */
    int gilt() {
        Uri u = null;
        try { u = RingtoneManager.getActualDefaultRingtoneUri(this, tonArt); } catch (Exception ignored) { }
        for (int i = 0; u != null && i < toene.size(); i++) if (u.toString().equals(toene.get(i)[1])) return i;
        return 0;
    }

    void anhoeren() {
        still();
        Punkt.Item it = liste.current();
        if (it == null || !"tonwahl".equals(seite)) return;
        try {
            probe = RingtoneManager.getRingtone(this, Uri.parse(toene.get(Integer.parseInt(((String) it.tag).substring(1)))[1]));
            if (probe != null) probe.play();
        } catch (Exception ignored) { }
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        Punkt.Item it = liste.current();
        String k = it == null ? "" : (String) it.tag;
        if (lautseite.zeigt()) {
            if (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN) lautseite.seite(Integer.parseInt(k.substring(1)), c == KeyEvent.KEYCODE_DPAD_UP ? 1 : -1);
            else if (c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) { lautseite.weg(); fill(liste.selected()); }
            else return super.onKeyDown(c, e);
            return true;
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); anhoeren(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); anhoeren(); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (k.startsWith("l")) {
                    de.schlenstedt.mp02.ui.Lautstaerke.stelle(audio(), Integer.parseInt(k.substring(1)), c == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                    fill(liste.selected());
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                try {
                    if (k.equals("wlan")) { if (!wifi().setWifiEnabled(!wifi().isWifiEnabled())) oeffne(Settings.ACTION_WIFI_SETTINGS); else liste.postDelayed(() -> fill(liste.selected()), 1500); }
                    else if (k.equals("bt")) { BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter(); if (a == null) return true; if (a.isEnabled()) a.disable(); else a.enable(); liste.postDelayed(() -> fill(liste.selected()), 2500); }
                    else if (k.startsWith("i:")) oeffne(k.substring(2));
                    else if (k.equals("zone")) { try { startActivity(new android.content.Intent().setClassName("de.schlenstedt.mp02.wecker", "de.schlenstedt.mp02.wecker.Welt").putExtra("zone", true)); } catch (Exception x) { try { startActivity(new android.content.Intent(android.provider.Settings.ACTION_DATE_SETTINGS)); } catch (Exception ignored) { } } }
                    else if (k.startsWith("g:")) { String g = k.substring(2); Settings.Global.putInt(getContentResolver(), g, global(g) == 1 ? 0 : 1); }
                    else if (k.equals("24")) Settings.System.putString(getContentResolver(), Settings.System.TIME_12_24, android.text.format.DateFormat.is24HourFormat(this) ? "12" : "24");
                    else if (k.startsWith("t")) { tonArt = Integer.parseInt(k.substring(1)); merk = liste.selected(); toeneLaden(tonArt); seite = "tonwahl"; fill(gilt()); return true; }
                    else if (k.startsWith("w")) {
                        still();
                        RingtoneManager.setActualDefaultRingtoneUri(this, tonArt, Uri.parse(toene.get(Integer.parseInt(k.substring(1)))[1]));
                        seite = "ton"; fill(merk); return true;
                    }
                    else if (k.startsWith("l")) { lautseite.seite(Integer.parseInt(k.substring(1)), 0); return true; }
                } catch (Exception ex) { liste.status(t("Nicht erlaubt – über den Assistenten einrichten", "Not allowed – set up with the assistant")); }
                fill(liste.selected());
                return true;
            case KeyEvent.KEYCODE_BACK:
                if ("tonwahl".equals(seite)) { still(); seite = "ton"; fill(merk); return true; }
                finish(); return true;
        }
        return super.onKeyDown(c, e);
    }

    void oeffne(String aktion) {
        try { startActivity(new Intent(aktion)); }
        catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { } }
    }

    /** Wie Punkts Einstellungen: ein Eintrag mit Wert steht ungewaehlt als „WLAN ist an“, gewaehlt oben klein „WLAN ist“
     *  und gross der Wert („an“). Statt Kleinschrift unter der Auswahl. */
    java.util.List<Punkt.Item> punktWerte(java.util.List<Punkt.Item> l) {
        java.util.List<Punkt.Item> r = new java.util.ArrayList<>();
        for (Punkt.Item x : l) {
            if (x.sub == null || x.sub.isEmpty()) { r.add(x); continue; }
            Punkt.Item z = new Punkt.Item(x.sub, null, x.tag);
            z.ueber = "info".equals(x.tag) ? x.text : x.text + " " + t("ist", "is");
            z.zusammen = true;
            z.kurz = x.text;
            String k = x.tag instanceof String ? (String) x.tag : "";
            if (k.matches("l\\d+")) {   // Lautstaerke: Punktskala rechts in der Zeile (Item.punkte)
                int strom = Integer.parseInt(k.substring(1));
                z.punkte = audio().getStreamVolume(strom); z.punkteMax = audio().getStreamMaxVolume(strom);
            }
            r.add(z);
        }
        return r;
    }
}
