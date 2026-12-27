package de.schlenstedt.mp02.hoeren;

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser.MediaItem;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.service.media.MediaBrowserService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hoeren auf dem Autobildschirm: dieselben Listen in derselben Reihenfolge wie auf dem Telefon, fuer Android Auto und AARE.
 * Gespielt wird im PlayerService; hier stehen nur die Listen. Ein Album ist wie auf dem Telefon ein Druck, seine Titel
 * stehen dann in der Warteschlange der Wiedergabe.
 */
public class Auto extends MediaBrowserService {
    private static final String WURZEL = "/", INTERPRETEN = "/interpreten", ALBEN = "/alben", NEUESTE = "/neueste",
        BUECHER = "/buecher", PODCASTS = "/podcasts", RADIO = "/radio", MEHR = "/mehr", WER = "/i/", SENDUNG = "/p/";
    private static final int REITER = 3;       // ein vierter ist bei 800 Pixeln neben der laufenden Wiedergabe abgeschnitten
    private static final int FOLGEN = 50;      // je Sendung, am Steuer blaettert niemand weiter

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler h = new Handler();
    private boolean gebunden, liest;
    private long gelesen = -1;   // Stand des Musikordners, zu dem alle Dateien gelesen sind; nur im io-Faden

    private final ServiceConnection spieler = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            PlayerService s = PlayerService.S;
            if (s != null && getSessionToken() == null) setSessionToken(s.sitzung());
        }
        @Override public void onServiceDisconnected(ComponentName n) { }
    };

    @Override public void onCreate() {
        super.onCreate();
        Lib.namen(this);
        gebunden = bindService(new Intent(this, PlayerService.class), spieler, BIND_AUTO_CREATE);
    }

    @Override public void onDestroy() {
        io.shutdownNow();
        if (gebunden) unbindService(spieler);
        super.onDestroy();
    }

    @Override public BrowserRoot onGetRoot(String paket, int uid, Bundle hinweise) {
        Bundle b = new Bundle();
        b.putBoolean("android.media.browse.SEARCH_SUPPORTED", false);   // AARE 1.6.0 zeigt die Lupe trotzdem
        return new BrowserRoot(WURZEL, b);
    }

    @Override public void onLoadChildren(String id, Result<List<MediaItem>> r) {
        r.detach();
        try { io.execute(() -> { List<MediaItem> l; try { l = inhalt(id); } catch (RuntimeException e) { l = null; } r.sendResult(l); }); }
        catch (java.util.concurrent.RejectedExecutionException e) { r.sendResult(null); }
    }

    private List<MediaItem> inhalt(String id) {
        List<MediaItem> r = new ArrayList<>();
        Lib.Sammlung m = musik();
        if (WURZEL.equals(id) || MEHR.equals(id)) {
            if (!m.alben.isEmpty()) {
                r.add(ordner(INTERPRETEN, getString(R.string.artists), null));
                r.add(ordner(ALBEN, getString(R.string.albums), null));
                r.add(ordner(NEUESTE, getString(R.string.recent_short), null));
            }
            if (!Lib.books().isEmpty()) r.add(ordner(BUECHER, getString(R.string.audiobooks), null));
            if (!Lib.load(this).isEmpty()) r.add(ordner(PODCASTS, getString(R.string.podcasts), null));
            if (!Lib.radio().isEmpty()) r.add(ordner(RADIO, getString(R.string.radio), null));
            if (r.size() > REITER) {
                if (MEHR.equals(id)) return new ArrayList<>(r.subList(REITER - 1, r.size()));
                r.subList(REITER - 1, r.size()).clear();
                r.add(ordner(MEHR, getString(R.string.more), null));
            }
        } else if (INTERPRETEN.equals(id)) {
            for (Lib.Interpret i : m.interpreten) {
                if (i.alben.size() == 1) r.add(spielbar(i.alben.get(0).key, i.name, i.alben.get(0).title));
                else r.add(ordner(WER + Musik.wer(i.name), i.name, getResources().getQuantityString(R.plurals.n_albums, i.alben.size(), i.alben.size())));
            }
        } else if (ALBEN.equals(id)) { for (Lib.Track t : m.alben) r.add(spielbar(t.key, t.title, Lib.unterzeile(this, t, true)));
        } else if (NEUESTE.equals(id)) { for (Lib.Track t : m.neueste) r.add(spielbar(t.key, t.title, Lib.unterzeile(this, t, true)));
        } else if (id.startsWith(WER)) {
            for (Lib.Interpret i : m.interpreten) if (id.equals(WER + Musik.wer(i.name))) for (Lib.Track t : i.alben) r.add(spielbar(t.key, t.title, Lib.unterzeile(this, t, false)));
        } else if (BUECHER.equals(id)) { for (Lib.Track t : Lib.books()) r.add(spielbar(t.key, t.title, null));
        } else if (RADIO.equals(id)) { for (Lib.Track t : Lib.radio()) r.add(spielbar(t.key, t.title, t.sub));
        } else if (PODCASTS.equals(id)) { for (Lib.Feed f : Lib.load(this)) r.add(ordner(SENDUNG + f.url, f.title, null));
        } else if (id.startsWith(SENDUNG)) {
            for (Lib.Feed f : Lib.load(this)) if (id.equals(SENDUNG + f.url)) for (Lib.Ep e : f.eps.subList(0, Math.min(FOLGEN, f.eps.size()))) r.add(spielbar(e.key(), e.title, f.title));
        }
        return r;
    }

    /** Die Sammlung, wie sie gerade bekannt ist; Neues liest Hoeren danach und meldet die Listen dann noch einmal. */
    private Lib.Sammlung musik() {
        Lib.Sammlung m = Lib.sammlung(this);
        if (m.vollstaendig || liest || m.stand == gelesen) return m;
        liest = true;
        io.execute(() -> {
            gelesen = m.stand;   // auch wenn etwas unlesbar bleibt: nicht immer wieder von vorn
            Lib.musik(this, true);
            liest = false;
            h.post(() -> { for (String s : new String[]{WURZEL, INTERPRETEN, ALBEN, NEUESTE}) notifyChildrenChanged(s); });
        });
        return m;
    }

    private static MediaItem ordner(String id, String titel, String unter) { return new MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(titel).setSubtitle(unter).build(), MediaItem.FLAG_BROWSABLE); }
    private static MediaItem spielbar(String id, String titel, String unter) { return new MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(titel).setSubtitle(unter).build(), MediaItem.FLAG_PLAYABLE); }
}
