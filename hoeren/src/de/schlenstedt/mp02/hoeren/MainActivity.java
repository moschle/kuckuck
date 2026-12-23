package de.schlenstedt.mp02.hoeren;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Zeichen;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hoeren: Hoerbuecher und Podcasts. Listen wie im Punkt-Menue.
 * Listen: hoch/runter, Punkt oeffnen, Zurueck. Podcasts: * neu laden, # Folge laden.
 * Player: Punkt/5 Start-Pause, 4/6 voriger/naechster Titel oder Kapitel (Datei oder Kapitel in einer M4B), 1/3 30 s zurueck/vor, 7/9 Tempo, 8 Schlaftimer, hoch/runter Lautstaerke.
 * Von aussen: Extra „schlaf“ (Minuten) = zuletzt Gehoertes weiterspielen mit Schlaf-Timer (Schlafenszeit im Wecker).
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final int HOME = 0, BOOKS = 1, FEEDS = 2, EPS = 3, PLAYER = 4, RADIO = 5, MUSIK = 6;

    float k;
    de.schlenstedt.mp02.ui.Lautstaerke laut;   // hoch/runter im Player: Punkts Zahl statt Androids Anzeige
    int screen = HOME;
    final int[] sel = {-1, -1, -1, -1, -1, -1, -1}; // je Liste, ohne die Zeile mit dem laufenden Titel (-1 = ganz oben)
    int laufend;           // 1, wenn oben in der gezeigten Liste der laufende Titel steht
    String gezeigt = "";   // dessen Stand (Titel, laeuft oder Pause)
    boolean gesperrt;      // Player ueber der Sperre: von hier aus geht es nur zurueck zur Sperre
    boolean zuletzt;       // zuletzt Gehoertes bereitlegen, sobald Dienst und Bibliothek da sind
    int zurueck = HOME;    // Liste, aus der der Player geoeffnet wurde
    boolean draussen;      // Player von ausserhalb geoeffnet (Startbildschirm, Benachrichtigung): Zurueck verlaesst die App
    // Bibliothek einmal im Hintergrund lesen und behalten; neu nur, wenn sich die Ordner oder feeds.json geaendert haben
    List<Lib.Track> books = new ArrayList<>(), albums = new ArrayList<>(), radio = new ArrayList<>();
    List<Lib.Feed> feeds = new ArrayList<>();
    boolean geladen;
    final ExecutorService io = Executors.newSingleThreadExecutor();
    long booksStand = -1, albumsStand = -1, feedsStand = -1; // nur im io-Thread
    // Dienst binden, solange die App sichtbar ist (Android 8 beendet sonst einen pausierten Dienst im Hintergrund)
    boolean gebunden;
    int versuche;
    int einschlafen; // Minuten Schlaf-Timer fuer „Einschlafen mit Hörbuch“, 0 = nichts zu tun
    final Runnable nochmal = this::openSel;
    final ServiceConnection verbindung = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) { if (screen == PLAYER) player.invalidate(); einschlafen(); zuletzt(); }
        @Override public void onServiceDisconnected(ComponentName n) { }
    };
    Lib.Feed feed;
    volatile boolean busy;
    SharedPreferences pos;
    Punkt.Liste liste;
    Player player;
    final Handler h = new Handler();
    final Runnable redraw = new Runnable() {
        @Override public void run() {
            // Nur der Player braucht eine laufende Anzeige; Listen zeichnen nur bei Tastendruck oder wenn der Titel wechselt
            if (screen == PLAYER) player.invalidate(); else titelNeu();
            h.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Lib.einzelneTitel = getString(R.string.single_tracks);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        k = Punkt.scale(this);
        pos = getSharedPreferences("pos", MODE_PRIVATE);
        liste = new Punkt.Liste(this);
        player = new Player(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(player);
        setContentView(root);
        laut = de.schlenstedt.mp02.ui.Lautstaerke.ueber(this);
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        Laden.plan(this);
        go(HOME);
        if (b == null) ankommen(getIntent());
        einschlafen = getIntent().getIntExtra("schlaf", 0);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        ankommen(i);
        einschlafen = i.getIntExtra("schlaf", 0);
        einschlafen();
    }

    /** Laeuft etwas (oder ist es angehalten), geht es beim Oeffnen gleich in den Player. Vom Startbildschirm fuehrt Zurueck
     *  wieder dorthin; ueber das Menue geoeffnet in die Listen von Hoeren, sonst kaeme man an nichts anderes mehr heran. */
    void ankommen(Intent i) {
        PlayerService s = PlayerService.S;
        boolean direkt = i.getBooleanExtra("player", false);
        zuletzt = i.getBooleanExtra("zuletzt", false);
        ueberSperre(i.getBooleanExtra("gesperrt", false) && ((android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked());
        if (zuletzt) { go(PLAYER); draussen = true; zuletzt(); return; }
        if (s == null || s.track == null || !(direkt || s.aktiv())) return;
        go(PLAYER);
        draussen = direkt;
    }

    /** Zurueck aus dem Player dorthin, woher man kam. Die Wiedergabe laeuft weiter. */
    void verlassen() {
        zuletzt = false;
        if (gesperrt) { weg(); return; }
        if (!draussen) { go(zurueck); return; }
        draussen = false;
        if (!moveTaskToBack(true)) finish();
    }

    /** Zuletzt Gehoertes an seiner Stelle bereitlegen, ohne loszuspielen. Laeuft schon etwas, bleibt es dabei. */
    void zuletzt() {
        PlayerService s = PlayerService.S;
        if (!zuletzt || s == null || (s.track == null && !geladen)) return;
        zuletzt = false;
        if (s.track == null) {
            String key = pos.getString("_last", "");
            Lib.Track l = null;
            for (List<Lib.Track> q : java.util.Arrays.asList(books, albums, radio)) for (Lib.Track t : q) if (t.key.equals(key)) l = t;
            for (Lib.Feed f : feeds) for (Lib.Ep e : f.eps) if (l == null && e.key().equals(key)) l = Lib.track(e);
            if (l != null) s.open(l, true, false);
        }
        if (s.track == null && !gesperrt) { go(HOME); say(getString(R.string.nothing_to_resume)); } else player.invalidate();
    }

    private final android.content.BroadcastReceiver dunkel = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if (gesperrt) weg(); } // sonst laege der Player beim naechsten Einschalten offen vor der Sperre
    };

    void ueberSperre(boolean an) {
        if (an == gesperrt) return;
        gesperrt = an;
        if (an) { getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED); registerReceiver(dunkel, new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF)); }
        else { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED); unregisterReceiver(dunkel); }
    }

    /** Vom Player zurueck zur Sperre; die Listen kommen dabei nicht zum Vorschein. */
    void weg() {
        ueberSperre(false);
        zuletzt = false; draussen = false; aufraeumen = true;
        if (!moveTaskToBack(true)) finish();
    }
    boolean aufraeumen; // Player nach dem Verschwinden schliessen

    /** Die Zeile mit dem laufenden Titel nachziehen, wenn ein neues Stueck beginnt oder jemand anhaelt. */
    void titelNeu() {
        String g = stand();
        if (g.equals(gezeigt)) return;
        if (g.isEmpty() || gezeigt.isEmpty()) { go(screen); return; }
        gezeigt = g;
        int t = liste.trenner;
        liste.auffrischen(rows());
        liste.trenner = t;
    }

    String stand() {
        PlayerService s = PlayerService.S;
        return s == null || !s.aktiv() ? "" : s.titel() + "\n" + s.vonWem() + "\n" + s.playing();
    }

    /** Zuletzt Gehoertes weiterspielen und Schlaf-Timer stellen – sobald Dienst und Bibliothek bereit sind. */
    void einschlafen() {
        PlayerService s = PlayerService.S;
        if (einschlafen <= 0 || s == null || !geladen) return;
        int min = einschlafen;
        einschlafen = 0;
        if (s.track == null) {
            String key = pos.getString("_last", "");
            for (Lib.Track t : books) if (t.key.equals(key)) s.open(t);
            for (Lib.Track t : albums) if (s.track == null && t.key.equals(key)) s.open(t, true);
            for (Lib.Feed f : feeds) for (Lib.Ep e : f.eps) if (s.track == null && e.key().equals(key)) s.open(Lib.track(e));
            if (s.track == null && !books.isEmpty()) s.open(books.get(0));
        } else if (!s.playing()) s.play();
        if (s.track == null) { say(getString(R.string.nothing_to_resume)); return; }
        s.sleepIn(min);
        go(PLAYER);
    }

    @Override protected void onStart() { super.onStart(); verbinden(); }
    @Override protected void onStop() { super.onStop(); if (aufraeumen) { aufraeumen = false; go(HOME); } if (gebunden) { unbindService(verbindung); gebunden = false; } }
    @Override protected void onDestroy() { ueberSperre(false); io.shutdownNow(); super.onDestroy(); }

    void verbinden() { if (!gebunden) gebunden = bindService(new Intent(this, PlayerService.class), verbindung, BIND_AUTO_CREATE); }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        if (screen != PLAYER) go(screen); else player.invalidate();
        nachladen();
        h.post(redraw);
    }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(redraw); h.removeCallbacks(nochmal); }

    /** Liest Hoerbuecher, Musik, Radio und Podcasts im Hintergrund – nur, was sich seit dem letzten Mal geaendert hat. */
    void nachladen() {
        final Context c = getApplicationContext();
        try {
            io.execute(() -> {
                long b = Lib.stand(Lib.BOOKS), m = Lib.stand(Lib.MUSIK), f = Lib.cache(c).lastModified();
                final List<Lib.Track> nb = b != booksStand ? Lib.books() : null;
                final List<Lib.Track> na = m != albumsStand ? Lib.albums() : null;
                final List<Lib.Feed> nf = f != feedsStand ? Lib.load(c) : null;
                final List<Lib.Track> nr = Lib.radio();
                booksStand = b; albumsStand = m; feedsStand = f;
                runOnUiThread(() -> {
                    if (nb != null) books = nb;
                    if (na != null) albums = na;
                    if (nf != null) feeds = nf;
                    radio = nr;
                    boolean erst = !geladen;
                    geladen = true;
                    if (screen != PLAYER && (erst || nb != null || na != null || nf != null)) go(screen);
                    einschlafen();
                    zuletzt();
                });
            });
        } catch (Exception ignored) { } // nach onDestroy
    }

    // ---------- Inhalte ----------

    /** Inhalt der Liste; laeuft etwas, steht es ueberall in der obersten Zeile. */
    List<Punkt.Item> rows() {
        List<Punkt.Item> r = inhalt();
        PlayerService s = PlayerService.S;
        if (s != null && s.aktiv()) {
            Punkt.Item it = new Punkt.Item(s.titel(), s.vonWem(), "laeuft");
            it.wiedergabe = s.playing() ? 1 : 2;
            r.add(0, it);
        }
        return r;
    }

    private List<Punkt.Item> inhalt() {
        List<Punkt.Item> r = new ArrayList<>();
        PlayerService s = PlayerService.S;
        switch (screen) {
            case HOME: {
                String last = s != null && s.track != null ? s.track.title : pos.getString("_lastTitle", null);
                if (last != null && (s == null || !s.aktiv())) r.add(new Punkt.Item(getString(R.string.resume), last, "weiter"));
                r.add(new Punkt.Item(getString(R.string.music), null, "musik"));
                r.add(new Punkt.Item(getString(R.string.audiobooks), books.isEmpty() ? null : getString(R.string.n_titles, books.size()), "books"));
                r.add(new Punkt.Item(getString(R.string.podcasts), feeds.isEmpty() ? null : getResources().getQuantityString(R.plurals.n_shows, feeds.size(), feeds.size()), "feeds"));
                r.add(new Punkt.Item(getString(R.string.radio), null, "radio"));
                break;
            }
            case MUSIK: {
                for (Lib.Track t : albums) {
                    String st = state(t.key, t.uris.length);
                    r.add(new Punkt.Item(t.title, (t.sub.isEmpty() ? "" : t.sub + " · ") + getString(R.string.n_titles, t.uris.length) + (st == null ? "" : " · " + st), t));
                }
                if (r.isEmpty()) r.add(new Punkt.Item(getString(geladen ? R.string.no_music : R.string.loading), geladen ? getString(R.string.fill_music) : null, null));
                break;
            }
            case RADIO:
                for (Lib.Track t : radio) r.add(new Punkt.Item(t.title, getString(R.string.radio_live), t));
                if (r.isEmpty()) r.add(new Punkt.Item(getString(geladen ? R.string.no_stations : R.string.loading), null, null));
                break;
            case BOOKS:
                for (Lib.Track t : books) r.add(new Punkt.Item(t.title, state(t.key, t.uris.length), t));
                if (r.isEmpty()) r.add(new Punkt.Item(getString(geladen ? R.string.no_audiobooks : R.string.loading), geladen ? getString(R.string.fill_audiobooks) : null, null));
                break;
            case FEEDS:
                for (Lib.Feed f : feeds) r.add(new Punkt.Item(f.title, f.eps.isEmpty() ? null : getResources().getQuantityString(R.plurals.n_episodes, f.eps.size(), f.eps.size()), f));
                if (r.isEmpty()) r.add(new Punkt.Item(getString(R.string.no_podcasts), getString(R.string.star_loads_feeds), null));
                break;
            case EPS: {
                SimpleDateFormat df = new SimpleDateFormat(getString(R.string.short_date_pattern), Locale.getDefault());
                for (Lib.Ep e : feed.eps) {
                    StringBuilder sub = new StringBuilder(e.date > 0 ? df.format(new Date(e.date)) : "");
                    if (e.dur > 0) sub.append(" · ").append(e.dur / 60).append(" min");
                    if (Lib.local(e).exists()) sub.append(" · ").append(getString(R.string.downloaded));
                    String st = state(e.key(), 1);
                    if (st != null) sub.append(" · ").append(st);
                    r.add(new Punkt.Item(e.title, sub.toString(), e));
                }
                if (r.isEmpty()) r.add(new Punkt.Item(getString(R.string.no_episodes), null, null));
                break;
            }
        }
        return r;
    }

    String state(String key, int files) {
        if (pos.getBoolean("done_" + key, false) && !pos.contains(key)) return getString(R.string.listened);
        String p = pos.getString(key, null);
        if (p == null) return null;
        String[] a = p.split(":");
        try {
            long ms = Long.parseLong(a[1]);
            return files > 1 ? getString(R.string.part_of, Integer.parseInt(a[0]) + 1, files) + " · " + Lib.time(ms) : getString(R.string.at_time, Lib.time(ms));
        } catch (Exception e) { return null; }
    }

    final String[] selWas = new String[7]; // je Liste der gewaehlte Eintrag: Zeilen kommen dazu und fallen weg, die Auswahl bleibt auf ihm

    static String kennung(Punkt.Item i) {
        Object t = i == null ? null : i.tag;
        return t instanceof Lib.Track ? ((Lib.Track) t).key : t instanceof Lib.Ep ? ((Lib.Ep) t).key() : t instanceof Lib.Feed ? ((Lib.Feed) t).url : t instanceof String ? (String) t : null;
    }

    void go(int s) {
        if (gesperrt && s != PLAYER) { weg(); return; }
        if (screen != PLAYER && liste.size() > 0) { sel[screen] = liste.selected() - laufend; selWas[screen] = kennung(liste.current()); }
        if (s == PLAYER && screen != PLAYER) { zurueck = screen; draussen = false; }
        screen = s;
        if (s == BOOKS || s == MUSIK) nachladen(); // Ordner geaendert? (billige Pruefung im Hintergrund)
        boolean pl = s == PLAYER;
        liste.setVisibility(pl ? View.GONE : View.VISIBLE);
        player.setVisibility(pl ? View.VISIBLE : View.GONE);
        if (!pl) {
            List<Punkt.Item> r = rows();
            gezeigt = stand();
            laufend = gezeigt.isEmpty() ? 0 : 1;
            int wo = sel[s] + laufend;
            for (int i = 0; selWas[s] != null && i < r.size(); i++) if (selWas[s].equals(kennung(r.get(i)))) wo = i;
            liste.set(r, wo);
            if (laufend == 1) liste.trenner = 1;
            liste.hint = s == FEEDS || s == EPS ? (busy ? getString(R.string.loading) : getString(s == EPS ? R.string.hint_reload_episode : R.string.hint_reload)) : ""; // Tastenhinweis
        }
        player.invalidate();
    }

    void say(String m) { liste.status(m); } // Meldung: immer sichtbar

    final java.util.ArrayDeque<Runnable> warte = new java.util.ArrayDeque<>(); // Folgen, die nach der laufenden Arbeit geladen werden

    void work(String msg, Runnable job) {
        if (busy) return;
        busy = true;
        say(msg);
        new Thread(() -> { try { job.run(); } finally { busy = false; runOnUiThread(() -> { Runnable n = warte.poll(); if (n != null) n.run(); }); } }).start();
    }

    void openSel() {
        PlayerService s = PlayerService.S;
        h.removeCallbacks(nochmal);
        if (s == null) { // Dienst startet noch (oder wurde von Android beendet): binden, begrenzt warten
            verbinden();
            if (++versuche > 10) { versuche = 0; say(getString(R.string.playback_not_ready)); return; }
            h.postDelayed(nochmal, 300);
            return;
        }
        versuche = 0;
        Punkt.Item it = liste.current();
        if (it == null || it.tag == null) return;
        if ("laeuft".equals(it.tag)) { go(PLAYER); return; }
        if (screen == HOME) {
            if ("weiter".equals(it.tag)) {
                if (s.track == null) {
                    if (!geladen) { say(getString(R.string.library_loading)); return; }
                    String key = pos.getString("_last", "");
                    for (Lib.Track t : books) if (t.key.equals(key)) s.open(t);
                    for (Lib.Track t : radio) if (t.key.equals(key)) s.open(t);
                    for (Lib.Track t : albums) if (t.key.equals(key)) s.open(t, true);
                    for (Lib.Feed f : feeds) for (Lib.Ep e : f.eps) if (e.key().equals(key)) s.open(Lib.track(e));
                }
                if (s.track != null) go(PLAYER); else say(getString(R.string.nothing_to_resume));   // Datei geloescht oder umbenannt
            } else if ("books".equals(it.tag)) go(BOOKS);
            else if ("radio".equals(it.tag)) go(RADIO);
            else if ("musik".equals(it.tag)) go(MUSIK);
            else { go(FEEDS); if (feeds.isEmpty()) refresh(); }
        } else if (it.tag instanceof Lib.Track) { s.open((Lib.Track) it.tag); go(PLAYER); }
        else if (it.tag instanceof Lib.Feed) { feed = (Lib.Feed) it.tag; sel[EPS] = -1; selWas[EPS] = null; go(EPS); }
        else if (it.tag instanceof Lib.Ep) { s.open(Lib.track((Lib.Ep) it.tag)); go(PLAYER); }
    }

    void refresh() {
        work(getString(R.string.loading_podcasts), () -> {
            String r = Lib.refresh(this);
            List<Lib.Feed> f = Lib.load(this);
            runOnUiThread(() -> {
                feeds = f;
                if (screen == EPS && feed != null) for (Lib.Feed x : f) if (x.url.equals(feed.url)) feed = x;
                go(screen);
                say(r); // leer: "Lade Podcasts …" verschwindet
            });
        });
    }

    void folgeLaden(final Lib.Ep e) {
        work(getString(R.string.loading_episode), () -> {
            String r;
            try { Lib.download(e); r = getString(R.string.episode_loaded); } catch (Exception x) { r = getString(R.string.loading_failed); }
            final String m = r;
            runOnUiThread(() -> { if (screen == EPS) go(EPS); say(m); });   // wer inzwischen woanders ist, bleibt dort
        });
    }

    static boolean lautTaste(int c) { return c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN; }   // am Kopfhoerer

    @Override public boolean onKeyUp(int c, KeyEvent ev) { return lautTaste(c) || super.onKeyUp(c, ev); }

    @Override public boolean onKeyDown(int c, KeyEvent ev) {
        PlayerService s = PlayerService.S;
        if (lautTaste(c)) { laut.kurz(AudioManager.STREAM_MUSIC, c == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1); return true; }
        if (laut.zeigt() && c != KeyEvent.KEYCODE_DPAD_UP && c != KeyEvent.KEYCODE_DPAD_DOWN) {
            laut.weg();
            if (c == KeyEvent.KEYCODE_BACK) return true;
        }
        if (screen == PLAYER) {
            if (s == null) { go(HOME); return true; }
            if (ev.getRepeatCount() > 0 && (musikTaste(c) || c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER)) return true; // gehalten: nur einmal
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: laut.kurz(AudioManager.STREAM_MUSIC, 1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: laut.kurz(AudioManager.STREAM_MUSIC, -1); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_5: s.toggle(); break;
                case KeyEvent.KEYCODE_4: s.chapter(-1); break;
                case KeyEvent.KEYCODE_6: s.chapter(1); break;
                case KeyEvent.KEYCODE_1: s.seek(-30000); break;
                case KeyEvent.KEYCODE_3: s.seek(30000); break;
                case KeyEvent.KEYCODE_7: s.speed(-0.1f); break;
                case KeyEvent.KEYCODE_9: s.speed(0.1f); break;
                case KeyEvent.KEYCODE_8: s.sleep(); break;
                case KeyEvent.KEYCODE_BACK: verlassen(); return true;
                default: return gesperrt || super.onKeyDown(c, ev);
            }
            player.invalidate();
            return true;
        }
        if (musikTaste(c)) { if (ev.getRepeatCount() == 0) ev.startTracking(); return true; } // lang: onKeyLongPress
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: versuche = 0; openSel(); return true;
            case KeyEvent.KEYCODE_STAR: if (screen == FEEDS || screen == EPS) refresh(); return true;
            case KeyEvent.KEYCODE_POUND:
                if (screen == EPS && liste.current() != null && liste.current().tag instanceof Lib.Ep) {
                    final Lib.Ep e = (Lib.Ep) liste.current().tag;
                    pos.edit().putBoolean("manuell_" + e.key(), true).apply(); // von Hand geladen: der naechtliche Abgleich behaelt sie
                    if (busy) { warte.add(() -> folgeLaden(e)); say(getString(R.string.loading_next)); } else folgeLaden(e);
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (screen == HOME) return super.onKeyDown(c, ev);
                go(screen == EPS ? FEEDS : HOME);
                return true;
            default: return super.onKeyDown(c, ev);
        }
    }

    static boolean musikTaste(int c) { return c == KeyEvent.KEYCODE_4 || c == KeyEvent.KEYCODE_5 || c == KeyEvent.KEYCODE_6; }

    /** In den Listen wie auf dem Startbildschirm: lang 5 Pause und weiter, lang 4 / 6 voriger und naechster Titel. */
    @Override public boolean onKeyLongPress(int c, KeyEvent ev) {
        PlayerService s = PlayerService.S;
        if (screen == PLAYER || !musikTaste(c) || s == null || !s.aktiv()) return super.onKeyLongPress(c, ev);
        if (c == KeyEvent.KEYCODE_5) s.toggle(); else s.chapter(c == KeyEvent.KEYCODE_6 ? 1 : -1);
        titelNeu();
        return true;
    }

    // ---------- Player ----------

    /** Wie der Punkt-Sperrbildschirm: grosse Ziffern, gedimmte Nebenzeilen, eine duenne Linie als Fortschritt. */
    final class Player extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Player(Context c) { super(c); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        void text(Canvas c, String s, float x, float y, float size, int col) {
            p.setTextSize(size * k); p.setColor(col);
            c.drawText(Punkt.fit(p, s, getWidth() - x - 6), x, y, p);
        }

        /** Eine linke Kante, zwei Groessen (24 und 40), Zeilen im Abstand 28. Rechts endet alles im selben Abstand vom Rand wie links. */
        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            float x = Punkt.MP02 ? 20 : Punkt.FOCUS_X, w = getWidth(), r = w - x, d = Punkt.tiefer(this, k); // andere Telefone haben schon einen Rand
            PlayerService s = PlayerService.S;
            if (s == null || s.track == null) { text(c, getString(zuletzt ? R.string.loading : R.string.nothing_selected), x, 120 * k + d, Punkt.ROW_T, Punkt.DIM); return; }
            Lib.Track t = s.track;
            String nr = (s.idx + 1) + "/" + t.uris.length;
            String sub = t.uris.length > 1 ? (t.key.startsWith("m:") ? nr : getString(R.string.part_n, nr)) + " · " + t.names[s.idx] : (t.sub == null ? "" : t.sub);
            String kap = s.kapitelZeile();
            if (!kap.isEmpty()) sub = kap;
            float y = 34 * k + d, zeile = 28 * k;
            text(c, sub, x, y, Punkt.ROW_T, Punkt.DIM);
            // Titel auf bis zu zwei Zeilen
            p.setTextSize(Punkt.ROW_T * k);
            String title = t.title;
            String[] tz = Punkt.zweiZeilen(p, title, r - x);
            for (String z : tz) text(c, z, x, y += zeile, Punkt.ROW_T, Punkt.FG);

            // Interpret oder Autor grau unter dem Titel; lange Namen auf zwei Zeilen, wenn der Titel nur eine braucht.
            // Heisst das Album wie der Interpret, steht der Name schon da.
            if (!s.interpret.isEmpty() && !s.interpret.equalsIgnoreCase(title)) {
                p.setTextSize(Punkt.ROW_T * k);
                String[] iz = tz.length > 1 ? new String[]{s.interpret} : Punkt.zweiZeilen(p, s.interpret, r - x);
                for (String z : iz) text(c, z, x, y += zeile, Punkt.ROW_T, Punkt.DIM);
            }

            long cur = s.position(), dur = s.duration();
            String state = !s.error.isEmpty() ? s.error : s.busy() ? getString(R.string.loading) : null;
            float gz = 164 * k + d;
            if (state == null) text(c, Lib.live(t) ? "Live" : Lib.time(cur), x, gz, Punkt.FOCUS_T, Punkt.FG);
            else text(c, state, x, gz, Punkt.ROW_T, Punkt.FG);
            if (dur > 0) {
                String ende = Lib.time(dur); // Gesamtlaenge, nicht die Restzeit: die braeuchte ein Minuszeichen
                p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
                c.drawText(ende, r - p.measureText(ende), gz, p);
            }
            float by = 180 * k + d;
            p.setColor(Punkt.FAINT); c.drawRect(x, by, r, by + 1, p);
            if (dur > 0) { p.setColor(Punkt.FG); c.drawRect(x, by - 1, x + (r - x) * cur / dur, by + 2, p); }

            float zs = Punkt.ROW_T * k, uy = 214 * k + d;
            p.setColor(Punkt.DIM);
            Zeichen.wiedergabe(c, p, x, uy, zs, s.playing());
            StringBuilder info = new StringBuilder();
            if (s.speed != 1f) info.append(String.format(Locale.getDefault(), "%.1f×", s.speed));
            if (s.sleepAt > 0) info.append(info.length() > 0 ? " · " : "").append(getString(R.string.sleep_min, Math.max(1, (s.sleepAt - System.currentTimeMillis() + 59999) / 60000)));
            text(c, info.toString(), x + Zeichen.wiedergabeBreite(zs) + 12 * k, uy, Punkt.ROW_T, Punkt.DIM);
        }
    }
}
