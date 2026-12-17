package de.schlenstedt.mp02.hoeren;

import android.Manifest;
import android.app.Activity;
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
 * Player: Punkt/5 Start-Pause, 4/6 30 s zurueck/vor, 1/3 Kapitel, 7/9 Tempo, 8 Schlaftimer, hoch/runter Lautstaerke.
 * Von aussen: Extra „schlaf“ (Minuten) = zuletzt Gehoertes weiterspielen mit Schlaf-Timer (Schlafenszeit im Wecker).
 */
public class MainActivity extends Activity {
    static final int HOME = 0, BOOKS = 1, FEEDS = 2, EPS = 3, PLAYER = 4, RADIO = 5, MUSIK = 6;

    float k;
    AudioManager am; // volume in the player via up/down
    int screen = HOME;
    final int[] sel = new int[7];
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
        @Override public void onServiceConnected(ComponentName n, IBinder b) { if (screen == PLAYER) player.invalidate(); einschlafen(); }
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
            // Nur der Player braucht eine laufende Anzeige; Listen zeichnen nur bei Tastendruck
            if (screen == PLAYER) player.invalidate();
            h.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Lib.einzelneTitel = getString(R.string.single_tracks);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        k = Punkt.scale(this);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        pos = getSharedPreferences("pos", MODE_PRIVATE);
        liste = new Punkt.Liste(this);
        player = new Player(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(player);
        setContentView(root);
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        Laden.plan(this);
        go(getIntent().getBooleanExtra("player", false) ? PLAYER : HOME);
        einschlafen = getIntent().getIntExtra("schlaf", 0);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra("player", false) && PlayerService.S != null && PlayerService.S.track != null) go(PLAYER);
        einschlafen = i.getIntExtra("schlaf", 0);
        einschlafen();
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
            for (Lib.Track t : albums) if (s.track == null && t.key.equals(key)) s.open(t);
            for (Lib.Feed f : feeds) for (Lib.Ep e : f.eps) if (s.track == null && e.key().equals(key)) s.open(Lib.track(e));
            if (s.track == null && !books.isEmpty()) s.open(books.get(0));
        } else if (!s.playing()) s.play();
        if (s.track == null) { say(getString(R.string.nothing_to_resume)); return; }
        s.sleepIn(min);
        go(PLAYER);
    }

    @Override protected void onStart() { super.onStart(); verbinden(); }
    @Override protected void onStop() { super.onStop(); if (gebunden) { unbindService(verbindung); gebunden = false; } }
    @Override protected void onDestroy() { io.shutdownNow(); super.onDestroy(); }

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
                });
            });
        } catch (Exception ignored) { } // nach onDestroy
    }

    // ---------- Inhalte ----------

    List<Punkt.Item> rows() {
        List<Punkt.Item> r = new ArrayList<>();
        PlayerService s = PlayerService.S;
        switch (screen) {
            case HOME: {
                String last = s != null && s.track != null ? s.track.title : pos.getString("_lastTitle", null);
                if (last != null) r.add(new Punkt.Item(getString(R.string.resume), last, "weiter"));
                r.add(new Punkt.Item(getString(R.string.music), null, "musik"));
                r.add(new Punkt.Item(getString(R.string.audiobooks), books.isEmpty() ? null : getString(R.string.n_titles, books.size()), "books"));
                r.add(new Punkt.Item(getString(R.string.podcasts), feeds.isEmpty() ? null : getString(R.string.n_shows, feeds.size()), "feeds"));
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
                break;
            case BOOKS:
                for (Lib.Track t : books) r.add(new Punkt.Item(t.title, state(t.key, t.uris.length), t));
                if (r.isEmpty()) r.add(new Punkt.Item(getString(geladen ? R.string.no_audiobooks : R.string.loading), geladen ? getString(R.string.fill_audiobooks) : null, null));
                break;
            case FEEDS:
                for (Lib.Feed f : feeds) r.add(new Punkt.Item(f.title, f.eps.isEmpty() ? null : getString(R.string.n_episodes, f.eps.size()), f));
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

    void go(int s) {
        if (screen != PLAYER && liste.size() > 0) sel[screen] = liste.selected();
        screen = s;
        if (s == BOOKS || s == MUSIK) nachladen(); // Ordner geaendert? (billige Pruefung im Hintergrund)
        boolean pl = s == PLAYER;
        liste.setVisibility(pl ? View.GONE : View.VISIBLE);
        player.setVisibility(pl ? View.VISIBLE : View.GONE);
        if (!pl) {
            liste.set(rows(), sel[s]);
            liste.hint = s == FEEDS || s == EPS ? (busy ? getString(R.string.loading) : getString(s == EPS ? R.string.hint_reload_episode : R.string.hint_reload)) : ""; // Tastenhinweis
        }
        player.invalidate();
    }

    void say(String m) { liste.status(m); } // Meldung: immer sichtbar

    void work(String msg, Runnable job) {
        if (busy) return;
        busy = true;
        say(msg);
        new Thread(() -> { try { job.run(); } finally { busy = false; } }).start();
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
        if (screen == HOME) {
            if ("weiter".equals(it.tag)) {
                if (s.track == null) {
                    if (!geladen) { say(getString(R.string.library_loading)); return; }
                    String key = pos.getString("_last", "");
                    for (Lib.Track t : books) if (t.key.equals(key)) s.open(t);
                    for (Lib.Track t : radio) if (t.key.equals(key)) s.open(t);
                    for (Lib.Track t : albums) if (t.key.equals(key)) s.open(t);
                    for (Lib.Feed f : feeds) for (Lib.Ep e : f.eps) if (e.key().equals(key)) s.open(Lib.track(e));
                }
                if (s.track != null) go(PLAYER);
            } else if ("books".equals(it.tag)) go(BOOKS);
            else if ("radio".equals(it.tag)) go(RADIO);
            else if ("musik".equals(it.tag)) go(MUSIK);
            else { go(FEEDS); if (feeds.isEmpty()) refresh(); }
        } else if (it.tag instanceof Lib.Track) { s.open((Lib.Track) it.tag); go(PLAYER); }
        else if (it.tag instanceof Lib.Feed) { feed = (Lib.Feed) it.tag; sel[EPS] = 0; go(EPS); }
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

    @Override public boolean onKeyDown(int c, KeyEvent ev) {
        PlayerService s = PlayerService.S;
        if (screen == PLAYER) {
            if (s == null) { go(HOME); return true; }
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_5: s.toggle(); break;
                case KeyEvent.KEYCODE_4: s.seek(-30000); break;
                case KeyEvent.KEYCODE_6: s.seek(30000); break;
                case KeyEvent.KEYCODE_1: s.chapter(-1); break;
                case KeyEvent.KEYCODE_3: s.chapter(1); break;
                case KeyEvent.KEYCODE_7: s.speed(-0.1f); break;
                case KeyEvent.KEYCODE_9: s.speed(0.1f); break;
                case KeyEvent.KEYCODE_8: s.sleep(); break;
                case KeyEvent.KEYCODE_BACK: go(HOME); return true;
                default: return super.onKeyDown(c, ev);
            }
            player.invalidate();
            return true;
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: versuche = 0; openSel(); return true;
            case KeyEvent.KEYCODE_STAR: if (screen == FEEDS || screen == EPS) refresh(); return true;
            case KeyEvent.KEYCODE_POUND:
                if (screen == EPS && liste.current() != null && liste.current().tag instanceof Lib.Ep) {
                    final Lib.Ep e = (Lib.Ep) liste.current().tag;
                    pos.edit().putBoolean("manuell_" + e.key(), true).apply(); // von Hand geladen: der naechtliche Abgleich behaelt sie
                    work(getString(R.string.loading_episode), () -> {
                        String r;
                        try { Lib.download(e); r = getString(R.string.episode_loaded); } catch (Exception x) { r = getString(R.string.loading_failed); }
                        final String m = r;
                        runOnUiThread(() -> { go(EPS); say(m); });
                    });
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (screen == HOME) return super.onKeyDown(c, ev);
                go(screen == EPS ? FEEDS : HOME);
                return true;
            default: return super.onKeyDown(c, ev);
        }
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

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            PlayerService s = PlayerService.S;
            if (s == null || s.track == null) { text(c, getString(R.string.nothing_selected), Punkt.ROW_X, 120 * k, Punkt.ROW_T, Punkt.DIM); return; }
            Lib.Track t = s.track;
            float w = getWidth();
            String nr = (s.idx + 1) + "/" + t.uris.length;
            String sub = t.uris.length > 1 ? (t.key.startsWith("m:") ? nr : getString(R.string.part_n, nr)) + " · " + t.names[s.idx] : (t.sub == null ? "" : t.sub);
            text(c, sub, Punkt.ROW_X, 30 * k, 20, Punkt.DIM);
            // Titel auf bis zu zwei Zeilen
            p.setTextSize(Punkt.ROW_T * k);
            String title = t.title;
            int n = p.breakText(title, true, w - Punkt.ROW_X - 6, null);
            if (n < title.length()) {
                int sp = title.lastIndexOf(' ', n);
                if (sp > 8) n = sp;
                text(c, title.substring(0, n).trim(), Punkt.ROW_X, 58 * k, Punkt.ROW_T, Punkt.FG);
                text(c, title.substring(n).trim(), Punkt.ROW_X, 84 * k, Punkt.ROW_T, Punkt.FG);
            } else text(c, title, Punkt.ROW_X, 58 * k, Punkt.ROW_T, Punkt.FG);

            long cur = s.position(), dur = s.duration();
            String state = !s.error.isEmpty() ? s.error : s.busy() ? getString(R.string.loading) : null;
            if (state == null && Lib.live(t)) text(c, "Live", Punkt.FOCUS_X, 146 * k, Punkt.FOCUS_T, Punkt.FG);
            else if (state == null) text(c, Lib.time(cur), Punkt.FOCUS_X, 146 * k, Punkt.FOCUS_T, Punkt.FG);
            else text(c, state, Punkt.FOCUS_X, 146 * k, Punkt.ROW_T, Punkt.FG);
            if (dur > 0) {
                String rest = "−" + Lib.time(dur - cur);
                p.setTextSize(Punkt.ROW_T * k);
                text(c, rest, w - Punkt.FOCUS_X - p.measureText(rest), 146 * k, Punkt.ROW_T, Punkt.DIM);
            }
            float bx = Punkt.ROW_X, bw = w - 2 * Punkt.ROW_X, by = 164 * k;
            p.setColor(Punkt.FAINT); c.drawRect(bx, by, bx + bw, by + 1, p);
            if (dur > 0) { p.setColor(Punkt.FG); c.drawRect(bx, by - 1, bx + bw * cur / dur, by + 2, p); }

            StringBuilder info = new StringBuilder(getString(s.playing() ? R.string.playing : R.string.paused_cap));
            if (s.speed != 1f) info.append(String.format(Locale.getDefault(), " · %.1f×", s.speed));
            if (s.sleepAt > 0) info.append(" · ").append(getString(R.string.sleep_min, Math.max(1, (s.sleepAt - System.currentTimeMillis() + 59999) / 60000)));
            text(c, info.toString(), Punkt.ROW_X, 200 * k, Punkt.ROW_T, Punkt.DIM);
        }
    }
}
