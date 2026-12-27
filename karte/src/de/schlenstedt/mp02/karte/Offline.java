package de.schlenstedt.mp02.karte;

import android.app.Application;
import android.graphics.Bitmap;
import android.os.Environment;
import android.util.LruCache;

import org.mapsforge.core.graphics.GraphicFactory;
import org.mapsforge.core.graphics.TileBitmap;
import org.mapsforge.core.model.Tag;
import org.mapsforge.core.model.Tile;
import org.mapsforge.map.android.graphics.AndroidGraphicFactory;
import org.mapsforge.map.datastore.MapDataStore;
import org.mapsforge.map.datastore.MapReadResult;
import org.mapsforge.map.datastore.MultiMapDataStore;
import org.mapsforge.map.datastore.Way;
import org.mapsforge.map.layer.cache.TileCache;
import org.mapsforge.map.layer.renderer.DatabaseRenderer;
import org.mapsforge.map.layer.queue.Job;
import org.mapsforge.map.layer.renderer.RendererJob;
import org.mapsforge.map.model.DisplayModel;
import org.mapsforge.map.model.common.Observer;
import org.mapsforge.map.reader.MapFile;
import org.mapsforge.map.rendertheme.StreamRenderTheme;
import org.mapsforge.map.rendertheme.rule.RenderThemeFuture;

import java.io.File;
import java.io.InputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Karte ohne Netz: zeichnet Kacheln aus Kartendateien in /sdcard/MP02/karten (*.map, Mapsforge-Format; der Stil passt zu
 * OpenAndroMaps V5 mit Hoehenlinien und Wanderwegen). Die Dateien laedt jeder selbst, sie gehoeren nicht zur App.
 * Grau wie Esris Karte, damit derselbe Farbfilter Punkts Farben daraus macht. Alles laeuft nur im Kachel-Thread. Ohne Kartendatei kostet das nichts: Mapsforge wird erst mit der ersten Datei geladen.
 */
final class Offline {
    static final File ORDNER = new File(Environment.getExternalStorageDirectory(), "MP02/karten");

    private final Application app;
    private final Runnable geaendert; // andere Dateien als vorher: gezeichnete Kacheln verwerfen
    private boolean suchen = true;
    private String stand = "";       // Namen, Groessen und Zeiten der geladenen Dateien
    private final LruCache<String, Boolean> voll = new LruCache<>(200);
    private MultiMapDataStore daten; // null: keine brauchbare Datei
    private DatabaseRenderer grund;
    private Namen namen;
    private RenderThemeFuture grundStil, namenStil;
    private DisplayModel anzeige;
    private Merkliste gezeichnet;

    Offline(Application app, Runnable geaendert) { this.app = app; this.geaendert = geaendert; }

    /** Nachsehen, ob Dateien dazugekommen oder verschwunden sind. */
    void neuSuchen() { suchen = true; bereit(); }

    /** Liegt die ganze Kachel in einer Datei? Dann braucht sie kein Netz. */
    boolean ganz(int z, int x, int y) { return bereit() && daten.supportsFullTile(new Tile(x, y, (byte) z, 256)) && voll(z, x, y); }

    /** Die Dateien nennen nur ein Rechteck, enden aber an der Landesgrenze: dahinter ist nichts als Grund. Deshalb muss in
     *  jeder Ecke der Kachel (ab Stufe 14: ihrer Kachel auf Stufe 14) etwas liegen. Ist eine Ecke wirklich leer, etwa auf
     *  einem See, kommt diese Kachel eben aus dem Netz, solange es eines gibt. */
    private boolean voll(int z, int x, int y) {
        int d = Math.max(0, z - 14), ez = z - d, ex = x >> d, ey = y >> d;
        String k = ez + "_" + ex + "_" + ey;
        Boolean v = voll.get(k);
        if (v != null) return v;
        v = true;
        for (int i = 0; i < 4 && v; i++) v = etwasIn(new Tile((ex << 2) + (i % 2) * 3, (ey << 2) + (i / 2) * 3, (byte) (ez + 2), 256));
        voll.put(k, v);
        return v;
    }

    private boolean etwasIn(Tile t) {
        MapReadResult r = daten.readMapData(t);
        if (r == null) return false;
        if (!r.pois.isEmpty()) return true;
        for (Way w : r.ways) {
            boolean meer = false; // Meer und Land liegen als Flaechen ueberall, auch ausserhalb der Grenze
            for (Tag g : w.tags) if ("natural".equals(g.key) && ("sea".equals(g.value) || "nosea".equals(g.value))) meer = true;
            if (!meer) return true;
        }
        return false;
    }

    /** Liegt wenigstens ein Teil der Kachel in einer Datei? */
    boolean teils(int z, int x, int y) { return bereit() && daten.supportsTile(new Tile(x, y, (byte) z, 256)); }

    /** Strassen, Wasser und Gruen einer Kachel fuer die Karte im Auto; null, wenn sie in keiner Datei liegt. */
    java.util.List<Autokarte.Stueck> strassen(int z, int x, int y) {
        if (!ganz(z, x, y)) return null;
        MapReadResult r = daten.readMapData(new Tile(x, y, (byte) z, 256));
        return r == null ? null : Autokarte.lies(r, z, x, y);
    }

    /** {Grundkarte, Namen}; Namen mit durchsichtigem Grund. */
    Bitmap[] kachel(int z, int x, int y) {
        Tile t = new Tile(x, y, (byte) z, 256);
        return new Bitmap[]{male(grund, grundStil, t, false), male(namen, namenStil, t, true)};
    }

    private Bitmap male(DatabaseRenderer r, RenderThemeFuture stil, Tile t, boolean durchsichtig) {
        RendererJob j = new RendererJob(t, daten, stil, anzeige, 1f, durchsichtig, false);
        TileBitmap b = r.executeJob(j);
        if (durchsichtig) namen.fertig(t);
        if (b == null) return null;
        Bitmap a = AndroidGraphicFactory.getBitmap(b);
        Bitmap eigen = a.copy(a.getConfig(), false); // Mapsforge verwendet seine Bitmaps wieder
        if (durchsichtig) gezeichnet.put(j, b);
        b.decrementRefCount(); // gibt sie frei
        return eigen;
    }

    private boolean bereit() {
        if (suchen) { suchen = false; lade(); }
        return daten != null;
    }

    static File[] dateien() {
        File[] d = ORDNER.listFiles((o, n) -> n.endsWith(".map") && !n.startsWith("."));
        if (d == null) d = new File[0];
        Arrays.sort(d);
        return d;
    }

    private void lade() {
        File[] d = dateien();
        StringBuilder s = new StringBuilder();
        for (File f : d) s.append(f.getName()).append(' ').append(f.length()).append(' ').append(f.lastModified()).append('\n');
        if (s.toString().equals(stand)) return;
        if (!stand.isEmpty() || d.length > 0) geaendert.run();
        stand = s.toString();
        zu();
        MultiMapDataStore m = new MultiMapDataStore(MultiMapDataStore.DataPolicy.RETURN_ALL);
        int gut = 0;
        for (File f : d) {
            try { m.addMapDataStore(new MapFile(f), false, false); gut++; }
            catch (Exception e) { android.util.Log.w("Karten", "Kartendatei unbrauchbar: " + f.getName() + " (" + e.getMessage() + ")"); }
        }
        if (gut == 0) return;
        try {
            if (AndroidGraphicFactory.INSTANCE == null) AndroidGraphicFactory.createInstance(app);
            DisplayModel.setDeviceScaleFactor(1f);
            anzeige = new DisplayModel();
            anzeige.setFixedTileSize(256);
            grundStil = stil("karte.xml");
            namenStil = stil("namen.xml");
            gezeichnet = new Merkliste();
            grund = new DatabaseRenderer(m, AndroidGraphicFactory.INSTANCE, gezeichnet, null, false, false, null);
            namen = new Namen(m, AndroidGraphicFactory.INSTANCE, gezeichnet);
            daten = m;
        } catch (Exception e) { android.util.Log.w("Karten", "Karte ohne Netz startet nicht", e); m.close(); }
    }

    private RenderThemeFuture stil(String name) throws Exception {
        try (InputStream in = app.getAssets().open(name)) {
            RenderThemeFuture f = new RenderThemeFuture(AndroidGraphicFactory.INSTANCE, new StreamRenderTheme("", in), anzeige);
            f.run();
            f.get();
            return f;
        }
    }

    /** Dateien schliessen. Nur im Kachel-Thread. */
    void zu() {
        if (daten != null) daten.close();
        daten = null; gezeichnet = null;
        voll.evictAll();
    }

    /** Zeichnet nur Namen und meldet fertige Kacheln ab (sonst hielte Mapsforge sie fuer noch in Arbeit). */
    private static final class Namen extends DatabaseRenderer {
        Namen(MapDataStore d, GraphicFactory g, TileCache c) { super(d, g, c, null, true, false, null); }
        void fertig(Tile t) { removeTileInProgress(t); }
    }

    /** Mapsforge sieht hier nach, welche Nachbarn ihre Namen schon haben, damit keiner an der Kachelkante abgeschnitten
     *  wird. Gemerkt wird nur, dass es die Kachel gab: die Bilder selbst haelt MainActivity. */
    private static final class Merkliste implements TileCache {
        private final Map<Job, Boolean> da = new LinkedHashMap<Job, Boolean>(48, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Job, Boolean> e) { return size() > 36; }
        };
        @Override public boolean containsKey(Job j) { return da.containsKey(j); }
        @Override public void put(Job j, TileBitmap b) { da.put(j, true); }
        @Override public TileBitmap get(Job j) { return null; }
        @Override public TileBitmap getImmediately(Job j) { return null; }
        @Override public int getCapacity() { return 36; }
        @Override public int getCapacityFirstLevel() { return 36; }
        @Override public void setWorkingSet(Set<Job> s) { }
        @Override public void purge() { da.clear(); }
        @Override public void destroy() { da.clear(); }
        @Override public void addObserver(Observer o) { }
        @Override public void removeObserver(Observer o) { }
    }
}
