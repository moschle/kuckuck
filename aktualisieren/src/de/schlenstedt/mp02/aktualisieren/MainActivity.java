package de.schlenstedt.mp02.aktualisieren;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Fortschritt;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Holt eine neue Ausgabe von kuckuck ueber das WLAN, ohne Computer. Nur auf Knopfdruck: oeffnen sucht, Punkt laedt.
 * Erst wird alles geladen und geprueft, dann fragt Android bei jeder App einzeln nach (Installieren).
 * Bricht etwas ab, behaelt jede noch nicht erneuerte App ihre alte Fassung; der naechste Durchgang macht dort weiter.
 * Tasten: hoch/runter · Punkt · Zurueck bricht das Laden ab.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final String AKTION = "de.schlenstedt.mp02.aktualisieren.STAND";
    static final int AKKU = 50;                 // darunter schalten alte MP02-Akkus unter Last ab
    static final long GEDULD_MS = 45000;        // danach steht da, dass es noch dauert (grosse Apps uebersetzt Android beim Aufspielen)
    static final long GRENZE_MS = 300000;       // erst danach gilt Android als stehen geblieben
    static final long BLICK_MS = 5000;

    Punkt.Liste liste;
    Fortschritt balken;
    final Handler h = new Handler(Looper.getMainLooper());
    Ausgabe ausgabe;
    List<Ausgabe.App> neue = new ArrayList<>();
    volatile int lauf;                          // jeder neue Schritt macht aeltere Threads ungueltig
    int nr = -1;                                // App, die gerade aufgespielt wird
    volatile int sitzung = -1;                  // ihre Sitzung; gesetzt vom Thread, der sie anlegt
    long wartetSeit;
    boolean sitzungWeg;
    boolean laedt, erlaubnisOffen;

    final BroadcastReceiver stand = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { gemeldet(i); }
    };
    final Runnable zuLange = this::dauert;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        liste.grund = Punkt.SCHWARZ;
        balken = new Fortschritt(this);
        registerReceiver(stand, new IntentFilter(AKTION), getPackageName() + ".STAND", null);
        aufraeumen();
        String fertig = b == null ? fertig(getIntent()) : null;
        if (fertig != null) zeigen(getString(R.string.done, fertig), getString(R.string.quit), "ende"); else suchen();
    }

    /** Noch offen vom letzten Mal und wieder aufgerufen: neu suchen, ausser es laeuft gerade etwas. */
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String fertig = fertig(i);
        if (fertig != null) { zeigen(getString(R.string.done, fertig), getString(R.string.quit), "ende"); return; }
        Punkt.Item it = liste.getParent() != null && !laedt && nr < 0 ? liste.current() : null;
        if (it != null && ("ende".equals(it.tag) || "suchen".equals(it.tag))) suchen();
    }

    /** Von Erneuert: diese Version ist aufgespielt. Der Aufruf kann von jeder App kommen, darum zaehlt nur, was wirklich eingetragen ist. */
    String fertig(Intent i) {
        String v = i.getStringExtra("fertig");
        return v != null && v.matches("[0-9.]{1,20}") && v.equals(Ausgabe.hat(this)) ? v : null;
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        if (erlaubnisOffen) { erlaubnisOffen = false; if (getPackageManager().canRequestPackageInstalls()) laden(); }
    }

    @Override protected void onDestroy() { lauf++; h.removeCallbacksAndMessages(null); unregisterReceiver(stand); super.onDestroy(); }

    // ---------- Suchen ----------

    void suchen() {
        laedt = false; nr = -1;
        if (!wlan()) { zeigen(getString(R.string.no_wifi), getString(R.string.again), "suchen"); return; }
        final int ich = ++lauf;
        leer(getString(R.string.searching));
        new Thread(() -> {
            String fehler = null; Ausgabe a = null; List<Ausgabe.App> n = new ArrayList<>();
            try {
                a = Ausgabe.lies(Ausgabe.text(Ausgabe.QUELLE + "/latest/download/aktualisieren.txt"));
                String hat = Ausgabe.hat(this);
                if (hat == null || !Ausgabe.aelter(a.version, hat)) n = a.neue(this);
            } catch (Ausgabe.NurComputer e) { fehler = getString(R.string.computer);
            } catch (Ausgabe.Falsch e) { fehler = getString(R.string.bad_list);
            } catch (IOException e) { fehler = getString(e.getMessage() != null && e.getMessage().startsWith("HTTP 404") ? R.string.computer : R.string.no_connection); }
            final String f = fehler; final Ausgabe x = a; final List<Ausgabe.App> l = n;
            h.post(() -> { if (ich == lauf) gefunden(f, x, l); });
        }).start();
    }

    void gefunden(String fehler, Ausgabe a, List<Ausgabe.App> l) {
        if (fehler != null) { zeigen(fehler, getString(R.string.again), "suchen"); return; }
        ausgabe = a; neue = l;
        if (l.isEmpty()) {
            String hat = Ausgabe.hat(this);
            if (hat != null && Ausgabe.aelter(hat, a.version)) Ausgabe.merken(this, a.version);
            zeigen(getString(R.string.up_to_date), getString(R.string.quit), "ende");
            return;
        }
        long b = 0;
        for (Ausgabe.App x : l) b += x.bytes;
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.install_version, a.version),
            getResources().getQuantityString(R.plurals.apps_size, l.size(), l.size(), String.format(Locale.getDefault(), "%.1f", b / 1e6)), "laden"));
        for (Ausgabe.App x : l) it.add(new Punkt.Item(name(x), null, ""));
        zeig(liste);
        liste.set(it, 0);
    }

    // ---------- Laden ----------

    void laden() {
        int akku = akku();
        if (akku >= 0 && akku < AKKU) { zeigen(getString(R.string.battery_low, AKKU), getString(R.string.again), "suchen"); return; }
        if (!wlan()) { zeigen(getString(R.string.no_wifi), getString(R.string.again), "suchen"); return; }
        if (!getPackageManager().canRequestPackageInstalls()) { zeigen(getString(R.string.allow_first), getString(R.string.allow), "erlauben"); return; }
        final int ich = ++lauf;
        final List<Ausgabe.App> l = neue;
        final String ordner = Ausgabe.QUELLE + "/download/v" + ausgabe.version + "/";
        long g = 0;
        for (Ausgabe.App x : l) g += x.bytes;
        final long gesamt = Math.max(1, g);
        laedt = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        zeig(balken);
        balken.zeige(getString(R.string.downloading), 0, 10, getString(R.string.n_of_m, 1, l.size()), true);
        new Thread(() -> {
            String fehler = null;
            final long[] da = {0};
            final int[] zuletzt = {-1};
            try {
                for (int i = 0; i < l.size() && ich == lauf; i++) {
                    final int n = i + 1;
                    Ausgabe.lade(this, ordner, l.get(i), new File(getCacheDir(), l.get(i).datei), new Ausgabe.Stand() {
                        @Override public void geladen(long b) {
                            da[0] += b;
                            int z = (int) (da[0] * 10 / gesamt);
                            if (z * 100 + n == zuletzt[0]) return;
                            zuletzt[0] = z * 100 + n;
                            h.post(() -> { if (ich == lauf) balken.zeige(getString(R.string.downloading), z, 10, getString(R.string.n_of_m, n, l.size()), true); });
                        }
                        @Override public boolean abgebrochen() { return ich != lauf; }
                    });
                }
            } catch (Ausgabe.Falsch e) { fehler = getString(R.string.bad_file);
            } catch (IOException e) { fehler = getString(R.string.no_connection); }
            final String f = fehler;
            h.post(() -> {
                if (ich != lauf) return;
                laedt = false;
                if (f != null) { aufraeumen(); ende(f); }
                else zeigen(getString(R.string.will_ask), getString(R.string.start), "aufspielen");
            });
        }).start();
    }

    // ---------- Aufspielen ----------

    void naechste(int i) {
        nr = i;
        if (i >= neue.size()) { aufraeumen(); Ausgabe.merken(this, ausgabe.version); ende(null); return; }
        final Ausgabe.App a = neue.get(i);
        final boolean selbst = a.paket.equals(getPackageName());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        zeig(balken);
        balken.zeige(name(a), i, neue.size(), getString(R.string.n_of_m, i + 1, neue.size()), true);
        final int ich = ++lauf;
        new Thread(() -> {
            int nummer = -1;
            PackageInstaller pi = getPackageManager().getPackageInstaller();
            try {
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(a.paket);
                p.setSize(a.bytes);
                nummer = pi.createSession(p);
                try (PackageInstaller.Session s = pi.openSession(nummer)) {
                    try (InputStream in = new FileInputStream(a.lokal); OutputStream o = s.openWrite("app", 0, a.bytes)) {
                        byte[] b = new byte[65536];
                        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                        s.fsync(o);
                    }
                    if (ich != lauf) { s.abandon(); return; }
                    if (selbst) getSharedPreferences("stand", 0).edit().putString("fertig", ausgabe.version).commit();
                    sitzung = nummer;
                    s.commit(PendingIntent.getBroadcast(this, nummer, new Intent(AKTION).setPackage(getPackageName()), PendingIntent.FLAG_UPDATE_CURRENT).getIntentSender());
                }
            } catch (IOException | RuntimeException e) {
                h.post(() -> { if (ich == lauf) ende(getString(R.string.not_installed, name(a))); });
            }
        }).start();
    }

    /** Antwort von Android: erst die Nachfrage, dann das Ergebnis. */
    void gemeldet(Intent i) {
        if (nr < 0 || nr >= neue.size() || i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -2) != sitzung) return;
        h.removeCallbacks(zuLange);
        int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent frage = i.getParcelableExtra(Intent.EXTRA_INTENT);
            fragen(frage, lauf, 16);
            return;
        }
        if (s == PackageInstaller.STATUS_SUCCESS) { naechste(nr + 1); return; }
        getSharedPreferences("stand", 0).edit().remove("fertig").apply();
        ende(getString(s == PackageInstaller.STATUS_FAILURE_ABORTED ? R.string.stopped
            : s == PackageInstaller.STATUS_FAILURE_STORAGE ? R.string.no_space : R.string.not_installed, name(neue.get(nr))));
    }

    /**
     * Am MP02 stellt der Helfer in Androids Nachfrage die Auswahl auf „Installieren“ (siehe Nachfrage im Helfer), sonst waere
     * sie dort nicht zu bestaetigen. Hat er sich eben selbst erneuert, ist sein Dienst erst nach ein paar Sekunden wieder da.
     */
    void fragen(Intent frage, int ich, int versuche) {
        if (ich != lauf) return;
        if (!Punkt.MP02) { oeffne(frage); return; }
        sendOrderedBroadcast(new Intent("de.schlenstedt.mp02.helfer.NACHFRAGE").setPackage("de.schlenstedt.mp02.helfer").putExtra("name", nameNeu(neue.get(nr))), null, new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (ich != lauf) return;
                if (getResultCode() == RESULT_OK) oeffne(frage);
                else if (versuche > 0) h.postDelayed(() -> fragen(frage, ich, versuche - 1), 1000);
                else { ende(getString(R.string.no_helper)); aufraeumen(); }
            }
        }, h, RESULT_CANCELED, null, null);
    }

    void oeffne(Intent frage) {
        try { startActivity(frage); } catch (RuntimeException e) { ende(getString(R.string.not_installed, name(neue.get(nr)))); }
    }

    /**
     * Nach der Nachfrage wieder vorn und noch keine Antwort. Gibt es die Sitzung noch, arbeitet Android daran: das steht dann da.
     * Ist sie weg oder dauert es viel zu lange, haengt der Bildschirm nicht fest.
     */
    void dauert() {
        if (nr < 0 || nr >= neue.size()) return;
        boolean da = getPackageManager().getPackageInstaller().getSessionInfo(sitzung) != null;
        if (!da && sitzungWeg || SystemClock.uptimeMillis() - wartetSeit > GRENZE_MS) { ende(getString(R.string.no_answer)); return; }
        sitzungWeg = !da;   // die Antwort kann noch unterwegs sein: einmal mehr hinsehen
        if (da) balken.zeige(name(neue.get(nr)), nr, neue.size(), getString(R.string.still_working), true);
        h.postDelayed(zuLange, BLICK_MS);
    }

    @Override public void onWindowFocusChanged(boolean da) {
        super.onWindowFocusChanged(da);
        h.removeCallbacks(zuLange);
        if (da && nr >= 0 && nr < neue.size()) { wartetSeit = SystemClock.uptimeMillis(); sitzungWeg = false; h.postDelayed(zuLange, GEDULD_MS); }
    }

    /** Fertig (grund null) oder stehen geblieben; ein neuer Durchgang macht beim Rest weiter. */
    void ende(String grund) {
        lauf++; laedt = false; nr = -1; sitzung = -1;
        h.removeCallbacks(zuLange);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (grund == null) zeigen(getString(R.string.done, ausgabe.version), getString(R.string.quit), "ende");
        else zeigen(grund, getString(R.string.again), "suchen");
    }

    /** Geladene Dateien und liegen gebliebene Sitzungen eines frueheren Durchgangs. */
    void aufraeumen() {
        File[] f = getCacheDir().listFiles();
        if (f != null) for (File x : f) if (x.getName().endsWith(".apk") && !x.delete()) x.deleteOnExit();
        PackageInstaller pi = getPackageManager().getPackageInstaller();
        for (PackageInstaller.SessionInfo s : pi.getMySessions())
            try { pi.abandonSession(s.getSessionId()); } catch (RuntimeException ignored) { }
    }

    // ---------- Anzeige und Tasten ----------

    void zeig(View v) { if (v.getParent() == null) setContentView(v); v.requestFocus(); }

    void leer(String s) { zeig(liste); liste.set(new ArrayList<>(), 0); liste.status(s); }

    /** Ein Satz und darunter, was die Punkt-Taste tut. */
    void zeigen(String satz, String tun, String tag) {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        zeig(liste);
        liste.status("");
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(tun, satz, tag));   // die Unterzeile darf zwei Zeilen lang sein
        liste.set(it, 0);
    }

    String name(Ausgabe.App a) {
        PackageManager pm = getPackageManager();
        try { return pm.getApplicationInfo(a.paket, 0).loadLabel(pm).toString(); } catch (PackageManager.NameNotFoundException e) { return a.paket; }
    }

    /** Name, wie ihn Androids Nachfrage zeigt: aus der neuen Datei, er kann sich geaendert haben. */
    String nameNeu(Ausgabe.App a) {
        PackageManager pm = getPackageManager();
        PackageInfo p = a.lokal == null ? null : pm.getPackageArchiveInfo(a.lokal.getPath(), 0);
        if (p == null) return name(a);
        p.applicationInfo.sourceDir = p.applicationInfo.publicSourceDir = a.lokal.getPath();
        return p.applicationInfo.loadLabel(pm).toString();
    }

    boolean wlan() {
        ConnectivityManager c = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        Network n = c.getActiveNetwork();
        NetworkCapabilities k = n == null ? null : c.getNetworkCapabilities(n);
        return k != null && (k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || k.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
    }

    int akku() {
        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return i == null ? -1 : i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        boolean inListe = liste.getParent() != null;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: if (inListe) liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (inListe) liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                Punkt.Item it = inListe ? liste.current() : null;
                if (it == null) return true;
                switch (String.valueOf(it.tag)) {
                    case "suchen": suchen(); break;
                    case "laden": laden(); break;
                    case "aufspielen": naechste(0); break;
                    case "ende": finish(); break;
                    case "erlauben":
                        erlaubnisOffen = true;
                        try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
                        catch (RuntimeException x) { erlaubnisOffen = false; zeigen(getString(R.string.computer), getString(R.string.quit), "ende"); }
                        break;
                    default: break;
                }
                return true;
            }
            case KeyEvent.KEYCODE_BACK:
                if (laedt) { ende(getString(R.string.cancelled)); aufraeumen(); } else finish();
                return true;
            default: return super.onKeyDown(c, e);
        }
    }
}
