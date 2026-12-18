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
import android.media.PlaybackParams;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.wifi.WifiManager;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import java.util.Locale;

/**
 * Spielt Hoerbuecher und Folgen im Hintergrund, merkt sich die Stelle je Titel.
 * Akku: Bei Dateien auf dem Telefon haelt die App den Prozessor NICHT wach – der Audiochip spielt allein (Offload),
 * der Hauptprozessor schlaeft. Geweckt wird nur gezielt per Wecker: kurz vor Ende einer Datei (Kapitelwechsel)
 * und zum Schlaf-Timer. Nur beim Streamen bleiben Prozessor und WLAN wach, sonst stockt der Empfang.
 * Lebenszyklus (Android 8): Die App bindet den Dienst, solange sie sichtbar ist. Beim Abspielen startet er sich selbst
 * als Vordergrunddienst; nach einer Pause des Nutzers ist er wieder ein gewoehnlicher Dienst, den Android im
 * Hintergrund beenden darf – die Stelle ist dann gespeichert, "Weiterhoeren" setzt dort fort.
 * Kurze Unterbrechung (Anruf, Navigationsansage): nur anhalten, Vordergrund und Audiofokus behalten, danach weiter.
 */
public class PlayerService extends Service {
    static volatile PlayerService S;
    static final int[] SLEEP = {0, 15, 30, 45, 60};

    private MediaPlayer mp;
    private MediaPlayer blocker; // silent, always-on offload track: keeps the single offload output occupied (see blockerStart)
    private boolean prepared, wantPlay, focus;
    Lib.Track track;
    int idx;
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
    private void planEnd() {
        Wach.cancel(this, Wach.ENDE);
        if (!playing() || track == null || Lib.live(track) || track.uris[idx].startsWith("http")) return;
        long rest = (long) ((duration() - position()) / Math.max(0.5f, speed));
        if (rest > 0) Wach.at(this, Wach.ENDE, System.currentTimeMillis() + Math.max(0, rest - 1500));
    }

    @Override public void onCreate() {
        super.onCreate();
        Lib.einzelneTitel = getString(R.string.single_tracks);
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
            @Override public void onPlay() { play(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { seek(30000); }
            @Override public void onSkipToPrevious() { seek(-30000); }
            @Override public void onFastForward() { seek(30000); }
            @Override public void onRewind() { seek(-30000); }
        });
        wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL, "hoeren");
        wifi.setReferenceCounted(false);
        blockerStart();
        h.postDelayed(tick, 10000);
    }

    /**
     * This hardware has exactly one compress-offload output, and an offload output reopened on a track
     * change stays silent (resume after pause is fine, because there the output only goes to standby and
     * is not closed). A silent, permanently playing offload track keeps that one output occupied, so the
     * actual playback takes the deep-buffer/PCM route, whose output survives the track change.
     * Cost: local playback no longer runs power-efficiently via offload (the CPU stays awake while playing).
     */
    private void blockerStart() {
        try {
            blocker = new MediaPlayer();
            blocker.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            android.content.res.AssetFileDescriptor afd = getResources().openRawResourceFd(R.raw.silence);
            blocker.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            blocker.setLooping(true);
            blocker.setVolume(0f, 0f);
            blocker.setOnPreparedListener(m -> { try { m.start(); } catch (Exception ignored) { } });
            blocker.prepareAsync();
        } catch (Exception ignored) { }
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
        stopForeground(true); // Anzeige "pausiert" waere ohne Dienst nur noch ein Rest
        if (blocker != null) { try { blocker.release(); } catch (Exception ignored) { } blocker = null; }
        S = null;
        super.onDestroy();
    }

    // ---------- Steuerung ----------

    void open(Lib.Track t) {
        if (track != null && track.key.equals(t.key)) { if (!playing()) play(); return; }
        save();
        track = t;
        // Music albums (key "m:") always start fresh from track 1 - resuming mid-track is unexpected for music.
        // Audiobooks ("b:"), podcasts and radio ("r:") keep their saved position.
        boolean fresh = Lib.live(t) || t.key.startsWith("m:");
        String[] p = (fresh ? "0:0" : pos.getString(t.key, "0:0")).split(":");
        int i = 0; long ms = 0;
        try { i = Integer.parseInt(p[0]); ms = Long.parseLong(p[1]); } catch (Exception ignored) { }
        if (i < 0 || i >= t.uris.length) { i = 0; ms = 0; }
        pos.edit().putString("_last", t.key).putString("_lastTitle", t.title).apply();
        load(i, ms, true);
    }

    private void load(int i, long startMs, boolean autoplay) {
        release();
        idx = i;
        prepared = false;
        wantPlay = autoplay;
        error = "";
        mp = new MediaPlayer();
        boolean stream = track.uris[i].startsWith("http");
        // Local playback runs via PCM (the offload output is held by blockerStart()), so the CPU must stay
        // awake for local files too, not only while streaming.
        mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
        final long seekTo = startMs;
        mp.setOnPreparedListener(m -> {
            prepared = true;
            if (seekTo == VOM_ENDE) m.seekTo(Math.max(0, m.getDuration() - 30000)); // zurueck ueber die Kapitelgrenze
            else if (seekTo > 0 && seekTo < m.getDuration() - 2000) m.seekTo((int) seekTo);
            if (wantPlay) play();
            update();
        });
        mp.setOnCompletionListener(m -> next());
        mp.setOnErrorListener((m, what, extra) -> { error = getString(R.string.playback_error, what); prepared = false; wantPlay = false; ende(); return true; });
        try {
            String u = track.uris[idx];
            mp.setDataSource(u);
            if (u.startsWith("http") && autoplay) wifi.acquire(); // nur wenn gleich gespielt wird
            mp.prepareAsync();
        } catch (Exception e) {
            error = getString(R.string.file_unreadable);
        }
        update();
    }

    static final long VOM_ENDE = -1; // Startstelle: kurz vor Dateiende

    private void next() {
        if (Lib.live(track)) { error = getString(R.string.station_interrupted); wantPlay = false; ende(); return; }
        if (idx + 1 < track.uris.length) { load(idx + 1, 0, true); return; }
        pos.edit().remove(track.key).putBoolean("done_" + track.key, true).apply();
        wantPlay = false;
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

    void play() {
        if (mp == null) { if (track != null) load(idx, Lib.live(track) ? 0 : gespeichert(), true); return; } // z. B. Sender nach Pause
        wantPlay = true;
        if (!prepared) return;
        resumeOnGain = false;
        if (am.requestAudioFocus(afr) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { wantPlay = false; if (wifi.isHeld()) wifi.release(); update(); return; }
        // Nur bei geaendertem Tempo setzen: sonst bleibt die stromsparende Wiedergabe ueber den Audiochip aktiv
        if (speed != 1f) try { mp.setPlaybackParams(new PlaybackParams().setSpeed(speed)); } catch (Exception ignored) { }
        if (track.uris[idx].startsWith("http")) wifi.acquire();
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
            long zurueck = Math.max(0, mp.getCurrentPosition() - 3000);
            mp.seekTo((int) zurueck);
            save(zurueck); // seekTo ist asynchron: den berechneten Wert speichern, nicht getCurrentPosition()
        } else save();
        Wach.cancel(this, Wach.ENDE);
        am.abandonAudioFocusRequest(afr);
        if (track != null && Lib.live(track)) release(); // Sender: Verbindung nicht im Hintergrund weiter puffern lassen
        if (wifi.isHeld()) wifi.release();
        stopFg();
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
        mp.seekTo((int) t);
        save();
        planEnd();
        update();
    }

    void chapter(int d) {
        if (track == null) return;
        int n = idx + d;
        if (d < 0 && mp != null && prepared && mp.getCurrentPosition() > 5000) n = idx; // erst an den Anfang des Kapitels
        if (n < 0 || n >= track.uris.length) return;
        load(n, 0, wantPlay || playing());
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

    private void stopFg() {
        stopForeground(false);
        if (wifi.isHeld() && !playing()) wifi.release();
        if (track != null) ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, note());
    }

    private void update() {
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(playing() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position(), speed).build());
    }

    private Notification note() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel("hoeren") == null) {
            NotificationChannel ch = new NotificationChannel("hoeren", getString(R.string.channel_playback), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("player", true), PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, "hoeren")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(track == null ? "" : track.title)
            .setContentText(playing() ? getString(R.string.playing_speed, String.format(Locale.getDefault(), "%.1f", speed)) : getString(R.string.paused))
            .setContentIntent(pi)
            .setOngoing(playing())
            .build();
    }
}
