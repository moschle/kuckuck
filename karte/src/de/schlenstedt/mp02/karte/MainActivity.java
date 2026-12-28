package de.schlenstedt.mp02.karte;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Lautstaerke;
import de.schlenstedt.mp02.ui.Ortung;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Zeichen;
import de.schlenstedt.mp02.ui.Zuhause;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Karte, Fusswege, Bus und Bahn, Abfahrten im Punkt-Stil (frueher zwei Apps: Karte und Abfahrten).
 * Dunkle Karte (Esri Dark Gray Canvas), eigener Standort als weisser Punkt; Fusswege gepunktet (OSRM, auf Android vor 10
 * Transitous), Fahrten mit Bus und Bahn durchgezogen (Transitous), Ein- und Ausstieg als Ring, Zwischenhalte als Punkte.
 * Mit Ziel steht unter der Karte ein Feld mit zwei Zeilen: gross das Naechste (Entfernung, Abfahrt, Halte), darunter wohin.
 * Zu Fuss unterwegs dreht sich die Karte in Gehrichtung und rueckt naeher heran, der Standort steht im unteren Drittel.
 * GPS laeuft nur, solange die App im Vordergrund ist; nichts im Hintergrund.
 * Tasten Karte: Pfeile verschieben · 1/3 kleiner/groesser · 5 bzw. * zu mir · # suchen (Orte und Haltestellen) ·
 * 2 Haltestellen (Favoriten, in der Naehe) · 0 nach Hause (mit Weg: loeschen) · 7 zu Fuss / Bus und Bahn ·
 * mit Verbindung: 4/6 frueher/spaeter, 5 Rueckfahrt, Punkt Abschnitte · mit Fussweg: Punkt Schritte.
 * Kacheln: ein Lade-Thread, neueste Anfrage zuerst, begrenzte Warteschlange; nicht mehr sichtbare Kacheln werden
 * uebersprungen, fehlgeschlagene erst nach einer Pause (1 min, dann laenger) erneut versucht.
 * Von aussen: Extra „suche“ (Text) sucht gleich; Extra „ziel“ (Text) und „an“ (ms) sucht eine Verbindung mit Ankunft
 * vor diesem Zeitpunkt (Kalender: Ort und Beginn eines Termins). Extra „zuhause“ (true, Ersteinrichtung im Helfer):
 * gleich die Suche oeffnen; 0 auf einem Treffer speichert ihn als Zuhause und kehrt zurueck.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite implements LocationListener {
    static final String UA = "MP02Rebirth/0.2 (+https://moritzschlenstedt.de)";
    static final String ESRI = "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/%s/MapServer/tile/%d/%d/%d";
    static final String API = "https://api.transitous.org/api/";
    static final int KARTE = 0, SUCHE = 1, TREFFER = 2, MENUE = 3, WEG = 4, FAHRTEN = 5, ABSCHNITTE = 6, TAFEL = 7, FAVORITEN = 8, GEBIETE = 9, FRAGE = 10, STIMMEN = 11;
    static final int ZU_FUSS = 1, MIT_BAHN = 2, ABFAHRTEN = 3, ALS_ZUHAUSE = 4, ZUM_WEG = 5, ZUM_ANFANG = 6, MIT_AUTO = 7, START_WAEHLEN = 8, ANSAGEN = 9, ANSAGE_LAUT = 10, ANSAGE_STIMME = 11; // Eintraege im Menue eines Treffers
    static final int BLASS = 0x55ffffff;

    double lat = 51.3397, lon = 12.3731; // Start: Leipzig, danach letzter Ausschnitt
    int z = 15, modus = KARTE;
    boolean folgen = true;
    Location ich; long letzteOrtung;
    Ansagen ansagen;
    Lautstaerke laut;
    boolean lautWahl, ansageTaste, ansageLang;
    int selStimme, stimmenZurueck;
    Ort ziel; // aktuelles Ziel (Fussweg oder Verbindung)
    int verkehrsart = ZU_FUSS; // zuletzt gewaehlte Art (gilt fuer 0 = nach Hause)
    int zielArt = ZU_FUSS; // Art des aktuellen Ziels
    final List<double[]> route = new ArrayList<>();
    final List<Schritt> schritte = new ArrayList<>();
    int schritt, selWeg;
    Fuehrung fuehrung; // wie weit man auf dem Fussweg schon ist
    long letzteNeuberechnung;
    int ladeWegNr = -1;
    boolean gpsMeldung;
    volatile boolean zu; // Activity beendet: nichts mehr starten
    String meldung = "";
    Runnable ortungAus; // laufende Ortung abbrechen

    // Suche
    final List<Ort> treffer = new ArrayList<>();
    int suchNr;
    boolean startSuche;
    Ort manuellerStart;
    int selTreffer, selMenue, trefferZurueck = KARTE, fahrtenZurueck = KARTE; // fahrtenZurueck: woher die Verbindungen aufgerufen wurden
    Ort gewaehlt;
    final List<Ort> ziele = new ArrayList<>(); // letzte Ziele, neuestes zuerst
    // Karte ohne Netz
    List<Laden.Gebiet> gebiete;  // alle ladbaren Karten, beim ersten Oeffnen gelesen
    String ordner;               // geoeffneter Erdteil; null = erste Seite
    int selGebiet, selOrdner;
    String wegeText;    // Suchtext fuer die Zeile „Wanderwege“ in den Treffern; null = keine Zeile
    List<Ort> ohneWege; // die Liste zeigt Wanderwege: die Treffer davor, fuer Zurueck
    boolean letzte; // die Treffer sind die letzten Ziele; 0 entfernt eines, nach Rueckfrage
    Runnable nachJa; int vorFrage; // Rueckfrage: was Ja tut und wohin Nein fuehrt
    // Bus und Bahn
    Ort von, nach;
    long ankunft; // aus dem Kalender: Beginn des Termins (sonst 0 = ab jetzt)
    final List<Trip> trips = new ArrayList<>();
    int selTrip, selAbschnitt, planNr;
    String prevCursor, nextCursor;
    boolean ladePlan, wartetFahrt, wartetNahe;
    Trip fahrt; // auf der Karte gezeigte Verbindung
    Wanderweg wander; // auf der Karte gezeigter Wanderweg
    int wegNr;        // zaehlt das Oeffnen von Wanderwegen: nur der zuletzt gewaehlte erscheint
    boolean vomWeg;   // das Menue gehoert zu einer Stelle an diesem Weg
    int abschnitt, halt; // Fuehrung: aktueller Abschnitt, zuletzt erreichter Halt darin
    int gezeigt = -1;     // Abschnitt, auf den die Karte zuletzt eingepasst wurde (-2: Uebersicht der ganzen Fahrt)
    float dreh;           // Gehrichtung oben: Drehung der Karte in Grad (0 = Norden oben)
    boolean gehen;        // zu Fuss unterwegs: Gehrichtung oben, naeher heran, Standort im unteren Drittel
    int wegFuer = -1;     // Ziel (planNr), dessen Fussweg schon einmal ganz gezeigt wurde
    // Haltestellen und Tafel
    final List<Ort> favs = new ArrayList<>();
    int selFav, scroll, tafelZurueck = FAVORITEN;
    boolean ladeTafel;
    Ort tafelHalt;
    final List<Dep> deps = new ArrayList<>();
    long tafelVersuch, tafelVon; // letzter Abruf; von wann die Abfahrten sind

    SharedPreferences prefs;
    LocationManager lm;
    final Handler h = new Handler(Looper.getMainLooper());
    final ExecutorService pool = Executors.newSingleThreadExecutor(); // Suche, Wege, Verbindungen, Tafel
    final LruCache<String, Bitmap> cache = new LruCache<>(36), namen = new LruCache<>(36); // Grundkarte und Strassennamen getrennt: gedreht ohne Namen
    final Set<String> laedt = Collections.synchronizedSet(new HashSet<String>());
    final Map<String, long[]> fehler = new HashMap<>(); // Kachel -> {nicht vor (uptime), Pause in ms}; nur im UI-Thread
    volatile Set<String> sichtbar = new HashSet<>();
    long kachelnAb; // kurz nach dem Start keine Kacheln laden (GPS, WLAN-Suche und Kacheln nicht alle zugleich)
    final Runnable spaeter = () -> MainActivity.this.karte.invalidate();
    String kurzText = "";
    final Runnable meldungWeg = () -> { if (MainActivity.this.meldung.equals(MainActivity.this.kurzText)) MainActivity.this.meldung = ""; MainActivity.this.karte.invalidate(); };
    // Kacheln: ein Thread, neueste zuerst (LIFO), hoechstens 12 warten – aeltere fallen heraus
    final LinkedBlockingDeque<Runnable> warte = new LinkedBlockingDeque<Runnable>() {
        @Override public boolean offer(Runnable r) {
            while (size() >= 12) {   // nur Kacheln fallen heraus, nie „neue Karte suchen“
                Runnable alt = null;
                for (java.util.Iterator<Runnable> i = descendingIterator(); alt == null && i.hasNext(); ) { Runnable x = i.next(); if (x instanceof Lade) alt = x; }
                if (alt == null) break;
                if (remove(alt)) laedt.remove(((Lade) alt).k);
            }
            return offerFirst(r);
        }
    };
    final ThreadPoolExecutor kachelPool = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, warte);
    File kacheln;
    Offline offline; // Karte aus Dateien auf dem Telefon, nur im Kachel-Thread
    final Set<String> ausDatei = Collections.synchronizedSet(new HashSet<String>()); // Kacheln daraus (fuer die Quellenangabe)

    Karte karte; Punkt.Liste liste; Eingabe eingabe; LinearLayout suchBox;

    /** Takt, nur solange die App sichtbar ist: Tafel alle 60 s neu (jeder Abruf weckt das Funkmodul), Minuten alle 15 s. */
    final Runnable tick = new Runnable() {
        @Override public void run() {
            if (zu) return;
            if (modus == TAFEL) {
                if (!ladeTafel && System.currentTimeMillis() - tafelVersuch > 60000) ladeTafel();
                liste.auffrischen(tafelZeilen());   // Minuten zaehlen herunter, Abgefahrenes faellt heraus
            } else if (modus == KARTE && fahrt != null) { fuehreFahrt(); karte.invalidate(); }
            else if (modus == FAHRTEN && !trips.isEmpty() && !ladePlan) liste.auffrischen(fahrtenZeilen()); // „in 4 min“ zaehlt herunter
            h.postDelayed(this, 15000);
        }
    };

    /** Schritt eines Fusswegs: an (lat, lon) in Richtung art (Zeichen.LINKS ...) auf die Strasse name, dort m Meter weit. */
    static final class Schritt {
        final int art; final String name; final double lat, lon, m; final boolean ende;
        Schritt(int art, String name, double la, double lo, double m) {
            this.art = art; this.name = name == null ? "" : name.trim(); lat = la; lon = lo; this.m = m; ende = art == Zeichen.ZIEL;
        }
    }

    /** Ort aus der Suche: Adresse/Ort (halt == null) oder Haltestelle (halt = Transitous-ID). */
    static final class Ort {
        final String name, halt; final double lat, lon;
        String sub, kurz; // kurz: Kuerzel eines Wanderwegs („E1“)
        String hausnummer;
        long weg;      // Wanderweg: Nummer der OSM-Relation, sonst 0
        boolean still; // Stelle an einem Wanderweg: kommt nicht unter die letzten Ziele
        Ort(String name, double lat, double lon, String halt) { this.name = name; this.lat = lat; this.lon = lon; this.halt = halt; }
        String platz() { return halt != null ? halt : String.format(Locale.ROOT, "%.6f,%.6f", lat, lon); }
    }

    static final class Dep { String line, dir, track; long when, plan; boolean cancelled; }
    static final class Halt {
        final String name; final double lat, lon; final long zeit;
        Halt(String n, double la, double lo, long t) { name = n; lat = la; lon = lo; zeit = t; }
    }
    static final class Leg {
        String mode = "", line = "", dir = "", track = "";
        Halt von, nach;
        boolean fahrzeug; // false = Fussweg
        long start, plan, end; int mins; boolean cancelled;
        final List<Halt> halte = new ArrayList<>(); // Einstieg, Zwischenhalte, Ausstieg (nur Fahrten)
        final List<double[]> form = new ArrayList<>(); // Verlauf auf der Karte
        boolean fuss() { return !fahrzeug || halte.size() < 2; }
    }
    static final class Trip { JSONObject roh; long start, end, plan; int transfers; final List<Leg> legs = new ArrayList<>(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        prefs = getSharedPreferences("karte", MODE_PRIVATE);
        ansagen = new Ansagen(this, prefs.getBoolean("ansagen", false), prefs.getString("ansagenStimme", "auto"));
        lat = Double.longBitsToDouble(prefs.getLong("lat", Double.doubleToLongBits(lat)));
        lon = Double.longBitsToDouble(prefs.getLong("lon", Double.doubleToLongBits(lon)));
        z = Math.max(13, Math.min(16, prefs.getInt("z", z))); // weiter draussen stehen nur Namen auf Schwarz: so geht Karten nicht auf
        verkehrsart = prefs.getInt("verkehrsart", prefs.getBoolean("oev", false) ? MIT_BAHN : ZU_FUSS);
        leseFavs();
        kacheln = new File(getCacheDir(), "esri");
        kacheln.mkdirs();
        offline = new Offline(getApplication(), () -> h.post(() -> { cache.evictAll(); namen.evictAll(); fehler.clear(); karte.invalidate(); }));
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);

        karte = new Karte(this);
        liste = new Punkt.Liste(this);
        eingabe = new Eingabe(this, getString(R.string.search_hint));
        eingabe.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        eingabe.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int n, int m) { }
            @Override public void onTextChanged(CharSequence t, int a, int n, int m) { }
            @Override public void afterTextChanged(android.text.Editable t) { if (modus == SUCHE) liste.set(sucheZeilen(), 0); }
        });
        eingabe.setOnEditorActionListener((v, a, e) -> { suchen(); return true; });
        suchBox = new LinearLayout(this);
        suchBox.setOrientation(LinearLayout.VERTICAL);
        // wie Punkts Suchfeld: Zeile in Auswahlgroesse (40) auf der Hoehe der Auswahl, ab 5, ohne Linie
        eingabe.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Punkt.FOCUS_T * Punkt.scale(this));
        eingabe.setPadding(Punkt.FOCUS_X, 0, (int) (6 * Punkt.scale(this)), 0);
        suchBox.setPadding(0, (int) (Punkt.kopf(getResources().getDisplayMetrics().heightPixels / Punkt.scale(this)) * Punkt.scale(this)), 0, 0);
        suchBox.addView(eingabe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout root = new FrameLayout(this);
        root.addView(karte);
        root.addView(liste);
        root.addView(suchBox);
        setContentView(root);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        laut = Lautstaerke.ueber(this);
        zeige(KARTE);
        Intent i = getIntent();
        // Von aussen (Kalender): „ziel“ + „an“ = Verbindung zum Ort des Termins; „suche“ = gleich nach diesem Ort suchen
        String zielText = i == null ? null : i.getStringExtra("ziel");
        String suche = i == null ? null : i.getStringExtra("suche");
        if (zielText != null && !zielText.trim().isEmpty()) {
            long an = i.getLongExtra("an", 0);
            i.removeExtra("ziel");
            kalenderZiel(zielText.trim(), an);
        } else if (suche != null && !suche.trim().isEmpty()) {
            i.removeExtra("suche");
            zeige(SUCHE);
            eingabe.setText(suche.trim());
            suchen();
        } else if (i != null && i.getBooleanExtra("zuhause", false)) {
            i.removeExtra("zuhause");
            einrichtung = true;
            zeige(SUCHE);
        } else { holeFahrt(); holeWeg(); }
    }

    boolean einrichtung; // von der Ersteinrichtung geoeffnet: Zuhause suchen und speichern

    @Override protected void onResume() {
        super.onResume();
        ansagen.resume();
        bildschirmAn();
        Punkt.fenster(this);
        karte.invalidate(); liste.invalidate();
        kachelnAb = android.os.SystemClock.uptimeMillis() + 1000;
        kachelPool.execute(offline::neuSuchen);
        Laden.geaendert = () -> h.post(this::gebieteAuffrischen);
        Laden.fertig = () -> h.post(() -> { if (!zu) kachelPool.execute(offline::neuSuchen); });
        try { Laden.weiter(this); } catch (Exception ignored) { }   // angehaltenes Laden fortsetzen
        gebieteAuffrischen();   // waehrend einer anderen App ging das Laden weiter oder wurde fertig
        if (gpsMeldung) { meldung = ""; gpsMeldung = false; }
        try {
            Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l != null && System.currentTimeMillis() - l.getTime() < 10 * 60000L) onLocationChanged(l);
            Ortung.starthilfe(this);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 3, this);
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) { meldung = getString(R.string.gps_off_settings); gpsMeldung = true; }
        } catch (SecurityException | IllegalArgumentException e) { meldung = getString(R.string.no_gps_access); gpsMeldung = true; }
        if (ich == null) { // gerade erst von Wetter bestimmt: gleich zeigen, ohne neue Ortung
            Location g = Ortung.letzte(10 * 60000L);
            if (g != null) onLocationChanged(g);
        }
        ortung();
        h.removeCallbacks(tick);
        h.post(tick);
    }

    @Override protected void onPause() {
        super.onPause();
        ansagen.pause();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        lautWahl = ansageTaste = ansageLang = false;
        laut.weg();
        Laden.geaendert = null; Laden.fertig = null;   // beim Wiederkommen wird ohnehin nachgesehen
        lm.removeUpdates(this); // kein GPS im Hintergrund
        merkeFahrt();
        if (ortungAus != null) { ortungAus.run(); ortungAus = null; }
        h.removeCallbacks(spaeter);
        h.removeCallbacks(tick); // Tafel nur neu laden, solange sie sichtbar ist
        prefs.edit().putLong("lat", Double.doubleToLongBits(lat)).putLong("lon", Double.doubleToLongBits(lon)).putInt("z", z).apply();
    }

    @Override protected void onDestroy() {
        zu = true;
        ansagen.close();
        if (ortungAus != null) { ortungAus.run(); ortungAus = null; }
        lm.removeUpdates(this);
        h.removeCallbacksAndMessages(null);
        pool.shutdownNow();
        kachelPool.getQueue().clear();
        kachelPool.execute(offline::zu); // im selben Thread wie das Zeichnen, damit nichts mitten im Lesen schliesst
        kachelPool.shutdown();
        super.onDestroy();
    }

    // ---------- Standort ----------

    /** Einmalige Ortung (WLAN, Funkzellen, GPS), falls noch keine Position da ist; endet von selbst bzw. in onPause. */
    void ortung() {
        if (zu || ich != null || ortungAus != null) return;
        ortungAus = Ortung.finden(this, (l, f) -> {
            ortungAus = null;
            if (zu) return;
            if (l != null) { if (ich == null) onLocationChanged(l); return; }
            if (manuellerStart != null || startSuche) return;
            // keine Position: Verbindung ab Zuhause suchen, sonst kurz sagen, warum
            if (wartetFahrt && abZuhause()) return;
            wartetFahrt = false; wartetNahe = false;
            String m = f == null || f.isEmpty() ? getString(R.string.common_no_gps) : f;
            if (ziel != null && manuellerStart == null && route.isEmpty() && trips.isEmpty()) m = getString(R.string.choose_start_no_location);
            meldung = m; liste.status(m); karte.invalidate();
        });
    }

    @Override public void onLocationChanged(Location l) {
        if (zu || l == null) return;
        ich = l;
        letzteOrtung = System.currentTimeMillis();
        if (LocationManager.GPS_PROVIDER.equals(l.getProvider())) Ortung.merken(l); // fuer Wetter (hoechstens einmal je Minute)
        if (folgen) { lat = l.getLatitude(); lon = l.getLongitude(); }
        if (meldung.equals(getString(R.string.locating))) meldung = "";
        if (wartetFahrt && ziel != null && !startSuche) { wartetFahrt = false; fahrtenSuchen(); }
        if (wartetNahe) { wartetNahe = false; nahe(); }
        if (wander != null && wander.standort(l.getLatitude(), l.getLongitude(), l.hasAccuracy() ? l.getAccuracy() : 20) && ziel == null && fahrt == null) brumm();
        if (fahrt != null && manuellerStart == null) { int vor = abschnitt; fuehreFahrt(); if (gezeigt >= 0 && abschnitt != vor) abschnittZeigen(); }   // neue Etappe erreicht: mitgehen
        else if (zielArt != MIT_BAHN && !schritte.isEmpty() && manuellerStart == null) fuehren();
        else if (zielArt != MIT_BAHN && ziel != null && route.isEmpty() && !startSuche && System.currentTimeMillis() - letzteNeuberechnung > 60000) weg(); // ohne Weg hoechstens jede Minute
        // Zu Fuss unterwegs: Gehrichtung nach oben, die Karte folgt (wie beim Light Phone); im Stand bleibt die Richtung
        boolean zuFuss = manuellerStart == null && (fahrt != null ? abschnitt < fahrt.legs.size() && fahrt.legs.get(abschnitt).fuss() : !schritte.isEmpty());
        if (zuFuss && l.hasBearing() && l.hasSpeed() && l.getSpeed() > 0.6f) {
            float d = ((l.getBearing() - dreh) % 360 + 540) % 360 - 180;
            dreh = (dreh + d * 0.5f + 360) % 360;
            if (!gehen) { z = 16; if (fahrt != null && gezeigt < 0) gezeigt = abschnitt; }   // losgegangen: heran, und die Fuehrung statt der Uebersicht
            lat = l.getLatitude(); lon = l.getLongitude(); folgen = true; gehen = true;
        } else if (!zuFuss) { dreh = 0; gehen = false; }
        karte.invalidate();
    }
    @Override public void onStatusChanged(String p, int s, Bundle e) { }
    @Override public void onProviderEnabled(String p) { if (gpsMeldung) { meldung = ""; gpsMeldung = false; karte.invalidate(); } }
    @Override public void onProviderDisabled(String p) { meldung = getString(R.string.gps_off); gpsMeldung = true; karte.invalidate(); }

    /** Naechste Anweisung bestimmen; vom Weg abgekommen -> neu berechnen (hoechstens jede Minute). */
    void fuehren() {
        if (fuehrung == null || ich == null) return;
        if (fuehrung.standort(ich.getLatitude(), ich.getLongitude(), ich.hasAccuracy() ? ich.getAccuracy() : 20)) brumm();
        schritt = fuehrung.schritt;
        Schritt s = schritte.get(schritt);
        ansagen.standort(schritt, s.art, s.name, fuehrung.bisSchritt(), ich.hasSpeed() ? ich.getSpeed() : 0);
        if (s.ende && fuehrung.bisSchritt() >= 0 && fuehrung.bisSchritt() <= 25) bildschirmAn();
        if (fuehrung.abgekommen() && ziel != null && System.currentTimeMillis() - letzteNeuberechnung > 60000) { ansagen.neuBerechnen(); weg(); }
    }

    void bildschirmAn() {
        boolean angekommen = fuehrung != null && !schritte.isEmpty() && schritt == schritte.size() - 1 && fuehrung.bisSchritt() >= 0 && fuehrung.bisSchritt() <= 25;
        if (ansagen.an() && ziel != null && zielArt != MIT_BAHN && manuellerStart == null && !angekommen) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    void ansagenUmschalten() {
        ansagen.umschalten();
        prefs.edit().putBoolean("ansagen", ansagen.an()).apply();
        bildschirmAn();
        if (modus == MENUE) { merkeAuswahl(); fuelle(); }
        String text = getString(ansagen.an() ? R.string.voice_on : R.string.voice_off);
        if (modus == KARTE) kurz(text); else liste.status(text);
    }

    void ansageLautstaerke() {
        lautWahl = true;
        laut.seite(AudioManager.STREAM_MUSIC, 0);
        ansagen.probe();
    }

    void ansageStimme() {
        stimmenZurueck = modus;
        selStimme = ansagen.stimme().ordinal();
        zeige(STIMMEN);
    }

    void brumm() {
        try { ((Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE)); } catch (Exception ignored) { }
    }

    static double abstand(double a, double b, double c, double d) {
        float[] r = new float[1];
        Location.distanceBetween(a, b, c, d, r);
        return r[0];
    }

    /**
     * Fuehrung durch eine Verbindung: naechste Haltestelle in der Naehe (150 m) = erreicht; so wird gezaehlt,
     * wie viele Halte noch kommen. Ohne frische Position geht es nach dem Fahrplan weiter.
     */
    void fuehreFahrt() {
        if (fahrt == null || abschnitt >= fahrt.legs.size()) return;
        long jetzt = System.currentTimeMillis();
        int n = fahrt.legs.size();
        if (ich != null && jetzt - letzteOrtung < 120000) {
            double la = ich.getLatitude(), lo = ich.getLongitude();
            // schon an einem spaeteren Halt (dieser oder einer der naechsten beiden Abschnitte)?
            for (int j = Math.min(n - 1, abschnitt + 2); j >= abschnitt; j--) {
                Leg g = fahrt.legs.get(j);
                if (g.fuss()) continue;
                int ab = j == abschnitt ? halt + 1 : 1;
                for (int i = g.halte.size() - 1; i >= Math.max(1, ab); i--) {
                    Halt s = g.halte.get(i);
                    if (abstand(la, lo, s.lat, s.lon) < 150) {
                        int vorher = j == abschnitt ? g.halte.size() - 1 - halt : -1;
                        abschnitt = j; halt = i;
                        int rest = g.halte.size() - 1 - halt;
                        if (rest != vorher && rest <= 1) brumm(); // gleich aussteigen bzw. angekommen
                        if (rest == 0 && abschnitt < n - 1) { abschnitt++; halt = 0; }
                        return;
                    }
                }
            }
            Leg g = fahrt.legs.get(abschnitt);
            if (g.fuss() && abschnitt < n - 1 && abstand(la, lo, g.nach.lat, g.nach.lon) < 40) { abschnitt++; halt = 0; brumm(); }
        } else {
            Leg g = fahrt.legs.get(abschnitt);
            if (jetzt > g.end + 60000 && abschnitt < n - 1) { abschnitt++; halt = 0; }
        }
    }

    String gleis(Leg g) { return g.track == null || g.track.isEmpty() ? "" : ", " + getString(R.string.track, g.track); }

    // ---------- Ansichten ----------

    void zeige(int m) {
        if (modus == SUCHE && m != SUCHE) suchNr++;
        modus = m;
        suchBox.setVisibility(m == SUCHE ? View.VISIBLE : View.GONE);
        karte.setVisibility(m == KARTE ? View.VISIBLE : View.GONE);
        liste.setVisibility(m == KARTE ? View.GONE : View.VISIBLE);
        liste.hint = ""; liste.status("");
        if (m == SUCHE) {
            eingabe.setHint(getString(startSuche ? R.string.search_start_point : R.string.search_hint));
            liste.set(sucheZeilen(), 0);
            eingabe.requestFocus();
        } else {
            eingabe.hideKeyboard();
            (m == KARTE ? karte : liste).requestFocus();
            fuelle();
        }
        karte.invalidate();
    }

    /** Rueckfrage wie in den anderen Apps: Nein ist gewaehlt, Ja darunter. Danach steht wieder die Ansicht von vorher. */
    void frage(int text, Runnable ja) {
        vorFrage = modus; nachJa = ja;
        zeige(FRAGE);
        liste.fragen(getString(text), null, null);
    }

    /** Unter dem leeren Suchfeld stehen die letzten Ziele; runter fuehrt hinein. */
    List<Punkt.Item> sucheZeilen() {
        List<Punkt.Item> it = new ArrayList<>();
        if (eingabe.length() > 0) return it;
        Punkt.Item feld = new Punkt.Item("");
        feld.feld = true;
        it.add(feld);
        if (einrichtung) { it.add(new Punkt.Item(getString(R.string.setup_home_hint))); return it; }
        for (Ort o : ziele) it.add(new Punkt.Item(o.name, o.sub, o));
        it.add(new Punkt.Item(getString(R.string.maps_offline), null, KARTEN));
        return it;
    }

    void letzteZiele() {
        eingabe.hideKeyboard();
        treffer.clear(); treffer.addAll(ziele); selTreffer = 0; trefferZurueck = SUCHE; letzte = true; wegeText = null; ohneWege = null;
        zeige(TREFFER);
    }

    /** Liste der aktuellen Ansicht neu fuellen; die Items tragen ihr Objekt (bleibt gueltig, wenn Daten neu kommen). */
    void fuelle() {
        List<Punkt.Item> it = new ArrayList<>();
        int sel;
        String hint = "";
        liste.leer = null;
        switch (modus) {
            case TAFEL:
                it.addAll(tafelZeilen());
                sel = scroll;
                break;
            case TREFFER:
                for (Ort o : treffer) it.add(new Punkt.Item(o.name, o.sub, o));
                if (wegeText != null && ohneWege == null) it.add(Math.min(WEGE_ZEILE, it.size()), new Punkt.Item(getString(R.string.trails_search), null, WANDERWEGE));
                if (letzte) it.add(new Punkt.Item(getString(R.string.maps_offline), null, KARTEN));
                sel = selTreffer; hint = getString(letzte ? R.string.hint_recent : R.string.hint_results);
                if (einrichtung) liste.status(getString(R.string.setup_home_pick)); // auch ohne Tastenhilfe sichtbar
                break;
            case MENUE:
                if (gewaehlt != null && gewaehlt.weg != 0) {   // Punkt auf der Karte mit einem Wanderweg
                    it.add(new Punkt.Item(getString(R.string.trail_nearest), wander == null || Double.isNaN(wander.daneben()) ? null : meter(wander.daneben()), ZUM_WEG));
                    it.add(new Punkt.Item(getString(R.string.trail_start), wander == null || wander.anfang.isEmpty() ? null : wander.anfang, ZUM_ANFANG));
                    sel = selMenue;
                    break;
                }
                it.add(new Punkt.Item(getString(R.string.walk), null, ZU_FUSS));
                it.add(new Punkt.Item(getString(R.string.by_transit), null, MIT_BAHN));
                it.add(new Punkt.Item(getString(R.string.by_car), null, MIT_AUTO));
                it.add(new Punkt.Item(getString(R.string.search_start_point), getString(verkehrsart == MIT_AUTO ? R.string.by_car : verkehrsart == MIT_BAHN ? R.string.by_transit : R.string.walk), START_WAEHLEN));
                if (gewaehlt != null && gewaehlt.halt != null) it.add(new Punkt.Item(getString(R.string.departures_here), null, ABFAHRTEN));
                it.add(new Punkt.Item(getString(R.string.save_as_home), null, ALS_ZUHAUSE));
                it.add(new Punkt.Item(getString(ansagen.an() ? R.string.voice_on : R.string.voice_off), null, ANSAGEN));
                it.add(new Punkt.Item(getString(R.string.voice_volume), null, ANSAGE_LAUT));
                it.add(new Punkt.Item(getString(R.string.voice_select), ansagen.stimme().name(this), ANSAGE_STIMME));
                sel = selMenue;
                break;
            case STIMMEN:
                for (Ansagen.Stimme s : Ansagen.Stimme.values()) {
                    Punkt.Item x = new Punkt.Item(s.name(this), s.sprache != 0 ? getString(s.sprache) : getString(R.string.voice_automatic_sub), s);
                    x.haken = s == ansagen.stimme() ? Zeichen.AN : Zeichen.LEER;
                    it.add(x);
                }
                sel = selStimme;
                break;
            case WEG:
                // gewaehlt: Pfeil, Richtung und Strecke weiss darueber, gross die Strasse; sonst Pfeil, Strasse, rechts die Strecke
                for (Schritt s : schritte) {
                    String wort = wort(s.art), strecke = s.m >= 5 ? meter(s.m) : null;
                    Punkt.Item x = new Punkt.Item(s.ende ? getString(R.string.destination_title) : s.name.isEmpty() ? wort : s.name, null, s);
                    x.richtung = s.art;
                    x.ueber = s.ende ? (ziel != null ? ziel.name : "") : s.name.isEmpty() ? (strecke != null ? strecke : "") : strecke != null ? wort + " · " + strecke : wort;
                    x.rechts = strecke;
                    it.add(x);
                }
                sel = selWeg;
                break;
            case FAHRTEN:
                it.addAll(fahrtenZeilen());
                sel = selTrip; hint = getString(R.string.hint_trips);
                break;
            case ABSCHNITTE:
                if (kaufbar()) it.add(new Punkt.Item(getString(R.string.buy_ticket), null, KAUFEN));
                // Wie ein Fahrplan: jede Zeile beginnt mit der Uhrzeit. Gewaehlt steht gross, wann und womit; weiss darueber, wo;
                // darunter wohin und bis wo. Die letzte Zeile ist die Ankunft.
                for (Leg g : fahrt == null ? new ArrayList<Leg>() : fahrt.legs) {
                    Punkt.Item x;
                    if (g.fuss()) {
                        String d = dauer(Math.max(1, g.mins));
                        x = new Punkt.Item(hm(g.start) + " " + getString(R.string.mode_walk), getString(R.string.walk_to, d, ort(g.nach)), g);
                        x.ruhe = hm(g.start) + " " + getString(R.string.mode_walk) + " " + d;
                        x.ueber = ort(g.von);
                    } else {
                        long late = g.plan > 0 ? Math.round((g.start - g.plan) / 60000.0) : 0;
                        x = new Punkt.Item(hm(g.start) + " " + linie(g), null, g);
                        String hin = g.dir;
                        if (g.cancelled) hin = getString(R.string.cancelled) + (hin.isEmpty() ? "" : " · " + hin);
                        else if (late >= 1) hin = "+" + late + (hin.isEmpty() ? "" : " · " + hin);
                        String bis = getString(R.string.until_at, hm(g.end), g.nach.name);
                        x = new Punkt.Item(x.text, hin.isEmpty() ? bis : hin + "\n" + bis, g);
                        x.ruhe = x.text + (g.dir.isEmpty() ? "" : " " + g.dir);
                        x.ueber = g.von.name + (gleis(g).isEmpty() ? "" : " · " + getString(R.string.track, g.track));
                    }
                    it.add(x);
                }
                if (fahrt != null && !fahrt.legs.isEmpty()) {
                    Leg l = fahrt.legs.get(fahrt.legs.size() - 1);
                    String wo = ort(l.nach);
                    Punkt.Item x = new Punkt.Item(hm(fahrt.end), null, ANKUNFT);
                    x.ueber = wo; x.ruhe = hm(fahrt.end) + " " + wo;
                    it.add(x);
                }
                sel = selAbschnitt;
                break;
            case FAVORITEN:
                it.add(new Punkt.Item(getString(R.string.nearby), getString(R.string.stops), null));
                for (Ort f : favs) it.add(new Punkt.Item(f.name, getString(R.string.departures), f));
                sel = selFav; hint = getString(R.string.hint_favs);
                break;
            case GEBIETE:
                it.addAll(gebietZeilen());
                sel = ordner == null ? selGebiet : selOrdner;
                break;
            default: return;
        }
        liste.set(it, sel);
        if (modus == ABSCHNITTE && kaufbar()) liste.trenner = 1;
        liste.hint = hint;
        liste.invalidate();
    }

    /** Auswahl der aktuellen Liste merken (fuer die Rueckkehr in die Liste). */
    void merkeAuswahl() {
        int s = liste.selected();
        switch (modus) {
            case TREFFER: selTreffer = s; break;
            case MENUE: selMenue = s; break;
            case STIMMEN: selStimme = s; break;
            case WEG: selWeg = s; break;
            case FAHRTEN: selTrip = s; break;
            case ABSCHNITTE: selAbschnitt = s; break;
            case FAVORITEN: selFav = s; break;
            case GEBIETE: if (ordner == null) selGebiet = s; else selOrdner = s; break;
        }
    }

    String meter(double m) {
        return m < 1000 ? Math.round(m / 10) * 10 + " m" : String.format(Locale.getDefault(), "%.1f km", m / 1000);
    }

    /** Zeilen der Verbindungsliste: gross die Zeiten, weiss darueber, wann es losgeht, darunter Linien, Dauer, Umstiege; sonst rechts die Dauer. */
    List<Punkt.Item> fahrtenZeilen() {
        List<Punkt.Item> it = new ArrayList<>();
        long jetzt = System.currentTimeMillis();
        for (Trip t : trips) {
            Punkt.Item x = new Punkt.Item(hm(t.start) + " – " + hm(t.end), tripSub(t), t);
            long min = Math.round((t.start - jetzt) / 60000.0);
            boolean aus = false;
            for (Leg g : t.legs) aus |= g.cancelled;
            x.ueber = aus ? getString(R.string.cancelled) : min <= 0 ? getString(R.string.now) : getString(R.string.in_time, dauer(min));
            x.rechts = dauer((t.end - t.start) / 60000);
            it.add(x);
        }
        return it;
    }

    /** Name eines Halts; Anfang und Ende der Verbindung nennt der Dienst nur „START“ und „END“: dort stehen unser Ausgangspunkt und das Ziel. */
    String ort(Halt h) {
        if ("START".equals(h.name)) return von != null ? von.name : getString(R.string.start_point);
        if ("END".equals(h.name)) return nach != null ? nach.name : ziel != null ? ziel.name : getString(R.string.destination_title);
        return h.name;
    }

    /** Richtung eines Schritts als Wort. */
    String wort(int art) {
        switch (art) {
            case Zeichen.LINKS: return getString(R.string.turn_left);
            case Zeichen.RECHTS: return getString(R.string.turn_right);
            case Zeichen.HALBLINKS: return getString(R.string.turn_slight_left);
            case Zeichen.HALBRECHTS: return getString(R.string.turn_slight_right);
            case Zeichen.SCHARF_LINKS: return getString(R.string.turn_sharp_left);
            case Zeichen.SCHARF_RECHTS: return getString(R.string.turn_sharp_right);
            case Zeichen.UMKEHREN: return getString(R.string.turn_uturn);
            case Zeichen.START: return getString(R.string.step_depart);
            case Zeichen.ZIEL: return getString(R.string.destination_title);
            case Zeichen.KREISEL: return getString(R.string.step_roundabout);
            default: return getString(R.string.turn_straight);
        }
    }

    static String dauer(long min) { return min >= 60 ? min / 60 + " h " + min % 60 + " min" : min + " min"; }

    /** Meldung auf der Karte, die nach 3 s verschwindet. */
    void kurz(String s) {
        meldung = s; kurzText = s;
        h.removeCallbacks(meldungWeg);
        h.postDelayed(meldungWeg, 3000);
        karte.invalidate();
    }

    // ---------- Suche (Nominatim fuer Orte, Transitous fuer Haltestellen) ----------

    void suchen() {
        final String q = eingabe.getText().toString().trim();
        if (q.isEmpty() || zu) return;
        final int nr = ++suchNr;
        eingabe.hideKeyboard();
        liste.status(getString(R.string.searching));
        final double la = ich != null ? ich.getLatitude() : lat, lo = ich != null ? ich.getLongitude() : lon;
        final boolean mitPos = ich != null; // ohne eigene Position keine Entfernung zeigen (waere ab Kartenmitte und irrefuehrend)
        final boolean adresse = q.matches("(?s).*\\b[0-9]+[a-zA-Z]?\\b.*") && q.matches("(?s).*\\p{L}.*");
        final String haltOhne = getString(R.string.stop_plain);
        final String sprache = Locale.getDefault().getLanguage();
        final String halteFormat = getString(R.string.stop_distance), nichts = getString(R.string.nothing_found), keine = getString(R.string.common_no_connection);
        pool.execute(() -> {
            final List<Ort> orte = new ArrayList<>(), halte = new ArrayList<>();
            boolean netz = false;
            // Kontakte: Name (oder Anfang) eines Kontakts mit Anschrift -> zuerst dessen Adresse suchen
            final List<Ort> kontakte = new ArrayList<>();
            for (String[] k : de.schlenstedt.mp02.ui.Kontakte.adressen(this)) {
                if (!k[0].toLowerCase(Locale.ROOT).startsWith(q.toLowerCase(Locale.ROOT)) || kontakte.size() >= 3) continue;
                try {
                    JSONArray a = new JSONArray(text(nominatim("&limit=1&accept-language=" + sprache
                        + "&q=" + URLEncoder.encode(k[1], "UTF-8"))));
                    if (a.length() == 0) continue;
                    JSONObject o = a.getJSONObject(0);
                    double pla = o.getDouble("lat"), plo = o.getDouble("lon");
                    Ort x = new Ort(k[0], pla, plo, null);
                    x.sub = mitPos ? meter(abstand(la, lo, pla, plo)) + " · " + k[1] : k[1];
                    kontakte.add(x); netz = true;
                } catch (Exception ignored) { }
            }
            boolean photonVersucht = false;
            if (adresse) {
                photonVersucht = true;
                try {
                    orte.addAll(photon(q, la, lo, sprache, mitPos, true));
                    netz = true;
                    android.util.Log.i("MP02MapSearch", "Photon address results: " + orte.size());
                } catch (Exception e) { suchFehler("Photon", e); }
            }
            if (!adresse || orte.stream().noneMatch(x -> hausnummerPasst(q, x))) try {
                String bias = mitPos ? "&viewbox=" + (lo - 0.5) + "," + (la + 0.3) + "," + (lo + 0.5) + "," + (la - 0.3) : "";
                JSONArray a = new JSONArray(text(nominatim("&limit=8&addressdetails=1&accept-language=" + sprache
                    + bias + "&q=" + URLEncoder.encode(q, "UTF-8"))));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    String[] teile = o.getString("display_name").split(", ");
                    String name = o.optString("name", "");
                    if (name.isEmpty()) name = teile[0];
                    String rest = teile.length > 1 ? teile[1] + (teile.length > 2 ? ", " + teile[2] : "") : "";
                    JSONObject anschrift = o.optJSONObject("address");
                    String hausnummer = anschrift == null ? "" : anschrift.optString("house_number");
                    String strasse = anschrift == null ? "" : anschrift.optString("road", anschrift.optString("pedestrian", ""));
                    if (adresse && !hausnummer.isEmpty() && !strasse.isEmpty()) {
                        name = "de".equals(sprache) ? strasse + " " + hausnummer : hausnummer + " " + strasse;
                        String stadt = anschrift.optString("city", anschrift.optString("town", anschrift.optString("village", anschrift.optString("municipality", ""))));
                        rest = ortsangabe(stadt, anschrift.optString("state"), anschrift.optString("postcode"), anschrift.optString("country"));
                    }
                    double pla = o.getDouble("lat"), plo = o.getDouble("lon");
                    Ort x = new Ort(name, pla, plo, null);
                    x.hausnummer = hausnummer;
                    x.sub = rest;
                    if (orte.stream().noneMatch(y -> abstand(y.lat, y.lon, x.lat, x.lon) < 30 && y.name.equalsIgnoreCase(x.name))) orte.add(x);
                }
                netz = true;
                android.util.Log.i("MP02MapSearch", "Nominatim results: " + orte.size());
            } catch (Exception e) { suchFehler("Nominatim", e); }
            // Kein Ort gefunden: Photon versteht auch Tippfehler. Nur dann, denn fuer „Apotheke“ findet Nominatim Besseres.
            if (orte.isEmpty() && !photonVersucht) try {
                for (Ort x : photon(q, la, lo, sprache, mitPos, adresse)) {
                    if (orte.stream().noneMatch(o -> abstand(o.lat, o.lon, x.lat, x.lon) < 30 && o.name.equalsIgnoreCase(x.name))) orte.add(x);
                }
                netz = true;
                android.util.Log.i("MP02MapSearch", "Place results after Photon: " + orte.size());
            } catch (Exception e) { suchFehler("Photon", e); }
            if (adresse) orte.sort((a, b) -> Boolean.compare(hausnummerPasst(q, b), hausnummerPasst(q, a)));
            if (mitPos) for (Ort o : orte) o.sub = meter(abstand(la, lo, o.lat, o.lon)) + (o.sub.isEmpty() ? "" : " · " + o.sub);
            if (!adresse || orte.stream().noneMatch(x -> hausnummerPasst(q, x))) try {
                String bias = mitPos ? "&placeBias=5&place=" + la + "," + lo : "";
                JSONArray a = new JSONArray(text(get(API + "v1/geocode?type=STOP&language=" + sprache + bias + "&text=" + enc(q))));
                for (int i = 0; i < a.length() && halte.size() < 6; i++) {
                    JSONObject o = a.getJSONObject(i);
                    if (!o.has("id") || !o.has("lat")) continue;
                    Ort x = new Ort(o.optString("name"), o.getDouble("lat"), o.getDouble("lon"), o.getString("id"));
                    x.sub = mitPos ? String.format(Locale.getDefault(), halteFormat, meter(abstand(la, lo, x.lat, x.lon))) : haltOhne;
                    halte.add(x);
                }
                netz = true;
                android.util.Log.i("MP02MapSearch", "Transitous stops: " + halte.size());
            } catch (Exception e) { suchFehler("Transitous", e); }
            // Genaue Haltestellennamen bleiben direkt erreichbar, sonst zuerst die Ortstreffer.
            final List<Ort> r = new ArrayList<>(kontakte);
            String suchname = norm(q);
            for (Ort halt : halte) if (norm(halt.name).equals(suchname)) r.add(halt);
            r.addAll(orte);
            for (Ort halt : halte) if (!norm(halt.name).equals(suchname)) r.add(halt);
            final String f = !r.isEmpty() ? "" : netz ? nichts : keine;
            h.post(() -> {
                if (zu || modus != SUCHE || nr != suchNr || !q.equals(eingabe.getText().toString().trim())) return;
                treffer.clear(); treffer.addAll(r); selTreffer = 0; trefferZurueck = KARTE; letzte = false;
                wegeText = einrichtung || startSuche ? null : q; ohneWege = null;
                zeige(TREFFER); liste.status(f);
            });
        });
    }

    static void suchFehler(String dienst, Exception e) {
        String m = e.getMessage();
        android.util.Log.i("MP02MapSearch", dienst + ": " + (m != null && m.matches("HTTP [0-9]{3}") ? m : e.getClass().getSimpleName()));
    }

    static boolean hausnummerPasst(String suche, Ort o) {
        return o.hausnummer != null && !o.hausnummer.isEmpty()
            && (" " + norm(suche) + " ").contains(" " + norm(o.hausnummer) + " ");
    }

    static String ortsangabe(String... teile) {
        List<String> ort = new ArrayList<>();
        for (String t : teile) if (!t.isEmpty() && !ort.contains(t)) ort.add(t);
        return String.join(", ", ort);
    }

    // ---------- Wanderwege (Waymarked Trails, Daten aus OpenStreetMap) ----------

    static final String WEGE = "https://hiking.waymarkedtrails.org/api/v1/";
    static final int WEG_MAX = 8 << 20; // so viele Bytes Verlauf hoechstens: mehr sprengt den Speicher

    static String norm(String t) { return t.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim(); }

    static boolean genauso(Ort w, String q) {
        String n = norm(q);
        return norm(w.name).equals(n) || w.kurz != null && norm(w.kurz).replace(" ", "").equals(n.replace(" ", ""));
    }

    /** Nur auf ausdruecklichen Wunsch: sonst saehe der Dienst jede Adresse, nach der jemand sucht. */
    void sucheWege() {
        final String q = wegeText, nichts = getString(R.string.trails_none), keine = getString(R.string.common_no_connection);
        final int nr = ++wegNr;
        liste.status(getString(R.string.searching));
        pool.execute(() -> {
            List<Ort> w = null;
            try { w = wanderwege(q); } catch (Exception ignored) { }
            final List<Ort> r = w;
            h.post(() -> {
                if (zu || nr != wegNr || modus != TREFFER || !q.equals(wegeText)) return; // inzwischen woanders
                if (r == null || r.isEmpty()) { liste.status(r == null ? keine : nichts); return; }
                ohneWege = new ArrayList<>(treffer);
                treffer.clear(); treffer.addAll(r); selTreffer = 0;
                zeige(TREFFER);
            });
        });
    }

    /** Hoechstens acht Wanderwege, deren Name alle gesuchten Woerter enthaelt, weite vor oertlichen. Der Dienst sieht Suchtext und IP-Adresse. */
    List<Ort> wanderwege(String q) throws Exception {
        JSONArray a = new JSONObject(text(get(WEGE + "list/search?limit=20&query=" + enc(q)))).getJSONArray("results");
        final List<Ort> r = new ArrayList<>();
        final Map<Ort, Integer> rang = new HashMap<>();
        Set<Long> da = new HashSet<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String ref = o.optString("ref", ""), name = o.optString("name", "");
            if (name.isEmpty()) name = ref;
            if (name.isEmpty() || !"relation".equals(o.optString("type")) || !da.add(o.getLong("id"))) continue;
            Ort w = new Ort(name, Double.NaN, Double.NaN, null);
            w.weg = o.getLong("id"); w.kurz = ref.isEmpty() ? null : ref;
            boolean alle = true;
            String heu = " " + norm(name + " " + ref) + " ";
            for (String t : norm(q).split(" ")) alle &= heu.contains(" " + t);
            if (!alle && !genauso(w, q)) continue;
            JSONArray orte = o.optJSONArray("itinerary");
            int n = orte == null ? 0 : orte.length();
            w.sub = getString(R.string.trail) + (n > 1 ? " · " + orte.getString(0) + " – " + orte.getString(n - 1) : "");
            r.add(w);
            rang.put(w, (genauso(w, q) ? 0 : 10) + "INT NAT REG LOC".indexOf(o.optString("group", "LOC")) / 4);
        }
        Collections.sort(r, (v, w) -> rang.get(v) - rang.get(w));
        return r.size() > 8 ? new ArrayList<>(r.subList(0, 8)) : r;
    }

    File wegDatei(long id) { return new File(getFilesDir(), "wege/" + id + ".json"); }

    static Wanderweg liesWeg(File f) throws Exception {
        try (InputStream in = new java.io.FileInputStream(f)) { return Wanderweg.ausDatei(new JSONObject(new String(lies(in), "UTF-8"))); }
    }

    /** Wanderweg auf der Karte zeigen: aus der Datei, sonst vom Dienst. Danach liegt er auf dem Telefon, solange er unter den letzten Zielen steht. */
    void zeigeWeg(final Ort o) {
        final int nr = ++wegNr;
        liste.status(getString(R.string.loading));
        final String keine = getString(R.string.common_no_connection), gross = getString(R.string.trail_too_big);
        pool.execute(() -> {
            Wanderweg w = null;
            String f = keine;
            File d = wegDatei(o.weg);
            try { w = liesWeg(d); } catch (Exception ignored) { }
            if (w == null) try {
                HttpURLConnection c = get(WEGE + "details/relation/" + o.weg);
                byte[] b;
                try (InputStream in = c.getInputStream()) { b = lies(in, WEG_MAX); } finally { c.disconnect(); }
                if (b == null) f = gross;
                else {
                    w = Wanderweg.vomDienst(new JSONObject(new String(b, "UTF-8")));
                    d.getParentFile().mkdirs();
                    schreibe(d, w.json().toString().getBytes("UTF-8"));
                }
            } catch (Exception ignored) { }
            catch (OutOfMemoryError e) { w = null; f = gross; }
            final Wanderweg fw = w;
            final String fehlt = f;
            h.post(() -> {
                if (zu || nr != wegNr || modus != TREFFER) return; // inzwischen woanders
                if (fw == null) { liste.status(fehlt); return; }
                zielLoeschen();
                setzeWeg(fw);
                Ort z = new Ort(fw.name, fw.start()[0], fw.start()[1], null);
                z.weg = fw.id;
                merkeZiel(z); raeumeWege();
                List<double[]> alle = new ArrayList<>();
                for (List<double[]> s : fw.stuecke) alle.addAll(s);
                passend(alle);
                zeige(KARTE);
            });
        });
    }

    void setzeWeg(Wanderweg w) {
        wander = w;
        prefs.edit().putLong("wander", w.id).apply();
        if (ich != null) w.standort(ich.getLatitude(), ich.getLongitude(), ich.hasAccuracy() ? ich.getAccuracy() : 20);
    }

    /** Den Weg von der Karte nehmen; die Datei bleibt, solange er unter den letzten Zielen steht. */
    void wegWeg() {
        wegNr++;
        if (wander == null) return;
        wander = null;
        prefs.edit().remove("wander").apply();
        raeumeWege();
    }

    void raeumeWege() {
        File[] d = new File(getFilesDir(), "wege").listFiles();
        if (d == null) return;
        Set<String> behalten = new HashSet<>();
        for (Ort o : ziele) if (o.weg != 0) behalten.add(o.weg + ".json");
        if (wander != null) behalten.add(wander.id + ".json");
        for (File f : d) if (!behalten.contains(f.getName())) f.delete();
    }

    /** Nach dem Schliessen steht der Weg wieder da, auch ohne Netz. */
    void holeWeg() {
        final long id = prefs.getLong("wander", 0);
        final int nr = wegNr;
        if (id != 0) pool.execute(() -> {
            try {
                final Wanderweg w = liesWeg(wegDatei(id));
                h.post(() -> { if (!zu && nr == wegNr && wander == null) { setzeWeg(w); karte.invalidate(); } });
            } catch (Exception ignored) { }
        });
    }

    static long nominatimZuletzt; // nur im Such-Thread

    /** Nominatim erlaubt hoechstens eine Anfrage je Sekunde; Kontakte und Suchtext fragen nacheinander. */
    static HttpURLConnection nominatim(String rest) throws Exception {
        long warten = nominatimZuletzt + 1100 - android.os.SystemClock.uptimeMillis();
        if (nominatimZuletzt > 0 && warten > 0) Thread.sleep(warten);
        nominatimZuletzt = android.os.SystemClock.uptimeMillis();
        return get("https://nominatim.openstreetmap.org/search?format=jsonv2" + rest);
    }

    /** Orte von Photon (komoot, OpenStreetMap-Daten). Der Dienst sieht Suchtext, IP-Adresse und den Ort auf rund 1 km gerundet. */
    static List<Ort> photon(String q, double la, double lo, String sprache, boolean mitPos, boolean adresse) throws Exception {
        String u = "https://photon.komoot.io/api/?limit=6";
        if (mitPos) u += String.format(Locale.ROOT, "&lat=%.2f&lon=%.2f", la, lo);
        if (sprache.equals("de") || sprache.equals("en") || sprache.equals("fr")) u += "&lang=" + sprache;
        JSONArray a = new JSONObject(text(get(u + "&q=" + enc(q)))).getJSONArray("features");
        List<Ort> r = new ArrayList<>();
        Set<String> da = new HashSet<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject f = a.getJSONObject(i), e = f.getJSONObject("properties");
            JSONArray c = f.getJSONObject("geometry").getJSONArray("coordinates");
            String strasse = (e.optString("street", "") + " " + e.optString("housenumber", "")).trim(), stadt = e.optString("city", e.optString("county", ""));
            String hausnummer = e.optString("housenumber", "");
            String name = e.optString("name", "");
            if (adresse && !hausnummer.isEmpty() && !e.optString("street").isEmpty()) {
                name = "de".equals(sprache) ? strasse : hausnummer + " " + e.optString("street");
                strasse = "";
                stadt = ortsangabe(stadt, e.optString("state"), e.optString("postcode"), e.optString("country"));
            } else if (name.isEmpty()) { name = strasse; strasse = ""; }
            if (name.isEmpty()) continue;
            Ort x = new Ort(name, c.getDouble(1), c.getDouble(0), null);
            x.hausnummer = hausnummer;
            x.sub = strasse.isEmpty() || stadt.isEmpty() ? strasse + stadt : strasse + ", " + stadt;
            if (da.add(name + "|" + stadt)) r.add(x);   // ein Ort steht dort oft mehrfach (Gebaeude, Haltestelle, Weg)
        }
        return r;
    }

    /** Haltestellen rund um den Standort (aus der Haltestellenliste: „In der Nähe“). */
    void nahe() {
        if (ich == null) { wartetNahe = true; liste.status(getString(R.string.locating)); ortung(); return; }
        liste.status(getString(R.string.searching_stops));
        final double la = ich.getLatitude(), lo = ich.getLongitude();
        final String halteFormat = getString(R.string.stop_distance), nichts = getString(R.string.nothing_nearby), keine = getString(R.string.common_no_connection);
        pool.execute(() -> {
            final List<Ort> r = new ArrayList<>();
            String f = "";
            try {
                JSONArray a = new JSONArray(text(get(API + "v1/reverse-geocode?type=STOP&place=" + la + "," + lo)));
                for (int i = 0; i < a.length() && r.size() < 8; i++) {
                    JSONObject o = a.getJSONObject(i);
                    if (!o.has("id") || !o.has("lat")) continue;
                    Ort x = new Ort(o.optString("name"), o.getDouble("lat"), o.getDouble("lon"), o.getString("id"));
                    x.sub = String.format(Locale.getDefault(), halteFormat, meter(abstand(la, lo, x.lat, x.lon)));
                    r.add(x);
                }
                if (r.isEmpty()) f = nichts;
            } catch (Exception e) { f = keine; }
            final String fehlerText = f;
            h.post(() -> {
                if (zu) return;
                if (r.isEmpty()) { liste.status(fehlerText); return; }
                treffer.clear(); treffer.addAll(r); selTreffer = 0; trefferZurueck = FAVORITEN; letzte = false; wegeText = null; ohneWege = null;
                zeige(TREFFER); liste.status(fehlerText);
            });
        });
    }

    /** Menue eines Treffers: zu Fuss, Bus und Bahn, Abfahrten (nur Haltestellen), als Zuhause. */
    void menue(Ort o) {
        gewaehlt = o; selMenue = o.weg != 0 ? 0 : verkehrsart == MIT_AUTO ? 2 : verkehrsart == MIT_BAHN ? 1 : 0; vomWeg = false;
        zeige(MENUE);
        liste.status(o.name);
    }

    /** Menue des gezeigten Wanderwegs: zur naechsten Stelle oder zum Anfang, danach wie bei jedem Ziel zu Fuss oder mit Bus und Bahn. */
    void wegMenue() {
        Ort o = new Ort(wander.name, wander.start()[0], wander.start()[1], null);
        o.weg = wander.id;
        menue(o);
    }

    void menuePunkt(int was) {
        Ort o = gewaehlt;
        if (o == null) return;
        switch (was) {
            case ZU_FUSS: case MIT_AUTO: merkeArt(was); strassenWeg(o, was); break;
            case MIT_BAHN: merkeArt(MIT_BAHN); mitBahn(o, 0); fahrtenZurueck = MENUE; break;
            case START_WAEHLEN: setzeZiel(o); zielArt = verkehrsart; startSuchen(); break;
            case ANSAGEN: ansagenUmschalten(); break;
            case ANSAGE_LAUT: ansageLautstaerke(); break;
            case ANSAGE_STIMME: ansageStimme(); break;
            case ABFAHRTEN: oeffneTafel(o, MENUE); break;
            case ALS_ZUHAUSE: zuhauseMerken(o); break;
            case ZUM_WEG: case ZUM_ANFANG:
                if (wander == null) return;
                double[] p = was == ZUM_WEG ? wander.naechster() : wander.start();
                Ort s = new Ort(was == ZUM_ANFANG && !wander.anfang.isEmpty() ? wander.anfang : wander.name, p[0], p[1], null);
                s.still = true;
                menue(s); vomWeg = true;
                break;
        }
    }

    void merkeArt(int art) { verkehrsart = art; prefs.edit().putInt("verkehrsart", art).apply(); }

    // ---------- Zuhause (gemeinsam mit allen Apps: /sdcard/MP02/zuhause.txt) ----------

    void zuhauseMerken(Ort o) {
        if (o == null) return;
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
            liste.status(getString(R.string.allow_storage));
            return;
        }
        boolean ok = Zuhause.speichern(o.name, o.lat, o.lon);
        liste.status(getString(ok ? R.string.home_saved : R.string.home_not_saved));
        if (ok && einrichtung) liste.postDelayed(this::finish, 1500); // zurueck zur Ersteinrichtung
    }

    /** 0 auf der Karte (ohne Ziel): nach Hause, zu Fuss oder mit Bus und Bahn (wie zuletzt gewaehlt). */
    void nachHause() {
        Zuhause zh = Zuhause.lesen(this);
        if (zh == null) { kurz(getString(R.string.home_missing)); return; }
        Ort o = new Ort(getString(R.string.common_home), zh.lat, zh.lon, null);
        if (verkehrsart == MIT_BAHN) mitBahn(o, 0); else strassenWeg(o, verkehrsart);
    }

    /** Neues Ziel: alles Alte (Weg, Verbindungen) verwerfen. */
    void setzeZiel(Ort o) {
        ziel = o; planNr++;
        ansagen.reset();
        startSuche = false; manuellerStart = null;
        merkeZiel(o);
        if (!o.still) wegWeg();   // zum Wanderweg hin bleibt er stehen
        fahrt = null; trips.clear(); prevCursor = nextCursor = null; selTrip = 0;
        route.clear(); schritte.clear(); wartetFahrt = false; ankunft = 0;
        lat = o.lat; lon = o.lon; folgen = false;
        h.removeCallbacks(meldungWeg); meldung = "";
    }

    void zielLoeschen() {
        ziel = null; planNr++;
        ansagen.reset();
        bildschirmAn();
        startSuche = false; manuellerStart = null;
        fahrt = null; trips.clear(); prevCursor = nextCursor = null;
        route.clear(); schritte.clear(); wartetFahrt = false; ankunft = 0; von = nach = null;
        meldung = "";
        karte.invalidate();
    }

    void strassenWeg(Ort o, int art) {
        Ort start = ziel == o ? manuellerStart : null;
        setzeZiel(o);
        manuellerStart = start;
        zielArt = art;
        bildschirmAn();
        zeige(KARTE);
        if (ich != null || manuellerStart != null) weg(); else {
            meldung = getString(R.string.locating_then_route); ortung(); karte.invalidate();
            startHinweis();
        }
    }

    void startHinweis() {
        final int nr = planNr;
        h.postDelayed(() -> {
            if (!zu && nr == planNr && ich == null && manuellerStart == null && modus == KARTE) {
                meldung = getString(R.string.choose_start_no_location); karte.invalidate();
            }
        }, 12000);
    }

    void startSuchen() {
        if (ziel == null) return;
        startSuche = true;
        eingabe.setText("");
        zeige(SUCHE);
    }

    void startGewaehlt(Ort o) {
        startSuche = false;
        manuellerStart = o;
        bildschirmAn();
        wartetFahrt = false;
        if (zielArt == MIT_BAHN) fahrtenSuchen();
        else { zeige(KARTE); weg(); }
    }

    void mitBahn(Ort o, long an) {
        if (modus != FAHRTEN) fahrtenZurueck = KARTE;   // das Menue eines Treffers traegt sich danach selbst ein
        Ort start = ziel == o ? manuellerStart : null;
        setzeZiel(o);
        manuellerStart = start;
        zielArt = MIT_BAHN;
        bildschirmAn();
        ankunft = an;
        fahrtenSuchen();
    }

    /** Verbindungen vom Standort zum Ziel; ohne Position erst orten, dann weiter (onLocationChanged). */
    void fahrtenSuchen() {
        if (ziel == null) return;
        if (ich == null && manuellerStart == null) {
            wartetFahrt = true;
            zeige(KARTE);
            meldung = getString(R.string.locating_then_connection); karte.invalidate();
            ortung();
            // drinnen findet das GPS oft nichts: nach 12 s ab Zuhause suchen statt weiter zu warten
            final int nr = planNr;
            h.postDelayed(() -> { if (!zu && wartetFahrt && nr == planNr && ich == null && !startSuche) abZuhause(); }, 12000);
            startHinweis();
            return;
        }
        von = manuellerStart != null ? manuellerStart : new Ort(getString(R.string.start_point), ich.getLatitude(), ich.getLongitude(), null);
        nach = ziel;
        fahrt = null; trips.clear(); selTrip = 0; prevCursor = nextCursor = null;
        zeige(FAHRTEN);
        plan(null, -1);
    }

    /** Aus dem Kalender: Terminort in einen Zielpunkt umwandeln, dann Verbindungen mit Ankunft vor Terminbeginn. */
    void kalenderZiel(final String text, final long an) {
        meldung = getString(R.string.searching_place); karte.invalidate();
        Location l = ich != null ? ich : Ortung.letzte(60 * 60000L);
        final String bias = l != null ? "&placeBias=5&place=" + l.getLatitude() + "," + l.getLongitude() : "";
        final String sprache = Locale.getDefault().getLanguage();
        pool.execute(() -> {
            Ort o = null;
            try {
                JSONArray a = new JSONArray(text(get(API + "v1/geocode?language=" + sprache + "&text=" + enc(text) + bias)));
                if (a.length() > 0) {
                    JSONObject x = a.getJSONObject(0);
                    o = new Ort(text, x.getDouble("lat"), x.getDouble("lon"), null);
                }
            } catch (Exception ignored) { }
            final Ort r = o;
            h.post(() -> {
                if (zu) return;
                meldung = "";
                if (r == null) { zeige(SUCHE); eingabe.setText(text); suchen(); return; } // nicht eindeutig: als Suche zeigen
                mitBahn(r, an);
            });
        });
    }

    // ---------- Fussweg ----------
    // OSRM auf dem Server von OpenStreetMap Deutschland nennt die Abbiegungen. Der Server nimmt nur noch TLS 1.3 an, das
    // Android erst ab Version 10 spricht: auf dem MP02 (8.1) kommt der Weg deshalb von Transitous, die Abbiegungen
    // ergeben sich dort aus dem Verlauf. Scheitert OSRM auf einem neueren Telefon, gilt derselbe Ersatz.

    void weg() {
        if (zu || ich == null && manuellerStart == null || ziel == null || ladeWegNr == planNr || zielArt == MIT_BAHN) return;
        ladeWegNr = planNr;
        letzteNeuberechnung = System.currentTimeMillis();
        meldung = getString(R.string.calculating_route); karte.invalidate();
        final double la = manuellerStart != null ? manuellerStart.lat : ich.getLatitude(), lo = manuellerStart != null ? manuellerStart.lon : ich.getLongitude(), zla = ziel.lat, zlo = ziel.lon;
        final int nr = planNr;
        final boolean auto = zielArt == MIT_AUTO;
        final String keinWeg = getString(R.string.no_route);
        pool.execute(() -> {
            final List<double[]> r = new ArrayList<>();
            final List<Schritt> s = new ArrayList<>();
            if (android.os.Build.VERSION.SDK_INT >= 29) try { wegOsrm(la, lo, zla, zlo, r, s, auto); } catch (Exception e) { r.clear(); s.clear(); }
            if (r.isEmpty()) try { wegTransitous(la, lo, zla, zlo, r, s, auto); } catch (Exception e) { r.clear(); s.clear(); }
            h.post(() -> {
                if (ladeWegNr == nr) ladeWegNr = -1;
                if (zu || nr != planNr) return; // Ziel inzwischen geaendert
                meldung = "";
                if (!r.isEmpty()) {
                    route.clear(); route.addAll(r); schritte.clear(); schritte.addAll(s);
                    List<double[]> orte = new ArrayList<>();
                    for (Schritt e : s) orte.add(new double[]{e.lat, e.lon});
                    fuehrung = new Fuehrung(r, orte); schritt = fuehrung.schritt;
                    ansagen.reset();
                    if (modus == WEG) { selWeg = liste.selected(); fuelle(); } // offene Liste passt zum neuen Weg
                    if (wegFuer != nr && !gehen) { wegFuer = nr; passend(r); }   // beim ersten Mal den ganzen Weg zeigen
                } else kurz(keinWeg);
                karte.invalidate();
            });
        });
    }

    static void wegOsrm(double la, double lo, double zla, double zlo, List<double[]> r, List<Schritt> s, boolean auto) throws Exception {
        String dienst = auto ? "routed-car/route/v1/driving/" : "routed-foot/route/v1/foot/";
        JSONObject o = new JSONObject(text(get(String.format(Locale.ROOT,
            "https://routing.openstreetmap.de/" + dienst + "%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=true",
            lo, la, zlo, zla))));
        JSONObject rt = o.getJSONArray("routes").getJSONObject(0);
        JSONArray g = rt.getJSONObject("geometry").getJSONArray("coordinates");
        for (int i = 0; i < g.length(); i++) r.add(new double[]{g.getJSONArray(i).getDouble(1), g.getJSONArray(i).getDouble(0)});
        JSONArray st = rt.getJSONArray("legs").getJSONObject(0).getJSONArray("steps");
        for (int i = 0; i < st.length(); i++) {
            JSONObject x = st.getJSONObject(i), m = x.getJSONObject("maneuver");
            JSONArray p = m.getJSONArray("location");
            s.add(new Schritt(art(m.optString("type"), m.optString("modifier")), x.optString("name"), p.getDouble(1), p.getDouble(0), x.optDouble("distance", 0)));
        }
    }

    static int art(String typ, String mod) {
        switch (typ) {
            case "depart": return Zeichen.START;
            case "arrive": return Zeichen.ZIEL;
            case "roundabout": case "rotary": return Zeichen.KREISEL;
        }
        switch (mod) {
            case "left": return Zeichen.LINKS;
            case "right": return Zeichen.RECHTS;
            case "slight left": return Zeichen.HALBLINKS;
            case "slight right": return Zeichen.HALBRECHTS;
            case "sharp left": return Zeichen.SCHARF_LINKS;
            case "sharp right": return Zeichen.SCHARF_RECHTS;
            case "uturn": return Zeichen.UMKEHREN;
            default: return Zeichen.GERADE;
        }
    }

    static final int FUSSWEG_MAX = 4 * 3600; // Sekunden; ohne Angabe findet Transitous nur Wege bis 30 min

    /** Fussweg von Transitous: Verlauf und Strassennamen kommen vom Dienst, die Abbiegungen aus dem Verlauf (siehe abbiegungen). */
    static void wegTransitous(double la, double lo, double zla, double zlo, List<double[]> r, List<Schritt> s, boolean auto) throws Exception {
        String mode = auto ? "CAR" : "WALK";
        int maxZeit = auto ? 12 * 3600 : FUSSWEG_MAX;
        JSONObject o = new JSONObject(text(get(String.format(Locale.ROOT,
            API + "v5/plan?directModes=" + mode + "&transitModes=&maxDirectTime=" + maxZeit + "&fromPlace=%.6f,%.6f&toPlace=%.6f,%.6f", la, lo, zla, zlo))));
        JSONObject leg = o.getJSONArray("direct").getJSONObject(0).getJSONArray("legs").getJSONObject(0);
        if (auto && !"CAR".equals(leg.optString("mode"))) throw new Exception("kein Autoweg");
        List<String> namen = new ArrayList<>(); // namen[i]: Strasse des Stuecks, das bei Punkt i endet
        JSONArray st = leg.optJSONArray("steps");
        for (int i = 0; st != null && i < st.length(); i++) {
            JSONObject x = st.getJSONObject(i), pl = x.optJSONObject("polyline");
            if (pl == null) continue;
            for (double[] q : polyline(pl.optString("points", ""), pl.optInt("precision", 6))) {
                if (!r.isEmpty() && abstand(r.get(r.size() - 1)[0], r.get(r.size() - 1)[1], q[0], q[1]) < 0.5) continue;
                r.add(q); namen.add(x.optString("streetName", ""));
            }
        }
        if (r.size() < 2) {
            r.clear(); namen.clear();
            JSONObject geo = leg.getJSONObject("legGeometry");
            for (double[] q : polyline(geo.optString("points", ""), geo.optInt("precision", 6))) { r.add(q); namen.add(""); }
        }
        if (r.size() < 2) throw new Exception("kein Verlauf");
        abbiegungen(r, namen, s);
    }

    /**
     * Abbiegungen aus dem Verlauf: Der Weg wird auf seine Knicke vereinfacht (Douglas-Peucker, 10 m), damit Stufen, Bordsteine
     * und Platzquerungen keine eigenen Schritte werden. Jeder Knick ab 28 Grad ist ein Schritt; er traegt den Namen der
     * Strasse, auf der es danach am laengsten weitergeht, und die Strecke bis zum naechsten Schritt.
     */
    static void abbiegungen(List<double[]> pts, List<String> namen, List<Schritt> s) {
        int n = pts.size();
        double f = Math.cos(Math.toRadians(pts.get(0)[0])) * 111320, g = 110540;
        double[] x = new double[n], y = new double[n];
        for (int i = 0; i < n; i++) { x[i] = pts.get(i)[1] * f; y[i] = pts.get(i)[0] * g; }
        boolean[] bleibt = new boolean[n];
        bleibt[0] = bleibt[n - 1] = true;
        java.util.ArrayDeque<int[]> stapel = new java.util.ArrayDeque<>();
        stapel.push(new int[]{0, n - 1});
        while (!stapel.isEmpty()) {
            int[] ab = stapel.pop();
            int a = ab[0], b = ab[1], weit = -1;
            double max = 10, dx = x[b] - x[a], dy = y[b] - y[a], l = Math.hypot(dx, dy);
            for (int i = a + 1; i < b; i++) {
                double d = l < 0.01 ? Math.hypot(x[i] - x[a], y[i] - y[a]) : Math.abs(dy * (x[i] - x[a]) - dx * (y[i] - y[a])) / l;
                if (d > max) { max = d; weit = i; }
            }
            if (weit > 0) { bleibt[weit] = true; stapel.push(new int[]{a, weit}); stapel.push(new int[]{weit, b}); }
        }
        // Zwei Knicke dicht hintereinander (unter 25 m: Versatz an einer Kreuzung, Schlenker ueber einen Platz) sind ein Schritt:
        // der zweite faellt weg, die Richtung ergibt sich dann aus dem Stueck davor und dem danach.
        for (boolean weiter = true; weiter; ) {
            weiter = false;
            int a = 0;
            for (int i = 1; i < n - 1; i++) {
                if (!bleibt[i]) continue;
                if (a > 0 && Math.hypot(x[i] - x[a], y[i] - y[a]) < 25) { bleibt[i] = false; weiter = true; continue; }
                a = i;
            }
        }
        List<Integer> ecken = new ArrayList<>(), arten = new ArrayList<>(); // Schritte: Punkt und Richtung
        ecken.add(0); arten.add(Zeichen.START);
        int vor = 0;
        for (int i = 1; i < n - 1; i++) {
            if (!bleibt[i]) continue;
            int nach = i + 1;
            while (!bleibt[nach]) nach++;
            double ein = Math.toDegrees(Math.atan2(x[i] - x[vor], y[i] - y[vor])), aus = Math.toDegrees(Math.atan2(x[nach] - x[i], y[nach] - y[i]));
            double d = ((aus - ein) % 360 + 540) % 360 - 180, b = Math.abs(d); // rechts herum positiv
            vor = i;
            if (b < 28) continue;
            boolean re = d > 0;
            ecken.add(i);
            arten.add(b < 50 ? (re ? Zeichen.HALBRECHTS : Zeichen.HALBLINKS) : b < 130 ? (re ? Zeichen.RECHTS : Zeichen.LINKS)
                : b < 170 ? (re ? Zeichen.SCHARF_RECHTS : Zeichen.SCHARF_LINKS) : Zeichen.UMKEHREN);
        }
        ecken.add(n - 1);
        for (int e = 0; e < ecken.size() - 1; e++) {
            int a = ecken.get(e), b = ecken.get(e + 1);
            Map<String, Double> lang = new HashMap<>();
            double m = 0, meist = 0; String name = "";
            for (int i = a + 1; i <= b; i++) {
                double d = Math.hypot(x[i] - x[i - 1], y[i] - y[i - 1]);
                m += d;
                String nm = namen.get(i);
                if (nm == null || nm.isEmpty()) continue;
                Double alt = lang.get(nm);
                double neu = (alt == null ? 0 : alt) + d;
                lang.put(nm, neu);
                if (neu > meist) { meist = neu; name = nm; }
            }
            s.add(new Schritt(arten.get(e), name, pts.get(a)[0], pts.get(a)[1], m));
        }
        s.add(new Schritt(Zeichen.ZIEL, "", pts.get(n - 1)[0], pts.get(n - 1)[1], 0));
    }

    // ---------- Bus und Bahn (Transitous) ----------

    static long iso(String s) {
        if (s == null || s.length() < 19) return 0;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(s.substring(0, 19)).getTime();
        } catch (Exception e) { return 0; }
    }

    static String hm(long t) { return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(t)); }

    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }

    /** Google-Polyline (Transitous: Genauigkeit 6 bzw. wie angegeben) in {Breite, Laenge}. */
    static List<double[]> polyline(String s, int genau) {
        List<double[]> r = new ArrayList<>();
        double f = Math.pow(10, genau);
        int i = 0, la = 0, lo = 0, n = s.length();
        while (i < n) {
            int[] v = new int[2];
            for (int j = 0; j < 2; j++) {
                int shift = 0, res = 0, b;
                do {
                    if (i >= n) return r;
                    b = s.charAt(i++) - 63;
                    res |= (b & 0x1f) << shift;
                    shift += 5;
                } while (b >= 0x20);
                v[j] = (res & 1) != 0 ? ~(res >> 1) : (res >> 1);
            }
            la += v[0]; lo += v[1];
            r.add(new double[]{la / f, lo / f});
        }
        return r;
    }

    /** Linie, wie sie am Zug steht: im Fernverkehr „ICE 1559“ (routeShortName ist dort nur die Nummer der Linie, „50“),
     *  sonst die Linie („S1“, „RE50“, „16“). */
    static String linienname(JSONObject o, String sonst) {
        String kurz = o.optString("routeShortName", ""), zug = o.optString("displayName", "");
        String art = o.optString("mode", "");
        boolean fern = art.equals("HIGHSPEED_RAIL") || art.equals("LONG_DISTANCE") || art.equals("NIGHT_RAIL");
        if (!zug.isEmpty() && (fern || kurz.isEmpty())) return zug;
        return kurz.isEmpty() ? sonst : kurz;
    }

    static Halt halt(JSONObject o, boolean an) {
        return new Halt(o.optString("name"), o.optDouble("lat", Double.NaN), o.optDouble("lon", Double.NaN),
            iso(o.optString(an ? "arrival" : "departure")));
    }

    /** Eine Verbindung, wie Transitous sie liefert. */
    static Trip trip(JSONObject it) throws Exception {
        Trip t = new Trip();
        t.roh = it;
        t.start = iso(it.optString("startTime"));
        t.end = iso(it.optString("endTime"));
        t.transfers = it.optInt("transfers");
        JSONArray ls = it.getJSONArray("legs");
        for (int j = 0; j < ls.length(); j++) {
            JSONObject l = ls.getJSONObject(j);
            Leg g = new Leg();
            g.mode = l.optString("mode", "");
            g.line = linienname(l, "");
            g.dir = l.optString("headsign", "");
            g.von = halt(l.getJSONObject("from"), false);
            g.nach = halt(l.getJSONObject("to"), true);
            g.track = l.getJSONObject("from").optString("track", "");
            g.start = iso(l.optString("startTime"));
            g.plan = iso(l.optString("scheduledStartTime"));
            g.end = iso(l.optString("endTime"));
            g.mins = (int) Math.round(l.optDouble("duration", 0) / 60.0);
            g.cancelled = l.optBoolean("cancelled");
            JSONArray zs = l.optJSONArray("intermediateStops");
            boolean fahrzeug = !"WALK".equals(g.mode) && !"BIKE".equals(g.mode) && !"CAR".equals(g.mode);
            g.fahrzeug = fahrzeug;
            if (fahrzeug) {
                g.halte.add(g.von);
                if (zs != null) for (int q = 0; q < zs.length(); q++) g.halte.add(halt(zs.getJSONObject(q), true));
                g.halte.add(g.nach);
                for (int q = g.halte.size() - 1; q >= 0; q--) if (Double.isNaN(g.halte.get(q).lat)) g.halte.remove(q);
            }
            JSONObject geo = l.optJSONObject("legGeometry");
            if (geo != null) g.form.addAll(polyline(geo.optString("points", ""), geo.optInt("precision", 6)));
            if (g.form.size() < 2) {
                g.form.clear();
                if (fahrzeug) for (Halt s : g.halte) g.form.add(new double[]{s.lat, s.lon});
                else if (!Double.isNaN(g.von.lat) && !Double.isNaN(g.nach.lat)) {
                    g.form.add(new double[]{g.von.lat, g.von.lon}); g.form.add(new double[]{g.nach.lat, g.nach.lon});
                }
            }
            t.legs.add(g);
        }
        for (Leg g : t.legs) if (!g.fuss()) { t.plan = g.plan; break; }
        return t;
    }

    /** Verbindungen laden. wahl: -1 = nur Liste, 0 = erste auf der Karte zeigen, 1 = letzte auf der Karte zeigen. */
    void plan(final String cursor, final int wahl) {
        if (von == null || nach == null || zu || ladePlan) return;
        ladePlan = true;
        final int nr = planNr;
        final String vonP = von.platz(), nachP = nach.platz();
        final long an = cursor == null ? ankunft : 0;
        final String msg = getString(cursor == null ? R.string.searching_connections : R.string.loading);
        liste.status(msg); meldung = msg; karte.invalidate();
        final String sprache = Locale.getDefault().getLanguage();
        final String keine = getString(R.string.no_connection_found), dienst = getString(R.string.service_unreachable);
        pool.execute(() -> {
            final List<Trip> r = new ArrayList<>();
            String err = "", pc = null, nc = null;
            try {
                String u = API + "v5/plan?numItineraries=6&language=" + sprache + "&fromPlace=" + enc(vonP) + "&toPlace=" + enc(nachP);
                if (cursor != null) u += "&pageCursor=" + enc(cursor);
                else if (an > 0) {
                    SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
                    f.setTimeZone(TimeZone.getTimeZone("UTC"));
                    u += "&arriveBy=true&time=" + enc(f.format(new Date(an - 5 * 60000L)));
                }
                JSONObject o = new JSONObject(text(get(u)));
                pc = o.optString("previousPageCursor", null);
                nc = o.optString("nextPageCursor", null);
                JSONArray its = o.getJSONArray("itineraries");
                for (int i = 0; i < its.length(); i++) {
                    Trip t = trip(its.getJSONObject(i));
                    if (!t.legs.isEmpty()) r.add(t);
                }
                if (r.isEmpty()) err = keine;
            } catch (Exception e) { err = dienst; }
            final String m = err, p = pc, n = nc;
            h.post(() -> {
                ladePlan = false;
                if (zu || nr != planNr) return; // Ziel inzwischen geaendert oder geloescht
                if (meldung.equals(msg)) meldung = "";
                if (!r.isEmpty()) {
                    trips.clear(); trips.addAll(r); prevCursor = p; nextCursor = n;
                    if (wahl >= 0) { selTrip = wahl == 0 ? 0 : trips.size() - 1; zeigeFahrt(trips.get(selTrip)); }
                    else { selTrip = 0; if (modus == FAHRTEN) fuelle(); }
                }
                liste.status(m);
                if (!m.isEmpty() && modus == KARTE) kurz(m);
                karte.invalidate();
            });
        });
    }

    /** Verbindung auf der Karte zeigen, ganzen Weg ins Bild, Fuehrung ab dem ersten Abschnitt. */
    void zeigeFahrt(Trip t) {
        fahrt = t; abschnitt = 0; halt = 0;
        merkeFahrt();
        route.clear(); schritte.clear();
        List<double[]> alle = new ArrayList<>();
        for (Leg g : t.legs) alle.addAll(g.form);
        passend(alle);
        zeige(KARTE);
        fuehreFahrt();
        gezeigt = -2; // erst immer die Totale; runter/hoch blaettern durch die Etappen
        karte.invalidate();
    }

    /** Karte auf den aktuellen Abschnitt (und den eigenen Standort) einpassen. */
    void abschnittZeigen() { etappe(abschnitt); }

    /** Etappe i gezoomt zeigen; -1 = Totale der ganzen Verbindung. */
    void etappe(int i) {
        if (fahrt == null || fahrt.legs.isEmpty()) return;
        if (i < 0) {
            List<double[]> alle = new ArrayList<>();
            for (Leg g : fahrt.legs) alle.addAll(g.form);
            gezeigt = -2; passend(alle); karte.invalidate(); return;
        }
        int abschnitt = Math.min(i, fahrt.legs.size() - 1);
        Leg g = fahrt.legs.get(abschnitt);
        List<double[]> pts = new ArrayList<>(g.form);
        if (abschnitt == this.abschnitt && ich != null && System.currentTimeMillis() - letzteOrtung < 120000) pts.add(new double[]{ich.getLatitude(), ich.getLongitude()});
        gezeigt = abschnitt;
        passend(pts);
        karte.invalidate();
    }

    /** 4/6 auf der Karte: vorige/naechste Verbindung, am Ende der Liste frueher/spaeter nachladen. */
    void blaettern(int d) {
        int n = selTrip + d;
        if (n >= 0 && n < trips.size()) { selTrip = n; zeigeFahrt(trips.get(n)); }
        else if (d < 0 && prevCursor != null) plan(prevCursor, 1);
        else if (d > 0 && nextCursor != null) plan(nextCursor, 0);
    }

    /** Ohne eigene Position: Verbindung ab Zuhause (falls festgelegt und nicht selbst das Ziel). */
    boolean abZuhause() {
        Zuhause zh = Zuhause.lesen(this);
        if (zh == null || ziel == null) return false;
        float[] d = new float[1];
        Location.distanceBetween(zh.lat, zh.lon, ziel.lat, ziel.lon, d);
        if (d[0] < 150) return false;
        wartetFahrt = false;
        von = new Ort(getString(R.string.common_home), zh.lat, zh.lon, null);
        nach = ziel;
        fahrt = null; trips.clear(); selTrip = 0; prevCursor = nextCursor = null;
        zeige(FAHRTEN);
        plan(null, -1);
        return true;
    }

    /** 5: Rueckfahrt (Start und Ziel tauschen). */
    void rueckfahrt() {
        if (von == null || nach == null || ladePlan) return;
        Ort a = von; von = nach; nach = a;
        ziel = nach; planNr++;
        ankunft = 0; fahrt = null; trips.clear(); selTrip = 0; prevCursor = nextCursor = null;
        zeige(FAHRTEN);
        plan(null, -1);
    }

    /** Karte so legen, dass alle Punkte zu sehen sind. */
    void passend(List<double[]> pts) {
        if (pts.isEmpty()) return;
        double a = 90, b = -90, c = 180, d = -180;
        for (double[] p : pts) {
            if (Double.isNaN(p[0]) || Double.isNaN(p[1])) continue;
            a = Math.min(a, p[0]); b = Math.max(b, p[0]); c = Math.min(c, p[1]); d = Math.max(d, p[1]);
        }
        if (a > b) return;
        // die Karte steht ueber dem Feld mit den zwei Zeilen; ringsum 24 Luft, damit Ringe und Punkte nicht am Rand kleben
        float k = Punkt.scale(this);
        int W = karte.getWidth() > 0 ? karte.getWidth() : 320, H = (karte.getHeight() > 0 ? karte.getHeight() : 240) - (int) (Karte.FELD * k);
        int zz = 16;
        for (; zz > 4; zz--) {
            double w = 256 * Math.pow(2, zz);
            if (lonX(d, w) - lonX(c, w) < W - 48 * k && latY(a, w) - latY(b, w) < H - 48 * k) break;
        }
        double w = 256 * Math.pow(2, zz);
        double x = (lonX(c, w) + lonX(d, w)) / 2, y = (latY(a, w) + latY(b, w)) / 2;
        lon = x / w * 360 - 180;
        lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y / w))));
        z = zz; folgen = false; gehen = false; dreh = 0;
    }

    String artName(String m) {
        switch (m) {
            case "WALK": return getString(R.string.mode_walk);
            case "BUS": case "COACH": return getString(R.string.mode_bus);
            case "TRAM": return getString(R.string.mode_tram);
            case "SUBWAY": case "METRO": return getString(R.string.mode_subway);
            case "FERRY": return getString(R.string.mode_ferry);
            case "RAIL": case "REGIONAL_RAIL": case "REGIONAL_FAST_RAIL": case "HIGHSPEED_RAIL": case "LONG_DISTANCE":
            case "NIGHT_RAIL": case "SUBURBAN": return getString(R.string.mode_train);
            default: return m.isEmpty() ? "?" : m.substring(0, 1) + m.substring(1).toLowerCase(Locale.ROOT);
        }
    }

    /** Linienname kurz (fuer Kaestchen und Uebersicht): „16“, „S1“, sonst die Art. */
    String linieKurz(Leg g) { return g.line == null || g.line.isEmpty() ? artName(g.mode) : g.line; }

    /** Linienname fuer Saetze: „Tram 16“, „Bus 60“, „S1“. */
    String linie(Leg g) {
        String l = g.line == null ? "" : g.line.trim(), art = artName(g.mode);
        if (l.isEmpty()) return art;
        if (("BUS".equals(g.mode) || "TRAM".equals(g.mode)) && !l.toLowerCase(Locale.ROOT).startsWith(art.toLowerCase(Locale.ROOT))) return art + " " + l;
        return l;
    }

    String tripSub(Trip t) {
        StringBuilder sb = new StringBuilder();
        for (Leg g : t.legs) {
            if (g.fuss()) continue;
            if (sb.length() > 0) sb.append(" › ");
            sb.append(linieKurz(g));
        }
        if (sb.length() == 0) sb.append(getString(R.string.mode_walk));
        sb.append(" · ").append(dauer((t.end - t.start) / 60000));
        sb.append(" · ").append(t.transfers == 0 ? getString(R.string.direct) : getString(R.string.transfers, t.transfers));
        long late = 0;
        for (Leg g : t.legs) if (!g.fuss()) { late = g.plan > 0 ? Math.round((g.start - g.plan) / 60000.0) : 0; break; }
        if (late >= 1) sb.append(" · +").append(late);
        return sb.toString();
    }

    // ---------- Karte ohne Netz: Gebiete laden und entfernen ----------

    static final String[] ORDNER = {"germany", "europe", "asia", "africa", "usa", "canada", "southamerica", "oceania", "russia", "china"};
    static final int[] ORDNER_NAMEN = {R.string.region_germany, R.string.region_europe, R.string.region_asia, R.string.region_africa, R.string.region_usa,
        R.string.region_canada, R.string.region_latin_america, R.string.region_oceania, R.string.region_russia, R.string.region_china};

    void leseGebiete() {
        if (gebiete != null) return;
        gebiete = new ArrayList<>();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(getAssets().open("gebiete.txt"), "UTF-8"))) {
            for (String z; (z = r.readLine()) != null; ) gebiete.add(new Laden.Gebiet(z));
        } catch (Exception e) { android.util.Log.w("Karten", "Gebiete", e); }
    }

    static String mb(long b) { return b < 1000000000L ? Math.round(b / 1e6) + " MB" : String.format(Locale.getDefault(), "%.1f GB", b / 1e9); }

    /** Name einer Kartendatei wie in der Liste; ueber USB kopierte heissen beim Hersteller „Sachsen_oam.osm.map“. */
    static String kartenName(File f) { return f.getName().replaceFirst("(_oam\\.osm)?\\.map$", ""); }

    static File[] karten() {
        File[] d = Offline.ORDNER.listFiles((o, n) -> n.endsWith(".map") && !n.startsWith("."));
        if (d == null) return new File[0];
        java.util.Arrays.sort(d);
        return d;
    }

    /** Erste Seite: was gerade laedt, was da ist, was hier passt, dann die Erdteile. Sonst die Karten eines Erdteils. */
    List<Punkt.Item> gebietZeilen() {
        leseGebiete();
        List<Punkt.Item> it = new ArrayList<>();
        List<Laden.Gebiet> reihe = Laden.reihe(this);
        Set<String> inReihe = new HashSet<>(), da = new HashSet<>();
        for (Laden.Gebiet g : reihe) inReihe.add(g.pfad);
        File[] dateien = karten();
        for (File f : dateien) da.add(kartenName(f));
        if (ordner != null) {
            for (Laden.Gebiet g : gebiete) if (g.ordner().equals(ordner)) it.add(gebietZeile(g, inReihe, da));
            return it;
        }
        for (Laden.Gebiet g : reihe) it.add(gebietZeile(g, inReihe, da));
        for (File f : dateien) it.add(new Punkt.Item(kartenName(f), getString(R.string.maps_on_phone, mb(f.length())), f));
        // Rechtecke ueberlappen sich an den Grenzen: die drei kleinsten, die den Standort enthalten
        List<Laden.Gebiet> hier = new ArrayList<>();
        double la = ich != null ? ich.getLatitude() : lat, lo = ich != null ? ich.getLongitude() : lon;
        for (Laden.Gebiet g : gebiete) if (g.enthaelt(la, lo)) hier.add(g);
        Collections.sort(hier, (a, b) -> Double.compare(a.flaeche(), b.flaeche()));
        for (Laden.Gebiet g : hier.subList(0, Math.min(3, hier.size()))) if (!inReihe.contains(g.pfad) && !da.contains(g.name)) it.add(gebietZeile(g, inReihe, da));
        for (int i = 0; i < ORDNER.length; i++) it.add(new Punkt.Item(getString(ORDNER_NAMEN[i]), null, ORDNER[i]));
        return it;
    }

    Punkt.Item gebietZeile(Laden.Gebiet g, Set<String> inReihe, Set<String> da) {
        String sub;
        if (inReihe.contains(g.pfad)) {
            boolean dran = g.pfad.equals(Laden.aktuell);
            sub = !dran ? getString(R.string.maps_queued) : Laden.zustand == Laden.WARTET ? getString(R.string.maps_waiting)
                : getString(Laden.zustand == Laden.LAEDT ? R.string.maps_percent : R.string.maps_unpacking, Laden.prozent);
        } else sub = da.contains(g.name) ? getString(R.string.maps_on_phone, mb(g.gross)) : getString(R.string.maps_download, mb(g.zip));
        return new Punkt.Item(g.name, sub, g);
    }

    void gebieteAuffrischen() {
        if (zu || modus != GEBIETE) return;
        Punkt.Item alt = liste.current();
        List<Punkt.Item> it = gebietZeilen();
        int sel = Math.min(liste.selected(), it.size() - 1);
        // dieselbe Zeile bleibt gewaehlt, auch wenn darueber eine dazukommt oder wegfaellt
        for (int i = 0; alt != null && i < it.size(); i++) if (it.get(i).text.equals(alt.text)) { sel = i; break; }
        liste.set(it, sel);
        merkeAuswahl();
        if (!Laden.fehler.isEmpty()) { liste.status(Laden.fehler); Laden.fehler = ""; }
    }

    void gebietGewaehlt(Object t) {
        if (t instanceof String) { ordner = (String) t; selOrdner = 0; zeige(GEBIETE); return; }
        if (!(t instanceof Laden.Gebiet)) return;
        Laden.Gebiet g = (Laden.Gebiet) t;
        for (File f : karten()) if (kartenName(f).equals(g.name)) return;
        for (Laden.Gebiet x : Laden.reihe(this)) if (x.pfad.equals(g.pfad)) { Laden.weiter(this); return; }
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
            liste.status(getString(R.string.allow_storage));
            return;
        }
        Laden.dazu(this, g);
        gebieteAuffrischen();
    }

    /** 0: Laden abbrechen oder die Datei vom Telefon nehmen. */
    void gebietEntfernen(Object t) {
        String pfad = null; File datei = t instanceof File ? (File) t : null;
        if (t instanceof Laden.Gebiet) {
            Laden.Gebiet g = (Laden.Gebiet) t;
            for (Laden.Gebiet x : Laden.reihe(this)) if (x.pfad.equals(g.pfad)) pfad = g.pfad;
            if (pfad == null) for (File f : karten()) if (kartenName(f).equals(g.name)) datei = f;
        }
        if (pfad == null && datei == null) return;
        final String p = pfad; final File d = datei;
        frage(p != null ? R.string.cancel_loading_q : R.string.remove_map_q, () -> {
            if (p != null) Laden.weg(this, p);
            else { d.delete(); kachelPool.execute(offline::neuSuchen); }
            fuelle();
        });
    }

    // ---------- Haltestellen (Favoriten) und Tafel ----------

    void leseFavs() { leseOrte("favs", favs); leseOrte("ziele", ziele); }

    void leseOrte(String wo, List<Ort> l) {
        l.clear();
        try {
            JSONArray a = new JSONArray(prefs.getString(wo, "[]"));
            for (int i = 0; i < a.length(); i++) l.add(ort(a.getJSONArray(i)));
        } catch (Exception ignored) { }
    }

    /** Ort zum Speichern: [Haltestelle oder "", Name, Breite, Laenge, Nummer des Wanderwegs (nur dann)]. */
    static JSONArray ort(Ort f) {
        JSONArray x = new JSONArray().put(f.halt == null ? "" : f.halt).put(f.name);
        try { x.put(f.lat).put(f.lon); if (f.weg != 0) x.put(f.weg); } catch (Exception ignored) { } // NaN (unbekannt) wird nicht gespeichert
        return x;
    }

    static Ort ort(JSONArray x) throws Exception {
        Ort o = new Ort(x.getString(1), x.optDouble(2, Double.NaN), x.optDouble(3, Double.NaN), x.getString(0).isEmpty() ? null : x.getString(0));
        o.weg = x.optLong(4, 0);
        return o;
    }

    /** Neues Ziel nach vorn; Zuhause hat seine eigene Taste und steht nicht in der Liste. */
    void merkeZiel(Ort o) {
        if (o.still || o.name.equals(getString(R.string.common_home)) || Double.isNaN(o.lat) || Double.isNaN(o.lon)) return;
        for (int i = ziele.size() - 1; i >= 0; i--) if (o.weg != 0 || ziele.get(i).weg != 0 ? ziele.get(i).weg == o.weg : ziele.get(i).name.equals(o.name) && abstand(ziele.get(i).lat, ziele.get(i).lon, o.lat, o.lon) < 200) ziele.remove(i);
        Ort n = new Ort(o.name, o.lat, o.lon, o.halt);
        n.weg = o.weg;
        ziele.add(0, n);
        while (ziele.size() > 10) ziele.remove(10);
        schreibeOrte("ziele", ziele);
    }

    // ---------- Gemerktes, auch ohne Netz und nach dem Schliessen: laufende Verbindung, letzte Tafeln ----------

    Trip gemerkt; // steht so in der Datei

    /** Gezeigte Verbindung merken, bis sie geloescht wird. Oeffnet eine andere App Karten mit einer Suche, ist hier keine geladen: dann bleibt die Datei. */
    void merkeFahrt() {
        File f = new File(getFilesDir(), "fahrt.json");
        if (fahrt == null || von == null || nach == null) { if (gemerkt != null) f.delete(); gemerkt = null; return; }
        if (gemerkt == fahrt) return;
        try {
            schreibe(f, new JSONObject().put("fahrt", fahrt.roh).put("von", ort(von)).put("nach", ort(nach)).toString().getBytes("UTF-8"));
            gemerkt = fahrt;
        } catch (Exception ignored) { }
    }

    /** Beim Oeffnen: eine Verbindung, die noch laeuft, steht wieder da. */
    void holeFahrt() {
        File f = new File(getFilesDir(), "fahrt.json");
        if (!f.exists()) return;
        try {
            JSONObject o = new JSONObject(new String(lies(new java.io.FileInputStream(f)), "UTF-8"));
            Trip t = trip(o.getJSONObject("fahrt"));
            if (t.legs.isEmpty() || System.currentTimeMillis() > t.end + 60 * 60000L) { f.delete(); return; }   // Verspaetung: eine Stunde Luft
            von = ort(o.getJSONArray("von")); nach = ort(o.getJSONArray("nach"));
            ziel = nach; zielArt = MIT_BAHN; planNr++;
            trips.clear(); trips.add(t); selTrip = 0; gemerkt = t;
            zeigeFahrt(t);
        } catch (Exception e) { f.delete(); }
    }

    File tafelDatei(String halt) { return new File(new File(getFilesDir(), "tafeln"), Integer.toHexString(halt.hashCode()) + ".json"); }

    /** Abfahrten einer Haltestelle merken (im Such-Thread); es bleiben die zehn neuesten Tafeln. */
    void merkeTafel(String halt, List<Dep> l) {
        try {
            JSONArray a = new JSONArray();
            for (Dep d : l) a.put(new JSONArray().put(d.line).put(d.dir).put(d.track).put(d.when).put(d.plan).put(d.cancelled));
            File f = tafelDatei(halt);
            f.getParentFile().mkdirs();
            schreibe(f, new JSONObject().put("halt", halt).put("deps", a).toString().getBytes("UTF-8"));
            File[] alle = f.getParentFile().listFiles();
            if (alle == null || alle.length <= 10) return;
            java.util.Arrays.sort(alle, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
            for (int i = 10; i < alle.length; i++) alle[i].delete();
        } catch (Exception ignored) { }
    }

    List<Dep> holeTafel(String halt) {
        List<Dep> r = new ArrayList<>();
        try {
            JSONObject o = new JSONObject(new String(lies(new java.io.FileInputStream(tafelDatei(halt))), "UTF-8"));
            if (!halt.equals(o.getString("halt"))) return r;
            JSONArray a = o.getJSONArray("deps");
            for (int i = 0; i < a.length(); i++) {
                JSONArray x = a.getJSONArray(i);
                Dep d = new Dep();
                d.line = x.getString(0); d.dir = x.getString(1); d.track = x.getString(2);
                d.when = x.getLong(3); d.plan = x.getLong(4); d.cancelled = x.getBoolean(5);
                r.add(d);
            }
        } catch (Exception ignored) { }
        return r;
    }

    void schreibeFavs() { schreibeOrte("favs", favs); }

    void schreibeOrte(String wo, List<Ort> l) {
        JSONArray a = new JSONArray();
        for (Ort f : l) a.put(ort(f));
        prefs.edit().putString(wo, a.toString()).apply();
    }

    /** Geoeffnete Tafeln kommen in die Haltestellenliste (wie frueher in Abfahrten). */
    void merkeHalt(Ort o) {
        if (o.halt == null) return;
        for (Ort x : favs) if (x.halt.equals(o.halt)) return;
        favs.add(new Ort(o.name, o.lat, o.lon, o.halt));
        schreibeFavs();
    }

    /**
     * Abfahrten einer Haltestelle, gesetzt wie die Abschnitte einer Verbindung: gross, wann und womit („5 min S2“), weiss
     * darueber die Haltestelle, darunter wohin, dann Verspaetung und Gleis; die uebrigen Zeilen Linie und Richtung, rechts die Minuten.
     */
    List<Punkt.Item> tafelZeilen() {
        List<Punkt.Item> it = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Dep d : deps) {
            if (d.when <= now - 30000) continue;
            long min = Math.round((d.when - now) / 60000.0);
            String wann = min <= 0 ? getString(R.string.now) : min < 60 ? min + " min" : hm(d.when);
            long late = d.plan > 0 ? Math.round((d.when - d.plan) / 60000.0) : 0;
            String zwei = d.cancelled ? getString(R.string.cancelled) : (late >= 1 ? "+" + late : "")
                + (d.track.isEmpty() ? "" : (late >= 1 ? " · " : "") + getString(R.string.track, d.track));
            Punkt.Item x = new Punkt.Item(wann + " " + d.line, zwei.isEmpty() ? d.dir : d.dir + "\n" + zwei, d);
            // aeltere Abfahrten (kein Netz): statt der Haltestelle steht da, von wann sie sind
            x.ueber = now - tafelVon > 150000 ? getString(R.string.as_of, hm(tafelVon)) : tafelHalt == null ? "" : tafelHalt.name;
            x.ruhe = d.line + " " + d.dir;
            x.rechts = d.cancelled ? getString(R.string.cancelled) : wann;
            it.add(x);
        }
        return it;
    }

    void oeffneTafel(Ort o, int zurueck) {
        if (o.halt == null) return;
        merkeHalt(o);
        tafelHalt = o; tafelZurueck = zurueck;
        deps.clear(); scroll = 0; tafelVersuch = 0;
        tafelVon = tafelDatei(o.halt).lastModified();
        deps.addAll(holeTafel(o.halt));   // gleich da, frische Zeiten folgen; ohne Netz bleibt sie stehen
        zeige(TAFEL);
        if (!deps.isEmpty()) liste.status(getString(R.string.loading));
        ladeTafel();
    }

    void ladeTafel() {
        if (tafelHalt == null || tafelHalt.halt == null || ladeTafel || zu) return;
        ladeTafel = true;
        tafelVersuch = System.currentTimeMillis();
        if (deps.isEmpty()) liste.status(getString(R.string.loading));   // endet auf „…“: nur der Puls
        final String id = tafelHalt.halt, sprache = Locale.getDefault().getLanguage();
        final String alt = getString(R.string.no_connection_old_data);
        pool.execute(() -> {
            final List<Dep> r = new ArrayList<>();
            String err = "";
            try {
                JSONObject o = new JSONObject(text(get(API + "v1/stoptimes?n=40&language=" + sprache + "&stopId=" + enc(id))));
                JSONArray a = o.getJSONArray("stopTimes");
                for (int i = 0; i < a.length(); i++) {
                    JSONObject s = a.getJSONObject(i), p = s.getJSONObject("place");
                    Dep d = new Dep();
                    d.line = linienname(s, "?");
                    d.dir = s.optString("headsign");
                    d.when = iso(p.optString("departure"));
                    d.plan = iso(p.optString("scheduledDeparture"));
                    d.cancelled = s.optBoolean("cancelled") || p.optBoolean("cancelled");
                    d.track = p.optString("track", "");
                    if (d.when > 0) r.add(d);
                }
                if (!r.isEmpty()) merkeTafel(id, r);
            } catch (Exception e) { err = alt; }
            final String m = err;
            h.post(() -> {
                ladeTafel = false;
                if (zu || tafelHalt == null || !id.equals(tafelHalt.halt)) return;
                if (m.isEmpty()) { deps.clear(); deps.addAll(r); tafelVon = System.currentTimeMillis(); }
                if (modus != TAFEL) return;
                List<Punkt.Item> zeilen = tafelZeilen();
                liste.leer = getString(m.isEmpty() ? R.string.no_departures : R.string.common_no_connection);
                liste.auffrischen(zeilen);
                liste.status(zeilen.isEmpty() ? "" : m);   // „alte Daten“ nur, wenn welche dastehen
            });
        });
    }

    // ---------- Netz ----------

    static HttpURLConnection get(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setRequestProperty("User-Agent", UA);
        c.setConnectTimeout(8000); c.setReadTimeout(12000);
        int code = c.getResponseCode();
        if (code != 200) { c.disconnect(); throw new Exception("HTTP " + code); }
        return c;
    }

    static byte[] lies(InputStream in) throws Exception { return lies(in, Integer.MAX_VALUE); }

    /** null = mehr als max Bytes. */
    static byte[] lies(InputStream in, int max) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) { o.write(b, 0, n); if (o.size() > max) return null; }
        return o.toByteArray();
    }

    static byte[] bytes(HttpURLConnection c) throws Exception {
        try (InputStream in = c.getInputStream()) { return lies(in); } finally { c.disconnect(); }
    }

    static String text(HttpURLConnection c) throws Exception { return new String(bytes(c), "UTF-8"); }

    static void schreibe(File f, byte[] d) {
        File t = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(d); } catch (Exception e) { t.delete(); return; }
        if (!t.renameTo(f)) t.delete();
    }

    /** Ladeauftrag fuer eine Kachel; laeuft im Kachel-Thread. Esri Dark Gray Canvas (frei, ohne Schluessel): Grundkarte und
     *  Strassennamen sind zwei PNG. Beide werden gespeichert, wie sie kommen (kein Neu-Kodieren), und getrennt gehalten:
     *  Ist die Karte in Gehrichtung gedreht, bleiben die Namen weg (sie stuenden schief oder auf dem Kopf). */
    final class Lade implements Runnable {
        final String k; final int z, x, y;
        boolean notbehelf; // aus der Datei, weil das Netz fehlt: spaeter noch einmal versuchen
        Lade(String k, int z, int x, int y) { this.k = k; this.z = z; this.x = x; this.y = y; }
        @Override public void run() {
            Bitmap[] b = null;
            try { b = hole(); } catch (Exception ignored) { }
            final Bitmap fb = b == null ? null : b[0], fn = b == null ? null : b[1];
            final boolean halb = notbehelf;
            if (!zu) h.post(() -> geladen(k, fb, fn, halb));
            else laedt.remove(k);
        }

        /** {Grundkarte, Namen} oder null. Was ganz in einer Kartendatei liegt, kommt von dort und braucht kein Netz. */
        Bitmap[] hole() {
            if (zu || !sichtbar.contains(k)) return null; // inzwischen weggeschoben oder anderer Zoom: nicht laden
            if (offline.ganz(z, x, y)) return ausDatei();
            Bitmap[] b = null;
            try { b = vonEsri(); } catch (Exception ignored) { }
            if (b == null && !zu && offline.teils(z, x, y)) { b = ausDatei(); notbehelf = true; } // am Rand der Datei ohne Netz: lieber halb als leer
            return b;
        }

        Bitmap[] ausDatei() {
            Bitmap[] b = offline.kachel(z, x, y);
            if (b[0] != null) { if (ausDatei.size() > 200) ausDatei.clear(); ausDatei.add(k); }
            return b;
        }

        Bitmap[] vonEsri() throws Exception {
            Bitmap bm = null, nm = null;
            File g = new File(kacheln, k + "_g.png"), n = new File(kacheln, k + "_n.png");
            if (g.exists() && System.currentTimeMillis() - g.lastModified() < 30L * 86400000L) {
                bm = BitmapFactory.decodeFile(g.getPath());
                if (bm != null && n.exists()) nm = BitmapFactory.decodeFile(n.getPath());
            }
            if (bm == null) {
                byte[] gb = bytes(get(String.format(Locale.ROOT, ESRI, "World_Dark_Gray_Base", z, y, x)));
                bm = BitmapFactory.decodeByteArray(gb, 0, gb.length);
                if (bm != null) try {
                    byte[] nb = bytes(get(String.format(Locale.ROOT, ESRI, "World_Dark_Gray_Reference", z, y, x)));
                    nm = BitmapFactory.decodeByteArray(nb, 0, nb.length);
                    if (nm != null) { schreibe(n, nb); schreibe(g, gb); } // nur vollstaendige Kacheln auf Dauer speichern
                } catch (Exception ignored) { } // ohne Namen ist die Karte trotzdem brauchbar (dann nur im Speicher)
            }
            if (bm == null) return null;
            ausDatei.remove(k);
            return new Bitmap[]{bm, nm};
        }
    }

    /** Im UI-Thread: Ergebnis eintragen. Nur bei Erfolg neu zeichnen; Fehler merken und erst spaeter erneut versuchen. */
    void geladen(String k, Bitmap b, Bitmap n, boolean notbehelf) {
        laedt.remove(k);
        if (b != null) {
            if (!notbehelf) fehler.remove(k);
            cache.put(k, b);
            if (n != null) namen.put(k, n);
            if (sichtbar.contains(k)) karte.invalidate();
        }
        if ((b == null || notbehelf) && sichtbar.contains(k)) { // uebersprungene (unsichtbare) Kacheln zaehlen nicht als Fehler
            long[] f = fehler.get(k);
            long pause = f == null ? 10000 : Math.min(300000, f[1] * 2); // 10 s, 20 s, 40 s ... hoechstens 5 min
            fehler.put(k, new long[]{android.os.SystemClock.uptimeMillis() + pause, pause});
            if (fehler.size() > 200) fehler.clear();
            h.removeCallbacks(spaeter); h.postDelayed(spaeter, pause + 50);   // danach von selbst noch einmal versuchen
        }
    }

    /** Kachel aus Speicher, sonst im Hintergrund aus Datei (hoechstens 30 Tage alt) oder Netz holen. */
    Bitmap kachel(final int z, final int x, final int y) {
        final String k = z + "_" + x + "_" + y;
        Bitmap b = cache.get(k);
        long[] f = fehler.get(k);
        if (b != null && f == null || zu) return b;  // mit Eintrag: nur ein Notbehelf aus der Datei, das Netz kann mehr
        long jetzt = android.os.SystemClock.uptimeMillis();
        if (f != null && jetzt < f[0]) return b; // fehlgeschlagen: Pause abwarten, nicht bei jedem Zeichnen neu
        if (jetzt < kachelnAb) { h.removeCallbacks(spaeter); h.postAtTime(spaeter, kachelnAb); return b; }
        if (!laedt.add(k)) return b;
        try { kachelPool.execute(new Lade(k, z, x, y)); } catch (Exception e) { laedt.remove(k); }
        return b;
    }

    // ---------- Tasten ----------

    // Das Suchfeld schluckt die Mitteltaste: dort sucht sie, wie Enter
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int c = e.getKeyCode();
        if (c == KeyEvent.KEYCODE_9 && (modus == KARTE || modus == WEG) && (!lautWahl || ansageTaste)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) {
                    ansageTaste = !zuviel(e);
                    ansageLang = false;
                } else if (ansageTaste && !ansageLang) {
                    ansageLang = true;
                    ansageLautstaerke();
                }
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                if (ansageTaste && !ansageLang && !e.isCanceled()) ansagenUmschalten();
                ansageTaste = ansageLang = false;
            }
            return true;
        }
        if (lautWahl) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (c == KeyEvent.KEYCODE_BACK) { lautWahl = false; laut.weg(); }
                else if (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_VOLUME_UP) laut.seite(AudioManager.STREAM_MUSIC, 1);
                else if (c == KeyEvent.KEYCODE_DPAD_DOWN || c == KeyEvent.KEYCODE_VOLUME_DOWN) laut.seite(AudioManager.STREAM_MUSIC, -1);
                else if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) ansagen.probe();
                else if (c == KeyEvent.KEYCODE_POUND) { lautWahl = false; laut.weg(); ansageStimme(); }
            }
            return true;
        }
        if (zuviel(e)) return true;
        if (modus == SUCHE && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER) { if (e.getAction() == KeyEvent.ACTION_DOWN) suchen(); return true; }
        if (modus == SUCHE && !einrichtung && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN && eingabe.length() == 0) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) letzteZiele();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        boolean punkt = c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER;
        if (modus == SUCHE) {
            if (c == KeyEvent.KEYCODE_BACK) { startSuche = false; zeige(KARTE); return true; }
            if (punkt) { suchen(); return true; }
            return super.onKeyDown(c, e);
        }
        if (modus == TAFEL) {
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); scroll = liste.selected(); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); scroll = liste.selected(); return true;
                case KeyEvent.KEYCODE_STAR: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: ladeTafel(); return true;
                case KeyEvent.KEYCODE_BACK: zeige(tafelZurueck); return true;
            }
            return super.onKeyDown(c, e);
        }
        if (modus != KARTE) { // Listen
            if (modus == FRAGE) {
                boolean ja = punkt && liste.selected() == 1;
                if (c == KeyEvent.KEYCODE_DPAD_UP) liste.move(-1);
                else if (c == KeyEvent.KEYCODE_DPAD_DOWN) liste.move(1);
                else if (punkt || c == KeyEvent.KEYCODE_BACK) { Runnable r = nachJa; nachJa = null; zeige(vorFrage); if (ja && r != null) r.run(); }
                else return super.onKeyDown(c, e);
                return true;
            }
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); merkeAuswahl(); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); merkeAuswahl(); return true;
                case KeyEvent.KEYCODE_BACK:
                    if (modus == STIMMEN) { zeige(stimmenZurueck); return true; }
                    // Von der Verbindung auf der Karte fuehrt Zurueck hierher. Ohne das Vergessen der gewaehlten Fahrt ginge es im
                    // Kreis (Karte, Verbindungen, Karte ...) und nie hinaus. Die Liste bleibt, Punkt auf der Karte oeffnet sie wieder.
                    if (modus == FAHRTEN) fahrt = null;
                    if (modus == GEBIETE) { if (ordner != null) { ordner = null; zeige(GEBIETE); } else { letzteZiele(); selTreffer = ziele.size(); fuelle(); } return true; }
                    if (modus == TREFFER && ohneWege != null) {   // von den Wanderwegen zurueck zu den Treffern
                        treffer.clear(); treffer.addAll(ohneWege); ohneWege = null; selTreffer = Math.min(WEGE_ZEILE, treffer.size());
                        zeige(TREFFER); return true;
                    }
                    if (modus == TREFFER && startSuche) { startSuche = false; zeige(KARTE); return true; }
                    if (modus == MENUE && vomWeg && wander != null) { wegMenue(); return true; }   // Stelle am Wanderweg: zurueck zu dessen Menue
                    if (modus == MENUE && gewaehlt != null && gewaehlt.weg != 0) { zeige(KARTE); return true; }
                    zeige(modus == MENUE ? TREFFER : modus == TREFFER ? trefferZurueck : modus == FAHRTEN ? fahrtenZurueck : KARTE); return true;   // eine Ebene zurueck
                case KeyEvent.KEYCODE_POUND: zeige(SUCHE); return true;
            }
            if (punkt) { zeileGewaehlt(); return true; }
            if (modus == TREFFER && letzte && c == KeyEvent.KEYCODE_0) {
                final int s = liste.selected();
                if (s < 0 || s >= ziele.size()) return true;
                frage(R.string.remove_recent_q, () -> {
                    ziele.remove(s); schreibeOrte("ziele", ziele); raeumeWege();
                    treffer.clear(); treffer.addAll(ziele); selTreffer = Math.min(s, ziele.size());
                    fuelle();
                });
                return true;
            }
            if (modus == TREFFER && c == KeyEvent.KEYCODE_0) { // Kuerzel: Treffer gleich als Zuhause speichern
                Punkt.Item it = liste.current();
                if (it != null && it.tag instanceof Ort && ((Ort) it.tag).weg == 0) zuhauseMerken((Ort) it.tag);
                return true;
            }
            if (modus == GEBIETE && c == KeyEvent.KEYCODE_0) { Punkt.Item it = liste.current(); if (it != null) gebietEntfernen(it.tag); return true; }
            if (modus == FAVORITEN && c == KeyEvent.KEYCODE_0) {
                final int s = liste.selected();
                if (s > 0 && s <= favs.size()) frage(R.string.remove_stop_q, () -> {
                    favs.remove(s - 1); schreibeFavs();
                    selFav = Math.max(0, s - 1); fuelle();
                });
                return true;
            }
            if (modus == FAHRTEN) {
                switch (c) {
                    case KeyEvent.KEYCODE_4: if (prevCursor != null) plan(prevCursor, -1); return true;
                    case KeyEvent.KEYCODE_6: if (nextCursor != null) plan(nextCursor, -1); return true;
                    case KeyEvent.KEYCODE_5: rueckfahrt(); return true;
                    case KeyEvent.KEYCODE_STAR: plan(null, -1); return true;
                }
            }
            return super.onKeyDown(c, e);
        }
        // Karte
        double d = 80;
        boolean mitFahrt = fahrt != null;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP:   // mit Verbindung: Etappen zurueck bis zur Totale; sonst verschieben
                if (mitFahrt) { etappe(gezeigt <= -2 ? -1 : gezeigt - 1); return true; }
                schiebe(0, -d); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (mitFahrt) { etappe(Math.min(fahrt.legs.size() - 1, gezeigt + 1 < 0 ? 0 : gezeigt + 1)); return true; }
                schiebe(0, d); return true;
            case KeyEvent.KEYCODE_8: schiebe(0, d); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: schiebe(-d, 0); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: schiebe(d, 0); return true;
            case KeyEvent.KEYCODE_4: if (mitFahrt) blaettern(-1); else schiebe(-d, 0); return true;
            case KeyEvent.KEYCODE_6: if (mitFahrt) blaettern(1); else schiebe(d, 0); return true;
            case KeyEvent.KEYCODE_1: z = Math.max(4, z - 1); karte.invalidate(); return true;
            case KeyEvent.KEYCODE_3: z = Math.min(16, z + 1); karte.invalidate(); return true;
            case KeyEvent.KEYCODE_5: if (mitFahrt) rueckfahrt(); else zuMir(); return true;
            case KeyEvent.KEYCODE_STAR: zuMir(); return true;
            case KeyEvent.KEYCODE_POUND: zeige(SUCHE); return true;
            case KeyEvent.KEYCODE_2: zeige(FAVORITEN); return true;
            case KeyEvent.KEYCODE_BACK: // mit Verbindungen: zurueck zur Auswahl statt die App zu schliessen
                if (fahrt != null && !trips.isEmpty()) { zeige(FAHRTEN); return true; }
                break;
            case KeyEvent.KEYCODE_7: // zu Fuss -> Bus und Bahn -> Auto; mit Ziel gleich neu berechnen
                merkeArt(verkehrsart == ZU_FUSS ? MIT_BAHN : verkehrsart == MIT_BAHN ? MIT_AUTO : ZU_FUSS);
                if (ziel != null) { Ort o = ziel; if (verkehrsart == MIT_BAHN) mitBahn(o, 0); else strassenWeg(o, verkehrsart); }
                kurz(getString(verkehrsart == MIT_AUTO ? R.string.mode_now_car : verkehrsart == MIT_BAHN ? R.string.mode_now_transit : R.string.mode_now_walk));
                return true;
            case KeyEvent.KEYCODE_0: // ohne Ziel: nach Hause; mit Ziel: loeschen, nach Rueckfrage
                boolean nurWeg = ziel == null && route.isEmpty() && fahrt == null;   // erst das Ziel, dann der Wanderweg
                if (nurWeg && wander == null) { nachHause(); return true; }
                frage(R.string.delete_route_q, () -> { if (nurWeg) wegWeg(); else zielLoeschen(); karte.invalidate(); });
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (fahrt != null) { selAbschnitt = Math.min(gezeigt >= 0 ? gezeigt : abschnitt, fahrt.legs.size() - 1) + (kaufbar() ? 1 : 0); zeige(ABSCHNITTE); }
                else if (!schritte.isEmpty()) { selWeg = schritt; zeige(WEG); }
                else if (!trips.isEmpty()) zeige(FAHRTEN);
                else if (wander != null && ziel == null) wegMenue();
                else if (ziel != null && ich == null && manuellerStart == null) startSuchen();
                else zeige(SUCHE);
                return true;
        }
        return super.onKeyDown(c, e);
    }

    static final int WEGE_ZEILE = 3; // „Wanderwege“ steht hinter den ersten drei Treffern, damit man nicht durch die ganze Liste muss
    static final Object WANDERWEGE = "wanderwege", KARTEN = "karten", KAUFEN = "kaufen", ANKUNFT = "ankunft";
    static final String BAHN = "de.schlenstedt.mp02.bahn";

    /** „Ticket kaufen“ steht nur da, wenn die Bahn-App installiert ist und die Fahrt einen Abschnitt mit Bus oder Bahn hat. */
    boolean kaufbar() {
        if (fahrt == null) return false;
        boolean zug = false;
        for (Leg g : fahrt.legs) if (!g.fuss()) {
            if (linie(g).toLowerCase(java.util.Locale.ROOT).startsWith("fl")) return false;   // FlixBus und FlixTrain (FLX) verkauft die Bahn nicht
            zug = true;
        }
        return zug && getPackageManager().getLaunchIntentForPackage(BAHN) != null;
    }

    static boolean zug(Leg g) { return g.mode.contains("RAIL") || g.mode.equals("LONG_DISTANCE") || g.mode.equals("SUBURBAN"); }

    /** Uebergibt die Verbindung an Bahn: erster Einstieg, letzter Ausstieg, planmaessige Abfahrt. Faehrt ein Zug, zaehlen nur die
     *  Zuege: Tram und Bus davor und danach plant die Bahn anders, die Verbindung faende sich dort sonst nicht wieder. */
    void kaufen() {
        Leg a = null, z = null;
        for (Leg g : fahrt.legs) if (!g.fuss()) { if (a == null) a = g; z = g; }
        Leg za = null, zz = null;
        for (Leg g : fahrt.legs) if (!g.fuss() && zug(g)) { if (za == null) za = g; zz = g; }
        if (za != null) { a = za; z = zz; }
        if (a == null) return;
        startActivity(new android.content.Intent().setClassName(BAHN, BAHN + ".MainActivity")
            .putExtra("von", a.von.name).putExtra("nach", z.nach.name).putExtra("zeit", a.plan > 0 ? a.plan : a.start).putExtra("an", z.end));
    }

    /** Punkt in einer Liste. */
    void zeileGewaehlt() {
        Punkt.Item it = liste.current();
        switch (modus) {
            case TREFFER: if (it != null && it.tag instanceof Ort) { Ort o = (Ort) it.tag; if (startSuche) startGewaehlt(o); else if (o.weg != 0) zeigeWeg(o); else menue(o); }
                else if (it != null && it.tag == WANDERWEGE) sucheWege();
                else if (it != null && it.tag == KARTEN) { ordner = null; selGebiet = 0; zeige(GEBIETE); }
                break;
            case MENUE: if (it != null && it.tag instanceof Integer) menuePunkt((Integer) it.tag); break;
            case STIMMEN:
                if (it != null && it.tag instanceof Ansagen.Stimme) {
                    Ansagen.Stimme s = (Ansagen.Stimme) it.tag;
                    ansagen.stimmeWaehlen(s);
                    prefs.edit().putString("ansagenStimme", s.id).apply();
                    selStimme = liste.selected();
                    fuelle();
                }
                break;
            case WEG:
                if (it != null && it.tag instanceof Schritt) { Schritt s = (Schritt) it.tag; lat = s.lat; lon = s.lon; z = 16; folgen = false; gehen = false; dreh = 0; zeige(KARTE); }
                break;
            case FAHRTEN:
                if (it != null && it.tag instanceof Trip) { selTrip = liste.selected(); zeigeFahrt((Trip) it.tag); }
                break;
            case ABSCHNITTE:
                if (it != null && it.tag == KAUFEN) { kaufen(); break; }
                if (it != null && fahrt != null && (it.tag instanceof Leg || it.tag == ANKUNFT)) {   // diesen Abschnitt auf der Karte zeigen
                    int i = it.tag == ANKUNFT ? fahrt.legs.size() - 1 : fahrt.legs.indexOf(it.tag);
                    zeige(KARTE);
                    etappe(Math.max(0, i));
                }
                break;
            case GEBIETE: if (it != null) gebietGewaehlt(it.tag); break;
            case FAVORITEN:
                if (liste.selected() == 0) nahe();
                else if (it != null && it.tag instanceof Ort) oeffneTafel((Ort) it.tag, FAVORITEN);
                break;
        }
    }

    void zuMir() {
        folgen = true;
        if (ich != null) { lat = ich.getLatitude(); lon = ich.getLongitude(); }
        else { meldung = getString(R.string.locating); ortung(); }
        karte.invalidate();
    }

    void schiebe(double dx, double dy) {
        folgen = false;
        double w = 256 * Math.pow(2, z);
        double x = lonX(lon, w) + dx, y = latY(lat, w) + dy;
        lon = x / w * 360 - 180;
        lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y / w))));
        karte.invalidate();
    }

    static double lonX(double lon, double w) { return (lon + 180) / 360 * w; }
    static double latY(double lat, double w) {
        double r = Math.toRadians(lat);
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * w;
    }


    // ---------- Zeichnen ----------

    /**
     * Die Karte. Ohne Ziel fuellt sie den Bildschirm. Mit Ziel steht darunter ein Feld auf dem Grund der Listen, gesetzt wie
     * deren Auswahl: eine Zeile gross (40) mit dem Naechsten, eine Zeile grau (24) mit dem Wohin, beide ab der Kante 20;
     * rechts in der grauen Zeile eine Uhrzeit oder der Rest des Wegs. Auf der Karte selbst steht keine Schrift ausser der
     * des Kartenbilds: gepunktet = zu Fuss, durchgezogen = Fahrt, Ring = Ein- und Ausstieg und Ziel, Punkt = ich.
     */
    final class Karte extends View {
        static final int FELD = 86, FELD_KLEIN = 40, KANTE = 20;   // Hoehe des Felds mit zwei Zeilen / mit einer Meldung, linke Kante
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), bild = new Paint(Paint.FILTER_BITMAP_FLAG);
        int farbeFuer = 1; // Grundfarbe, fuer die der Kachelfilter gebaut ist
        final Matrix dm = new Matrix();
        final float[] ecken = new float[8];
        final Rect aus = new Rect();
        final RectF nach = new RectF();
        // Inhalt des Felds, in feld() bestimmt
        String gross, klein, rechts; int pfeil; boolean arbeitet;

        /** Esri Dark Gray auf Punkts Farben: Land (Grau 71) wird zur Grundfarbe, Flaechen dunkelgrau,
         *  Strassen grau, Namen weiss. Linear in der Helligkeit, damit nichts kippt. */
        ColorMatrix farben(int bg) {
            float f = 4.2f; // Spreizung: 71 -> 0, 100 -> ~120, 132 -> 255
            float[] m = new float[20];
            int[] g = {(bg >> 16) & 0xff, (bg >> 8) & 0xff, bg & 0xff};
            for (int i = 0; i < 3; i++) {
                float s = f * (1 - g[i] / 255f) / 3f;
                m[i * 5] = s; m[i * 5 + 1] = s; m[i * 5 + 2] = s; m[i * 5 + 4] = g[i] - s * 3 * 72;
            }
            m[18] = 1;
            return new ColorMatrix(m);
        }
        final Path linie = new Path();
        final float k;
        final DashPathEffect punkte, punkteNah;

        Karte(Context c) {
            super(c);
            k = Punkt.scale(c);
            setFocusable(true);
            setDefaultFocusHighlightEnabled(false);
            p.setTypeface(Punkt.FONT);
            punkte = new DashPathEffect(new float[]{0.1f, 8 * k}, 0); // mit runden Enden: Punkte
            punkteNah = new DashPathEffect(new float[]{0.1f, 8 * k / NAH}, 0);
        }

        static final float NAH = 1.6f;   // zu Fuss unterwegs: so viel naeher als die groesste Kachelstufe (16)

        float px(double lo, double w, double ox) { return (float) (lonX(lo, w) - ox); }
        float py(double la, double w, double oy) { return (float) (latY(la, w) - oy); }

        /** Was im Feld steht: eine Meldung allein, sonst das Naechste der Verbindung oder des Fusswegs. */
        void feld() {
            gross = klein = rechts = null; pfeil = 0;
            arbeitet = meldung.endsWith("…");
            String kurzeMeldung = !arbeitet && !meldung.isEmpty() && meldung.equals(kurzText) ? meldung : null;   // steht 3 s, dann wieder die Fuehrung
            if (kurzeMeldung != null) { klein = kurzeMeldung; return; }
            if (fahrt != null && !fahrt.legs.isEmpty()) { fahrtFeld(); return; }
            if (!schritte.isEmpty() && schritt < schritte.size()) {
                Schritt s = schritte.get(schritt);
                double rest = fuehrung.abSchritt();
                if (manuellerStart != null) {
                    double d = fuehrung.vomStartBisSchritt();
                    gross = meter(d); rest += d;
                } else if (ich != null) {
                    double d = fuehrung.bisSchritt();   // auf dem Weg gemessen; daneben zaehlt die Luftlinie
                    if (d < 0) d = abstand(ich.getLatitude(), ich.getLongitude(), s.lat, s.lon);
                    gross = meter(d); rest += d;
                } else gross = wort(s.art);
                pfeil = s.art;
                klein = s.ende ? (ziel != null ? ziel.name : getString(R.string.destination_title)) : s.name.isEmpty() ? wort(s.art) : s.name;
                if (!s.ende) rechts = meter(rest);
                return;
            }
            if (!arbeitet && !meldung.isEmpty()) klein = meldung;
            else if (ziel != null) klein = ziel.name;
            else if (wander != null) {
                klein = wander.name;
                double d = wander.daneben();
                gross = wander.aufWeg() ? getString(R.string.trail_left, meter(wander.rest()))
                    : d < 5000 ? getString(R.string.trail_away, meter(d)) : meter(wander.laenge);   // weit weg (oder ohne Standort): wie lang er ist
            }
        }

        /** Verbindung: in der Uebersicht Zeiten und Linien, sonst der gezeigte Abschnitt; ist es der laufende, mit Entfernung und Halten. */
        void fahrtFeld() {
            if (gezeigt < 0) {
                gross = hm(fahrt.start) + " – " + hm(fahrt.end);
                klein = tripSub(fahrt);
                return;
            }
            int i = Math.min(gezeigt, fahrt.legs.size() - 1);
            Leg g = fahrt.legs.get(i), n = i + 1 < fahrt.legs.size() ? fahrt.legs.get(i + 1) : null;
            boolean jetzt = i == abschnitt;
            if (g.fuss()) {
                boolean nah = manuellerStart == null && jetzt && ich != null && System.currentTimeMillis() - letzteOrtung < 120000 && !Double.isNaN(g.nach.lat);
                gross = nah ? meter(abstand(ich.getLatitude(), ich.getLongitude(), g.nach.lat, g.nach.lon)) : dauer(Math.max(1, g.mins));
                klein = ort(g.nach);
                rechts = n != null && !n.fuss() ? hm(n.start) : hm(g.end);
                return;
            }
            int rest = g.halte.size() - 1 - Math.max(0, halt);
            if (!jetzt || halt <= 0) {   // vor dem Einstieg: wann, womit, wohin
                long late = g.plan > 0 ? Math.round((g.start - g.plan) / 60000.0) : 0;
                gross = hm(g.start) + " " + linie(g);
                klein = g.cancelled ? getString(R.string.cancelled) : (late >= 1 ? "+" + late + " · " : "") + g.dir;
                rechts = g.track == null || g.track.isEmpty() ? null : getString(R.string.track, g.track);
            } else if (rest <= 0) {
                gross = n == null ? getString(R.string.arrived) : getString(R.string.get_off);
                klein = g.nach.name;
            } else if (rest == 1) {
                gross = getString(R.string.get_off);
                klein = g.nach.name; rechts = hm(g.end);
            } else {
                gross = getString(R.string.stops_n, rest);
                klein = getString(R.string.until, g.nach.name); rechts = hm(g.end);
            }
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            int W = getWidth(), H = getHeight();
            if (fahrt == null && schritte.isEmpty()) { dreh = 0; gehen = false; }
            feld();
            int fh = gross != null ? (int) (FELD * k) : klein != null && !klein.isEmpty() ? (int) (FELD_KLEIN * k) : 0;
            // Auch ohne Text behaelt die Karte mit Ziel ihre Flaeche: sie springt nicht, wenn eine Meldung kommt und geht
            if (fh == 0 && (fahrt != null || !schritte.isEmpty())) fh = (int) (FELD * k);
            int Hm = H - fh;   // Hoehe der Kartenflaeche
            float lupe = gehen ? NAH : 1;
            double n = Math.pow(2, z), w = 256 * n;
            // Der Kartenmittelpunkt (lat, lon) steht in der Mitte der Flaeche; zu Fuss unterwegs im unteren Drittel, vorn ist mehr zu sehen
            float cx = W / 2f, cy = gehen ? Hm * 0.66f : Hm / 2f;
            double ox = lonX(lon, w) - cx, oy = latY(lat, w) - cy;
            if (farbeFuer != Punkt.BG) { farbeFuer = Punkt.BG; bild.setColorFilter(new ColorMatrixColorFilter(farben(Punkt.BG))); }
            c.save();
            c.clipRect(0, 0, W, Hm);
            dm.reset();
            if (gehen) { dm.postRotate(-dreh, cx, cy); dm.postScale(lupe, lupe, cx, cy); }
            c.concat(dm);
            // Welche Kacheln sichtbar sind: die Ecken der Flaeche zurueck in die ungedrehte Karte gerechnet
            ecken[0] = 0; ecken[1] = 0; ecken[2] = W; ecken[3] = 0; ecken[4] = W; ecken[5] = Hm; ecken[6] = 0; ecken[7] = Hm;
            Matrix inv = new Matrix();
            if (dm.invert(inv)) inv.mapPoints(ecken);
            float l = ecken[0], r = ecken[0], o = ecken[1], u = ecken[1];
            for (int i = 2; i < 8; i += 2) { l = Math.min(l, ecken[i]); r = Math.max(r, ecken[i]); o = Math.min(o, ecken[i + 1]); u = Math.max(u, ecken[i + 1]); }
            int x0 = (int) Math.floor((ox + l) / 256), x1 = (int) Math.floor((ox + r) / 256);
            int y0 = (int) Math.floor((oy + o) / 256), y1 = (int) Math.floor((oy + u) / 256);
            Set<String> jetzt = new HashSet<>();
            for (int tx = x0; tx <= x1; tx++)
                for (int ty = y0; ty <= y1; ty++)
                    if (ty >= 0 && ty < n) jetzt.add(z + "_" + (int) (((tx % n) + n) % n) + "_" + ty);
            sichtbar = jetzt; // der Lade-Thread ueberspringt alles, was nicht mehr hierin steht
            for (int tx = x0; tx <= x1; tx++)
                for (int ty = y0; ty <= y1; ty++) {
                    if (ty < 0 || ty >= n) continue;
                    int wx = (int) (((tx % n) + n) % n);
                    float kx = (float) (tx * 256 - ox), ky = (float) (ty * 256 - oy);
                    Bitmap b = kachel(z, wx, ty);
                    if (b != null) {
                        c.drawBitmap(b, kx, ky, bild);
                        Bitmap nb = gehen ? null : namen.get(z + "_" + wx + "_" + ty);   // gedreht stuenden die Namen schief
                        if (nb != null) c.drawBitmap(nb, kx, ky, bild);
                        continue;
                    }
                    // noch nicht da: solange den Ausschnitt einer groeberen Kachel zeigen, die schon im Speicher liegt (nie eine schwarze Flaeche)
                    for (int d = 1; d <= 4 && z - d >= 0; d++) {
                        Bitmap g = cache.get((z - d) + "_" + (wx >> d) + "_" + (ty >> d));
                        if (g == null) continue;
                        int teil = 256 >> d, sx = (wx & ((1 << d) - 1)) * teil, sy = (ty & ((1 << d) - 1)) * teil;
                        aus.set(sx, sy, sx + teil, sy + teil); nach.set(kx, ky, kx + 256, ky + 256);
                        c.drawBitmap(g, aus, nach, bild);
                        break;
                    }
                }
            float kk = k / lupe;   // Striche und Punkte bleiben so stark wie sonst, auch wenn die Karte naeher ist
            p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(Punkt.FG);
            if (wander != null) wanderweg(c, w, ox, oy, kk, l, o, r, u);
            if (route.size() > 1) {   // Fussweg gepunktet, Autoweg durchgezogen
                linie.reset();
                for (int i = 0; i < route.size(); i++) {
                    float x = px(route.get(i)[1], w, ox), y = py(route.get(i)[0], w, oy);
                    if (i == 0) linie.moveTo(x, y); else linie.lineTo(x, y);
                }
                p.setStrokeWidth(4 * kk); p.setPathEffect(zielArt == MIT_AUTO ? null : gehen ? punkteNah : punkte);
                c.drawPath(linie, p);
                p.setPathEffect(null);
            }
            if (fahrt != null) fahrt(c, w, ox, oy, kk);
            if (ziel != null) {
                float x = px(ziel.lon, w, ox), y = py(ziel.lat, w, oy);
                p.setStyle(Paint.Style.FILL); p.setColor(Punkt.BG); p.setPathEffect(null);
                c.drawCircle(x, y, 9 * kk, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * kk); p.setColor(Punkt.FG);
                c.drawCircle(x, y, 9 * kk, p);
            }
            p.setStyle(Paint.Style.FILL);
            if (ich != null) {
                float x = px(ich.getLongitude(), w, ox), y = py(ich.getLatitude(), w, oy);
                double mProPx = 156543.03 * Math.cos(Math.toRadians(ich.getLatitude())) / n;
                float rr = (float) Math.min(W, ich.getAccuracy() / mProPx);
                if (!gehen) { p.setColor(Punkt.FAINT); c.drawCircle(x, y, rr, p); }
                p.setColor(Punkt.BG); c.drawCircle(x, y, 9 * kk, p);
                p.setColor(Punkt.FG); c.drawCircle(x, y, 6 * kk, p);
            }
            c.restore();
            p.setPathEffect(null);
            if (fh > 0) {
                // Feld: der Grund der Listen, oben eine Haarlinie wie zwischen Befehlen und Inhalt
                p.setStyle(Paint.Style.FILL); p.setColor(Punkt.BG); c.drawRect(0, Hm, W, H, p);
                p.setColor(0xff989898); c.drawRect(0, Hm, W, Hm + Math.max(1, k), p);
                float x = KANTE * k, b = W - 2 * KANTE * k;
                if (gross != null) {
                    float g1 = H - 46 * k, g2 = H - 14 * k;
                    p.setColor(Punkt.FG); p.setTextSize(Punkt.FOCUS_T * k);
                    float gx = x;
                    if (pfeil != 0) { Zeichen.richtung(c, p, x, g1, 28 * k, k, pfeil); gx += 40 * k; }
                    c.drawText(Punkt.fit(p, gross, W - gx - KANTE * k - (arbeitet ? 16 * k : 0)), gx, g1, p);
                    p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
                    float rw = rechts == null ? 0 : p.measureText(rechts) + 12 * k;
                    if (rechts != null) c.drawText(rechts, W - KANTE * k - p.measureText(rechts), g2, p);
                    if (klein != null) c.drawText(Punkt.fit(p, klein, b - rw), x, g2, p);
                    if (arbeitet) { Punkt.puls(c, p, W - KANTE * k - 5 * k, g1 - 14 * k, k); postInvalidateDelayed(50); }
                } else if (klein != null && !klein.isEmpty()) {
                    p.setColor(Punkt.FG); p.setTextSize(Punkt.ROW_T * k);
                    c.drawText(Punkt.fit(p, klein, b - (arbeitet ? 16 * k : 0)), x, H - 13 * k, p);
                    if (arbeitet) { Punkt.puls(c, p, W - KANTE * k - 5 * k, H - 21 * k, k); postInvalidateDelayed(50); }
                } else if (arbeitet) { Punkt.puls(c, p, W / 2f, Hm + fh / 2f, k); postInvalidateDelayed(50); }
            } else if (arbeitet) { Punkt.puls(c, p, W / 2f, H - 14 * k, k); postInvalidateDelayed(50); } // arbeitet: nur der Punkt
            else {
                p.setTextSize(10 * k); p.setColor(Punkt.DIM);
                boolean datei = false, netz = false;
                for (String s : sichtbar) if (ausDatei.contains(s)) datei = true; else netz = true;
                String q = datei && !netz ? "OpenAndroMaps, © OpenStreetMap" : datei ? "Esri, HERE, Garmin, OpenAndroMaps, © OpenStreetMap" : "Esri, HERE, Garmin, © OpenStreetMap";
                c.drawText(q, W - p.measureText(q) - 4, H - 4, p);
            }
        }

        /** Wanderweg: durchgezogen und schmaler als eine Fahrt. Nur was im Bild liegt, und kein Punkt unter zwei Pixeln Abstand:
         *  Fernwege haben Tausende Punkte. */
        void wanderweg(Canvas c, double w, double ox, double oy, float kk, float l, float o, float r, float u) {
            linie.reset();
            for (List<double[]> s : wander.stuecke) {
                float ax = 0, ay = 0; boolean offen = false;
                for (int i = 0; i < s.size(); i++) {
                    float x = px(s.get(i)[1], w, ox), y = py(s.get(i)[0], w, oy);
                    if (i > 0) {
                        if (i < s.size() - 1 && Math.abs(x - ax) + Math.abs(y - ay) < 2) continue;
                        boolean sichtbar = Math.max(x, ax) >= l && Math.min(x, ax) <= r && Math.max(y, ay) >= o && Math.min(y, ay) <= u;
                        if (sichtbar) { if (!offen) linie.moveTo(ax, ay); linie.lineTo(x, y); }
                        offen = sichtbar;
                    }
                    ax = x; ay = y;
                }
            }
            p.setStrokeWidth(3 * kk); p.setPathEffect(null);
            c.drawPath(linie, p);
        }

        /** Verbindung: Fusswege gepunktet, Fahrten durchgezogen, Ein- und Ausstieg als Ring. Ist ein Abschnitt herangeholt,
         *  treten die anderen zurueck und er zeigt seine Zwischenhalte als Punkte. */
        void fahrt(Canvas c, double w, double ox, double oy, float kk) {
            for (int durch = 0; durch < 2; durch++)   // erst die zurueckgenommenen Abschnitte, darueber der gezeigte
                for (int i = 0; i < fahrt.legs.size(); i++) {
                    Leg g = fahrt.legs.get(i);
                    boolean vorn = gezeigt < 0 || i == gezeigt;
                    if (g.form.size() < 2 || vorn != (durch == 1)) continue;
                    linie.reset();
                    for (int j = 0; j < g.form.size(); j++) {
                        float x = px(g.form.get(j)[1], w, ox), y = py(g.form.get(j)[0], w, oy);
                        if (j == 0) linie.moveTo(x, y); else linie.lineTo(x, y);
                    }
                    p.setStyle(Paint.Style.STROKE); p.setColor(vorn ? Punkt.FG : 0xff6e6e6e); p.setStrokeWidth(4 * kk);
                    p.setPathEffect(g.fuss() ? (gehen ? punkteNah : punkte) : null);
                    c.drawPath(linie, p);
                }
            p.setPathEffect(null);
            for (int i = 0; i < fahrt.legs.size(); i++) {
                Leg g = fahrt.legs.get(i);
                if (g.fuss()) continue;
                boolean vorn = gezeigt < 0 || i == gezeigt;
                // Liegen die Zwischenhalte im Bild dichter als 6 Punkt (lange Buslinie in der Uebersicht), bleiben sie weg, bis die
                // Karte naeher ist.
                boolean dicht = false;
                if (gezeigt == i && g.halte.size() > 2) {
                    double lang = 0;
                    for (int j = 1; j < g.halte.size(); j++) {
                        Halt a = g.halte.get(j - 1), b = g.halte.get(j);
                        lang += Math.hypot(px(b.lon, w, ox) - px(a.lon, w, ox), py(b.lat, w, oy) - py(a.lat, w, oy));
                    }
                    dicht = lang / (g.halte.size() - 1) < 6 * kk;
                }
                for (int j = 0; j < g.halte.size(); j++) {
                    Halt s = g.halte.get(j);
                    float x = px(s.lon, w, ox), y = py(s.lat, w, oy);
                    boolean ende = j == 0 || j == g.halte.size() - 1;
                    if (!ende) {   // Zwischenhalt: nur am herangeholten Abschnitt
                        if (gezeigt != i || dicht) continue;
                        // ein dunkler Punkt in der Linie, auf sie gerueckt: die Linie bleibt durchgezogen (ein Rand um jeden Halt
                        // zerschnitte sie, und die Fahrt saehe aus wie ein gepunkteter Fussweg)
                        float bx = x, by = y; double nah = Double.MAX_VALUE;
                        for (int n = 1; n < g.form.size(); n++) {
                            float x1 = px(g.form.get(n - 1)[1], w, ox), y1 = py(g.form.get(n - 1)[0], w, oy);
                            float x2 = px(g.form.get(n)[1], w, ox), y2 = py(g.form.get(n)[0], w, oy);
                            float dx = x2 - x1, dy = y2 - y1, l2 = dx * dx + dy * dy;
                            float t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - x1) * dx + (y - y1) * dy) / l2));
                            float qx = x1 + t * dx, qy = y1 + t * dy;
                            double d = Math.hypot(x - qx, y - qy);
                            if (d < nah) { nah = d; bx = qx; by = qy; }
                        }
                        p.setStyle(Paint.Style.FILL); p.setColor(Punkt.BG); c.drawCircle(bx, by, 1.4f * kk, p);
                        continue;
                    }
                    p.setStyle(Paint.Style.FILL); p.setColor(Punkt.BG); c.drawCircle(x, y, 6 * kk, p);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f * kk); p.setColor(vorn ? Punkt.FG : 0xff6e6e6e);
                    c.drawCircle(x, y, 6 * kk, p);
                }
            }
        }
    }
}
