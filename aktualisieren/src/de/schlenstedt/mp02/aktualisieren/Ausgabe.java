package de.schlenstedt.mp02.aktualisieren;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.provider.Settings;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * Eine Ausgabe von kuckuck: die Liste aktualisieren.txt neben den Paketen im GitHub-Release (release/liste.sh schreibt sie).
 *   kuckuck 1                              Stufe des Formats; ist sie hoeher als STUFE, braucht die Ausgabe den Computer
 *   version 2.3
 *   app <paket> <datei> <bytes> <sha256>   je App eine Zeile
 * Was neu ist, entscheidet allein die Pruefsumme der aufgespielten Datei. Darum laesst sich ein abgebrochener
 * Durchgang einfach fortsetzen, und eine zurueckgenommene Aenderung ist nur eine weitere Ausgabe.
 */
final class Ausgabe {
    static final String QUELLE = "https://github.com/moschle/kuckuck/releases";
    static final int STUFE = 1;
    static final long GROESSTE = 60L << 20;

    static final class App { String paket, datei, sha; long bytes; File lokal; }

    static final class NurComputer extends IOException { NurComputer() { super("stufe"); } }
    static final class Falsch extends IOException { Falsch(String s) { super(s); } }

    interface Stand { void geladen(long bytes); boolean abgebrochen(); }

    String version;
    final List<App> apps = new ArrayList<>();

    static Ausgabe lies(String text) throws IOException {
        Ausgabe a = new Ausgabe();
        boolean kopf = false;
        for (String zeile : text.split("\r?\n")) {
            String[] t = zeile.trim().split("\\s+");
            if (!kopf) {
                if (t.length != 2 || !t[0].equals("kuckuck") || !t[1].matches("\\d{1,4}")) throw new Falsch("kopf");
                if (Integer.parseInt(t[1]) > STUFE) throw new NurComputer();
                kopf = true;
            } else if (t[0].equals("version") && t.length == 2 && t[1].matches("[0-9]+(\\.[0-9]+)*")) a.version = t[1];
            else if (t[0].equals("app")) {
                if (t.length != 5 || !t[1].matches("[a-zA-Z0-9_.]+") || !t[2].matches("[a-z0-9_-]+\\.apk")
                    || !t[3].matches("[0-9]{1,9}") || !t[4].matches("[0-9a-f]{64}")) throw new Falsch("zeile");
                App x = new App();
                x.paket = t[1]; x.datei = t[2]; x.bytes = Long.parseLong(t[3]); x.sha = t[4];
                if (x.bytes > GROESSTE) throw new Falsch("groesse");
                a.apps.add(x);
            }
        }
        if (a.version == null || a.apps.isEmpty()) throw new Falsch("leer");
        return a;
    }

    /** Apps dieser Ausgabe, die auf dem Telefon sind und anders aussehen. Reihenfolge der Liste, diese App zuletzt. */
    List<App> neue(Context c) throws IOException {
        List<App> l = new ArrayList<>();
        App selbst = null;
        for (App a : apps) {
            String da;
            try { da = c.getPackageManager().getApplicationInfo(a.paket, 0).sourceDir; }
            catch (PackageManager.NameNotFoundException e) { continue; }
            if (a.sha.equals(sha(new File(da)))) continue;
            if (a.paket.equals(c.getPackageName())) selbst = a; else l.add(a);
        }
        if (selbst != null) l.add(selbst);
        return l;
    }

    // ---------- Netz ----------

    static HttpURLConnection hole(String adresse) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(adresse).openConnection();
        h.setConnectTimeout(15000); h.setReadTimeout(20000);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "kuckuck");   // sonst nennt Android hier Modell und Fassung des Telefons
        int code = h.getResponseCode();
        if (code != 200) { h.disconnect(); throw new IOException("HTTP " + code); }
        return h;
    }

    static String text(String adresse) throws IOException {
        HttpURLConnection h = hole(adresse);
        try (InputStream in = h.getInputStream()) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > 100000) throw new Falsch("zu lang"); }
            return new String(o.toByteArray(), "UTF-8");
        } finally { h.disconnect(); }
    }

    /** Laedt eine App und prueft Groesse, Pruefsumme, Paketnamen und Signatur. Was nicht stimmt, wird geloescht. */
    static void lade(Context c, String ordner, App a, File ziel, Stand s) throws IOException {
        boolean gut = false;
        HttpURLConnection h = hole(ordner + a.datei);
        try {
            MessageDigest m = sha256();
            long n = 0;
            try (InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(ziel)) {
                byte[] b = new byte[32768];
                for (int k; (k = in.read(b)) > 0; ) {
                    if (s.abgebrochen()) throw new IOException("abgebrochen");
                    n += k;
                    if (n > a.bytes) throw new Falsch("groesse");
                    m.update(b, 0, k); o.write(b, 0, k);
                    s.geladen(k);
                }
            }
            if (n < a.bytes) throw new IOException("unvollstaendig");
            if (!hex(m.digest()).equals(a.sha)) throw new Falsch("pruefsumme");
            if (!vonUns(c, ziel, a.paket)) throw new Falsch("signatur");
            a.lokal = ziel;
            gut = true;
        } finally {
            h.disconnect();
            if (!gut && !ziel.delete()) ziel.deleteOnExit();
        }
    }

    /** Android prueft die Signatur beim Aufspielen selbst; hier faellt eine fremde Datei schon vor der Nachfrage auf. */
    @SuppressWarnings("deprecation")
    static boolean vonUns(Context c, File f, String paket) {
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo neu = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNATURES);
            PackageInfo wir = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES);
            return neu != null && paket.equals(neu.packageName) && neu.signatures != null && neu.signatures.length > 0
                && new HashSet<Signature>(Arrays.asList(neu.signatures)).equals(new HashSet<Signature>(Arrays.asList(wir.signatures)));
        } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    // ---------- Pruefsumme, Version ----------

    static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    static String sha(File f) throws IOException {
        MessageDigest m = sha256();
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) m.update(b, 0, n);
        }
        return hex(m.digest());
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x & 0xff));
        return s.toString();
    }

    /** Aufgespielte Version, wie der Assistent sie eintraegt; null, wenn die Apps einzeln aufs Telefon kamen. */
    static String hat(Context c) { return Settings.Global.getString(c.getContentResolver(), "mp02_version"); }

    /** Danach verschwindet der Hinweis im Statusmenue. Ohne das Recht vom Assistenten bleibt der Eintrag, wie er ist. */
    static void merken(Context c, String v) {
        try { if (!v.equals(hat(c))) Settings.Global.putString(c.getContentResolver(), "mp02_version", v); } catch (SecurityException ignored) { }
    }

    /** Ist a aelter als b? */
    static boolean aelter(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? zahl(x[i]) : 0, q = i < y.length ? zahl(y[i]) : 0;
            if (p != q) return p < q;
        }
        return false;
    }
    private static int zahl(String s) { try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; } }
}
