package de.schlenstedt.mp02.karte;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Laedt Kartendateien von OpenAndroMaps (CC BY-NC-ND 4.0) nach /sdcard/MP02/karten: nur ueber WLAN, eine nach der anderen, auch
 * bei dunklem Schirm. Bricht das WLAN ab, wartet der Dienst eine Weile und setzt an derselben Stelle fort; danach beim
 * naechsten Oeffnen von Karten. Erst die fertig entpackte Datei bekommt die Endung .map, halbe sieht die Karte nie.
 */
public final class Laden extends Service {
    static final String BASIS = "https://ftp.gwdg.de/pub/misc/openstreetmap/openandromaps/mapsV5/";
    static final int GEDULD = 60;                  // so oft im Abstand von 30 s auf WLAN warten
    static final long LUFT = 300L << 20;           // so viel Speicher bleibt frei
    static final int WARTET = 0, LAEDT = 1, ENTPACKT = 2;

    /** Gebiet aus assets/gebiete.txt. */
    static final class Gebiet {
        final String pfad, name; final long zip, gross; final double sued, west, nord, ost;
        Gebiet(String zeile) {
            String[] t = zeile.split("\t"), r = t[3].split(" ");
            pfad = t[0]; name = pfad.substring(pfad.indexOf('/') + 1);
            zip = Long.parseLong(t[1]); gross = Long.parseLong(t[2]);
            sued = Double.parseDouble(r[0]); west = Double.parseDouble(r[1]); nord = Double.parseDouble(r[2]); ost = Double.parseDouble(r[3]);
        }
        boolean enthaelt(double la, double lo) { return la >= sued && la <= nord && lo >= west && lo <= ost; }
        double flaeche() { return (nord - sued) * (ost - west); }
        String ordner() { return pfad.substring(0, pfad.indexOf('/')); }
    }

    // Stand fuer die Liste in Karten (gleicher Prozess)
    static volatile String aktuell = "";           // Pfad der Karte, die gerade dran ist
    static volatile int zustand = WARTET, prozent;
    static volatile String fehler = "";            // letzter Fehler, bis ihn jemand gesehen hat
    static volatile Runnable geaendert;            // Karten: Liste auffrischen
    static volatile Runnable fertig;               // Karten: neue Datei einlesen

    private volatile boolean aus;
    private Thread arbeit;
    private int start; // letzter Start: beendet wird nur, wenn seitdem keiner dazukam

    // ---------- Reihe (bleibt ueber einen Neustart erhalten) ----------

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("laden", MODE_PRIVATE); }

    static synchronized List<Gebiet> reihe(Context c) {
        List<Gebiet> l = new ArrayList<>();
        for (String z : p(c).getString("reihe", "").split("\n")) if (!z.isEmpty()) try { l.add(new Gebiet(z)); } catch (RuntimeException ignored) { }
        return l;
    }

    private static synchronized void schreibe(Context c, List<Gebiet> l) {
        StringBuilder s = new StringBuilder();
        for (Gebiet g : l) s.append(String.format(Locale.ROOT, "%s\t%d\t%d\t%f %f %f %f\n", g.pfad, g.zip, g.gross, g.sued, g.west, g.nord, g.ost));
        p(c).edit().putString("reihe", s.toString()).commit();
    }

    static void dazu(Context c, Gebiet g) {
        synchronized (Laden.class) {
            List<Gebiet> l = reihe(c);
            for (Gebiet x : l) if (x.pfad.equals(g.pfad)) return;
            l.add(g);
            schreibe(c, l);
        }
        weiter(c);
    }

    static void weg(Context c, String pfad) {
        synchronized (Laden.class) {
            List<Gebiet> l = reihe(c);
            for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).pfad.equals(pfad)) l.remove(i);
            schreibe(c, l);
        }
        // laeuft sie gerade, merkt es der Dienst beim naechsten Block und raeumt selbst auf
        if (!aktuell.equals(pfad)) { zip(pfad).delete(); halb(pfad).delete(); }
    }

    private static boolean gewollt(Context c, String pfad) {
        for (Gebiet g : reihe(c)) if (g.pfad.equals(pfad)) return true;
        return false;
    }

    /** Den Dienst starten, wenn noch etwas aussteht. */
    static void weiter(Context c) {
        // Reste, zu denen nichts mehr aussteht (etwa nach entzogenem Speicherzugriff)
        File[] reste = Offline.ORDNER.listFiles((o, n) -> n.endsWith(".zip.part") || n.endsWith(".map.part"));
        if (reste != null) for (File f : reste) {
            boolean noetig = aktuell.length() > 0 && f.getName().startsWith(name(aktuell) + ".");
            for (Gebiet g : reihe(c)) noetig |= f.getName().startsWith(name(g.pfad) + ".");
            if (!noetig) f.delete();
        }
        if (!reihe(c).isEmpty()) c.startForegroundService(new Intent(c, Laden.class));
    }

    static File zip(String pfad) { return new File(Offline.ORDNER, name(pfad) + ".zip.part"); }
    static File halb(String pfad) { return new File(Offline.ORDNER, name(pfad) + ".map.part"); }
    static File karte(String pfad) { return new File(Offline.ORDNER, name(pfad) + ".map"); }
    private static String name(String pfad) { return pfad.substring(pfad.indexOf('/') + 1); }

    // ---------- Dienst ----------

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public synchronized int onStartCommand(Intent i, int f, int id) {
        start = id;
        startForeground(1, notiz(getString(R.string.maps_loading), -1));
        if (arbeit == null) { arbeit = new Thread(this::arbeite, "laden"); arbeit.start(); }
        return START_STICKY;
    }

    @Override public void onDestroy() { aus = true; if (arbeit != null) arbeit.interrupt(); super.onDestroy(); }

    private void arbeite() {
        PowerManager.WakeLock wach = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "karten:laden");
        WifiManager.WifiLock funk = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL, "karten:laden");
        int gewartet = 0;
        while (!aus) {
            Gebiet g;
            synchronized (this) {   // zusammen mit onStartCommand: keine neue Karte geht zwischen Pruefen und Beenden verloren
                List<Gebiet> l = reihe(this);
                if (l.isEmpty() || gewartet >= GEDULD) { arbeit = null; aktuell = ""; melde(WARTET, 0); stopForeground(true); stopSelf(start); return; }
                g = l.get(0);
            }
            if (!g.pfad.equals(aktuell)) { aktuell = g.pfad; melde(WARTET, 0); }
            wach.acquire(); funk.acquire();
            long vorher = zip(g.pfad).length();
            try {
                hole(g);
                entpacke(g);
                weg(this, g.pfad);
                gewartet = 0;
                Runnable r = fertig;
                if (r != null) r.run();
            } catch (Abbruch e) {           // geht nicht oder ist nicht mehr gewollt: weiter mit der naechsten
                if (e.getMessage() != null) fehler = e.getMessage();
                weg(this, g.pfad);
            } catch (Exception e) {         // Netz weg: spaeter an derselben Stelle weiter
                if (voll(e)) {              // Speicher voll: Warten hilft nicht, Platz wieder freigeben
                    fehler = getString(R.string.maps_no_space);
                    weg(this, g.pfad);
                    continue;               // finally raeumt die halben Dateien weg
                }
                android.util.Log.i("Karten", "Laden wartet: " + e);
                gewartet = zip(g.pfad).length() > vorher ? 1 : gewartet + 1;
                melde(WARTET, prozent);
            } finally {
                if (!gewollt(this, g.pfad)) { zip(g.pfad).delete(); halb(g.pfad).delete(); aktuell = ""; melde(WARTET, 0); }
                funk.release(); wach.release();
            }
            if (zustand == WARTET && gewartet > 0 && gewollt(this, g.pfad)) try { Thread.sleep(30000); } catch (InterruptedException e) { return; }
        }
    }

    private static boolean voll(Throwable t) {
        for (; t != null; t = t.getCause())
            if (t instanceof android.system.ErrnoException && ((android.system.ErrnoException) t).errno == android.system.OsConstants.ENOSPC) return true;
        return false;
    }

    private static final class Abbruch extends Exception { Abbruch(String m) { super(m); } }

    private Network wlan() {
        ConnectivityManager m = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        for (Network n : m.getAllNetworks()) {
            NetworkCapabilities k = m.getNetworkCapabilities(n);
            if (k != null && k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) return n;   // Hotspot eines Handys: das waeren Mobildaten
        }
        return null;
    }

    private void hole(Gebiet g) throws Exception {
        File z = zip(g.pfad);
        if ((!Offline.ORDNER.isDirectory() && !Offline.ORDNER.mkdirs()) || !Offline.ORDNER.canWrite()
            || checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) throw new Abbruch(getString(R.string.maps_no_storage));
        String kennung = p(this).getString("kennung " + g.pfad, "");
        long da = kennung.isEmpty() ? 0 : z.length();
        Network n = wlan();
        if (n == null) throw new IOException("kein WLAN");
        HttpURLConnection c = (HttpURLConnection) n.openConnection(new URL(BASIS + g.pfad + ".zip"));
        try {
            c.setRequestProperty("User-Agent", MainActivity.UA);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setConnectTimeout(15000); c.setReadTimeout(30000);
            if (da > 0) { c.setRequestProperty("Range", "bytes=" + da + "-"); c.setRequestProperty("If-Range", kennung); }
            int code = c.getResponseCode();
            if (code == 416 && da > 0) { pruefeLaenge(c, da); return; }   // schon ganz da
            if (code == 404 || code == 410) throw new Abbruch(getString(R.string.maps_gone));
            if (code != 200 && code != 206) throw new IOException("HTTP " + code);
            if (code == 200) da = 0;   // von vorn: neu, oder auf dem Server liegt inzwischen eine andere Fassung
            long rest = c.getContentLengthLong(), ganz = da + rest;
            if (rest < 0) throw new IOException("Laenge fehlt");
            // Platz fuer den Rest des ZIP und die entpackte Karte; die Liste kann etwas aelter sein als die Karte
            if (Offline.ORDNER.getUsableSpace() < rest + Math.max(g.gross, ganz * 3 / 2) + LUFT) throw new Abbruch(getString(R.string.maps_no_space));
            String neu = c.getHeaderField("ETag");
            p(this).edit().putString("kennung " + g.pfad, neu == null || neu.startsWith("W/") ? "" : neu).commit();
            try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(z, da > 0)) {
                byte[] b = new byte[65536];
                long geschafft = da, geprueft = 0; int k;
                melde(LAEDT, (int) (geschafft * 100 / ganz));
                while ((k = in.read(b)) > 0) {
                    o.write(b, 0, k);
                    geschafft += k;
                    if (geschafft - geprueft > 1 << 20) {
                        geprueft = geschafft;
                        if (aus) throw new IOException("beendet");
                        if (!gewollt(this, g.pfad)) throw new Abbruch(null);
                        int v = (int) (geschafft * 100 / ganz);
                        if (v != prozent) melde(LAEDT, v);
                    }
                }
                if (geschafft != ganz) throw new IOException("abgebrochen bei " + geschafft + " von " + ganz);
            }
        } finally { c.disconnect(); }
    }

    /** 416 heisst nur „hinter dem Ende“: stimmt die Laenge nicht genau, faengt das Laden von vorn an. */
    private void pruefeLaenge(HttpURLConnection c, long da) throws IOException {
        String r = c.getHeaderField("Content-Range");
        if (r != null && r.endsWith("/" + da)) return;
        zip(aktuell).delete();
        throw new IOException("falsche Laenge");
    }

    /** Die Pruefsumme im ZIP deckt die ganze Karte ab; stimmt sie nicht, muss man neu laden (von selbst liefe es sonst im Kreis). */
    private void entpacke(Gebiet g) throws Exception {
        File z = zip(g.pfad), h = halb(g.pfad);
        long ganz = z.length();
        melde(ENTPACKT, 0);
        boolean gut = false;
        try (FileInputStream roh = new FileInputStream(z); ZipInputStream in = new ZipInputStream(new BufferedInputStream(roh, 65536))) {
            for (ZipEntry e; !gut && (e = in.getNextEntry()) != null; ) {
                if (!e.getName().endsWith(".map")) continue;
                try (FileOutputStream fo = new FileOutputStream(h); OutputStream o = new BufferedOutputStream(fo, 65536)) {
                    byte[] b = new byte[65536];
                    long geprueft = 0, n = 0; int k;
                    while ((k = in.read(b)) > 0) {
                        o.write(b, 0, k);
                        n += k;
                        if (n - geprueft > 4 << 20) {
                            geprueft = n;
                            if (aus) throw new java.io.InterruptedIOException("beendet");
                            if (!gewollt(this, g.pfad)) throw new Abbruch(null);
                            int v = (int) (roh.getChannel().position() * 100 / ganz);
                            if (v != prozent) melde(ENTPACKT, v);
                        }
                    }
                    o.flush(); fo.getFD().sync();
                }
                gut = true;
            }
        } catch (java.util.zip.ZipException e) { gut = false; }
        catch (java.io.EOFException e) { gut = false; }
        if (!gut) { z.delete(); h.delete(); throw new Abbruch(getString(R.string.maps_broken)); }
        if (!h.renameTo(karte(g.pfad))) throw new Abbruch(getString(R.string.maps_no_storage));
        z.delete();
        p(this).edit().remove("kennung " + g.pfad).commit();
    }

    private void melde(int z, int v) {
        zustand = z; prozent = v;
        if (!aktuell.isEmpty()) {
            String n = name(aktuell);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, notiz(n, z == WARTET ? -1 : v));
        }
        Runnable r = geaendert;
        if (r != null) r.run();
    }

    private Notification notiz(String titel, int v) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel("laden") == null) {
            NotificationChannel ch = new NotificationChannel("laden", getString(R.string.maps_offline), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        return new Notification.Builder(this, "laden")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentTitle(titel)
            .setContentText(v < 0 ? getString(R.string.maps_waiting) : v + " %")
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0))
            .setOngoing(true)
            .build();
    }
}
