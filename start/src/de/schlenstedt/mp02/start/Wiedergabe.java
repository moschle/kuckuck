package de.schlenstedt.mp02.start;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.SystemClock;
import java.util.List;

/**
 * Die laufende oder kurz angehaltene Wiedergabe fuer den Startbildschirm: Titel, Oeffnen, Pause und Titelwechsel.
 * Fragt Androids Mediensitzungen ab (derselbe Zugriff wie fuer Benachrichtigungen, siehe Meldungen) und hoert nur zu,
 * solange der Startbildschirm sichtbar ist. Ohne Zugriff ist einfach nie etwas da.
 */
final class Wiedergabe {
    /** So lange nach einer Pause gilt die Wiedergabe noch als aktuell. */
    static final long PAUSE_MS = 10 * 60000L;
    static final String HOEREN = "de.schlenstedt.mp02.hoeren";

    private final Context c;
    private final Runnable neu;
    private final Handler h = new Handler();
    private MediaSessionManager m;
    private MediaController da;
    private PlaybackState stand;
    private String titel = "", wer = "";

    Wiedergabe(Context c, Runnable neu) { this.c = c; this.neu = neu; }

    private final MediaSessionManager.OnActiveSessionsChangedListener sitzungen = this::waehle;
    private final MediaController.Callback horcher = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) {
            boolean vorher = spielt(stand);
            stand = s;
            if (vorher != spielt(s)) neu.run();
        }
        @Override public void onMetadataChanged(MediaMetadata d) { lies(d); neu.run(); }
        @Override public void onSessionDestroyed() { waehle(null); }
    };

    void an() {
        try {
            ComponentName ich = new ComponentName(c, Meldungen.class);
            m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> l = m.getActiveSessions(ich);
            m.addOnActiveSessionsChangedListener(sitzungen, ich, h);
            waehle(l);
        } catch (Exception e) { m = null; waehle(null); } // kein Zugriff auf Benachrichtigungen
    }

    void aus() {
        if (m != null) try { m.removeOnActiveSessionsChangedListener(sitzungen); } catch (Exception ignored) { }
        m = null;
        if (da != null) da.unregisterCallback(horcher);
        da = null; stand = null; // beim naechsten an() frisch
    }

    /** Was spielt, sonst was zuletzt angehalten wurde. */
    private void waehle(List<MediaController> l) {
        MediaController b = null; PlaybackState bs = null;
        if (l != null) for (MediaController x : l) {
            PlaybackState s = x.getPlaybackState();
            // auch lange Angehaltenes beobachten (da() bleibt falsch): beim Weiterspielen aendert sich die Liste der Sitzungen nicht
            if (!gilt(s) && (s == null || s.getState() != PlaybackState.STATE_PAUSED)) continue;
            if (b == null || (spielt(s) && !spielt(bs)) || (spielt(s) == spielt(bs) && s.getLastPositionUpdateTime() > bs.getLastPositionUpdateTime())) { b = x; bs = s; }
        }
        if (da != null) da.unregisterCallback(horcher);
        da = b; stand = bs;
        if (da != null) { da.registerCallback(horcher, h); lies(da.getMetadata()); }
        neu.run();
    }

    private void lies(MediaMetadata d) {
        String t = d == null ? null : d.getString(MediaMetadata.METADATA_KEY_TITLE), w = d == null ? null : d.getString(MediaMetadata.METADATA_KEY_ARTIST);
        titel = t == null ? "" : t.trim(); wer = w == null ? "" : w.trim();
    }

    private static boolean spielt(PlaybackState s) { return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING); }
    private static boolean gilt(PlaybackState s) {
        return spielt(s) || (s != null && s.getState() == PlaybackState.STATE_PAUSED && SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime() < PAUSE_MS);
    }

    boolean da() { return da != null && gilt(stand); }
    boolean spielt() { return spielt(stand); }
    String titel() { return titel.isEmpty() && da != null ? Wahl.name(c, da.getPackageName()) : titel; }
    String wer() { return wer; }
    /** Eine Zeile fuer den Ruhebildschirm: nur Text. */
    String zeile() { return wer.isEmpty() || wer.equalsIgnoreCase(titel()) ? titel() : titel() + " · " + wer; }

    void oeffne() {
        if (da == null) return;
        try { da.getSessionActivity().send(); return; } catch (Exception ignored) { } // keine oder abgelaufen
        Intent i = c.getPackageManager().getLaunchIntentForPackage(da.getPackageName());
        if (i != null) try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
    }

    /** Auch nach langer Pause: die angehaltene Wiedergabe, sonst das zuletzt Gehoerte in Hoeren (angehalten). null = schon geoeffnet. */
    Intent zuletzt() {
        if (da != null) { oeffne(); return null; }
        return new Intent().setClassName(HOEREN, HOEREN + ".MainActivity").putExtra("player", true).putExtra("zuletzt", true);
    }

    void pauseOderWeiter() {
        if (da == null) return;
        if (spielt()) da.getTransportControls().pause(); else da.getTransportControls().play();
    }

    /** Voriger oder naechster Titel. Hoeren springt auf „weiter“ (Kopfhoerer) 30 Sekunden und hat fuer Titel ein eigenes Kommando. */
    void titel(boolean vor) {
        if (da == null) return;
        MediaController.TransportControls t = da.getTransportControls();
        if (HOEREN.equals(da.getPackageName())) t.sendCustomAction(vor ? "titel_vor" : "titel_zurueck", null);
        else if (vor) t.skipToNext(); else t.skipToPrevious();
    }
}
