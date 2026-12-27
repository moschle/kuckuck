package de.schlenstedt.mp02.karte;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Surface;

import androidx.car.app.AppManager;
import androidx.car.app.CarAppService;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.car.app.SurfaceCallback;
import androidx.car.app.SurfaceContainer;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.Template;
import androidx.car.app.navigation.NavigationManager;
import androidx.car.app.navigation.NavigationManagerCallback;
import androidx.car.app.navigation.model.NavigationTemplate;
import androidx.car.app.validation.HostValidator;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;

import org.json.JSONArray;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.schlenstedt.mp02.karte.MainActivity.Ort;
import de.schlenstedt.mp02.ui.Ortung;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Zeichen;
import de.schlenstedt.mp02.ui.Zuhause;

/**
 * Karten auf dem Autobildschirm (Android Auto, am MP02 ueber die freie Gegenstelle AARE). Alles ist selbst gezeichnet, in
 * Punkts Farben: die dunkle Karte in Fahrtrichtung, nach vorn gekippt bis zum Horizont, ueber die ganze Breite. Solange
 * nichts zu tun ist, steht nur eine Zeile im Himmel. Vor dem Abbiegen und kurz nach einer Aenderung kommt das grosse Feld,
 * dann verschwindet es wieder; Antippen der Karte holt es fuer ein paar Sekunden. Ohne Ziel steht links die Liste: Zuhause
 * und die letzten Ziele, ein Antippen faehrt los.
 * Adressen sucht man am Telefon; Tankstellen, Essen, Kaffee und Parken findet Naehe in der geladenen Karte, auch als Halt unterwegs. Woher der Weg kommt, steht in AutoWeg; Verkehr kennt er nicht.
 */
public final class Auto extends CarAppService {
    /** Im Auto immer echtes Schwarz: Punkts Gruen vom Telefon beisst sich dort mit Leiste und Karte. */
    private static final int SCHWARZ = 0xff000000;
    @Override public HostValidator createHostValidator() {
        return new HostValidator.Builder(this)
            .addAllowedHost("net.prototux.aare", "63ef0de1db2c09bb7fb25ce7ea4adc3538af423b885278b59df2889c7f18286f")
            .addAllowedHost("com.google.android.projection.gearhead", "fdb00c43dbde8b51cb312aa81d3b5fa17713adb94b28f598d77f8eb89daceedf")
            .build();
    }

    @Override public Session onCreateSession() {
        return new Session() {
            @Override public Screen onCreateScreen(Intent i) { return new Schirm(getCarContext()); }
        };
    }

    static final class Schirm extends Screen implements SurfaceCallback, LocationListener {
        private static final int BREIT = 300, ZEILE = 64; // Breite des Felds und Hoehe einer Zeile bei 480 Hoehe
        private final Handler h = new Handler(Looper.getMainLooper());
        private final ExecutorService kachelThread = Executors.newSingleThreadExecutor(), netz = Executors.newSingleThreadExecutor(), sucher = Executors.newSingleThreadExecutor(), melder = Executors.newSingleThreadExecutor();
        private final LruCache<String, Bitmap> cache = new LruCache<>(80);
        private final Set<String> laedt = new HashSet<>();
        private volatile Set<String> sichtbar = new HashSet<>();
        private final Offline offline;
        private final File kacheln;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), bild = new Paint(Paint.FILTER_BITMAP_FLAG);

        private Surface flaeche; private int W, H; private final Rect frei = new Rect();
        private final List<Ort> ziele = new ArrayList<>();
        private Ort ziel, halt, wegHalt; private boolean liste = true, rechnet, zu; private String meldung;
        private Location ich; private float dreh; private int lauf, stufe = 16; private boolean da, chip = true; private volatile boolean esri;
        private int grossFuer = -1; private long grossBis; private Object gezeigt; // grosses Feld: fuer welchen Schritt, bis wann; zuletzt gezeigter Schritt
        private long letzterWeg;
        private List<double[]> weg = new ArrayList<>(); private List<AutoWeg.Biegung> schritte = new ArrayList<>();
        private Fuehrung fuehrung; private double laenge, dauer, dauerHalt;
        private java.util.Set<String> autobahnen = new java.util.LinkedHashSet<>(); private List<Verkehr> verkehr = new ArrayList<>(); private long verkehrUm;

        Schirm(CarContext c) {
            super(c);
            Punkt.schrift(c);
            p.setTypeface(Punkt.FONT);
            bild.setColorFilter(new ColorMatrixColorFilter(MainActivity.farben(SCHWARZ)));
            kacheln = new File(c.getCacheDir(), "esri");
            kacheln.mkdirs();
            offline = new Offline((android.app.Application) c.getApplicationContext(), () -> h.post(() -> { cache.evictAll(); wege.evictAll(); }));
            leseZiele();
            c.getCarService(AppManager.class).setSurfaceCallback(this);
            c.getCarService(NavigationManager.class).setNavigationManagerCallback(new NavigationManagerCallback() {
                @Override public void onStopNavigation() { ende(); }
            });
            getLifecycle().addObserver((LifecycleEventObserver) (o, e) -> {
                if (e == Lifecycle.Event.ON_START) { leseZiele(); orten(); if (neu) { neu = false; weiter(); } male(); }
                else if (e == Lifecycle.Event.ON_STOP) { if (ziel == null) ortenAus(); }
                else if (e == Lifecycle.Event.ON_DESTROY) {
                    merke(); zu = true; h.removeCallbacksAndMessages(null); ortenAus(); netz.shutdownNow(); sucher.shutdownNow(); melder.shutdownNow();
                    kachelThread.execute(offline::zu); kachelThread.shutdown(); zeichner.shutdown();
                }
            });
        }

        /** Nur die Taste oben gehoert der Gegenstelle, alles andere zeichnet male(). */
        @Override public Template onGetTemplate() {
            Action a = new Action.Builder().setTitle(getCarContext().getString(liste ? R.string.auto_map : R.string.auto_destinations))
                .setOnClickListener(() -> { liste = !liste; oeffne(ZIELE); leseZiele(); invalidate(); male(); }).build();
            return new NavigationTemplate.Builder().setActionStrip(new ActionStrip.Builder().addAction(a).build()).build();
        }

        private void leseZiele() {
            ziele.clear(); ab = 0;
            Zuhause z = Zuhause.lesen(getCarContext());
            if (z != null && !(ziel != null && ziel.lat == z.lat && ziel.lon == z.lon)) ziele.add(new Ort(getCarContext().getString(R.string.common_home), z.lat, z.lon, null));
            try {
                JSONArray a = new JSONArray(getCarContext().getSharedPreferences("karte", Context.MODE_PRIVATE).getString("ziele", "[]"));
                for (int i = 0; i < a.length(); i++) {
                    Ort o = MainActivity.ort(a.getJSONArray(i));
                    if (ziel != null && o.name.equals(ziel.name) && o.lat == ziel.lat && o.lon == ziel.lon) continue; // dahin geht es schon
                    if (o.weg == 0 && !Double.isNaN(o.lat) && !Double.isNaN(o.lon)) ziele.add(o);
                }
            } catch (Exception ignored) { }
        }

        // ---------- Standort und Weg ----------

        private boolean neu = true, verboten; private long gemerkt; private double[] kursWo; // Richtung, lat, lon der letzten Bewegung

        /** Die Fahrt merken: nach Kabel ab und an oder einem Neustart geht sie weiter. */
        private void merke() {
            if (zu) return;
            gemerkt = android.os.SystemClock.elapsedRealtime();
            android.content.SharedPreferences.Editor e = getCarContext().getSharedPreferences("fahrt", Context.MODE_PRIVATE).edit().clear();
            if (ziel != null && !da) try {
                JSONArray a = new JSONArray().put(ziel.name).put(ziel.lat).put(ziel.lon);
                if (halt != null) a.put(halt.name).put(halt.lat).put(halt.lon);
                e.putString("ziel", a.toString()).putLong("um", System.currentTimeMillis());
                if (kursWo != null) e.putString("kurs", new JSONArray(kursWo).toString());
            } catch (org.json.JSONException x) { }
            e.apply();
        }

        /** Eine Fahrt, die vor weniger als einer halben Stunde abriss, geht weiter, ausser man ist schon fast da. */
        private void weiter() {
            android.content.SharedPreferences s = getCarContext().getSharedPreferences("fahrt", Context.MODE_PRIVATE);
            long her = System.currentTimeMillis() - s.getLong("um", 0);
            if (ziel != null || her < 0 || her > 1800000) return;
            try {
                JSONArray a = new JSONArray(s.getString("ziel", ""));
                Ort z = new Ort(a.getString(0), a.getDouble(1), a.getDouble(2), null), x = a.length() < 6 ? null : new Ort(a.getString(3), a.getDouble(4), a.getDouble(5), null);
                if (ich != null && MainActivity.abstand(ich.getLatitude(), ich.getLongitude(), z.lat, z.lon) < 500) return;
                String k = s.getString("kurs", null);
                if (k != null) { JSONArray q = new JSONArray(k); kursWo = new double[]{q.getDouble(0), q.getDouble(1), q.getDouble(2)}; }
                los(z, x);
            } catch (org.json.JSONException e) { }
        }

        private void orten() {
            verboten = false;
            LocationManager m = getCarContext().getSystemService(LocationManager.class);
            try {
                if (ich == null) ich = m.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                m.removeUpdates(this);
                m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            } catch (SecurityException e) { verboten = true; h.postDelayed(() -> { if (!zu && verboten) { orten(); male(); } }, 10000); } // am Telefon erlaubt: dann gleich weiter
            catch (Exception e) { android.util.Log.w("Karten", "Standort: " + e); }
            if (ich == null) ich = Ortung.letzte(24 * 3600000L);
        }

        private void ortenAus() {
            try { getCarContext().getSystemService(LocationManager.class).removeUpdates(this); } catch (Exception ignored) { }
        }

        @Override public void onLocationChanged(Location l) {
            if (zu) return;
            Location vor = ich;
            ich = l;
            Ortung.merken(l);
            if (ziel != null && android.os.SystemClock.elapsedRealtime() - gemerkt > 60000) merke();
            if (l.hasBearing() && l.getSpeed() > 1.5f) dreh = l.getBearing();
            else if (!l.hasBearing() && vor != null && vor.distanceTo(l) > 5) dreh = vor.bearingTo(l);
            // schneller = weiter voraus sehen; mit Abstand zwischen den Grenzen, damit die Karte nicht hin und her springt
            float v = l.getSpeed();
            if (ziel == null || v < 14) stufe = 16; else if (v > 19) stufe = 15;
            if (l.hasBearing() && l.getSpeed() > 4) kursWo = new double[]{l.getBearing(), l.getLatitude(), l.getLongitude()};
            if (fuehrung != null) {
                if (android.os.SystemClock.elapsedRealtime() - verkehrUm > 300000) verkehr();
                fuehrung.standort(l.getLatitude(), l.getLongitude(), l.getAccuracy());
                double d = fuehrung.richtung(25); // auf dem Weg gilt dessen Richtung: ruhiger als die des Standorts
                if (!Double.isNaN(d)) { dreh = (float) d; if (l.getSpeed() > 4) kursWo = new double[]{(d + 360) % 360, l.getLatitude(), l.getLongitude()}; }
                if (fuehrung.schritt == schritte.size() - 1 && fuehrung.bisSchritt() >= 0 && fuehrung.bisSchritt() < 40 && !da) angekommen();
                int hs = haltSchritt();
                if (halt != null && halt == wegHalt && (hs < fuehrung.schritt || hs == fuehrung.schritt && fuehrung.bisSchritt() >= 0 && fuehrung.bisSchritt() < 40
                    || MainActivity.abstand(l.getLatitude(), l.getLongitude(), halt.lat, halt.lon) < 60)) { halt = wegHalt = null; merke(); } // da gewesen: ab jetzt gilt nur noch das Ziel
                if (!da && fuehrung.abgekommen() && !rechnet && System.currentTimeMillis() - letzterWeg > 15000) rechne();
            } else if (ziel != null && !rechnet && System.currentTimeMillis() - letzterWeg > 15000) rechne();
            male();
        }
        @Override public void onStatusChanged(String s, int i, Bundle b) { }
        @Override public void onProviderEnabled(String s) { if (!zu) male(); }
        @Override public void onProviderDisabled(String s) { if (!zu) male(); }

        private void los(Ort o) { los(o, null); }

        private void los(Ort o, Ort ueber) {
            ziel = o; halt = ueber; wegHalt = null; ohneNetz = false; verkehr = new ArrayList<>(); hinweis = null; liste = false; fuehrung = null; weg = new ArrayList<>(); schritte = new ArrayList<>();
            rechnet = false; da = kurz = false; lauf++;
            getCarContext().getCarService(NavigationManager.class).navigationStarted();
            merke(); rechne(); invalidate(); male();
        }

        /** Angekommen steht noch 20 Sekunden da, dann ist die Fahrt vorbei. */
        private void angekommen() {
            da = true; merke();
            final int nr = lauf;
            h.postDelayed(() -> { if (da && nr == lauf) ende(); }, 20000);
        }

        private void ende() {
            if (ziel == null) return;
            ziel = halt = wegHalt = null; hinweis = null; oeffne(ZIELE); fuehrung = null; weg = new ArrayList<>(); schritte = new ArrayList<>(); liste = true; meldung = null; rechnet = false; lauf++; ab = 0; merke(); leseZiele();
            getCarContext().getCarService(NavigationManager.class).navigationEnded();
            invalidate(); male();
        }

        /** Halt einlegen (o) oder streichen (null). Bis der neue Weg da ist, gilt der alte weiter. */
        private void haltAn(Ort o) {
            halt = o; liste = false; lauf++; rechnet = false;
            merke(); rechne(); invalidate(); male();
        }

        /** Nummer des Schritts, an dem der Halt liegt; -1 = keiner. */
        private int haltSchritt() { for (int i = 0; i < schritte.size(); i++) if (schritte.get(i).halt) return i; return -1; }

        private String hinweis; private long hinweisBis;
        private void sage(String s) { hinweis = s; hinweisBis = android.os.SystemClock.elapsedRealtime() + 7000; h.postDelayed(this::male, 7050); }

        /** Meldungen fuer die Autobahnen des Wegs holen, waehrend der Fahrt alle fuenf Minuten. */
        private void verkehr() {
            verkehrUm = android.os.SystemClock.elapsedRealtime();
            if (fuehrung == null || autobahnen.isEmpty()) return;
            final Fuehrung f = fuehrung; final java.util.Set<String> a = autobahnen;
            melder.execute(() -> {
                final List<Verkehr> v = Verkehr.hole(a, f);
                if (android.util.Log.isLoggable("KartenBild", android.util.Log.DEBUG)) android.util.Log.d("KartenBild", "Verkehr " + a + ": " + (v == null ? "nicht erreichbar" : v.size() + " auf dem Weg"));
                h.post(() -> { if (!zu && f == fuehrung) { verkehr = v == null ? new ArrayList<>() : v; male(); } }); // lieber keine als alte Meldungen
            });
        }

        /** Verlorene Sekunden bis zur Strecke „bis“ auf dem Weg. */
        private double verlust(double bis) {
            double s = 0;
            for (Verkehr v : verkehr) if (v.bis > fuehrung.gefahren() && v.von < bis) s += v.minuten * 60;
            return s;
        }

        private double restZeit() {
            double rest = Math.max(0, fuehrung.bisSchritt()) + fuehrung.abSchritt();
            return laenge > 0 ? dauer * Math.min(1, rest / laenge) : 0;
        }

        /** Fahrtrichtung in Grad; wer nur kurz steht, hat noch die von eben. -1 = unbekannt. */
        private float kurs() {
            if (ich.hasBearing() && ich.getSpeed() > 4) return ich.getBearing();
            return kursWo != null && MainActivity.abstand(ich.getLatitude(), ich.getLongitude(), kursWo[1], kursWo[2]) < 60 ? (float) kursWo[0] : -1;
        }

        private void rechne() {
            if (ziel == null) return;
            if (ich == null) { meldung = null; return; } // was fehlt, steht in der Karte
            rechnet = true; letzterWeg = System.currentTimeMillis();
            if (!ohneNetz) meldung = getCarContext().getString(R.string.calculating_route);
            final int nr = lauf; final Ort z = ziel, a = halt; final double la = ich.getLatitude(), lo = ich.getLongitude();
            final float kurs = kurs();
            netz.execute(() -> {
                final AutoWeg neu = AutoWeg.hole(getCarContext(), la, lo, kurs, a == null ? null : new double[]{a.lat, a.lon}, z.lat, z.lon);
                final boolean keinNetz = neu == null && AutoWeg.ohneNetz;
                h.post(() -> {
                    if (zu || nr != lauf) return;
                    rechnet = false;
                    if (neu == null) {
                        boolean vorher = ohneNetz; ohneNetz = keinNetz;
                        if (fuehrung != null && halt != wegHalt) { halt = wegHalt; merke(); sage(text(keinNetz ? R.string.auto_stop_failed : R.string.auto_stop_no_route)); }
                        else if (fuehrung != null && !vorher) sage(text(keinNetz ? R.string.auto_no_network : R.string.no_route)); // verfahren ohne Netz: einmal sagen
                        meldung = getCarContext().getString(keinNetz ? R.string.auto_no_network : R.string.no_route); male(); return; }
                    ohneNetz = false;
                    if (halt != wegHalt && halt != null && fuehrung != null) { long mehr = Math.round((neu.dauer - restZeit()) / 60); sage(mehr > 0 ? text(R.string.auto_stop_added, halt.name, mehr) : text(R.string.auto_stop_added_free, halt.name)); }
                    uebernimm(neu);
                });
            });
        }

        private boolean ohneNetz, kurz; // zuletzt kein Netz; schon gesagt, dass der Weg vor dem Ziel endet

        /** Dieser Weg gilt ab jetzt. */
        private void uebernimm(AutoWeg neu) {
            wegHalt = halt; dauerHalt = neu.dauerHalt;
            meldung = null; weg = glatt(neu.weg); schritte = neu.biegungen; dauer = neu.dauer; laenge = 0;
            for (AutoWeg.Biegung x : schritte) laenge += x.m;
            List<double[]> orte = new ArrayList<>();
            for (AutoWeg.Biegung x : schritte) orte.add(new double[]{x.lat, x.lon});
            fuehrung = new Fuehrung(weg, orte);
            autobahnen = neu.autobahnen; verkehr = new ArrayList<>(); verkehr();
            if (ich != null) fuehrung.standort(ich.getLatitude(), ich.getLongitude(), ich.getAccuracy());
            if (ich == null || !ich.hasBearing()) dreh = richtung(weg);
            double[] letzt = weg.get(weg.size() - 1); double fehlt = MainActivity.abstand(letzt[0], letzt[1], ziel.lat, ziel.lon);
            if (fehlt > 1000 && !kurz) { kurz = true; sage(text(R.string.auto_ends_short, meter(fehlt))); }
            male();
        }

        /** Knicke ueber 15 Grad werden kleine Boegen, hoechstens 10 m um die Ecke: der Weg liegt so auf der gezeichneten Strasse. */
        private static List<double[]> glatt(List<double[]> r) {
            List<double[]> g = new ArrayList<>();
            for (int i = 0; i < r.size(); i++) {
                double[] q = r.get(i);
                if (i == 0 || i == r.size() - 1) { g.add(q); continue; }
                double[] v = r.get(i - 1), n = r.get(i + 1); double f = Math.cos(Math.toRadians(q[0]));
                double ax = (v[1] - q[1]) * f, ay = v[0] - q[0], bx = (n[1] - q[1]) * f, by = n[0] - q[0], a = Math.hypot(ax, ay), b = Math.hypot(bx, by);
                if (a == 0 || b == 0) continue;
                double k = -(ax * bx + ay * by) / (a * b);
                if (k > 0.966 || k < -0.9) { g.add(q); continue; } // fast gerade; oder eine Wende
                double ta = Math.min(0.45, 10 / 111320.0 / a), tb = Math.min(0.45, 10 / 111320.0 / b);
                for (int j = 0; j <= 4; j++) {
                    double t = j / 4.0, wa = (1 - t) * (1 - t) * ta, wb = t * t * tb;
                    g.add(new double[]{q[0] + wa * (v[0] - q[0]) + wb * (n[0] - q[0]), q[1] + wa * (v[1] - q[1]) + wb * (n[1] - q[1])});
                }
            }
            return g;
        }

        private static float richtung(List<double[]> r) {
            double[] a = r.get(0), b = a;
            for (double[] q : r) { b = q; if (MainActivity.abstand(a[0], a[1], q[0], q[1]) > 30) break; }
            return (float) Math.toDegrees(Math.atan2((b[1] - a[1]) * Math.cos(Math.toRadians(a[0])), b[0] - a[0]));
        }

        // ---------- Flaeche ----------

        @Override public void onSurfaceAvailable(SurfaceContainer c) {
            flaeche = c.getSurface(); W = c.getWidth(); H = c.getHeight(); frei.set(0, 0, W, H); male();
        }
        @Override public void onSurfaceDestroyed(SurfaceContainer c) { flaeche = null; }
        @Override public void onStableAreaChanged(Rect r) { }
        @Override public void onVisibleAreaChanged(Rect r) { male(); }

        @Override public void onClick(float x, float y) {
            h.post(() -> {
                float u = H / 480f;
                if (!liste) { if (ziel != null) { zeigeGross(8000); male(); } return; }
                if (x > BREIT * u) { liste = false; oeffne(ZIELE); invalidate(); male(); return; } // auf die Karte getippt: Liste zu
                bald();
                List<Zeile> l = zeilen();
                int n = anzahl(u), vor = vor();
                if (y >= oben(n + vor) * u && y > H - 72 * u) {
                    if (menue != ZIELE && x < BREIT * u / 2) { oeffne(menue == TREFFER ? ARTEN : ZIELE); male(); }
                    else if (l.size() - vor > n) { ab = ab + n < l.size() - vor ? Math.min(ab + n, l.size() - vor - n) : 0; male(); } // der Winkel unten: weiter, am Ende zurueck an den Anfang
                    return;
                }
                int i = 0;
                while (i < n + vor && y >= oben(i + 1) * u) i++;
                if (y < OBEN * u || i >= n + vor) return;
                final Runnable tun = l.get(i < vor ? i : i + ab).tun;
                gedrueckt = i; male(); // kurz zeigen, was getroffen ist
                h.postDelayed(() -> { gedrueckt = -1; tun.run(); }, 150);
            });
        }

        // ---------- Liste: Ziele, darunter Arten von Orten, darunter Treffer ----------

        private static final int ZIELE = 0, ARTEN = 1, TREFFER = 2;
        private int menue = ZIELE, suchlauf; private List<Naehe.Treffer> treffer; private boolean sucht;
        private static final class Zeile { final String text, sub; final Runnable tun; Zeile(String t, String s, Runnable r) { text = t; sub = s; tun = r; } }

        private void oeffne(int m) { menue = m; ab = 0; suchlauf++; sucht = false; bald(); }

        /** „Beenden“ steht fest oben, solange es eine Fahrt gibt; der Rest blaettert. */
        private int vor() { return ziel != null && menue == ZIELE ? 1 : 0; }

        private List<Zeile> zeilen() {
            List<Zeile> l = new ArrayList<>();
            if (menue == ZIELE) {
                if (ziel != null) l.add(new Zeile(text(R.string.auto_stop), null, this::ende));
                if (halt != null) l.add(new Zeile(text(R.string.auto_stop_remove), null, () -> haltAn(null)));
                else l.add(new Zeile(text(ziel != null ? R.string.auto_stop_add : R.string.auto_nearby), null, () -> { oeffne(ARTEN); male(); }));
                for (Ort o : ziele) l.add(new Zeile(o.name, null, () -> los(o)));
            } else if (menue == ARTEN) {
                int[] t = {R.string.auto_fuel, R.string.auto_food, R.string.auto_coffee, R.string.auto_parking};
                for (int i = 0; i < t.length; i++) { final int art = i; l.add(new Zeile(text(t[i]), null, () -> suche(art))); }
            } else if (treffer != null) for (Naehe.Treffer t : treffer) {
                Ort o = new Ort(t.name, t.lat, t.lon, null);
                boolean fahrt = ziel != null;
                l.add(new Zeile(t.name, !fahrt ? meter(t.m) : t.ab < 50 ? text(R.string.auto_ahead, meter(t.m)) : text(R.string.auto_ahead_off, meter(t.m), meter(t.ab)), () -> { if (fahrt) haltAn(o); else los(o); }));
            }
            return l;
        }

        private void suche(int art) {
            oeffne(TREFFER); treffer = null;
            if (ich == null) { male(); return; }
            sucht = true;
            final int nr = suchlauf; final double la = ich.getLatitude(), lo = ich.getLongitude();
            final List<double[]> voraus = ziel == null || fuehrung == null ? null : new ArrayList<>();
            if (voraus != null) { voraus.add(new double[]{la, lo}); voraus.addAll(weg.subList(fuehrung.voraus(), weg.size())); }
            final String ersatz = text(new int[]{R.string.auto_fuel_one, R.string.auto_food_one, R.string.auto_coffee_one, R.string.auto_parking_one}[art]);
            sucher.execute(() -> {
                long t = System.currentTimeMillis();
                List<Naehe.Treffer> r = null;
                try { r = Naehe.suche(Offline.dateien(), art, la, lo, voraus, ersatz); } catch (Throwable e) { android.util.Log.w("Karten", "Suche: " + e); }
                if (android.util.Log.isLoggable("KartenBild", android.util.Log.DEBUG)) android.util.Log.d("KartenBild", "Suche " + art + ": " + (r == null ? "keine Karte" : r.size() + " Treffer") + ", " + (System.currentTimeMillis() - t) + " ms");
                final List<Naehe.Treffer> f = r;
                h.post(() -> { if (zu || nr != suchlauf) return; sucht = false; treffer = f; bald(); male(); });
            });
            male();
        }

        /** Waehrend der Fahrt geht die Liste nach 10 Sekunden ohne Tippen von selbst zu, bei den Treffern nach 20. */
        private final Runnable zuklappen = () -> { if (!zu && liste && ziel != null && !sucht) { liste = false; oeffne(ZIELE); invalidate(); male(); } };
        private void bald() { h.removeCallbacks(zuklappen); h.postDelayed(zuklappen, menue == TREFFER ? 20000 : 10000); }
        /** Oberkante der Zeile i; unter „Beenden“ ist etwas Luft. */
        private int oben(int i) { return OBEN + ZEILE * i + (vor() > 0 && i > 0 ? 14 : 0); }

        private static final int OBEN = 24;
        private int ab, gedrueckt = -1; // erste gezeigte Zeile, angetippte Zeile
        /** So viele Ziele passen; waehrend der Fahrt gehoert die erste Zeile „Beenden“. */
        private int anzahl(float u) { return Math.min(zeilen().size() - vor(), (int) ((H - 48 * u) / (ZEILE * u)) - vor()); }

        private String text(int id, Object... a) { return getCarContext().getString(id, a); }

        private void male() {
            if (zu || flaeche == null || !flaeche.isValid()) return;
            Canvas c;
            // Der Grafikchip zeichnet die gekippte Karte schneller; eine Flaeche bleibt bei der Art, mit der sie begann
            try { c = chip ? flaeche.lockHardwareCanvas() : flaeche.lockCanvas(null); }
            catch (Exception e) { android.util.Log.w("Karten", "Autobildschirm: " + e); chip = false; return; }
            if (c == null) return;
            long t = System.nanoTime();
            try { zeichne(c); } finally { try { flaeche.unlockCanvasAndPost(c); } catch (Exception ignored) { } }
            // Messen: adb shell setprop log.tag.KartenBild DEBUG
            if (android.util.Log.isLoggable("KartenBild", android.util.Log.DEBUG))
                android.util.Log.d("KartenBild", (System.nanoTime() - t) / 1000000 + " ms, " + zeigen.size() + " Kacheln, " + (c.isHardwareAccelerated() ? "Chip" : "CPU"));
        }

        private void zeichne(Canvas c) {
            float u = H / 480f, b = BREIT * u;
            c.drawColor(SCHWARZ);
            boolean l = liste && W >= 560 * u; // auf der Startseite ist es eng und Antippen oeffnet nur Karten: dort nur die Karte
            if (ich != null) karte(c, l ? b : 0, u); else ohneStandort(c, l ? b : 0, u);
            p.setPathEffect(null); p.setStyle(Paint.Style.FILL);
            if (l) { p.setColor(0xff505050); c.drawRect(b, 0, b + Math.max(1, u), H, p); zeichneListe(c, u, b); if (ziel != null && fuehrung != null && !schritte.isEmpty()) { int i = Math.min(fuehrung.schritt, schritte.size() - 1); klein(c, schritte.get(i), fuehrung.bisSchritt(), b + 20 * u, u); } }
            else if (ziel != null) zeichneFahrt(c, u);
        }

        private void ohneStandort(Canvas c, float l, float u) {
            boolean aus = false;
            try { aus = !getCarContext().getSystemService(LocationManager.class).isProviderEnabled(LocationManager.GPS_PROVIDER); } catch (Exception ignored) { }
            p.setTextSize(24 * u); p.setColor(Punkt.DIM); p.setTextAlign(Paint.Align.CENTER);
            List<String> z = umbruch(text(verboten ? R.string.auto_location_denied : aus ? R.string.auto_location_off : R.string.locating), Math.min(420 * u, W - l - 60 * u));
            float y = H / 2f - 16 * u * (z.size() - 1);
            for (String t : z) { c.drawText(t, l + (W - l) / 2, y, p); y += 32 * u; }
            p.setTextAlign(Paint.Align.LEFT);
        }

        private void zeigeGross(long ms) {
            grossBis = Math.max(grossBis, android.os.SystemClock.elapsedRealtime() + ms);
            h.postDelayed(this::male, ms + 50);
        }

        private void zeichneListe(Canvas c, float u, float b) {
            float x = 20 * u;
            // Woher die Karte ist, steht hier unter der Liste und nicht auf der Karte: beim Fahren stoert es
            List<Zeile> l = zeilen();
            int vor = vor(), n = anzahl(u);
            float breit = b - 2 * x;
            if (menue == ZIELE) {
                p.setTextSize(13 * u); p.setColor(Punkt.DIM);
                c.drawText(Punkt.fit(p, esri ? "© OpenStreetMap, Esri, HERE, Garmin" : "© OpenStreetMap, OpenAndroMaps", b - 72 * u), x, H - 22 * u, p);
            } else { // zurueck, unten links
                winkel(c, x + 4 * u, H - 28 * u, 0, u);
                p.setTextSize(24 * u); p.setColor(Punkt.FG); c.drawText(text(R.string.auto_back), x + 28 * u, H - 20 * u, p);
            }
            String leer = menue == TREFFER && l.isEmpty() ? text(sucht ? R.string.auto_searching : ich == null ? R.string.locating : treffer == null ? R.string.auto_no_map : ziel != null ? R.string.auto_nothing_ahead : R.string.auto_nothing)
                : menue == ZIELE && ziele.isEmpty() && ziel == null ? text(R.string.auto_none) : null;
            if (leer != null) {
                p.setTextSize(24 * u); p.setColor(Punkt.DIM);
                float y = (oben(l.size()) + 38) * u;
                for (String t : umbruch(leer, breit)) { c.drawText(t, x, y, p); y += 32 * u; }
            }
            float lang = 0; p.setTextSize(28 * u);
            for (int i = 0; i < n; i++) lang = Math.max(lang, p.measureText(l.get(i + vor + ab).text));
            float g = 28 * u * (lang > breit ? Math.max(0.85f, 0.98f * breit / lang) : 1); // alle Zeilen gleich gross
            if (gedrueckt >= 0) { p.setColor(0xff303130); c.drawRect(0, oben(gedrueckt) * u, b, (oben(gedrueckt) + ZEILE) * u, p); }
            if (vor == 1) { // abgesetzt: es ist kein Ziel
                p.setColor(0xff505050); c.drawRect(x, (OBEN + ZEILE + 6) * u, b - x, (OBEN + ZEILE + 6) * u + Math.max(1, u), p);
                zeile(c, l.get(0), x, 0, breit, g, u);
            }
            for (int i = 0; i < n; i++) zeile(c, l.get(i + vor + ab), x, i + vor, breit, g, u);
            if (n < l.size() - vor) winkel(c, b - x - 12 * u, H - 30 * u, ab + n < l.size() - vor ? 1 : 2, u); // es gibt mehr: nach unten, auf der letzten Seite nach oben
        }

        /** Winkel um die Stelle x, y: 0 = nach links, 1 = nach unten, 2 = nach oben. */
        private void winkel(Canvas c, float x, float y, int wohin, float u) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * u); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeJoin(Paint.Join.MITER); p.setColor(Punkt.FG);
            Path w = new Path(); float k = 6 * u, l = 12 * u;
            if (wohin == 0) { k *= 0.7f; l *= 0.7f; w.moveTo(x + k, y - l); w.lineTo(x - k, y); w.lineTo(x + k, y + l); }
            else { float d = wohin == 1 ? k : -k; w.moveTo(x - l, y - d); w.lineTo(x, y + d); w.lineTo(x + l, y - d); }
            c.drawPath(w, p); p.setStyle(Paint.Style.FILL);
        }

        private void zeile(Canvas c, Zeile z, float x, int i, float breit, float g, float u) {
            boolean zwei = z.sub != null;
            p.setColor(Punkt.FG); p.setTextSize(zwei ? 26 * u : g);
            c.drawText(Punkt.fit(p, z.text, breit), x, (oben(i) + (zwei ? 28 : 42)) * u, p);
            if (!zwei) return;
            p.setColor(0xffa0a0a0); p.setTextSize(20 * u);
            c.drawText(Punkt.fit(p, z.sub, breit), x, (oben(i) + 52) * u, p);
        }

        private void zeichneFahrt(Canvas c, float u) {
            float x = 20 * u, b = BREIT * u, breit = b - 2 * x;
            if (fuehrung == null || schritte.isEmpty()) {
                p.setTextSize(26 * u);
                List<String> z = umbruch(meldung == null ? "" : meldung, breit);
                String fern = ich == null ? "" : ", " + meter(MainActivity.abstand(ich.getLatitude(), ich.getLongitude(), ziel.lat, ziel.lon));
                grund(c, 0, 0, b, (60 + 34 * z.size()) * u, u);
                p.setColor(Punkt.FG);
                for (int i = 0; i < z.size(); i++) c.drawText(z.get(i), x, (40 + 34 * i) * u, p);
                p.setColor(Punkt.DIM); p.setTextSize(24 * u);
                c.drawText(Punkt.fit(p, ziel.name, breit - p.measureText(fern)) + fern, x, (40 + 34 * z.size()) * u, p);
                return;
            }
            int i = Math.min(fuehrung.schritt, schritte.size() - 1);
            AutoWeg.Biegung s = schritte.get(i);
            double m = fuehrung.bisSchritt(), v = ich == null ? 0 : ich.getSpeed();
            if (s != gezeigt) { gezeigt = s; zeigeGross(6000); }   // neuer Schritt oder neuer Weg: kurz ansagen
            // rechtzeitig vorher, und dann bis zur Stelle: vor Ausfahrten etwa 40 Sekunden, sonst 18
            if (m >= 0 && m < (s.schild != null ? Math.max(400, v * 40) : Math.max(250, v * 18))) grossFuer = i;
            else if (grossFuer != i) grossFuer = -1;
            if (!da) ankunft(c, x, u, m, i);
            if (hinweis != null && android.os.SystemClock.elapsedRealtime() < hinweisBis && grossFuer != i) { // nur, solange nichts zu tun ist
                p.setTextSize(24 * u);
                List<String> z = umbruch(hinweis, breit);
                grund(c, 0, 0, b, (26 + 32 * z.size()) * u, u);
                p.setColor(Punkt.FG); p.setTextSize(24 * u);
                for (int k = 0; k < z.size(); k++) c.drawText(z.get(k), x, (38 + 32 * k) * u, p);
                grossAn = true;
                return;
            }
            grossAn = da || grossFuer == i || android.os.SystemClock.elapsedRealtime() < grossBis;
            if (grossAn) gross(c, s, i, m, x, b, breit, u);
            else klein(c, s, m, x, u);
        }

        private String wohin(AutoWeg.Biegung s) { return s.halt ? wegHalt != null ? wegHalt.name : text(R.string.auto_stopover) : s.ende ? ziel.name : s.schild != null ? s.schild[0] : s.name; }

        /** Nichts zu tun: eine Zeile im Himmel, die Karte bleibt frei. */
        private void klein(Canvas c, AutoWeg.Biegung s, double m, float x, float u) {
            float g = 46 * u;
            p.setColor(Punkt.FG);
            Autozeichen.richtung(c, p, x, g, 28 * u, u, s.art, s.winkel, false);
            p.setTextSize(30 * u);
            String w = m < 0 ? "–" : meter(m);
            c.drawText(w, x + 44 * u, g, p);
            float t = x + 44 * u + p.measureText(w) + 16 * u;
            p.setColor(Punkt.DIM); p.setTextSize(24 * u);
            if (W - 116 * u - t > 70 * u) c.drawText(Punkt.fit(p, wohin(s), W - 116 * u - t), t, g, p);
        }

        /** Gleich ist etwas zu tun: Pfeil und Strecke gross, darunter wohin, vor Ausfahrten als Tafel. So hoch wie noetig. */
        private void gross(Canvas c, AutoWeg.Biegung s, int i, double m, float x, float b, float breit, float u) {
            boolean kurz = !s.ende && i + 1 < schritte.size() && s.m < 300 && s.art != Zeichen.KREISEL; // kurz danach noch einmal: das naechste leise dazu
            boolean tafel = s.schild != null, zusatz = s.zusatz != null && !(tafel && s.zusatz.equals(text(R.string.auto_exit))); // Pfeil, Tafel und Baken sagen es schon
            p.setTextSize((zusatz ? 24 : 28) * u);
            List<String> z = tafel ? new ArrayList<>() : umbruch(wohin(s), breit);
            int n = Math.min(2, z.size());
            float y = 120 * u, hoch = 86 * u + (zusatz ? 38 * u : 0) + (tafel ? (36 + 32 * s.schild.length) * u : (34 * n + 6) * u) + (kurz && !(tafel && zusatz) ? 34 * u : 0) + (tafel ? 0 : 8 * u);
            grund(c, 0, 0, b, hoch, u);
            p.setColor(Punkt.FG);
            Autozeichen.richtung(c, p, x, 72 * u, 56 * u, u, s.art, s.winkel, false);
            String w = da ? text(R.string.auto_arrived) : m < 0 ? "–" : meter(m);
            float wx = x + 64 * u, platz = b - 20 * u - wx;
            p.setTextSize(48 * u);
            float l = p.measureText(w);
            if (l > platz) p.setTextSize(48 * u * platz / l);
            c.drawText(w, wx, 72 * u, p);
            if (tafel && m > 0 && m < 350) Autozeichen.baken(c, p, b - 20 * u, 72 * u, 34 * u, u, (int) Math.max(1, Math.min(3, Math.round(m / 100))));
            if (s.spuren != null && m >= 0 && m < Math.max(400, ich == null ? 0 : ich.getSpeed() * 40)) spuren(c, s, b, u);
            if (zusatz) {
                p.setColor(Punkt.FG); p.setTextSize(28 * u);
                c.drawText(Punkt.fit(p, s.zusatz, breit), x, y, p);
                if (kurz && tafel) dann(c, b - x - 88 * u, y, u, schritte.get(i + 1).art);
                y += 38 * u;
            }
            if (tafel) { schild(c, s.schild, x, y - 24 * u, breit, u); y += (32 * s.schild.length + 26) * u; }
            else {
                p.setTextSize((zusatz ? 24 : 28) * u); p.setColor(zusatz ? Punkt.DIM : Punkt.FG);
                float lang = 0;
                for (String t : z) lang = Math.max(lang, p.measureText(t));
                if (lang > breit) p.setTextSize(p.getTextSize() * Math.max(0.72f, 0.97f * breit / lang)); // ein langes Wort: lieber etwas kleiner als abgeschnitten
                for (int j = 0; j < n; j++) { c.drawText(Punkt.fit(p, z.get(j), breit), x, y, p); y += 34 * u; }
            }
            if (kurz && !(tafel && zusatz)) dann(c, x, y, u, schritte.get(i + 1).art);
        }

        /** Schwarzer Grund hinter Schrift auf der Karte, zur Karte hin mit duenner Kante. */
        private void grund(Canvas c, float l, float o, float r, float unten, float u) {
            float e = 10 * u;
            p.setStyle(Paint.Style.FILL); p.setColor(0xff505050);
            c.drawRoundRect(l - e, o - e, r + u, unten + u, e, e, p);
            p.setColor(SCHWARZ);
            c.drawRoundRect(l - e, o - e, r, unten, e, e, p);
        }

        private void dann(Canvas c, float x, float y, float u, int art) {
            p.setColor(Punkt.DIM); p.setTextSize(24 * u);
            c.drawText(text(R.string.auto_then), x, y, p);
            Autozeichen.richtung(c, p, x + p.measureText(text(R.string.auto_then)) + 12 * u, y, 22 * u, u, art, 0, false);
        }

        /** Ankunft; erst mehr als einen Tag voraus gehoert der Wochentag dazu. */
        private static String uhr(double sek) {
            long t = System.currentTimeMillis() + (long) (sek * 1000);
            return (sek > 86400 ? new java.text.SimpleDateFormat("EE ", Locale.getDefault()).format(new java.util.Date(t)) : "") + MainActivity.hm(t);
        }

        private void ankunft(Canvas c, float x, float u, double m, int schritt) {
            double rest = Math.max(0, m) + fuehrung.abSchritt(), sek = (laenge > 0 ? dauer * Math.min(1, rest / laenge) : 0) + verlust(Double.MAX_VALUE);
            String an = uhr(sek), weit = meter(rest);
            int hs = haltSchritt();
            if (halt != null && hs >= schritt) { // erst der Halt, dahinter leise die Ankunft am Ziel
                double bis = Math.max(0, m), ganz = 0;
                for (int i = 0; i < hs; i++) { ganz += schritte.get(i).m; if (i >= schritt) bis += schritte.get(i).m; }
                weit = meter(bis) + "  " + text(R.string.auto_final, an);
                an = MainActivity.hm(System.currentTimeMillis() + (long) ((ganz > 0 ? dauerHalt * Math.min(1, bis / ganz) : 0) + verlust(fuehrung.gefahren() + bis)) * 1000);
            }
            p.setTextSize(28 * u); float a = p.measureText(an);
            p.setTextSize(24 * u); float w = p.measureText(weit);
            float e = 10 * u, o = H - 52 * u, r = x + a + 14 * u + w + 18 * u;
            Verkehr v = null;
            for (Verkehr k : verkehr) if (k.bis > fuehrung.gefahren()) { v = k; break; }
            String sagt = null;
            if (v != null) { // die naechste Meldung voraus, ueber der Ankunft
                double in = v.von - fuehrung.gefahren();
                sagt = text(v.art == Verkehr.STAU ? R.string.auto_jam : v.art == Verkehr.UNFALL ? R.string.auto_accident : R.string.auto_closed);
                if (in > 0) sagt = text(R.string.auto_in, sagt, meter(in));
                if (v.minuten > 0) sagt = text(R.string.auto_delay, sagt, v.minuten);
                o -= 34 * u; p.setTextSize(24 * u); r = Math.max(r, x + p.measureText(sagt) + 18 * u);
            }
            p.setColor(0xff505050); c.drawRoundRect(-e, o - u, r + u, H + e, e, e, p);
            p.setColor(SCHWARZ); c.drawRoundRect(-e, o, r, H + e, e, e, p);
            if (sagt != null) { p.setColor(Punkt.FG); p.setTextSize(24 * u); c.drawText(sagt, x, H - 54 * u, p); }
            p.setTextSize(24 * u); p.setColor(Punkt.DIM); c.drawText(weit, x + a + 14 * u, H - 16 * u, p);
            p.setColor(Punkt.FG); p.setTextSize(28 * u); c.drawText(an, x, H - 16 * u, p);
        }

        /** Die Tafel an der Ausfahrt: duenner Rahmen, die Nummer der Strasse als weisses Schildchen, darunter die Orte. */
        private void schild(Canvas c, String[] z, float x, float y, float breit, float u) {
            float h = (18 + 32 * z.length) * u, i = 12 * u, t = y + 32 * u;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * u); p.setColor(0xffb0b0b0);
            c.drawRoundRect(x, y, x + breit, y + h, 6 * u, 6 * u, p);
            p.setStyle(Paint.Style.FILL);
            for (String s : z) {
                boolean nummer = s.matches("[A-Z]{1,3} ?\\d+.*") && s.length() < 9;
                p.setTextSize((nummer ? 22 : 26) * u);
                float l = p.measureText(s), platz = breit - 2 * i;
                p.setColor(Punkt.FG);
                if (nummer) { c.drawRoundRect(x + i, t - 22 * u, x + i + l + 16 * u, t + 5 * u, 3 * u, 3 * u, p); p.setColor(SCHWARZ); c.drawText(s, x + i + 8 * u, t - u, p); }
                else {
                    if (l > platz) p.setTextSize(26 * u * Math.max(0.72f, 0.98f * platz / l));
                    c.drawText(Punkt.fit(p, s, platz), x + i, t + u, p);
                }
                t += 32 * u;
            }
        }

        /** Fahrspuren im Himmel ueber dem Horizont: weiss = hier richtig, grau = falsch. */
        private void spuren(Canvas c, AutoWeg.Biegung s, float b, float u) {
            int n = s.spuren.length;
            float platz = W - 104 * u - b, je = Math.min(54 * u, platz / n), g = Math.min(42 * u, je * 0.8f), x = b + (platz - je * n) / 2;
            if (je < 26 * u) return; // auf der Startseite kein Platz
            for (int i = 0; i < n; i++, x += je) {
                if (i > 0) { p.setColor(0xff505050); c.drawRect(x - Math.max(1, u) / 2, 20 * u, x + Math.max(1, u) / 2, 68 * u, p); }
                p.setColor(s.richtig[i] ? Punkt.FG : 0xff707070);
                Autozeichen.richtung(c, p, x + je / 2, 44 * u + g / 2, g, u, s.spuren[i], 0, true);
            }
        }

        static String meter(double m) {
            if (m < 1000) return Math.round(m / (m < 100 ? 10 : 50)) * (m < 100 ? 10 : 50) + " m";
            return String.format(Locale.getDefault(), m < 20000 ? "%.1f km" : "%.0f km", m / 1000);
        }

        private List<String> umbruch(String s, float breit) {
            List<String> r = new ArrayList<>(); String z = "";
            for (String w : s.split(" ")) {
                if (!z.isEmpty() && p.measureText(z + " " + w) > breit) { r.add(z); z = w; } else z = z.isEmpty() ? w : z + " " + w;
            }
            if (!z.isEmpty()) r.add(z);
            return r;
        }

        // ---------- Karte: in Fahrtrichtung, nach vorn gekippt ----------
        // Gerechnet wird in Pixeln der Stufe „stufe“ rund um den Wagen: X nach rechts, Y nach vorn. Die Ebene liegt unter einer
        // Kamera, die „fern“ hinter dem Wagen steht: Massstab dort = schaerfe / (Y + fern), Horizont in der Hoehe hy.

        private static final double FERN = 7; // so viele Kameraabstaende weit wird gezeichnet, dahinter liegt Dunst
        private float cx, cy, hy; private double fern, schaerfe, sinus, cosinus, halbL, halbR, hinten;
        private final List<int[]> zeigen = new ArrayList<>();
        private final Paint dunst = new Paint();
        private final Matrix kippen = new Matrix();
        private final RectF nach = new RectF(); private final Rect aus = new Rect();

        /** Von wo aus ein Bild gerechnet ist. Karte, Weg und Wagen muessen aus derselben Lage stammen, sonst liegen sie nicht aufeinander. */
        private static final class Lage {
            final int z; final double mx, my; final float dreh, b; final int breit, hoch; int stand = -1; // stand: so viele Kacheln waren schon gelesen
            Lage(int z, double mx, double my, float dreh, float b, int breit, int hoch) { this.breit = breit; this.hoch = hoch; this.z = z; this.mx = mx; this.my = my; this.dreh = dreh; this.b = b; }
            boolean gleich(Lage o) { return o != null && z == o.z && mx == o.mx && my == o.my && dreh == o.dreh && b == o.b && breit == o.breit && hoch == o.hoch && stand == o.stand; }
        }

        private void stelle(Lage l, float u) {
            float lupe = 1.25f * u;
            cx = l.b > 0 ? (l.b + W) / 2f : W * 0.55f; cy = H * 0.8f; hy = H * 0.24f;
            fern = (cy - hy) / (0.6 * lupe); schaerfe = lupe * fern;   // 0,6: so stark ist der Boden am Wagen verkuerzt
            halbL = (cx - l.b) / schaerfe; halbR = (W - cx) / schaerfe; hinten = fern * (cy - hy) / (H - hy) - fern;
            double d = Math.toRadians(l.dreh); sinus = Math.sin(d); cosinus = Math.cos(d);
        }

        private void karte(Canvas c, float b, float u) {
            double w = 256.0 * (1 << stufe);
            Lage l = new Lage(stufe, MainActivity.lonX(ich.getLongitude(), w), MainActivity.latY(ich.getLatitude(), w), dreh, b, W, H);
            stelle(l, u);
            float kante = hy + 30 * u; // der sichtbare Horizont: dahinter waere der Boden nur noch ein Strich
            List<Autokarte.Stueck> hier = strasse(l.z - 2, (int) Math.floor(l.mx / 1024), (int) Math.floor(l.my / 1024));
            esri = hier == FEHLT;
            c.save(); c.clipRect(b, kante, W, H);
            c.drawColor(Autokarte.GRUND);
            if (esri) { bildLage = null; kacheln(c, l.z, l.mx, l.my, b); }
            else {
                if (hier != null) bestelle(l, u);
                if (bildLage != null && bildLage.b == b && bildLage.breit == W && bildLage.hoch == H) { l = bildLage; stelle(l, u); c.drawBitmap(strassenbild, 0, 0, null); }
            }
            c.restore();
            dunst.setShader(new LinearGradient(0, kante * 0.4f, 0, kante, SCHWARZ, 0xff2a2d2a, Shader.TileMode.CLAMP));
            c.drawRect(b, 0, W, kante, dunst);
            dunst.setShader(new LinearGradient(0, kante, 0, kante + 44 * u, 0xff161816, 0x161816, Shader.TileMode.CLAMP));
            c.drawRect(b, kante, W, kante + 44 * u, dunst);
            if (weg.size() > 1 && !da) {
                w = 256.0 * (1 << l.z);
                c.save(); c.clipRect(b, kante, W, H);
                strich(c, w, l.mx, l.my, u);
                if (grossAn && !schritte.isEmpty()) {
                    AutoWeg.Biegung s = schritte.get(Math.min(fuehrung.schritt, schritte.size() - 1));
                    if (!s.ende) marke(c, w, l, s.lat, s.lon, 5 * u, 2.5f * u);
                }
                double[] e = weg.get(weg.size() - 1);
                marke(c, w, l, e[0], e[1], 9 * u, 3 * u);
                c.restore();
            }
            Autozeichen.wagen(c, p, cx, cy, u, Punkt.FG, SCHWARZ);
        }

        /** Ring auf der Karte: Ziel, oder die Stelle, an der gleich etwas zu tun ist. */
        private void marke(Canvas c, double w, Lage l, double lat, double lon, float r, float dick) {
            double dx = MainActivity.lonX(lon, w) - l.mx, dy = MainActivity.latY(lat, w) - l.my, x = dx * cosinus + dy * sinus, y = dx * sinus - dy * cosinus;
            if (y < 0 || y > fern * 5) return;
            float k = (float) Math.max(0.6, fern / (y + fern));
            p.setStyle(Paint.Style.FILL); p.setColor(SCHWARZ); c.drawCircle(bx(x, y), by(y), (r + dick) * k + dick / 2, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dick * k); p.setColor(Punkt.FG); c.drawCircle(bx(x, y), by(y), r * k, p);
            p.setStyle(Paint.Style.FILL);
        }

        private static final List<Autokarte.Stueck> FEHLT = new ArrayList<>(); // liegt in keiner Datei
        private final LruCache<String, List<Autokarte.Stueck>> wege = new LruCache<>(60);
        private final Autokarte autokarte = new Autokarte();
        private final ExecutorService zeichner = Executors.newSingleThreadExecutor();
        private boolean zeichnet, grossAn; private int gelesen; private Lage bildLage; private Bitmap strassenbild;

        /** Laesst die Strassen fuer diese Lage nebenbei zeichnen, denn das dauert am MP02 laenger als alles andere. Ist eins in Arbeit,
         *  bleibt es dabei: danach ruft male() von selbst mit der dann neuesten Lage wieder hier an. */
        private void bestelle(Lage l, float u) {
            l.stand = gelesen;
            if (zeichnet || l.gleich(bildLage)) return;
            double g = 1024, weit = fern * FERN, mx = l.mx, my = l.my;
            List<double[]> k = new ArrayList<>();
            for (int x = (int) Math.floor((mx - 1.5 * weit) / g); x <= (mx + 1.5 * weit) / g; x++)
                for (int y = (int) Math.floor((my - 1.5 * weit) / g); y <= (my + 1.5 * weit) / g; y++) {
                    int links = 0, rechts = 0, vor = 0, zurueck = 0; double nah = 1e9;
                    for (int i = 0; i < 4; i++) {
                        double dx = (x + i % 2) * g - mx, dy = (y + i / 2) * g - my, X = dx * cosinus + dy * sinus, Y = dx * sinus - dy * cosinus;
                        nah = Math.min(nah, Math.hypot(dx, dy));
                        if (X < -halbL * (Y + fern)) links++;
                        if (X > halbR * (Y + fern)) rechts++;
                        if (Y > weit) vor++;
                        if (Y < hinten) zurueck++;
                    }
                    if (links < 4 && rechts < 4 && vor < 4 && zurueck < 4) k.add(new double[]{nah, x, y});
                }
            java.util.Collections.sort(k, (p1, p2) -> Double.compare(p1[0], p2[0])); // was nah ist, zuerst lesen
            List<List<Autokarte.Stueck>> s = new ArrayList<>();
            for (double[] t : k) s.add(strasse(l.z - 2, (int) t[1], (int) t[2]));
            zeichnet = true;
            float cx = this.cx, cy = this.cy, hy = this.hy; int W = this.W, H = this.H;
            double fern = this.fern, schaerfe = this.schaerfe, sinus = this.sinus, cosinus = this.cosinus, halbL = this.halbL, halbR = this.halbR, hinten = this.hinten, proMeter = (1 << l.z) / (156543.034 * Math.cos(Math.toRadians(ich.getLatitude())));
            zeichner.execute(() -> {
                Bitmap r = null;
                long t0 = System.nanoTime();
                try {
                    autokarte.beginne(W, H, cx, cy, hy, u, fern, schaerfe, sinus, cosinus, halbL, halbR, hinten, proMeter);
                    for (int f = 0; f < 2; f++)
                        for (int i = 0; i < k.size(); i++)
                            if (s.get(i) != null) autokarte.kachel(s.get(i), k.get(i)[1] * g - mx, k.get(i)[2] * g - my, g, f == 0);
                    r = autokarte.fertig();
                } catch (Throwable e) { android.util.Log.w("Karten", "Strassenbild: " + e); }
                if (android.util.Log.isLoggable("KartenBild", android.util.Log.DEBUG)) android.util.Log.d("KartenBild", "Strassen " + (System.nanoTime() - t0) / 1000000 + " ms");
                final Bitmap fertig = r;
                h.post(() -> { zeichnet = false; if (zu || fertig == null) return; strassenbild = fertig; bildLage = l; male(); });
            });
        }

        private List<Autokarte.Stueck> strasse(int z, int x, int y) {
            String k = "s" + z + "_" + x + "_" + y;
            List<Autokarte.Stueck> v = wege.get(k);
            if (v != null || !laedt.add(k)) return v;
            kachelThread.execute(() -> {
                List<Autokarte.Stueck> r = null;
                if (!zu) try { r = offline.strassen(z, x, y); } catch (Exception e) { android.util.Log.w("Karten", "Strassen " + k + ": " + e); }
                List<Autokarte.Stueck> fertig = r == null ? FEHLT : r;
                h.post(() -> { laedt.remove(k); if (!zu) { wege.put(k, fertig); gelesen++; male(); } });
            });
            return null;
        }

        /** Wo keine Kartendatei liegt: Esris Kacheln aus dem Netz, gekippt. */
        private void kacheln(Canvas c, int z, double mx, double my, float b) {
            zeigen.clear();
            int grob = 4; double kante = 256 << grob, weit = fern * FERN * 1.2;
            for (int x = (int) Math.floor((mx - weit) / kante); x <= (mx + weit) / kante; x++)
                for (int y = (int) Math.floor((my - weit) / kante); y <= (my + weit) / kante; y++) teile(z - grob, x, y, z, mx, my);
            java.util.Collections.sort(zeigen, (p1, p2) -> p2[0] - p1[0]); // feine zuerst laden: die liegen vorn
            Set<String> jetzt = new HashSet<>();
            for (int[] k : zeigen) jetzt.add(k[0] + "_" + k[1] + "_" + k[2]);
            sichtbar = jetzt;

            // Bild = (cx w + X schaerfe, hy w + (cy - hy) fern) / w mit w = Y + fern; X = dx cos + dy sin, Y = dx sin - dy cos
            float s = (float) sinus, k = (float) cosinus, S = (float) schaerfe, f = (float) fern;
            kippen.setValues(new float[]{cx * s + S * k, -cx * k + S * s, cx * f, hy * s, -hy * k, hy * f + (cy - hy) * f, s, -k, f});
            c.save();
            c.concat(kippen);
            for (int i = zeigen.size() - 1; i >= 0; i--) {
                int[] t = zeigen.get(i);
                double g = 256 * Math.pow(2, z - t[0]);
                float x = (float) (t[1] * g - mx), y = (float) (t[2] * g - my), r = (float) (g * 1.002); // Hauch Ueberdeckung: keine Fugen
                nach.set(x, y, x + r, y + r);
                Bitmap m = kachel(t[0], t[1], t[2]);
                if (m != null) {
                    m.setHasMipMap(t[0] < z); // vorn hart und scharf; hinten, wo viel auf wenig Pixel faellt, gemittelt statt flimmernd
                    c.drawBitmap(m, null, nach, bild);
                    continue;
                }
                for (int v = 1; v <= 4; v++) { // noch nicht da: solange der Ausschnitt einer groeberen
                    Bitmap q = cache.get((t[0] - v) + "_" + (t[1] >> v) + "_" + (t[2] >> v));
                    if (q == null) continue;
                    int teil = 256 >> v, sx = (t[1] & ((1 << v) - 1)) * teil, sy = (t[2] & ((1 << v) - 1)) * teil;
                    aus.set(sx, sy, sx + teil, sy + teil);
                    c.drawBitmap(q, aus, nach, bild);
                    break;
                }
            }
            c.restore();
        }

        /** Teilt eine Kachel, bis sie im Bild hoechstens so gross wird, wie sie gezeichnet ist: vorn fein, hinten grob, ueberall scharf. */
        private void teile(int l, int x, int y, int z, double mx, double my) {
            double g = 256 * Math.pow(2, z - l), nah = 1e9;
            int links = 0, rechts = 0, vor = 0, zurueck = 0;
            for (int i = 0; i < 4; i++) {
                double dx = (x + i % 2) * g - mx, dy = (y + i / 2) * g - my, X = dx * cosinus + dy * sinus, Y = dx * sinus - dy * cosinus;
                nah = Math.min(nah, Y);
                if (X < -halbL * (Y + fern)) links++;
                if (X > halbR * (Y + fern)) rechts++;
                if (Y > fern * FERN) vor++;
                if (Y < hinten) zurueck++;
            }
            if (links == 4 || rechts == 4 || vor == 4 || zurueck == 4) return;
            double tief = fern / (Math.max(nah, hinten) + fern); // nach hinten ist der Boden auch flach gedrueckt: dort genuegt es groeber, sonst flimmert es
            double gross = schaerfe / fern * tief * Math.min(1, 1.25 * Math.sqrt(tief)) * Math.pow(2, z - l);
            if (gross > 1.15 && l < Math.min(z + 1, 16)) { // Esri endet bei Stufe 16, dahinter kaemen helle Leerbilder
                for (int i = 0; i < 4; i++) teile(l + 1, 2 * x + i % 2, 2 * y + i / 2, z, mx, my); return; }
            zeigen.add(new int[]{l, x, y});
        }

        private final Path[] wegBand = new Path[8], wegRand = new Path[8]; private final Streifen streifen = new Streifen();
        /** Der Weg ab dem Wagen: gezeichnet wie die Strassen, nach hinten grauer und am Horizont verschwunden. */
        private void strich(Canvas c, double w, double mx, double my, float u) {
            for (int i = 0; i < wegBand.length; i++) if (wegBand[i] == null) { wegBand[i] = new Path(); wegRand[i] = new Path(); } else { wegBand[i].rewind(); wegRand[i].rewind(); }
            boolean dran = fuehrung != null && !Double.isNaN(fuehrung.richtung(25));
            double vx = 0, vy = 0, nah = hinten - 0.05 * fern, fernst = fern * FERN; boolean hat = false; int band = 0;
            streifen.lage(cx, cy, hy, fern, schaerfe, nah); streifen.neu();
            for (int i = fuehrung == null ? 0 : fuehrung.voraus(); i < weg.size(); i++) { // Gefahrenes nie zeichnen
                double dx = MainActivity.lonX(weg.get(i)[1], w) - mx, dy = MainActivity.latY(weg.get(i)[0], w) - my;
                double x = dx * cosinus + dy * sinus, y = dx * sinus - dy * cosinus, a = 0, e = 1, h;
                if (dran) { hat = y > 0; dran = false; } // vom Wagen zum naechsten Punkt, wenn der wirklich vorn liegt
                h = y - vy;
                // auf den gezeichneten Streifen kuerzen: hinter der Kamera gibt es kein Bild
                if (h == 0) { if (vy < nah || vy > fernst) e = -1; }
                else { double t1 = (nah - vy) / h, t2 = (fernst - vy) / h; a = Math.max(0, Math.min(t1, t2)); e = Math.min(1, Math.max(t1, t2)); }
                if (!hat || a >= e) { wegStueck(band, u); streifen.neu(); }
                else {
                    if (streifen.leer()) { streifen.neu(); streifen.punkt(vx + a * (x - vx), vy + a * h, false); }
                    int n = Math.max(1, Math.abs(wegStufe(vy + e * h) - wegStufe(vy + a * h)));
                    for (int j = 1; j <= n; j++) {
                        double t = a + (e - a) * j / n, qy = vy + t * h; int k = wegStufe(qy - 0.5 * (e - a) * h / n);
                        if (k != band && !streifen.leer()) { double ex = streifen.endeX(), ey = streifen.endeY(); wegStueck(band, u); streifen.neu(); streifen.punkt(ex, ey, false); }
                        band = k;
                        streifen.punkt(vx + t * (x - vx), qy, false);
                    }
                    if (e < 1) { wegStueck(band, u); streifen.neu(); }
                }
                vx = x; vy = y; hat = true;
            }
            wegStueck(band, u);
            p.setStyle(Paint.Style.FILL);
            for (int rand = 1; rand >= 0; rand--)
                for (int k = wegBand.length - 1; k >= 0; k--) {
                    double t = k / (wegBand.length - 1.0);
                    p.setColor(rand == 1 ? Autokarte.misch(Autokarte.RAND, 0xff161816, t) : Autokarte.misch(Punkt.FG, 0xff303230, t));
                    c.drawPath((rand == 1 ? wegRand : wegBand)[k], p);
                }
        }
        private int wegStufe(double y) { return (int) Math.max(0, Math.min(wegBand.length - 1, Math.ceil((y / fern - 2.5) / 4.5 * (wegBand.length - 1)))); }
        private void wegStueck(int k, float u) {
            double halb = 6 * u * fern / schaerfe;
            streifen.in(wegBand[k], halb, 0.9 * u, 0, true, true); streifen.in(wegRand[k], halb, 0.9 * u, 2.2 * u, false, false);
        }

        private float bx(double x, double y) { return (float) (cx + x * schaerfe / (y + fern)); }
        private float by(double y) { return (float) (hy + (cy - hy) * fern / (y + fern)); }

        private Bitmap kachel(int z, int x, int y) {
            final String k = z + "_" + x + "_" + y;
            Bitmap b = cache.get(k);
            if (b != null || !laedt.add(k)) return b;
            kachelThread.execute(() -> {
                Bitmap r = null;
                boolean weg = zu || !sichtbar.contains(k); // inzwischen aus dem Bild gefahren
                if (!weg) try {
                    if (offline.ganz(z, x, y)) r = offline.kachel(z, x, y)[0];
                    else {
                        esri = true;
                        File f = new File(kacheln, k + "_g.png");
                        if (f.exists()) r = BitmapFactory.decodeFile(f.getPath());
                        if (r == null) {
                            byte[] d = MainActivity.bytes(MainActivity.get(String.format(Locale.ROOT, MainActivity.ESRI, "World_Dark_Gray_Base", z, y, x)));
                            r = BitmapFactory.decodeByteArray(d, 0, d.length);
                        }
                    }
                } catch (Exception e) { android.util.Log.w("Karten", "Kachel " + k + ": " + e.getMessage()); }
                final Bitmap fertig = r;
                h.postDelayed(() -> { laedt.remove(k); if (zu) return; if (fertig != null) { cache.put(k, fertig); male(); } }, fertig == null && !weg ? 5000 : 0);
            });
            return null;
        }
    }
}
