package de.schlenstedt.mp02.hoeren;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.MediaMetadata;
import android.media.PlaybackParams;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.wifi.WifiManager;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.Locale;

/**
 * Spielt Hoerbuecher und Folgen im Hintergrund, merkt sich die Stelle je Titel.
 * Akku: Bei Dateien auf dem Telefon haelt die App den Prozessor NICHT wach – der Audiochip spielt allein (Offload),
 * der Hauptprozessor schlaeft (Ausnahme MP02/msm8909, siehe blockerStart: dort bleibt er beim Abspielen wach). Geweckt wird nur gezielt per Wecker: kurz vor Ende einer Datei (Kapitelwechsel)
 * und zum Schlaf-Timer. Nur beim Streamen bleiben Prozessor und WLAN wach, sonst stockt der Empfang.
 * Lebenszyklus (Android 8): Die App bindet den Dienst, solange sie sichtbar ist. Beim Abspielen startet er sich selbst
 * als Vordergrunddienst; zehn Minuten nach einer Pause des Nutzers ist er wieder ein gewoehnlicher Dienst, den Android im
 * Hintergrund beenden darf – die Stelle ist dann gespeichert, "Weiterhoeren" setzt dort fort.
 * Die Stelle (Datei und Millisekunde) wird alle zehn Sekunden gesichert, dazu bei jeder Pause, jedem Sprung und Dateiwechsel,
 * beim Wechsel zu etwas anderem und beim Ausschalten.
 * Kurze Unterbrechung (Anruf, Navigationsansage): nur anhalten, Vordergrund und Audiofokus behalten, danach weiter.
 */
public class PlayerService extends Service {
    static volatile PlayerService S;
    static final int[] SLEEP = {0, 15, 30, 45, 60};

    private MediaPlayer mp;
    private MediaPlayer blocker; // silent, always-on offload track: keeps the single offload output occupied (see blockerStart)
    private boolean halter, blockerLaeuft; // halter: this phone needs the holder at all
    private boolean prepared, wantPlay, focus;
    Lib.Track track;
    String interpret = ""; // Interpret bzw. Autor der laufenden Datei, "" = unbekannt
    int idx;
    Kapitel[] kapitel = Kapitel.KEINE; // der laufenden Datei (M4B); leer = keine
    private String kapitelVon = "";    // Datei, zu der sie gehoeren
    private boolean kapitelOffen;      // werden noch gelesen
    float speed = 1f;
    int sleepStep;
    long sleepAt;
    String error = "";
    private SharedPreferences pos;
    private AudioManager am;
    private AudioFocusRequest afr;
    private MediaSession session;
    private WifiManager.WifiLock wifi;
    private final Handler h = new Handler();
    private boolean noisyRegistered;
    private final BroadcastReceiver aus = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if (playing()) save(); } // Telefon geht aus oder startet neu
    };

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }
    };

    /** Laeuft nur, wenn der Prozessor ohnehin wach ist; der Schlaf-Timer haengt deshalb am Wecker, nicht hieran. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) sleepNow();
            if (playing()) save();
            h.postDelayed(this, 10000);
        }
    };

    void sleepNow() { sleepAt = 0; sleepStep = 0; Wach.cancel(this, Wach.SCHLAF); pause(); }

    /** Wecker kurz vor Dateiende, damit der Wechsel zur naechsten Datei auch bei schlafendem Prozessor klappt. */
    private void planEnd() { planEnd(position()); }
    private void planEnd(long ab) {
        Wach.cancel(this, Wach.ENDE);
        if (!playing() || track == null || Lib.live(track) || track.uris[idx].startsWith("http")) return;
        long rest = (long) ((duration() - ab) / Math.max(0.5f, speed));
        if (rest > 0) Wach.at(this, Wach.ENDE, System.currentTimeMillis() + Math.max(0, rest - 1500));
    }

    @Override public void onCreate() {
        super.onCreate();
        Lib.namen(this);
        S = this;
        pos = getSharedPreferences("pos", MODE_PRIVATE);
        speed = pos.getFloat("_speed", 1f);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioAttributes aa = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        afr = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(aa)
            .setWillPauseWhenDucked(true) // Sprache nicht leiser weiterlaufen lassen, sondern anhalten
            .setOnAudioFocusChangeListener(ch -> {
                if (ch == AudioManager.AUDIOFOCUS_LOSS) pause(); // endgueltig (andere App spielt): wie Pause des Nutzers
                else if (ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) pauseTransient();
                else if (ch == AudioManager.AUDIOFOCUS_GAIN && resumeOnGain) { resumeOnGain = false; play(); }
            }).build();
        session = new MediaSession(this, "Hoeren");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { if (track == null) oeffnen(pos.getString("_last", ""), true); else play(); }
            @Override public void onPlayFromMediaId(String id, android.os.Bundle b) { oeffnen(id, false); }
            @Override public void onSkipToQueueItem(long nr) { if (track != null && nr >= 0 && nr < track.uris.length && nr != idx) load((int) nr, 0, true); }
            @Override public void onSeekTo(long ms) { if (mp != null && prepared) springeZu(Math.max(0, Math.min(ms, mp.getDuration() - 1000))); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { springen(1); }
            @Override public void onSkipToPrevious() { springen(-1); }
            @Override public void onFastForward() { seek(30000); }
            @Override public void onRewind() { seek(-30000); }
            // Startbildschirm, lange Taste 4 / 6: wie 4 / 6 im Player
            @Override public void onCustomAction(String was, android.os.Bundle b) {
                if ("titel_vor".equals(was)) chapter(1); else if ("titel_zurueck".equals(was)) chapter(-1);
            }
        });
        session.setSessionActivity(zumPlayer());
        // Der Autobildschirm nimmt „Start“ erst an, wenn ein Titel dasteht: zuletzt Gehoertes nennen, onPlay spielt es weiter
        String zuletzt = pos.getString("_last", "").isEmpty() ? "" : pos.getString("_lastTitle", "");
        if (!zuletzt.isEmpty()) session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, zuletzt).build());
        update();
        wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL, "hoeren");
        wifi.setReferenceCounted(false);
        halter = einOffload();
        registerReceiver(aus, new IntentFilter(Intent.ACTION_SHUTDOWN));
        h.postDelayed(tick, 10000);
    }

    /** Nur das MP02 (msm8909) hat den Fehler. Andere Telefone spielen Dateien weiter stromsparend ueber den Audiochip. */
    private static boolean einOffload() {
        if (Punkt.MP02) return true;
        try { return "msm8909".equals(Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, "ro.board.platform")); }
        catch (Exception e) { return false; }
    }

    /**
     * This hardware has exactly one compress-offload output, and an offload output reopened on a track
     * change stays silent (resume after pause is fine, because there the output only goes to standby and
     * is not closed). A silent, permanently playing offload track keeps that one output occupied, so the
     * actual playback takes the deep-buffer/PCM route, whose output survives the track change.
     * Cost: local playback no longer runs power-efficiently via offload (the CPU stays awake while playing).
     * It only runs around playback: started before the first file is opened, released a while after a pause.
     * Every file gets a fresh holder: a call, a recording or a headset can make Android move the old one to PCM, and
     * the next file would then take the offload output itself. Reopening it is harmless for silence.
     * dann = what has to wait until the holder has taken the output (opening the actual file).
     */
    private void blockerStart(Runnable dann) {
        h.removeCallbacks(blockerStop);
        h.removeCallbacks(blockerNotfalls);
        nachBlocker = dann;
        if (blockerLaeuft) { blockerBereit(); return; }
        h.postDelayed(blockerNotfalls, 1500); // never let the holder keep the actual playback from starting
        if (blocker != null) return; // still preparing
        try {
            blocker = new MediaPlayer();
            blocker.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            android.content.res.AssetFileDescriptor afd = getResources().openRawResourceFd(R.raw.silence);
            blocker.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            blocker.setLooping(true);
            blocker.setVolume(0f, 0f);
            blocker.setOnPreparedListener(m -> { if (m != blocker) return; try { m.start(); blockerLaeuft = true; } catch (Exception ignored) { } h.postDelayed(() -> { if (m == blocker) blockerBereit(); }, 150); });
            blocker.prepareAsync();
        } catch (Exception e) { blockerBereit(); }
    }

    private Runnable nachBlocker;
    private final Runnable blockerNotfalls = this::blockerBereit;
    private void blockerBereit() {
        h.removeCallbacks(blockerNotfalls);
        Runnable r = nachBlocker;
        nachBlocker = null;
        if (r != null) r.run();
    }

    /** Release the holder unless something is playing or about to play. */
    private final Runnable blockerStop = () -> { if (!playing() && !wantPlay && !this.resumeOnGain) blockerWeg(); };
    private void blockerWeg() {
        if (blocker != null) { try { blocker.release(); } catch (Exception ignored) { } }
        blocker = null;
        blockerLaeuft = false;
    }

    private boolean resumeOnGain;

    private final IBinder binder = new Binder();
    @Override public int onStartCommand(Intent i, int f, int id) { return START_NOT_STICKY; }
    @Override public IBinder onBind(Intent i) { return binder; } // die App bindet, solange sie sichtbar ist

    @Override public void onDestroy() {
        save();
        h.removeCallbacksAndMessages(null);
        Wach.cancel(this, Wach.ENDE);
        Wach.cancel(this, Wach.SCHLAF);
        release();
        am.abandonAudioFocusRequest(afr);
        session.release();
        if (noisyRegistered) unregisterReceiver(noisy);
        noisyRegistered = false;
        unregisterReceiver(aus);
        stopForeground(true); // Anzeige "pausiert" waere ohne Dienst nur noch ein Rest
        blockerWeg();
        S = null;
        super.onDestroy();
    }

    // ---------- Steuerung ----------

    /** Fuer den Autobildschirm. */
    MediaSession.Token sitzung() { return session.getSessionToken(); }

    /** Vom Autobildschirm: das Stueck zu diesem Schluessel suchen und spielen. weiter = zuletzt Gehoertes an seiner Stelle. */
    private void oeffnen(String key, boolean weiter) {
        if (key == null || key.isEmpty()) return;
        new Thread(() -> {
            Lib.Track t = Lib.finde(this, key);
            h.post(() -> {
                if (t == null || S != this) return;
                open(t, weiter);
                gemeldet = "";   // lief es schon, wartet der Autobildschirm trotzdem auf eine Antwort
                warteschlange();
                update();
            });
        }, "oeffnen").start();
    }

    /** Die Titel des Albums oder die Teile des Buchs, damit der Autobildschirm sie zeigt. */
    private void warteschlange() {
        if (track == null || track.uris.length < 2 || Lib.live(track)) { session.setQueue(null); return; }
        java.util.List<MediaSession.QueueItem> l = new java.util.ArrayList<>();
        for (int i = 0; i < track.uris.length; i++)
            l.add(new MediaSession.QueueItem(new android.media.MediaDescription.Builder().setMediaId(track.key + "|" + i).setTitle(track.names[i]).setSubtitle(track.von != null ? track.von[i] : track.title).build(), i));
        session.setQueue(l);
        session.setQueueTitle(track.title);
    }

    void open(Lib.Track t) { open(t, false); }

    /** weiter = "Weiterhoeren" oder Schlafenszeit: auch ein Musikalbum setzt an der gespeicherten Stelle fort. */
    void open(Lib.Track t, boolean weiter) { open(t, weiter, true); }

    /** spielen = false: nur an der gespeicherten Stelle bereitlegen (Startbildschirm und Sperre, Zurueck lang). */
    void open(Lib.Track t, boolean weiter, boolean spielen) {
        if (track != null && track.key.equals(t.key)) { if (spielen && !playing()) play(); return; }
        save();
        track = t;
        warteschlange();
        // Music albums (key "m:") start fresh from track 1 when chosen from the list - resuming mid-track is unexpected for music.
        // Audiobooks ("b:"), podcasts and radio ("r:") keep their saved position.
        boolean fresh = Lib.live(t) || (t.key.startsWith("m:") && !weiter);
        String[] p = (fresh ? "0:0" : pos.getString(t.key, "0:0")).split(":");
        int i = 0; long ms = 0;
        try { i = Integer.parseInt(p[0]); ms = Long.parseLong(p[1]); } catch (Exception ignored) { }
        if (i < 0 || i >= t.uris.length) { i = 0; ms = 0; }
        pos.edit().putString("_last", t.key).putString("_lastTitle", t.title).apply();
        load(i, ms, spielen);
    }

    private void load(int i, long startMs, boolean autoplay) {
        // Titelwechsel bei dunklem Bildschirm: zwischen altem und neuem Player haelt sonst niemand den Prozessor wach
        if (autoplay) ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hoeren:wechsel").acquire(10000);
        release();
        idx = i;
        prepared = false;
        wantPlay = autoplay;
        error = "";
        interpretLesen(track, i);
        kapitelLesen(track, i);
        mp = new MediaPlayer();
        boolean stream = track.uris[i].startsWith("http");
        if (stream && !netz()) { mp.release(); mp = null; error = getString(R.string.no_network); wantPlay = false; ende(); return; }   // sonst stuende da lange „Lädt“
        // With the holder (blockerStart(), msm8909 only) local files run via PCM, so the CPU must stay awake for them too.
        if (stream || halter) mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        final long seekTo = startMs;
        mp.setOnPreparedListener(m -> {
            prepared = true;
            // VOM_ENDE: zurueck ueber die Dateigrenze. Ganz am Schluss gespeichert: die letzten Sekunden, nicht die Datei von vorn
            long ziel = seekTo == VOM_ENDE ? Math.max(0, m.getDuration() - 30000) : Math.min(seekTo, Math.max(0, m.getDuration() - 2000));
            if (ziel > 0) m.seekTo((int) ziel);
            if (m.getDuration() > 0) save(ziel); // sonst fehlte ein Dateiwechsel in der Pause, wenn Android den Dienst beendet
            if (wantPlay) play();
            update();
        });
        mp.setOnCompletionListener(m -> next());
        mp.setOnErrorListener((m, what, extra) -> { error = getString(R.string.playback_error, what); wantPlay = false; if (mp == m) release(); ende(); return true; }); // release: der naechste Druck oeffnet neu, an der gesicherten Stelle
        try {
            String u = track.uris[idx];
            Quelle q = Quelle.fuer(u);
            if (q != null) mp.setDataSource(q); else mp.setDataSource(u);
            if (u.startsWith("http") && autoplay) wifi.acquire(); // nur wenn gleich gespielt wird
            final MediaPlayer m = mp;
            Runnable los = () -> { if (mp == m) try { m.prepareAsync(); } catch (Exception e) { error = getString(R.string.file_unreadable); release(); update(); } };
            if (halter && !stream) { blockerWeg(); blockerStart(los); if (!autoplay) h.postDelayed(blockerStop, 30000); } else los.run();
        } catch (Exception e) {
            error = getString(R.string.file_unreadable);
            release();
        }
        update();
    }

    private boolean netz() {
        try {
            android.net.NetworkInfo n = ((android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
            return n != null && n.isConnected();
        } catch (Exception e) { return true; }   // unbekannt: versuchen
    }

    /** Bei Musik weiss es die Sammlung schon; beim Hoerbuch steht der Autor in der Datei. Folgen und Sender nennen sich schon in der ersten Zeile. */
    private void interpretLesen(Lib.Track t, int i) {
        interpret = t.von != null ? t.von[i] : "";
        if (!t.key.startsWith("b:")) return;
        new Thread(() -> {
            String s = Lib.autor(t.uris[i]);
            if (!s.isEmpty()) h.post(() -> { if (track == t && idx == i) { interpret = s; update(); } });
        }, "interpret").start();
    }

    /** Das laufende Album noch einmal, jetzt mit den Angaben aus den Dateien: nur die Namen, die Wiedergabe bleibt, wie sie ist. */
    void benennen(Lib.Track t) {
        if (t == null || track == null || !java.util.Arrays.equals(t.uris, track.uris)) return;
        track = t;
        if (t.von != null) interpret = t.von[idx];
        warteschlange();
        update();
    }

    private void kapitelLesen(Lib.Track t, int i) {
        String u = t.uris[i];
        if (u.equals(kapitelVon)) return;
        kapitelVon = u;
        kapitel = Kapitel.KEINE;
        kapitelOffen = !t.key.startsWith("m:") && Kapitel.moeglich(u);
        if (!kapitelOffen) return;
        new Thread(() -> {
            Kapitel[] k = Kapitel.lesen(u);
            h.post(() -> { if (u.equals(kapitelVon)) { kapitel = k; kapitelOffen = false; } });
        }, "kapitel").start();
    }

    static final long VOM_ENDE = -1; // Startstelle: kurz vor Dateiende

    private void next() {
        if (Lib.live(track)) { error = getString(R.string.station_interrupted); wantPlay = false; ende(); return; }
        if (idx + 1 < track.uris.length) { load(idx + 1, 0, true); return; }
        pos.edit().remove(track.key).putBoolean("done_" + track.key, true).apply();
        wantPlay = false;
        release(); // zu Ende: nichts mehr zu sichern, und ein neuer Druck beginnt vorn statt bei der letzten Datei
        idx = 0;
        kapitel = Kapitel.KEINE;
        kapitelVon = "";
        ende();
    }

    /** Ende des Titels oder Fehler: Fokus, Kopfhoerer-Empfaenger und Mediensitzung freigeben. */
    private void ende() {
        resumeOnGain = false;
        Wach.cancel(this, Wach.ENDE);
        am.abandonAudioFocusRequest(afr);
        if (noisyRegistered) { try { unregisterReceiver(noisy); } catch (Exception ignored) { } noisyRegistered = false; }
        session.setActive(false);
        stopFg();
        update();
    }

    /** Wie lange nach einer Pause der Dienst im Vordergrund bleibt: solange beendet Android ihn nicht, und vom Startbildschirm geht es sofort weiter. */
    static final long NACHLAUF_MS = 10 * 60000L;
    private final Runnable vordergrundWeg = () -> { if (!playing()) stopForeground(false); };

    /** Etwas laeuft oder ist nur angehalten (nicht am Ende, kein Fehler). */
    boolean aktiv() { return track != null && error.isEmpty() && session.isActive(); }

    /** Was gerade zu hoeren ist: bei Musik das Stueck, sonst Buch, Folge oder Sender. */
    String titel() { return track == null ? "" : track.key.startsWith("m:") ? track.names[idx] : track.title; }
    String vonWem() { return track == null ? "" : !interpret.isEmpty() ? interpret : track.sub == null ? "" : track.sub; }

    private PendingIntent zumPlayer() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("player", true), PendingIntent.FLAG_UPDATE_CURRENT);
    }

    void play() {
        h.removeCallbacks(vordergrundWeg);
        if (mp == null) { if (track != null) load(idx, Lib.live(track) ? 0 : gespeichert(), true); return; } // z. B. Sender nach Pause
        wantPlay = true;
        if (!prepared) return;
        resumeOnGain = false;
        if (am.requestAudioFocus(afr) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { wantPlay = false; if (wifi.isHeld()) wifi.release(); update(); return; }
        // Nur bei geaendertem Tempo setzen: sonst bleibt die stromsparende Wiedergabe ueber den Audiochip aktiv
        if (speed != 1f) try { mp.setPlaybackParams(new PlaybackParams().setSpeed(speed)); } catch (Exception ignored) { }
        if (track.uris[idx].startsWith("http")) wifi.acquire();
        if (halter && !track.uris[idx].startsWith("http")) blockerStart(null);
        mp.start();
        planEnd();
        if (!noisyRegistered) { registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); noisyRegistered = true; }
        session.setActive(true);
        // Android 8: als gestarteter Vordergrunddienst weiterlaufen, auch wenn die App nicht mehr gebunden ist
        try { startForegroundService(new Intent(this, PlayerService.class)); } catch (Exception ignored) { }
        startForeground(1, note());
        update();
    }

    /** Pause durch den Nutzer: etwas zurueck, Stelle sichern, Fokus abgeben, Vordergrund verlassen. */
    void pause() {
        wantPlay = false;
        resumeOnGain = false;
        if (mp != null && prepared && mp.isPlaying()) {
            mp.pause();
            // Beim Weiterhoeren ein paar Sekunden zurueck, damit der Faden nicht reisst
            long jetzt = mp.getCurrentPosition(), zurueck = Math.max(0, jetzt - 3000);
            int kap = Kapitel.bei(kapitel, jetzt);
            if (kap >= 0) zurueck = Math.max(zurueck, Math.min(jetzt, kapitel[kap].ms)); // aber nicht ins vorige Kapitel
            mp.seekTo((int) zurueck);
            save(zurueck); // seekTo ist asynchron: den berechneten Wert speichern, nicht getCurrentPosition()
        } else save();
        Wach.cancel(this, Wach.ENDE);
        am.abandonAudioFocusRequest(afr);
        if (track != null && Lib.live(track)) release(); // Sender: Verbindung nicht im Hintergrund weiter puffern lassen
        if (wifi.isHeld()) wifi.release();
        angehalten();
        update();
    }

    /** Kurze Unterbrechung (Anruf, Ansage): nur anhalten; Fokus und Vordergrund bleiben, bei AUDIOFOCUS_GAIN geht es weiter. */
    private void pauseTransient() {
        if (!playing()) return;
        mp.pause();
        resumeOnGain = true;
        save();
        Wach.cancel(this, Wach.ENDE);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, note());
        update();
    }

    void toggle() { if (playing()) pause(); else play(); }

    void seek(long d) {
        if (mp == null || !prepared) return;
        long t = mp.getCurrentPosition() + d;
        if (t < 0) { if (idx > 0 && d < 0) { load(idx - 1, VOM_ENDE, wantPlay); return; } t = 0; }
        if (t >= mp.getDuration()) { if (idx + 1 < track.uris.length) { load(idx + 1, 0, wantPlay); return; } t = mp.getDuration() - 1000; }
        springeZu(t);
    }

    private void springeZu(long ms) {
        mp.seekTo((int) ms);
        save(ms);
        planEnd(ms);
        update();
    }

    /** „Nächster“ / „Voriger Titel“ am Kopfhörer: bei Musik das Stück wechseln, bei Hörbuch, Podcast und Radio 30 s springen. */
    private void springen(int d) {
        if (track != null && track.key.startsWith("m:")) chapter(d); else seek(d * 30000L);
    }

    void chapter(int d) {
        if (track == null) return;
        if (kapitelOffen || kapitel.length > 0 && busy()) return; // Augenblick nach dem Oeffnen: sonst spraenge es gleich zur naechsten Datei
        if (kapitel.length > 0 && mp != null && prepared) {
            long jetzt = mp.getCurrentPosition();
            int k = Kapitel.bei(kapitel, jetzt), z = k + d;
            if (d < 0 && jetzt - (k < 0 ? 0 : kapitel[k].ms) > 5000) z = k; // erst an den Anfang des Kapitels
            if (z >= 0 && z < kapitel.length && kapitel[z].ms < mp.getDuration()) { springeZu(kapitel[z].ms); return; }
            if (d < 0 && (idx == 0 || k < 0 && jetzt > 5000)) { springeZu(0); return; }
            if (d < 0) { letztesKapitel(track, idx); return; }
        }
        int n = idx + d;
        if (d < 0 && mp != null && prepared && mp.getCurrentPosition() > 5000) n = idx; // erst an den Anfang des Kapitels
        if (n < 0 || n >= track.uris.length) return;
        load(n, 0, wantPlay || playing());
    }

    /** Vom ersten Kapitel einer Datei zurueck: zum letzten Kapitel der Datei davor, nicht an deren Anfang. */
    private void letztesKapitel(Lib.Track t, int i) {
        new Thread(() -> {
            Kapitel[] k = Kapitel.lesen(t.uris[i - 1]);
            h.post(() -> { if (track == t && idx == i) load(i - 1, k.length == 0 ? 0 : k[k.length - 1].ms, wantPlay || playing()); });
        }, "kapitel").start();
    }

    /** „3/12 · Name“, wie bei Musik; "" ohne Kapitel. */
    String kapitelZeile() {
        int k = prepared ? Kapitel.bei(kapitel, position()) : -1;
        if (k < 0) return "";
        String nr = (k + 1) + "/" + kapitel.length;
        return kapitel[k].name.isEmpty() ? getString(R.string.chapter_n, nr) : nr + " · " + kapitel[k].name;
    }

    void speed(float d) {
        speed = Math.round(Math.max(0.5f, Math.min(2.5f, speed + d)) * 10f) / 10f;
        pos.edit().putFloat("_speed", speed).apply();
        if (playing()) {
            // Zurueck auf 1,0: Datei neu oeffnen, damit wieder der stromsparende Audiochip spielt
            if (speed == 1f) { save(); load(idx, position(), true); return; }
            try { mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(speed)); } catch (Exception ignored) { }
            planEnd();
        }
        update();
    }

    /** Schlaf-Timer direkt auf min Minuten (z. B. „Einschlafen mit Hörbuch“ aus der Schlafenszeit des Weckers). */
    void sleepIn(int min) {
        sleepStep = 0;
        for (int i = 0; i < SLEEP.length; i++) if (SLEEP[i] == min) sleepStep = i;
        sleepAt = min <= 0 ? 0 : System.currentTimeMillis() + min * 60000L;
        if (sleepAt > 0) Wach.at(this, Wach.SCHLAF, sleepAt); else Wach.cancel(this, Wach.SCHLAF);
        update();
    }

    void sleep() {
        sleepStep = (sleepStep + 1) % SLEEP.length;
        sleepAt = SLEEP[sleepStep] == 0 ? 0 : System.currentTimeMillis() + SLEEP[sleepStep] * 60000L;
        if (sleepAt > 0) Wach.at(this, Wach.SCHLAF, sleepAt); else Wach.cancel(this, Wach.SCHLAF);
        update();
    }

    boolean playing() { try { return mp != null && prepared && mp.isPlaying(); } catch (Exception e) { return false; } }
    boolean busy() { return mp != null && !prepared && error.isEmpty(); }
    long position() { try { return mp != null && prepared ? mp.getCurrentPosition() : 0; } catch (Exception e) { return 0; } }
    long duration() { try { return mp != null && prepared ? mp.getDuration() : 0; } catch (Exception e) { return 0; } }

    private void save() { save(position()); }

    private void save(long ms) {
        if (track == null || mp == null || !prepared || Lib.live(track)) return; // Radio hat keine Stelle
        pos.edit().putString(track.key, idx + ":" + ms).apply();
    }

    /** Gespeicherte Stelle in der aktuellen Datei (fuer das Neuladen nach einer Pause). */
    private long gespeichert() {
        String[] p = pos.getString(track.key, "0:0").split(":");
        try { return Integer.parseInt(p[0]) == idx ? Long.parseLong(p[1]) : 0; } catch (Exception e) { return 0; }
    }

    private void release() {
        if (mp != null) { try { mp.release(); } catch (Exception ignored) { } mp = null; }
        prepared = false;
        if (wifi.isHeld()) wifi.release();
    }

    /** Nach einer Pause: Ausgabe freigeben, aber noch eine Weile im Vordergrund bleiben (kein Wachhalter, kostet nichts). */
    private void angehalten() {
        h.removeCallbacks(blockerStop);
        h.postDelayed(blockerStop, 30000);
        h.removeCallbacks(vordergrundWeg);
        h.postDelayed(vordergrundWeg, NACHLAUF_MS);
        if (track != null) ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, note());
    }

    private void stopFg() {
        h.removeCallbacks(vordergrundWeg);
        h.removeCallbacks(blockerStop);
        h.postDelayed(blockerStop, 30000);
        stopForeground(false);
        if (wifi.isHeld() && !playing()) wifi.release();
        if (track != null) ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, note());
    }

    private String gemeldet = "";
    private void update() {
        boolean musik = track != null && track.key.startsWith("m:");
        String neu = titel() + "\n" + vonWem() + "\n" + idx + "\n" + duration();
        if (track != null && !neu.equals(gemeldet)) {
            gemeldet = neu;
            MediaMetadata.Builder b = new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, titel()).putString(MediaMetadata.METADATA_KEY_ARTIST, vonWem());
            if (duration() > 0) b.putLong(MediaMetadata.METADATA_KEY_DURATION, duration());
            if (musik) b.putString(MediaMetadata.METADATA_KEY_ALBUM, track.title).putLong(MediaMetadata.METADATA_KEY_TRACK_NUMBER, idx + 1).putLong(MediaMetadata.METADATA_KEY_NUM_TRACKS, track.uris.length);
            session.setMetadata(b.build());
        }
        // Auto und Startbildschirm sollen sehen, ob es laedt oder warum nichts kommt
        int stand = playing() ? PlaybackState.STATE_PLAYING : !error.isEmpty() ? PlaybackState.STATE_ERROR : wantPlay && busy() ? PlaybackState.STATE_BUFFERING : PlaybackState.STATE_PAUSED;
        session.setPlaybackState(new PlaybackState.Builder()
            .setErrorMessage(stand == PlaybackState.STATE_ERROR ? error : null)
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM | PlaybackState.ACTION_SEEK_TO)
            .setActiveQueueItemId(track != null && track.uris.length > 1 && !Lib.live(track) ? idx : MediaSession.QueueItem.UNKNOWN_ID)
            .setState(stand, position(), speed).build());
    }

    private Notification note() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel("hoeren") == null) {
            NotificationChannel ch = new NotificationChannel("hoeren", getString(R.string.channel_playback), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        return new Notification.Builder(this, "hoeren")
            .setSmallIcon(playing() ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause)
            .setCategory(Notification.CATEGORY_TRANSPORT) // Startbildschirm: Wiedergabe ist keine wartende Benachrichtigung
            .setContentTitle(track == null ? "" : track.title)
            .setContentText(speed == 1f ? null : String.format(Locale.getDefault(), "%.1f×", speed))
            .setContentIntent(zumPlayer())
            .setOngoing(playing())
            .build();
    }
}
