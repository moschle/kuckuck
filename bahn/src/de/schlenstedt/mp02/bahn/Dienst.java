package de.schlenstedt.mp02.bahn;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Liest den DB Navigator aus und legt eine Liste im Punkt-Look darueber; OK drueckt die Schaltflaeche dahinter.
 * Laeuft nur, solange ein Auftrag aus der Bahn-App offen ist – sonst kommen keine Ereignisse an und es kostet nichts.
 * Browser (Anmeldung), Fahrkarten-Codes und Eingabefelder bleiben sichtbar, wie sie sind.
 * Kaufen: Keine Schaltflaeche, die Geld ausgibt, wird von selbst gedrueckt; davor steht immer die Rueckfrage mit Nein vorn.
 * Auf Bezahlseiten (bezahlseite) wird vor jedem Druck gefragt, gleich was auf der Schaltflaeche steht.
 */
public class Dienst extends AccessibilityService {
    static Dienst da;
    static String meldung, abfahrt, ankunft, nach, tag;

    // Der DB Navigator folgt der Sprache des Telefons, darum auch Englisch.
    static final String BEZAHLT = "kaufen|zahlen|zahlungspflichtig|kostenpflichtig|bestellen|einlösen|erwerben|abonnieren|freigeben|zur kasse|paypal|\\b(g|google|apple)[ -]?pay\\b|\\b(buy|pay|purchase|order|redeem|subscribe|checkout|check out|authori[sz]e)\\b";
    /** Schaltflaechen, vor denen gefragt wird. */
    static final Pattern KAUFEN = Pattern.compile(BEZAHLT + "|buchen|reservier|bestätigen|abschließen|\\b(book|reserve|confirm|complete)\\b", Pattern.CASE_INSENSITIVE);
    /** Was der Dienst nie ohne das Ja drueckt, auch nicht auf dem Weg zu den Angeboten („Buchen“ fuehrt dort nur weiter). */
    static final Pattern GELD = Pattern.compile(BEZAHLT, Pattern.CASE_INSENSITIVE);
    /** Gibt eine Fahrkarte zurueck: fragt wie ein Kauf. „Zur Stornierung“ oeffnet nur die Seite dafuer. */
    static final Pattern STORNO = Pattern.compile("stornier(?!bar)|\\bcancel (booking|ticket|trip|journey)|confirm cancellation|refund(?!able)", Pattern.CASE_INSENSITIVE), ZUM_STORNO = Pattern.compile("^(Zur Stornierung|Go to cancellation)$", Pattern.CASE_INSENSITIVE);
    static boolean storniert(String t) { return STORNO.matcher(t).find() && !ZUM_STORNO.matcher(t).find() && t.length() < 60; }
    static final Pattern ZEIT = Pattern.compile("(\\d{1,2}:\\d{2})"), PREIS = Pattern.compile("(\\d[\\d.]*,\\d{2}\\s?€|€\\s?\\d[\\d,]*\\.\\d{2}|\\d[\\d,]*\\.\\d{2}\\s?€)");
    static final Pattern CODE = Pattern.compile("barcode|aztec|qr_?code|ticket_?code", Pattern.CASE_INSENSITIVE);

    /** Eine Zeile: das Ziel im DB Navigator; null = nur Text. */
    static final class Ziel {
        final AccessibilityNodeInfo n; final String alles; final boolean feld;
        Ziel(AccessibilityNodeInfo n, String alles, boolean feld) { this.n = n; this.alles = alles; this.feld = feld; }
    }

    final Handler h = new Handler();
    long faellig;               // wann neu gelesen wird, 0 = nicht geplant
    final Runnable neu = () -> { faellig = 0; lesen(); };
    int was = -1;               // offener Auftrag, -1 = keiner
    static boolean kontrolle;   // Aufruf aus der Ticketkontrolle: danach zum Startbildschirm, Ersatz ist deren Ansicht
    boolean karteGedrueckt, seiteDa, codeDa;   // D-Ticket, BahnCard: Karte gedrueckt, ihre Seite ist da, ihr Code war zu sehen
    boolean bildDa; int leere, runter, blatt, bildVersuche; long begonnen, begonnenDb;
    boolean gesagt, startet;            // DB Navigator noch nicht vorn gewesen
    long seitBeginn() { return android.os.SystemClock.uptimeMillis() - begonnen; }
    int schwung;                // so oft schon nach oben gewischt
    boolean oben;               // „Fahrten“: Liste schon nach oben gerollt
    boolean gesprungen;         // Reiter bzw. Verbindung schon angesteuert
    Ziel tippt;                 // Feld, fuer das gerade die Eingabeseite (Tippen) offen ist
    String feldName;            // seine Beschriftung: daran wird es wiedergefunden, denn wie viele Felder gerade da sind, wechselt beim Rollen
    int versuche;
    boolean tippenDa, zurueck;   // die Eingabeseite war vorn; sie hat sich gemeldet (Text oder Abbruch)
    String einsetzen;           // fertig getippt, kommt ins Feld, sobald der DB Navigator wieder vorn ist
    boolean unterwegs, sucht;   // Punkt zeigen; Angebote werden gerade durchgegangen
    boolean bewegt;             // seit dem letzten Druck in der Liste gelaufen: dann die Auswahl beim Nachladen halten, sonst steht sie oben
    int gerollt;                // eben am Rand weitergerollt: 1 nach unten, -1 nach oben
    int ohne;                   // so oft hintereinander kein Fenster gesehen
    int leer, geblaettert, schritte, laufend;
    final java.util.TreeMap<Integer, String[]> angebote = new java.util.TreeMap<>();   // Nummer -> Name, Preis
    boolean haengt;             // Fenster ist angehaengt
    Ziel fragtNach;             // offene Rueckfrage
    String preis, alt = "";
    boolean fertig;             // Seite selbst zusammengestellt (Pruefseite, Anmelden): steht ganz da, nichts zu rollen
    boolean formular; String geschoben;   // Seite mit Eingabefeldern; Stand der Liste beim letzten Schieben
    long gedrueckt;
    long geleert;               // wann der Zwischenspeicher zuletzt geleert wurde
    long aufTicket;             // seit wann der Reiter „Ticket“ einer Fahrt laedt; -1 = vergeblich, 0 = nicht dort
    Punkt.Liste liste;
    Karte huelle;               // unser Fenster: die Liste oder die Fahrkarte
    WindowManager.LayoutParams lp;

    /** Unser Fenster laege auch ueber der Sperre und naehme ihr die Tasten: beim Ausschalten weg, nach dem Entsperren wieder hin. */
    final android.content.BroadcastReceiver schirm = new android.content.BroadcastReceiver() { @Override public void onReceive(android.content.Context c, Intent i) {
        if (was < 0) return;
        // Kommt schon mit der Taste, bevor sich der Bildschirm dreht. Bleibt der DB Navigator doch vorn, steht der Code gleich wieder da
        if (Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(i.getAction())) { if (huelle != null && huelle.loch != null) { huelle.code(null); nachher(400); } return; }
        if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
            hell(false); weg(); h.removeCallbacks(neu); h.removeCallbacks(mitte); steht = false; bildDa = false;
            if (vorn() != null) startActivity(new Intent(Dienst.this, Vorhang.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } else aufgewacht();
    } };
    /** Bildschirm an und nicht gesperrt: erst unser Fenster, dann der Vorhang weg. */
    void aufgewacht() {
        if (was < 0 || gesperrt() || !((android.os.PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) return;
        hin(); unterwegs = true; liste.invalidate(); nachher(400); wennSteht(Vorhang::zu);
    }
    /** Weiter, sobald unser Fenster gezeichnet ist: Am MP02 dauert das laenger, als der DB Navigator braucht, um nach vorn zu kommen. */
    void wennSteht(Runnable r) { wennSteht(r, 40); }
    void wennSteht(Runnable r, int noch) { if (noch > 0 && huelle != null && !huelle.gezeichnet) h.postDelayed(() -> wennSteht(r, noch - 1), 20); else h.postDelayed(r, 40); }
    boolean gesperrt() { return ((android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked(); }
    @Override protected void onServiceConnected() {
        da = this; lauschen(false);
        // Ohne Zuhoerer meldet Android 8.1 die Lupe bei jeder Aenderung an den Diensten ab und stellt sie auf 1 zurueck
        // Und sie wandert von selbst, sobald irgendwo der Fokus springt: gleich zurueck, sonst rutscht der Code zur Seite
        getMagnificationController().addListener((c, region, scale, x, y) -> {
            if (lupe != 1 && Math.abs(scale - lupe) < 0.01f && (Math.abs(x - lupeX) > 1 || Math.abs(y - lupeY) > 1)) c.setCenter(lupeX, lupeY, false);
        });
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF); f.addAction(Intent.ACTION_SCREEN_ON); f.addAction(Intent.ACTION_USER_PRESENT); f.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        registerReceiver(schirm, f);
    }
    @Override public void onDestroy() { da = null; try { unregisterReceiver(schirm); } catch (Exception ignored) { } weg(); geht = false; fort.run(); h.removeCallbacksAndMessages(null); lupeAus.run(); hell(false); super.onDestroy(); }
    @Override public void onInterrupt() { }

    /** Kurzer Hinweis. Ein Toast laege unter unserem Fenster und stuende hochkant. */
    void sage(String text) { if (huelle != null) huelle.sage(text); else Punkt.toast(this, text); }

    void lauschen(boolean an) {
        AccessibilityServiceInfo i = getServiceInfo();
        if (i == null) return;
        i.eventTypes = an ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED | AccessibilityEvent.TYPE_WINDOWS_CHANGED : 0;
        setServiceInfo(i);
    }

    void auftrag(int w) {
        tippVersuche = 0; zumTicket = 0; hochVersuche = 0; geklappt = 0; tiefer = 0; ungueltig.clear(); ausFahrt = false; zurueckZu = null; gleich = null; gleichTicket = false; gemerkt = null; checkin = false; checkinGedrueckt = false; stornoFahrt = null; zweites = false; stornoGefragt = false; abgelehnt = false; stornoSeit = 0; schalterDa = false; meldungDa = false; kaufSeit = 0; zahlungGedrueckt = false; selbstGewaehlt = false; rueck = null; anker = null; nurVerbindungen = false; if (w != MainActivity.FAHRTEN) { neueFahrt = null; vonKarten = false; }
        angebote.clear(); name = null; bedingungen = null; reisen.clear(); vergangene = false; plan = false; mehr = false; offen = null; zahlseite = false; angaben = false;
        was = w; oben = false; schwung = 0; aufTicket = 0; karteGedrueckt = false; seiteDa = false; codeDa = false; bildDa = false; steht = false; fremdVersuche = 0; anmeldung = false; bildVersuche = 0; blatt = 0; leere = 0; runter = 0; begonnen = android.os.SystemClock.uptimeMillis(); tippt = null; einsetzen = null; bewegt = false; gerollt = 0; gesprungen = false; sucht = false; unterwegs = true; geblaettert = 0; leer = 0; name = null; gewaehlt = null; bedingungen = null; regeln.clear(); angebote.clear(); fragtNach = null; preis = null; alt = ""; gedrueckt = 0;
        startet = true; gesagt = false; Vorhang.zu();
        haengt = false; hell(false);   // das Fenster bleibt, nur leer
        // Liste gleich davor, mit Punkt: Der Kaltstart dauert am MP02 um die 12 s. Ohne ein Fenster, das Tasten annimmt,
        // beendet Android den DB Navigator nach 5 s als „reagiert nicht“, sobald jemand eine Taste drueckt.
        hin(); liste.invalidate();
        lauschen(true);
        nachher(600);
    }

    // Kauf: kaufSeit = wann „Ja“ zum Kaufknopf kam (0 = keiner offen). Bis die Bahn ihn bestaetigt, gilt er nicht als gekauft.
    long kaufSeit; boolean zahlungGedrueckt, selbstGewaehlt, vonKarten; String rueck, neueFahrt; int rueckVersuche;
    boolean zahlseite, angaben; int zahlSchritt; String zahlart;   // Zahlungsseite: gefunden, ganz zeigen, gerollt, womit gezahlt wird
    static final Object ANGABEN = new Object();
    static final Object ANSEHEN = new Object(), ZU_FAHRTEN = new Object(), PLAN = new Object();
    boolean plan, mehr; Seiten.Fahrt offen;   // Reiseplan zeigen; Weitere Aktionen offen; zuletzt geoeffnete Fahrt
    boolean nurVerbindungen; String anker; int ankerRichtung;

    void ende(String paket) {
        meldungDa = false;
        if (kaufSeit > 0) { kaufSeit = 0; Punkt.toast(this, getString(R.string.kauf_unklar)); }
        was = -1; fragtNach = null; h.removeCallbacks(neu); faellig = 0;
        hell(false);
        zeilen = new ArrayList<>(); abbauSeit = android.os.SystemClock.uptimeMillis(); h.removeCallbacks(abbau); h.postDelayed(abbau, 300);
        if (paket == null) return;   // was als Naechstes kommt, startet der Aufrufer
        Intent i = getPackageManager().getLaunchIntentForPackage(paket);
        // SINGLE_TOP: Karten kommt so zurueck, wie es war, egal womit es geoeffnet wurde
        if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    void nachher(long ms) { h.removeCallbacks(neu); faellig = android.os.SystemClock.uptimeMillis() + ms; h.postDelayed(neu, ms); }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (was < 0) return;
        if (huelle != null && huelle.loch != null && e.getEventType() != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && faellig > android.os.SystemClock.uptimeMillis() + 80) { nachher(80); return; }   // vielleicht aufgelegt
        if (faellig == 0) nachher(250);   // steht schon ein Termin, bleibt er: eine laufende Animation schoebe ihn sonst endlos hinaus
    }

    // ---------------------------------------------------------------- Fenster

    /**
     * Vom Auftrag bis zum Verlassen liegt immer unser Fenster vor dem DB Navigator, und es wird dazwischen nie abgehaengt. Der
     * Bildschirm bleibt dabei hochkant, wie der DB Navigator ihn haben will; unsere Seiten stehen gedreht darin (Karte). Frueher
     * drehte er sich fuer die Liste: das kostete am MP02 jedes Mal Sekunden, und dabei sah man die Originalapp.
     */
    void anhaengen() {
        h.removeCallbacks(abbau); h.removeCallbacks(fort);
        if (geht) { geht = false; fokus(true); }
        if (huelle != null) return;
        liste = new Punkt.Liste(this) {
            final android.graphics.Paint pp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                super.onDraw(c);
                if (unterwegs) { float k = Punkt.scale(getContext()); Punkt.puls(c, pp, getWidth() / 2f, getHeight() / 2f, k); postInvalidateDelayed(50); }
            }
        };
        huelle = new Karte(this, liste);
        // Durchscheinend, obwohl alles schwarz ist: Hinter einem deckenden Fenster baut der DB Navigator den Code nicht auf
        lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
        ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(huelle, lp);
        huelle.requestFocus();
        tastatur(false);
    }
    /** Die Liste zeigen. */
    void hin() {
        anhaengen();
        if (haengt) return;
        zeilen = new ArrayList<>(); liste.set(zeilen, 0);   // OK darf nichts von vorher druecken
        huelle.zeigeCode(false); haengt = true; alt = "";
    }
    /** Die Fahrkarte zeigen: alles schwarz bis auf den Code. Solange seine Lage nicht feststeht, laeuft der Punkt. */
    void verdeckt() { anhaengen(); huelle.zeigeCode(true); haengt = false; alt = ""; }

    void weg() {
        h.removeCallbacks(abbau);
        if (huelle == null) return;
        zeilen = new ArrayList<>(); liste.set(zeilen, 0); unterwegs = false; huelle.zeigeCode(false); klein(); haengt = false; alt = "";
        long rest = RAHMEN - (android.os.SystemClock.uptimeMillis() - kleinSeit);
        h.removeCallbacks(fort);
        if (rest <= 0 && !fest()) { fort.run(); return; }
        if (!geht) { geht = true; fokus(false); }   // die Tasten gehoeren schon der naechsten App
        h.postDelayed(fort, Math.max(0, rest));
    }
    boolean geht;   // schwarz, bis der Rahmen der Lupe weg ist
    final Runnable fort = () -> fort();
    void fort() {
        if (huelle != null && fest() && geht) { fest(false); h.postDelayed(fort, 400); return; }   // dreht sich jetzt, noch hinter Schwarz
        geht = false;
        if (huelle == null) return;
        try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeViewImmediate(huelle); } catch (Exception ignored) { }
        huelle = null; haengt = false; alt = "";
        tastatur(true);
    }
    /** Erst gehen, wenn die naechste App wirklich da ist, sonst blitzt der DB Navigator auf. */
    long abbauSeit;
    final Runnable abbau = new Runnable() { @Override public void run() {
        AccessibilityNodeInfo w = fenster(); String q = w == null ? "" : s(w.getPackageName());
        if (was < 0 && (q.isEmpty() || q.equals(MainActivity.DB)) && android.os.SystemClock.uptimeMillis() - abbauSeit < 5000) { h.postDelayed(this, 150); return; }
        if (was < 0) { weg(); lauschen(false); }
    } };

    boolean fest() { return lp.screenOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; }
    void fest(boolean an) {
        if (huelle == null || an == fest()) return;
        lp.screenOrientation = an ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        ((WindowManager) getSystemService(WINDOW_SERVICE)).updateViewLayout(huelle, lp);
    }

    void fokus(boolean an) {
        if (huelle == null) return;
        if (an) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE; else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        ((WindowManager) getSystemService(WINDOW_SERVICE)).updateViewLayout(huelle, lp);
    }

    // ---------------------------------------------------------------- Lesen

    /** Der DB Navigator, wenn er vorn ist, sonst null: in anderen Apps wird weder gelesen noch gedrueckt oder gerollt. */
    AccessibilityNodeInfo vorn() { AccessibilityNodeInfo w = fenster(); return w != null && MainActivity.DB.equals(s(w.getPackageName())) ? w : null; }

    /** Vorderstes App-Fenster (die eigene Liste zaehlt nicht dazu). */
    AccessibilityNodeInfo fenster() {
        for (AccessibilityWindowInfo w : getWindows())
            if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) { AccessibilityNodeInfo r = w.getRoot(); if (r != null) return r; }
        return null;
    }

    static String s(CharSequence c) { return c == null ? "" : c.toString().replaceAll("\\s+", " ").trim(); }
    static String id(AccessibilityNodeInfo n) { String i = n.getViewIdResourceName(); return i == null ? "" : i.substring(i.indexOf('/') + 1); }

    static void text(AccessibilityNodeInfo n, List<String> l) {
        if (n == null) return;
        for (String t : new String[]{s(n.getText()), s(n.getContentDescription())}) if (!t.isEmpty() && !l.contains(t)) l.add(t);
        for (int i = 0; i < n.getChildCount(); i++) text(n.getChild(i), l);
    }
    static String alles(AccessibilityNodeInfo n) { List<String> l = new ArrayList<>(); text(n, l); return android.text.TextUtils.join(" · ", l); }

    static AccessibilityNodeInfo suche(AccessibilityNodeInfo n, String id) {
        if (n == null) return null;
        if (id(n).startsWith(id)) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo x = suche(n.getChild(i), id); if (x != null) return x; }
        return null;
    }
    static void alle(AccessibilityNodeInfo n, String id, List<AccessibilityNodeInfo> l) {
        if (n == null) return;
        if (id(n).startsWith(id)) l.add(n);
        for (int i = 0; i < n.getChildCount(); i++) alle(n.getChild(i), id, l);
    }
    static boolean code(AccessibilityNodeInfo n) {
        if (n == null) return false;
        if (n.isVisibleToUser() && CODE.matcher(id(n)).find()) return true;
        for (int i = 0; i < n.getChildCount(); i++) if (code(n.getChild(i))) return true;
        return false;
    }
    static boolean innen(AccessibilityNodeInfo n) {
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null && (c.isClickable() || c.isEditable() || innen(c))) return true; }
        return false;
    }

    static void sammeln(AccessibilityNodeInfo n, List<Ziel> l) {
        if (n == null) return;
        boolean k = n.isClickable() || n.isEditable();
        String eig = !s(n.getText()).isEmpty() ? s(n.getText()) : s(n.getContentDescription());
        if (n.isEditable() || k && !innen(n)) { String t = alles(n); if (!t.isEmpty()) l.add(new Ziel(n, t, n.isEditable())); return; }
        if (!eig.isEmpty()) l.add(new Ziel(k ? n : null, k ? alles(n) : eig, false));
        for (int i = 0; i < n.getChildCount(); i++) sammeln(n.getChild(i), l);
    }

    static final String LOESCHEN = " · (Löschen|Clear|Delete)$";   // kleines Kreuz im ausgefuellten Feld
    static final Pattern VERGANGEN = Pattern.compile("^(Vergangene|Previous) ");
    static final String[] REISEN = {"Reisen", "Journeys"};
    static final String[] REITER = {"Buchen", "Reisen", "Profil", "Booking", "Journeys", "Profile"};
    static boolean beginnt(String t, String... w) { for (String x : w) if (t.equalsIgnoreCase(x) || t.startsWith(x + " ·") || t.startsWith(x + ",")) return true; return false; }

    void lesen() {
        if (was < 0 || meldungDa) return;
        if (!startet && gesperrt()) { hell(false); weg(); return; }   // es geht mit dem Entsperren weiter
        if ((huelle == null || huelle.loch == null) && (unterwegs || huelle != null && huelle.zeigtCode && huelle.loch == null) && android.os.SystemClock.uptimeMillis() - geleert > 1500) {
            geleert = android.os.SystemClock.uptimeMillis(); lauschen(true);   // leert Androids Zwischenspeicher: nicht jeden Seitenwechsel meldet die Bahn
        }
        if (Vorhang.da != null && !startet) { nachher(200); return; }
        AccessibilityNodeInfo w = fenster();
        String paket = w == null ? "" : s(w.getPackageName());
        if (MainActivity.DB.equals(paket)) { if (startet) { startet = false; begonnenDb = android.os.SystemClock.uptimeMillis(); } }
        else if (startet) {
            if (seitBeginn() < (paket.isEmpty() || paket.equals(getPackageName()) ? 40000 : 8000)) {   // am MP02 steht der Bildschirm davor noch Sekunden da
                if (seitBeginn() > 4000 && !gesagt) { gesagt = true; sage(getString(R.string.startet)); }
                hin(); nachher(400); return;
            }
            ende(null); return;   // startet nicht, oder jemand hat aufgelegt
        }
        // Waehrend der Bildschirm dreht (DB Navigator hochkant, die Liste quer), gibt es kurz kein Fenster. Ginge die Liste
        // dann weg, drehte er zurueck und alles finge von vorn an: am MP02 endlos. Darum bis zu 6 s stehen bleiben.
        if (paket.isEmpty() && huelle != null && ohne++ < 40) { nachher(400); return; }
        if (!paket.isEmpty()) ohne = 0;
        if (!MainActivity.DB.equals(paket)) {
            if (tippt != null && paket.equals(getPackageName())) { tippenDa = true; if (!zurueck) weg(); return; }   // Eingabeseite offen
            if (fremd(paket)) { mehr = false; hin(); unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); if (!zurueckLaeuft && ++fremdVersuche % 3 == 1) { sage(getString(R.string.nur_browser)); zurueckTaste(); } nachher(900); return; }
            if (BuildDebug.AN) Log.i("BAHN", "weg: " + paket + " anm " + anmeldung + " kauf " + kaufSeit + " vers " + fremdVersuche);
            weg(); if (!paket.isEmpty()) hell(false); fragtNach = null; sucht = false; tippt = null; einsetzen = null;   // eine offene Rueckfrage gilt nur auf ihrer Seite
            if (paket.equals(getPackageName()) || paket.contains(".mp02.") || paket.contains("launcher")) { if (android.os.SystemClock.uptimeMillis() - gedrueckt > 3000 && gedrueckt > 0) ende(null); }
            return;
        }
        if (tippt != null) {   // zurueck von der Eingabeseite
            if (!zurueck && !tippenDa && android.os.SystemClock.uptimeMillis() - gedrueckt < 10000) { nachher(500); return; }   // sie startet noch
            if (einsetzen != null && !setzen(w)) {
                if (versuche++ < 12) { hin(); nachher(900); return; }   // hochkant (siehe hin): quer liegt das Feld oft ausserhalb des Bilds
                sage(getString(R.string.nicht_eingesetzt));
            }
            tippt = null; einsetzen = null; nachher(500);
        }
        if (!karteGedrueckt) {   // Ticket einer Fahrt
            if (code(w)) { zumTicket = 0; hell(true); verdeckt(); if (!bildDa) insBild(w); else if (steht) fensterchen(w); return; }
            if (bildDa) { bildDa = false; steht = false; bildVersuche = 0; hell(false); }
        }
        if (karteGedrueckt) {   // D-Ticket, BahnCard: ihre Seite zeigt den Code selbst
            if (suche(w, "TESTTAG_REISEN_LIST") != null) {
                if (seiteDa) { fertigGezeigt(); return; }   // wieder unter „Reisen“
            } else {
                seiteDa = true;
                if (code(w) || suche(w, "ticketbarcode") != null) {
                    if (!codeDa) { codeDa = true; hell(true); if (BuildDebug.AN) Log.i("BAHN", "Code nach " + (android.os.SystemClock.uptimeMillis() - begonnen) + " ms"); }
                    verdeckt(); if (!bildDa) insBild(w); else if (steht) fensterchen(w); return;
                }
                if (!codeDa) {   // laedt noch
                    if (android.os.SystemClock.uptimeMillis() - begonnenDb > 30000) { ersatz(); return; }
                    verdeckt(); nachher(400); return;
                }
                if (!kaufseite(w)) { verdeckt(); huelle.code(null); nachher(800); return; }
                karteGedrueckt = false; gesprungen = true; hell(false);   // von der Karte aus weitergegangen: wieder mit Liste und Rueckfrage
            }
        }
        List<Ziel> z = new ArrayList<>();
        sammeln(w, z);
        if (gedrueckt == 0) gedrueckt = android.os.SystemClock.uptimeMillis();
        // Reiter „Ticket“ einer Fahrt: Den Code baut der DB Navigator nur hochkant auf, also so lange nicht quer
        boolean reiter = false;
        if (suche(w, "reiseDetailsTabs") != null) for (Ziel x : z) if (x.n == null && beginnt(x.alles, "Ticket")) reiter = true;
        if (!reiter) aufTicket = 0; else if (aufTicket == 0) aufTicket = android.os.SystemClock.uptimeMillis();
        if (aufTicket > 0 && fragtNach == null) {
            if (android.os.SystemClock.uptimeMillis() - aufTicket < 15000) { hin(); unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(500); return; }
            aufTicket = -1;
        }
        hin();
        if (fragtNach != null || sucht) return;
        if (gleichTicket && suche(w, "reiseDetailsTabs") != null) { gleichTicket = false; zumTicket = android.os.SystemClock.uptimeMillis(); gedrueckt = 1; }
        if (zumTicket > 0) {   // den Reiter druecken, bis der Code da ist
            long seit = android.os.SystemClock.uptimeMillis() - zumTicket;
            if (seit > 25000) zumTicket = 0;
            else {
                if (android.os.SystemClock.uptimeMillis() - gedrueckt > 3000)
                    for (Ziel x : z) if (x.n != null && beginnt(x.alles, "Ticket")) { vonSelbst(x.n); break; }
                unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(500); return;
            }
        }
        if (suche(w, "TEST_TAG_BUCHUNGSBESTAETIGUNG") != null && Seiten.bestaetigt(alles(w))) { gekauft(z); return; }   // auch nach einem Neustart der App
        if (kaufSeit > 0 && kaufstand(w, z)) return;
        if (rueck != null) {   // Zurueck ueber Seiten, die Bahn nicht zeigt
            boolean da = rueck.equals("angebote") ? suche(w, "angebote_") != null : verbindungen(z) > 0;
            if (!da && rueckVersuche++ < 4) { unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); if (rueckVersuche % 2 == 1) zurueckTaste(); nachher(1300); return; }
            boolean an = rueck.equals("angebote"); rueck = null; unterwegs = false; liste.invalidate();
            if (da && an && !angebote.isEmpty()) { name = null; zahlungGedrueckt = false; zeigeAngebote(); return; }
        }
        if (checkin) for (Ziel x : z) if (Pattern.compile("Check-in.*(noch nicht m|not available yet|not yet|not possible yet)").matcher(x.alles).find()) {   // Meldung der Bahn: bestaetigen, sagen, zurueck zu den Fahrten
            for (Ziel y : z) if (y.n != null && y.alles.equals("OK")) { y.n.performAction(AccessibilityNodeInfo.ACTION_CLICK); break; }
            unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); sage(getString(R.string.checkin_frueh));
            h.postDelayed(() -> { if (checkin) { offen = null; zurueckTaste(); nachher(1200); } }, 1000); return;
        }
        AccessibilityNodeInfo tipp = tipp(w);   // „Wussten Sie schon?“ liegt nach dem Kauf ueber allem
        if (tipp != null && tippVersuche++ < 5) { tipp.performAction(AccessibilityNodeInfo.ACTION_CLICK); unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(1200); return; }
        boolean u = springen(w, z);
        if (BuildDebug.AN) { StringBuilder b = new StringBuilder(); for (Ziel x : z) b.append(x.n == null ? "" : "*").append(x.alles, 0, Math.min(40, x.alles.length())).append(" | "); Log.i("BAHN", "lesen " + u + " " + b); }
        if (u != unterwegs) { unterwegs = u; liste.invalidate(); }
        if (u) { zeige(new ArrayList<>(), null, 0); return; }
        // Eine Fahrt und die Stornierung oeffnen sich leer, nur mit ihrer Ueberschrift, und laden am MP02 oft ueber zehn Sekunden.
        // Das Ende meldet die Bahn nicht immer, dann liest Android aus seinem Zwischenspeicher; setServiceInfo (lauschen) leert ihn
        if (was == MainActivity.FAHRTEN && android.os.SystemClock.uptimeMillis() - gedrueckt < 30000 && suche(w, "reiseDetailsTabs") == null) {
            boolean kopf = false, inhalt = false;
            for (Ziel x : z) if (x.alles.matches("Reisedetails|Trip details|Journey details|Stornierung|Cancellation")) kopf = true; else if (!beginnt(x.alles, "Zurück", "Back", "Schließen", "Close")) inhalt = true;
            if (kopf && !inhalt) { lauschen(true); unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(700); return; }
        }
        hin();   // jetzt gibt es etwas zu lesen: quer
        if (was == MainActivity.FAHRTEN && (stornoSeit > 0 || suche(w, "rootViewStornoOption") != null) && storno(w, z)) return;
        if (leer < 2 && suche(w, "angebote_") != null && suche(w, "gewaehltes_angebot") == null) {   // Angebote: einmal ganz durchgehen
            if (!angebote.isEmpty() && !unterwegs) return;
            unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate();
            durchgehen(0);
            return;
        }
        // Die Pruefseite der Bahn kostet nichts und wiederholt nur, was gleich beim Kaufen steht: gleich weiter zur Zahlung
        AccessibilityNodeInfo zahlung = suche(w, "TESTTAG_PREISLASCHE_PRIMARY_BUTTON");
        if (name != null && gewaehlt != null && !zahlungGedrueckt && zahlung != null && Seiten.ZUR_ZAHLUNG.matcher(alles(zahlung)).find()) {
            AccessibilityNodeInfo g = suche(w, "TESTTAG_PREISLASCHE_GESAMTPREIS_PREIS"); String gp = g == null ? null : erstes(PREIS, alles(g));
            if (gp != null) preis = gp;   // es gilt der Gesamtpreis der Bahn
            zahlungGedrueckt = true; zahlseite = false; angaben = false; zahlSchritt = 0; zahlart = null;
            if (vonSelbst(zahlung)) { unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(1500); return; }
        }
        if (anker != null) {   // Frueher oder Spaeter laedt noch: Punkt, bis hinter dem alten Rand etwas dazugekommen ist
            List<Ziel> v = new ArrayList<>(); for (Ziel x : z) if (istVerbindung(x)) v.add(x);
            int a = -1; for (int i = 0; i < v.size(); i++) if (verbindung(v.get(i), null).text.equals(anker)) a = i;
            boolean neu = a >= 0 ? (ankerRichtung > 0 ? a < v.size() - 1 : a > 0) : !v.isEmpty();
            if (BuildDebug.AN) Log.i("BAHN", "Anker " + anker + " an " + a + " von " + v.size());
            if (!neu && android.os.SystemClock.uptimeMillis() - ankerSeit < 8000) { unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(500); return; }
        }
        // Zu manchen Verbindungen nennt die Bahn keinen Preis und bietet nichts an
        if (was == MainActivity.KAUF && gewaehlt != null && name == null && verbindungen(z) == 0 && suche(w, "verbindungsdetailsPrimaryActionBtn") == null && KEIN_PREIS.matcher(alles(w)).find()) {
            unterwegs = false; zeige(new ArrayList<>(), null, 0); liste.leer = getString(R.string.kein_angebot); liste.invalidate(); return;
        }
        // Zahlung: eine lange Seite, der Kaufknopf steht ganz unten. Hinunterrollen kostet nichts; gedrueckt wird erst nach der Rueckfrage
        if (name != null && zahlungGedrueckt && !angaben && kaufSeit == 0) {
            boolean knopf = false, naechster = false;
            for (Ziel x : z) {
                if (x.n != null && Seiten.KAUFKNOPF.matcher(x.alles).find()) knopf = true;
                if (naechster && x.n != null) { zahlart = Seiten.zahlart(x.alles).replace("Lastschrift", getString(R.string.lastschrift)); naechster = false; }
                if (x.n == null && x.alles.matches("Bezahlen mit|Pay with")) { zahlseite = true; naechster = true; }
            }
            if (zahlseite && !knopf && zahlSchritt++ < 25) {
                if (rollen(w, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) nachher(450); else nachher(900);
                unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); return;
            }
            unterwegs = false;
        }
        List<Punkt.Item> it = new ArrayList<>();
        nurVerbindungen = false;
        int trenner = seite(w, z, it);
        if (kaufSeit > 0) { Punkt.Item s = new Punkt.Item(getString(R.string.kauf_offen)); s.still = true; it.add(0, s); }
        // Kurze Seite mit wenigen Handlungen: wie Punkts Menue nur die Handlungen, die erste Textzeile als Titel darueber
        List<Punkt.Item> k = new ArrayList<>(); String titel = null;
        for (Punkt.Item i : it) if (i.tag != null) k.add(i); else if (titel == null && k.isEmpty()) titel = i.text;
        formular = false;   // Texte zwischen Feldern sind Hinweise („Bitte geben Sie …“) und bleiben stehen
        for (Punkt.Item i : k) if (i.tag instanceof Ziel && ((Ziel) i.tag).feld) formular = true;
        if (!formular && !k.isEmpty() && k.size() <= 4 && it.size() - k.size() <= 3 && suche(w, "TESTTAG_MEINE_REISEN_CONTENT_ROOT") == null && suche(w, "TESTTAG_PREISLASCHE") == null) {
            if (k.get(0).text.equals(titel)) titel = null;
            zeige(k, null, 0); liste.ueberschrift = titel == null && offen != null && suche(w, "reiseDetailsTabs") != null ? offen.nach + " · " + offen.tag : titel; liste.invalidate();
        } else zeige(it, null, trenner);
    }

    List<Ziel> ziele() { List<Ziel> z = new ArrayList<>(); sammeln(vorn(), z); return z; }
    static final Pattern KEIN_PREIS = Pattern.compile("Preisauskunft nicht möglich|price information (is )?not", Pattern.CASE_INSENSITIVE);
    static int verbindungen(List<Ziel> z) { int n = 0; for (Ziel x : z) if (istVerbindung(x)) n++; return n; }
    static boolean istVerbindung(Ziel x) { return x.n != null && Seiten.ab(x.alles) != null && Seiten.an(x.alles) != null; }

    /** Die Bahn hat bestaetigt: ihre Seite mit „Fertig“ schliessen und die neue Fahrt zeigen. */
    void gekauft(List<Ziel> z) {
        kaufSeit = 0; name = null; bedingungen = null;
        for (Ziel x : z) if (x.n != null && x.alles.matches("(?i)Fertig|Done")) { vonSelbst(x.n); break; }
        sage(getString(R.string.gekauft));
        if (was == MainActivity.KAUF) { neueFahrt = gewaehlt == null ? null : gewaehlt.text; vonKarten = true; }
        startet = false; auftrag(MainActivity.FAHRTEN); nachher(2000);
    }
    /** Nach dem Ja: Gekauft heisst es nur mit Auftragsnummer oder auf der Bestaetigungsseite der Bahn. true = die Rueckmeldung steht da oder es laeuft noch. */
    boolean kaufstand(AccessibilityNodeInfo w, List<Ziel> z) {
        long ms = android.os.SystemClock.uptimeMillis() - kaufSeit;
        boolean davor = suche(w, "angebote_") != null || suche(w, "TESTTAG_PREISLASCHE_PRIMARY_BUTTON") != null && Seiten.ZUR_ZAHLUNG.matcher(alles(suche(w, "TESTTAG_PREISLASCHE_PRIMARY_BUTTON"))).find();
        boolean knopf = false; for (Ziel x : z) if (x.n != null && Seiten.KAUFKNOPF.matcher(x.alles).find()) knopf = true;
        List<String> dazu = new ArrayList<>(); text(w, dazu); dazu.removeAll(vorKauf);   // was schon vor dem Ja dastand, sagt nichts ueber den Kauf
        int u = Seiten.urteil(android.text.TextUtils.join(" · ", dazu), davor, knopf, ms);
        if (u == Seiten.OFFEN) {
            nachher(1000);
            if (ms > 8000 && !knopf && !davor) return false;   // eine Freigabe oder Rueckfrage der Bahn: Seite zeigen, der Kauf bleibt offen
            unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); return true;
        }
        kaufSeit = 0; name = null; bedingungen = null;
        if (u == Seiten.GEKAUFT) { gekauft(z); return true; }
        unterwegs = false; faellig = 0; h.removeCallbacks(neu); meldungDa = true;
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(u == Seiten.NICHT ? R.string.nicht_gekauft : R.string.nicht_bestaetigt), u == Seiten.NICHT ? null : getString(R.string.unter_fahrten), ANSEHEN));
        it.add(new Punkt.Item(getString(R.string.trips), null, ZU_FAHRTEN));
        zeige(it, null, 0); liste.invalidate();
        return true;
    }
    void anfang(int noch) {
        if (noch > 0 && rollen(vorn(), AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) h.postDelayed(() -> anfang(noch - 1), 250);
        else { sucht = false; nachher(200); }
    }
    List<String> vorKauf = new ArrayList<>();
    boolean meldungDa;   // „Nicht gekauft“ bleibt stehen, bis jemand eine Taste drueckt

    /** Frueher und Spaeter stehen nicht als Zeilen da: hoch am ersten und runter am letzten Eintrag laedt sie. */
    void blaettern(int d) {
        List<Ziel> z = new ArrayList<>(); sammeln(vorn(), z);
        for (Ziel x : z) if (x.n != null && (d < 0 ? beginnt(x.alles, "Früher", "Earlier") : beginnt(x.alles, "Später", "Later"))) {
            anker = zeilen.get(d < 0 ? 0 : zeilen.size() - 1).text; ankerRichtung = d; ankerSeit = android.os.SystemClock.uptimeMillis();
            if (vonSelbst(x.n)) { unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); } else anker = null;
            return;
        }
    }
    long ankerSeit;
    String stornoFahrt; boolean geladen, zweites;   // eben stornierte Fahrt; Liste dafuer neu geholt; zweite Frage der Bahn beantwortet
    boolean stornoGefragt, abgelehnt;
    /** „Nein“ beim Stornieren: die Seite der Bahn schliessen, zurueck zur Fahrt. */
    void nichtStornieren() {
        fragtNach = null; stornoGefragt = false; abgelehnt = true; mehr = false; schalterDa = false;
        unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); zurueckTaste(); nachher(1300);
    }
    long stornoSeit; boolean schalterDa;   // wann „Ja“ zum Stornieren kam; der einzige Schalter der Seite ist umgelegt
    /** Seite „Stornierung“: was es zurueck gibt, bis wann und wohin. Ist nur eine Fahrkarte da, waehlt die App sie selbst; storniert wird erst nach der Rueckfrage. */
    long ohneStorno;
    boolean storno(AccessibilityNodeInfo w, List<Ziel> z) {
        long ms = android.os.SystemClock.uptimeMillis();
        if (stornoSeit > 0) {
            lauschen(true);
            if (Seiten.STORNIERT.matcher(alles(w)).find() && !Seiten.FEHLER.matcher(alles(w)).find()) {
                stornoSeit = 0; offen = null; mehr = false;
                for (Ziel x : z) if (x.n != null && x.alles.matches("(?i)Fertig|Done|Schließen|Close|OK")) { vonSelbst(x.n); break; }
                sage(getString(R.string.storniert));
                startet = false; auftrag(MainActivity.FAHRTEN); nachher(2500); return true;
            }
            if (Pattern.compile("nicht rückgängig|cannot be undone|can't be undone", Pattern.CASE_INSENSITIVE).matcher(alles(w)).find() && !zweites)
                for (Ziel x : z) if (x.n != null && x.alles.matches("(?i)Stornieren|Confirm cancellation|Cancel (booking|ticket|trip)|Yes")) {   // „Sind Sie sicher?“: das Ja kam schon
                    zweites = true; klick(x.n); unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(1000); return true;
                }
            if (zweites && suche(w, "TESTTAG_REISEN_LIST") != null) {   // die Bahn geht ohne Bestaetigung zur Liste: neu laden und nachsehen, ob die Fahrt fehlt
                stornoSeit = 0; String s = offen == null ? null : offen.schluessel();
                startet = false; auftrag(MainActivity.FAHRTEN); stornoFahrt = s; geladen = false; nachher(500); return true;
            }
            if (zweites && ms - stornoSeit < 30000) { unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(700); return true; }
            boolean knopf = false; for (Ziel x : z) if (x.n != null) knopf |= !beginnt(x.alles, "Schließen", "Close", "Zurück", "Back");
            if (ms - stornoSeit < 3000 || !knopf && ms - stornoSeit < 30000) { unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(800); return true; }
            stornoSeit = 0;
        }
        if (stornoSeit == 0 && suche(w, "stornoErrorContainer") != null && Pattern.compile("Stornierung nicht möglich|No cancellations|no cancellation options|cancellation (is )?not possible", Pattern.CASE_INSENSITIVE).matcher(alles(w)).find()) {   // etwa beim Sparpreis: sagen und zurueck zur Fahrt
            unterwegs = true; mehr = false; zeige(new ArrayList<>(), null, 0); liste.invalidate();
            if (ms - ohneStorno > 4000) {
                ohneStorno = ms; sage(getString(R.string.kein_storno));
                for (Ziel x : z) if (x.n != null && x.alles.matches("Zurück zur Reise|Back to (the )?(trip|journey)|Schließen|Close")) { AccessibilityNodeInfo n = x.n; h.postDelayed(() -> { n.performAction(AccessibilityNodeInfo.ACTION_CLICK); nachher(800); }, 1200); break; }
            }
            nachher(2200); return true;
        }
        List<AccessibilityNodeInfo> s = new ArrayList<>(), b = new ArrayList<>(), i = new ArrayList<>(), v = new ArrayList<>();
        alle(w, "stornoKonditionSwitch", s); alle(w, "stornoErstattungsbetrag", b); alle(w, "stornoKonditionDescription", i); alle(w, "stornoHeaderFromTo", v);
        Ziel knopf = null; for (Ziel x : z) if (x.n != null && x.alles.matches("(?i)Stornieren|Jetzt stornieren|Confirm cancellation|Cancel now")) knopf = x;
        if (s.isEmpty() || knopf == null) return false;
        if (s.size() == 1 && !s.get(0).isChecked() && !schalterDa) {
            schalterDa = true; s.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK); lauschen(true);
            unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(1200); return true;
        }
        String zurueck = null; for (AccessibilityNodeInfo x : b) if (erstes(PREIS, alles(x)) != null) zurueck = erstes(PREIS, alles(x));
        if (s.size() == 1) {   // nur eins zu stornieren: gleich fragen, mit dem Betrag, der zurueckkommt
            if (abgelehnt) { unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(700); return true; }   // die Seite geht gerade zu
            unterwegs = false; fragtNach = knopf; stornoGefragt = true; gefragtPreise = preise();
            List<Punkt.Item> jn = new ArrayList<>(); jn.add(new Punkt.Item(getString(R.string.nein))); jn.add(new Punkt.Item(getString(R.string.ja)));
            zeige(jn, zurueck == null ? getString(R.string.storno_frage) : getString(R.string.storno_betrag, zurueck), 0); liste.invalidate();
            return true;
        }
        List<Punkt.Item> it = new ArrayList<>();
        if (s.size() > 1) for (Ziel x : z) if (x.n != null && id(x.n).startsWith("stornoKonditionSwitch"))
            it.add(new Punkt.Item(x.alles.replaceFirst("^.*?(Leistungen zu |services for )", ""), getString(x.n.isChecked() ? R.string.wird_storniert : R.string.bleibt), x));
        Punkt.Item m = new Punkt.Item(getString(R.string.stornieren), zurueck == null ? null : getString(R.string.erstattung, zurueck), knopf);
        if (!v.isEmpty()) m.ueber = alles(v.get(0)).replace(" - ", " – ");
        it.add(m);
        for (AccessibilityNodeInfo x : i) { String f = Seiten.stornofrist(alles(x)); if (f != null) it.add(new Punkt.Item(getString(R.string.frei_bis, f))); else if (alles(x).length() > 0) it.add(new Punkt.Item(alles(x))); }
        unterwegs = false; zeige(it, null, 0); liste.invalidate();
        return true;
    }
    long zumTicket;   // wann „Ticket“ gewaehlt wurde, 0 = nicht unterwegs dorthin
    int tippVersuche;
    /** Der Schliessen-Knopf eines Tipps der Bahn (tutorial_…_close_icon), null = keiner da. */
    static AccessibilityNodeInfo tipp(AccessibilityNodeInfo w) {
        List<AccessibilityNodeInfo> l = new ArrayList<>(); alle(w, "tutorial_", l);
        AccessibilityNodeInfo n = null; for (AccessibilityNodeInfo x : l) if (id(x).endsWith("_close_icon")) n = x;
        for (int i = 0; n != null && !n.isClickable() && i < 4; i++) n = n.getParent();
        return n != null && n.isClickable() ? n : null;
    }
    void zurueckTaste() {   // geht an das Fenster mit dem Fokus: unseres gibt ihn kurz ab. Am MP02 dauert das unterschiedlich lange
        if (zurueckLaeuft) return;
        zurueckLaeuft = true; fokus(false); h.postDelayed(() -> zurueckTaste(80), 100);
    }
    boolean zurueckLaeuft;
    void zurueckTaste(int noch) {
        boolean frei = false, wir = false;
        for (AccessibilityWindowInfo x : getWindows()) if (x.isFocused()) { if (x.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) frei = true; else if (x.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) wir = true; }
        if (!frei && noch > 0) { h.postDelayed(() -> zurueckTaste(noch - 1), 60); return; }
        if (BuildDebug.AN) Log.i("BAHN", "Zurueck frei " + frei + " wir " + wir + " noch " + noch);
        zurueckLaeuft = false;
        if (!frei && wir) { fokus(true); return; }   // sonst traefe die Taste unser eigenes Fenster
        h.postDelayed(() -> { performGlobalAction(GLOBAL_ACTION_BACK); h.postDelayed(() -> fokus(true), 400); }, 60);
    }

    /** Erster Schritt eines Auftrags: Reiter oder Verbindung ansteuern. true = unterwegs, noch nichts zeigen. */
    boolean springen(AccessibilityNodeInfo w, List<Ziel> z) {
        if (gesprungen) return false;
        if (was == MainActivity.KAUF) {
            if (suche(w, "angebote_") != null) { gesprungen = true; return false; }   // bei Verbundtarifen fuellt ein Hinweis erst den ganzen Bildschirm
            AccessibilityNodeInfo b = suche(w, "verbindungsdetailsPrimaryActionBtn");
            if (b != null) { if (!vonSelbst(b)) { gesprungen = true; return false; } return true; }
            Ziel treffer = null; int n = 0, verb = 0;
            for (Ziel x : z) if (x.n != null && Seiten.ab(x.alles) != null) { verb++; if (Seiten.ab(x.alles).equals(abfahrt)) { treffer = x; n++; } }
            if (n > 1 && ankunft != null) {   // mehrere fahren gleichzeitig ab: dann entscheidet die Ankunft
                Ziel genau = null; int m = 0;
                for (Ziel x : z) if (istVerbindung(x) && Seiten.ab(x.alles).equals(abfahrt) && Seiten.an(x.alles).equals(ankunft)) { genau = x; m++; }
                if (m == 1) { treffer = genau; n = 1; }
            }
            if (n == 1) { merken(treffer); if (vonSelbst(treffer.n)) return true; gesprungen = true; return false; }
            if (verb > 0 && ++geblaettert < 4 && rollen(w, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) { nachher(400); return true; }
            if (verb > 0) { gesprungen = true; return false; }   // nicht eindeutig: selbst waehlen
            if (KEIN_PREIS.matcher(alles(w)).find()) { gesprungen = true; return false; }
            nachher(1000);
            return android.os.SystemClock.uptimeMillis() - gedrueckt < 15000;   // laedt noch; danach zeigen, was da steht
        }
        // Von einem Ticketkauf liegt noch die uebergebene Verbindung offen, ohne Reiter: erst schliessen
        AccessibilityNodeInfo zu = suche(w, "deepLinkHeaderCloseButton");
        if (zu != null && geblaettert++ < 3 && vonSelbst(zu)) return true;
        if (was == MainActivity.DTICKET || was == MainActivity.BAHNCARD) return karte(w, z);
        for (Ziel x : z) if (beginnt(x.alles, REISEN)) {
            if (x.n != null && !x.n.isSelected()) { if (vonSelbst(x.n)) return true; gesprungen = true; return false; }
            if (was != MainActivity.FAHRTEN) { gesprungen = true; return false; }
            AccessibilityNodeInfo l = suche(w, "TESTTAG_REISEN_LIST");
            if (stornoFahrt != null) {
                if (!geladen) { geladen = true; Intent n = getPackageManager().getLaunchIntentForPackage(MainActivity.DB); if (n != null) startActivity(n.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)); begonnenDb = android.os.SystemClock.uptimeMillis(); nachher(1500); return true; }
                if (!Pattern.compile("(Jetzt|Now|Just) ?(aktualisiert|updated)|updated (just )?now", Pattern.CASE_INSENSITIVE).matcher(alles(w)).find() && android.os.SystemClock.uptimeMillis() - begonnenDb < 15000) { nachher(700); return true; }
            }
            // Die Liste kommt erst nach dem Laden, und beim Laden baut die Bahn sie neu: so lange nicht anfangen
            if ((l == null || LAEDT.matcher(alles(w)).find()) && android.os.SystemClock.uptimeMillis() - begonnenDb < (l == null && suche(w, "dbSystemError") != null ? 6000 : 20000)) { nachher(500); return true; }
            if (l != null && !oben) { if (!hoch(l)) { nachher(800); return true; } oben = true; }
            // Im Bild steht immer nur etwa eine Fahrt: einmal ganz durchgehen
            boolean ende = false;
            if (gleich != null) for (Ziel v : z) {
                Seiten.Fahrt f = v.n == null ? null : Seiten.fahrt(v.alles);
                if (f != null && f.schluessel().equals(gleich.schluessel()) && vonSelbst(v.n)) { offen = f; gleich = null; gleichTicket = true; gesprungen = true; nachher(700); return true; }
            }
            for (Ziel v : z) { Seiten.Fahrt f = v.n == null ? null : Seiten.fahrt(v.alles); if (f != null) reisen.put(f.schluessel(), f); if (VERGANGEN.matcher(v.alles).find()) ende = vergangene = true; }
            if (BuildDebug.AN) Log.i("BAHN", "Fahrten bisher " + reisen.size() + " nach " + geblaettert);
            if (l != null && !ende && geblaettert++ < 40 && rollen(l, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) { nachher(350); return true; }
            if (stornoFahrt != null) { sage(getString(reisen.containsKey(stornoFahrt) ? R.string.storno_unklar : R.string.storniert)); if (!reisen.containsKey(stornoFahrt)) offen = null; stornoFahrt = null; }
            gesprungen = true; return false;
        }
        return false;
    }

    /** Mit sechs schnellen Wischen nach oben; einzelne Rollschritte dauern von weit unten Sekunden. true = oben bei den Karten. */
    boolean hoch(AccessibilityNodeInfo l) {
        if (suche(l, "TESTTAG_MEINE_REISEN_ZEITKARTEN_UND_ABOS_PAGER") != null) return true;
        if (++schwung > 6) return !l.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);   // keine Karten im Konto
        schwung(l);
        nachher(800);
        return false;
    }
    /** Sechs schnelle Wische in einer Geste. */
    void schwung(AccessibilityNodeInfo l) {
        android.graphics.Rect r = new android.graphics.Rect(); l.getBoundsInScreen(r);
        android.graphics.Path weg = new android.graphics.Path(); weg.moveTo(r.centerX(), r.top + 15); weg.lineTo(r.centerX(), r.bottom - 5);
        android.accessibilityservice.GestureDescription.Builder g = new android.accessibilityservice.GestureDescription.Builder();
        for (int i = 0; i < 6; i++) g.addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(weg, i * 100, 70));
        dispatchGesture(g.build(), null, null);
    }
    static final Pattern LAEDT = Pattern.compile("\\d+ ?% (geladen|loaded)");
    final java.util.LinkedHashMap<String, Seiten.Fahrt> reisen = new java.util.LinkedHashMap<>(); boolean vergangene;
    /** Zur gewaehlten Fahrt: erst ganz nach oben, dann Stueck fuer Stueck, und oeffnen. */
    void zurFahrt(String schluessel, int noch, boolean runter) {
        if (!sucht || was != MainActivity.FAHRTEN) return;
        AccessibilityNodeInfo w = vorn(), l = suche(w, "TESTTAG_REISEN_LIST");
        List<Ziel> z = new ArrayList<>(); sammeln(l, z);
        for (Ziel x : z) if (x.n != null) { Seiten.Fahrt f = Seiten.fahrt(x.alles); if (f != null && f.schluessel().equals(schluessel)) { sucht = false; if (!vonSelbst(x.n)) nachher(0); return; } }
        if (l == null || noch <= 0) { sucht = false; nachher(0); return; }
        boolean da = runter || suche(l, "TESTTAG_MEINE_REISEN_ZEITKARTEN_UND_ABOS_PAGER") != null || noch < 34;
        if (!da) schwung(l); else rollen(l, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        h.postDelayed(() -> zurFahrt(schluessel, noch - 1, da), da ? 350 : 800);
    }
    /** D-Ticket und BahnCard liegen unter „Reisen“ ganz oben nebeneinander: Karte suchen, dabei seitlich blaettern, und oeffnen.
     *  Der Code steht dann im DB Navigator selbst, auch ohne Netz. Findet sich nichts, kommt die Kopie aus Tickets. */
    final java.util.Set<String> ungueltig = new java.util.HashSet<>();   // Karten, die gerade nicht gelten
    String gedrueckteKarte = "";
    /** Die gezeigte Karte gilt jetzt nicht: zurueck und die naechste suchen. */
    void naechsteKarte() {
        huelle.code(null); bildDa = false; steht = false; bildVersuche = 0; hell(false);
        karteGedrueckt = false; seiteDa = false; codeDa = false; blatt = 0; leere = 0; hochVersuche = 0; begonnenDb = android.os.SystemClock.uptimeMillis();
        zurueckTaste(); nachher(1500);
    }
    int geklappt, tiefer; static final Pattern TAG = Pattern.compile("^\\p{L}{2,3}\\.?,? \\d{1,2}\\.? \\p{L}|^(Heute|Morgen|Today|Tomorrow)\\b");
    int hochVersuche;
    boolean karte(AccessibilityNodeInfo w, List<Ziel> z) {
        nachher(400);
        if (android.os.SystemClock.uptimeMillis() - begonnenDb > 45000) { ersatz(); return true; }   // ohne Netz versucht die Bahn erst gut zehn Sekunden zu laden
        if (karteGedrueckt) return true;   // Seite mit dem Code laedt
        AccessibilityNodeInfo liste = suche(w, "TESTTAG_REISEN_LIST");
        if (liste == null) {
            for (Ziel x : z) if (x.n != null && beginnt(x.alles, REISEN) && !x.n.isSelected()) { vonSelbst(x.n); return true; }
            return true;
        }
        Pattern wort = Pattern.compile(was == MainActivity.DTICKET ? "^(Deutschland-?\\s?Ticket|D-Ticket)" : "^BahnCard \\d", Pattern.CASE_INSENSITIVE);
        for (Ziel x : z) {
            bahncard(x.alles);
            if (x.n != null && wort.matcher(x.alles).find() && !ungueltig.contains(id(x.n)) && vonSelbst(x.n)) { karteGedrueckt = true; gedrueckteKarte = id(x.n); return true; }
        }
        if (hochVersuche++ < 8 && liste.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) { begonnenDb = Math.max(begonnenDb, android.os.SystemClock.uptimeMillis() - 20000); return true; }   // sonst steckt der Name der Karte noch ueber dem Rand
        hochVersuche = 8;
        AccessibilityNodeInfo nebeneinander = suche(w, "TESTTAG_MEINE_REISEN_ZEITKARTEN_UND_ABOS_PAGER");
        if (nebeneinander != null) {
            // Nach dem Kaltstart ist das Karussell erst leer: warten, nicht blaettern. Sonst laeuft die Suche an der Karte vorbei
            if (alles(nebeneinander).isEmpty()) {   // oder die Karte liegt fast ganz unter dem Rand (BahnCard): ein Stueck hoch
                android.graphics.Rect f = new android.graphics.Rect(), u = new android.graphics.Rect(); nebeneinander.getBoundsInScreen(f); liste.getBoundsInScreen(u);
                boolean unterRand = Math.min(f.bottom, u.bottom) - f.top < 40;
                if (++leere >= (unterRand ? 1 : blatt > 0 ? 2 : 15) && runter < 4) { leere = 0; runter++; wische(liste, 70); nachher(900); }
                return true;
            }
            leere = 0;
            if (blatt++ < 12) nebeneinander.performAction(blatt <= 6 ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            else ersatz();
        } else {
            AccessibilityNodeInfo kopf = null; String danach = null;
            for (Ziel x : z) if (kopf != null && danach == null) danach = x.alles; else if (x.n != null && x.alles.matches("BahnCards, (Zeitkarten|season tickets).*")) kopf = x.n;
            if (kopf == null) hoch(liste);
            // Folgt auf die Ueberschrift gleich der Tag einer Fahrt, ist der Abschnitt zugeklappt: aufklappen
            else if (danach != null && TAG.matcher(danach).find()) { if (geklappt++ < 3) { vonSelbst(kopf); nachher(1500); } }
            else if (tiefer < 6) { tiefer++; wische(liste, 60); nachher(700); }   // sonst liegen die Karten unter dem Rand
        }
        return true;
    }
    /** Der Code steht im DB Navigator halb unter dem Rand. Er soll genau in der Mitte stehen: wischen, nachmessen, nachbessern.
     *  „Ganz zeigen“ und seitenweises Rollen treffen hier nicht (Webseite in einer rollenden Seite). */
    void insBild(AccessibilityNodeInfo w) {
        AccessibilityNodeInfo c = knoten(w);
        if (c == null && ++bildVersuche < 20) { nachher(300); return; }   // laedt noch
        bildDa = true; bildVersuche = 0;
        h.removeCallbacks(mitte); h.postDelayed(mitte, 500);
    }
    static AccessibilityNodeInfo knoten(AccessibilityNodeInfo w) { AccessibilityNodeInfo c = suche(w, "ticketbarcode"); return c != null ? c : codeKnoten(w); }
    /** Bis wohin die Seite von oben verdeckt ist: durch den Rahmen, in dem sie rollt, und durch Kopfzeilen, die die Bahn ueber den
     *  Code legt (BahnCard, Verbundtickets). Der Code meldet seine Lage auch dann, wenn er darunter steckt. */
    static int verdecktBis(AccessibilityNodeInfo w, AccessibilityNodeInfo c, int hoehe) {
        int oben = 0; android.graphics.Rect a = new android.graphics.Rect();
        for (AccessibilityNodeInfo p = c.getParent(); p != null; p = p.getParent()) if (s(p.getClassName()).endsWith("ScrollView")) {
            p.getBoundsInScreen(a); if (a.top < hoehe / 2) oben = Math.max(oben, a.top);
        }
        List<AccessibilityNodeInfo> k = new ArrayList<>(); koepfe(w, k);
        for (AccessibilityNodeInfo n : k) { n.getBoundsInScreen(a); if (BuildDebug.AN) Log.i("BAHN", "Kopf " + id(n) + " " + a.toShortString()); if (a.height() > 0 && a.width() > 60 && a.top < hoehe / 2) oben = Math.max(oben, a.bottom); }
        return oben;
    }
    static final Pattern KOPF = Pattern.compile("^(ticketHeader|ticketVerbundHeader|movasHeaderComposeView)$");   // ihr Schatten (ticketHeaderShadow) ist fast weiss und stoert den Code nicht
    static void koepfe(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> l) {
        if (n == null) return;
        if (n.isVisibleToUser() && KOPF.matcher(id(n)).find()) l.add(n);
        for (int i = 0; i < n.getChildCount(); i++) koepfe(n.getChild(i), l);
    }
    /** Lage des Codes, wenn er ganz und unverdeckt im Bild steht, sonst null. */
    static android.graphics.Rect ganz(AccessibilityNodeInfo w, AccessibilityNodeInfo c, android.graphics.Point g) {
        android.graphics.Rect r = new android.graphics.Rect(); c.refresh(); c.getBoundsInScreen(r);
        boolean da = r.width() >= 40 && Math.abs(r.width() - r.height()) <= r.width() / 8 && r.left >= 0 && r.right <= g.x && r.bottom <= g.y && r.top >= verdecktBis(w, c, g.y);
        return da ? r : null;
    }
    android.graphics.Point bildschirm() { android.graphics.Point g = new android.graphics.Point(); ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealSize(g); return g; }
    boolean steht;   // der Code ist in die Mitte geschoben
    static AccessibilityNodeInfo codeKnoten(AccessibilityNodeInfo n) {
        if (n == null) return null;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo x = codeKnoten(n.getChild(i)); if (x != null) return x; }
        return n.isVisibleToUser() && CODE.matcher(id(n)).find() ? n : null;
    }
    /** Die Oeffnung im schwarzen Bild genau auf den Code setzen, dazu Tag, Zeit und Ziel. Steht er nicht mehr ganz da, neu ausrichten. */
    void fensterchen(AccessibilityNodeInfo w) {
        if (huelle == null || haengt) return;
        nachher(1200);   // die Seite kann nachladen oder sich verschieben: dranbleiben
        AccessibilityNodeInfo c = knoten(w); android.graphics.Point g = bildschirm();
        if (lupe != 1 && huelle.loch != null) {   // Webseiten melden ihre Lage unvergroessert, alles andere vergroessert: eins von beiden muss noch stimmen
            android.graphics.Rect r = new android.graphics.Rect(), b = huelle.loch; if (c != null) { c.refresh(); c.getBoundsInScreen(r); }
            boolean roh = Math.abs(r.left - b.left) <= 2 && Math.abs(r.top - b.top) <= 2;
            boolean gross = Math.abs((r.left - g.x / 2f) / lupe + lupeX - b.left) <= 2 && Math.abs((r.top - g.y / 2f) / lupe + lupeY - b.top) <= 2;
            if (BuildDebug.AN) Log.i("BAHN", "Lage " + r.toShortString() + " Loch " + b.toShortString() + " roh " + roh + " gross " + gross);
            if (roh || gross) {   // Android setzt die Lupe bei jedem Seitenwechsel zurueck: wieder herstellen
                float ist = getMagnificationController().getScale();
                if (Math.abs(ist - lupe) > 0.01f && huelle.liste == null) { if (BuildDebug.AN) Log.i("BAHN", "Lupe war weg: " + ist); lupe = 1; gross(new android.graphics.Rect(b)); }
                return;
            }
            huelle.code(null); steht = false; bildDa = false; bildVersuche = 0; nachher(300); return;   // verschoben: neu ausrichten
        }
        android.graphics.Rect a = c == null ? null : ganz(w, c, g);
        if (a == null) { huelle.code(null); steht = false; bildDa = false; bildVersuche = 0; insBild(w); return; }
        if (huelle.liste != null) return;   // gerade die Angaben
        huelle.angaben.clear();
        if (was == MainActivity.FAHRTEN && offen != null) { huelle.angaben.add(offen.nach); huelle.angaben.add(offen.tag + (offen.zeiten == null ? "" : " · " + offen.zeiten)); }
        AccessibilityNodeInfo k = suche(w, "ticketWebViewContainer"); List<String> l = new ArrayList<>(); text(k == null ? w : k, l);
        if (karteGedrueckt) {   // zum Monatswechsel stehen zwei D-Tickets nebeneinander: nur eines zeigen, das jetzt gilt
            int g0 = Seiten.gueltig(l, java.time.LocalDateTime.now());
            if (BuildDebug.AN) Log.i("BAHN", "gueltig " + g0 + " " + gedrueckteKarte);
            if (g0 != 0) { ungueltig.add(gedrueckteKarte); naechsteKarte(); return; }
        }
        for (String x : l) if (x.length() > 1 && x.length() < 200 && !CODE.matcher(x).find() && !x.matches("Zurück|Schließen|Back|Close|Weitere Optionen|(?i:other options|further options)|Reisedetails|Trip details|Reiseplan|Itinerary|Ticket|BahnCard|Nach oben|Navigate up") && !beginnt(x, REITER)) huelle.angaben.add(x.replaceAll("(?<!Bahn)(?<=\\p{Ll})(?=\\p{Lu})", " "));
        huelle.code(a); gross(a);
    }
    /** Zurueck von der Fahrkarte: bei einer Fahrt auf ihr Menue, sonst schliesst der DB Navigator die Karte. */
    void karteZurueck() {
        huelle.code(null); bildDa = false; steht = false; bildVersuche = 0; hell(false);
        if (!karteGedrueckt) for (Ziel x : ziele()) if (x.n != null && beginnt(x.alles, "Reiseplan", "Itinerary", "Journey")) { hin(); unterwegs = true; liste.invalidate(); vonSelbst(x.n); return; }
        zurueckTaste(); nachher(1200);
    }
    static final int MAXBROWSER = 3; int fremdVersuche; boolean anmeldung;
    /** Der DB Navigator hat eine Webseite oder ein Dokument in einer anderen App geoeffnet. Das ist nur zum Anmelden und zum Bezahlen gewollt. */
    boolean fremd(String paket) {
        if (paket.isEmpty() || anmeldung || kaufSeit > 0 || was < 0 || fremdVersuche >= MAXBROWSER * 3 || paket.equals(getPackageName()) || paket.contains(".mp02.")) return false;
        if (paket.equals("android")) return true;   // Auswahl „Oeffnen mit“
        for (Intent i : new Intent[]{new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.org")), new Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse("content://x/y"), "application/pdf")})
            for (android.content.pm.ResolveInfo q : getPackageManager().queryIntentActivities(i, android.content.pm.PackageManager.MATCH_ALL)) if (paket.equals(q.activityInfo.packageName)) return true;
        return false;
    }
    static final int LUFT = 8;   // Punkte, die um den vergroesserten Code frei bleiben: aussen zeichnet Android beim Vergroessern 4 Punkte orange
    float lupe = 1, lupeX, lupeY;
    /**
     * Den Code so gross zeigen, wie der Bildschirm ist. Der DB Navigator zeichnet ihn am MP02 mit 1,9 Punkten je Kaestchen, das sind
     * 0,25 mm; fuer den Ausdruck verlangt ERA TD B.12 (V2.0, S. 38) mindestens 0,38 mm. Androids Bildschirmlupe vergroessert das ganze
     * Bild samt unserem Fenster, die Oeffnung bleibt also passend.
     */
    void gross(android.graphics.Rect a) {
        android.graphics.Point g = bildschirm();
        float s = Math.min(8, (Math.min(g.x, g.y) - 2f * LUFT) / Math.max(a.width(), a.height()));
        if (s < 1.02f || g.y > 400) return;
        lupeX = Math.max(g.x / 2f / s, Math.min(g.x - g.x / 2f / s, a.exactCenterX())); lupeY = Math.max(g.y / 2f / s, Math.min(g.y - g.y / 2f / s, a.exactCenterY()));
        MagnificationController m = getMagnificationController();
        h.removeCallbacks(lupeAus); fest(true);
        m.setScale(s, false); m.setCenter(lupeX, lupeY, false);   // ihre Rueckgabe heisst nur, ob sich etwas geaendert hat
        if (Math.abs(m.getScale() - s) < 0.01f) { lupe = s; lupeX = m.getCenterX(); lupeY = m.getCenterY(); } else { lupe = 1; m.reset(false); }
        if (BuildDebug.AN) Log.i("BAHN", "Lupe " + lupe + " um " + lupeX + "," + lupeY + " fuer " + a);
    }
    /** Android malt um das vergroesserte Bild einen orangeroten Rahmen und blendet ihn nach dem Ausschalten noch eine halbe Sekunde aus.
     *  Beim Auflegen drehte er sich sichtbar mit: Android nimmt das Bild zum Drehen schon mit der Taste auf. Darum haelt unser Fenster den
     *  Bildschirm hochkant, solange der Code gross ist, bleibt danach schwarz davor und gibt das Drehen erst frei, wenn der Rahmen weg ist. */
    static final long RAHMEN = 650;
    long kleinSeit = -RAHMEN;
    final Runnable lupeAus = () -> getMagnificationController().reset(false);
    void klein() { if (lupe != 1) { lupe = 1; kleinSeit = android.os.SystemClock.uptimeMillis(); h.postDelayed(lupeAus, 50); } }   // erst ist das Loch zu
    final Runnable mitte = this::mitte;
    void mitte() {
        if (huelle == null) return;
        AccessibilityNodeInfo w = vorn(), c = knoten(w); android.graphics.Point g = bildschirm();
        if (!bildDa || was < 0 || w == null) return;
        if (c == null) { bildDa = false; nachher(500); return; }
        android.graphics.Rect r = new android.graphics.Rect(); c.refresh(); c.getBoundsInScreen(r);
        int oben = verdecktBis(w, c, g.y), halb = r.height() / 2, rand = 4;
        boolean passt = r.height() + 2 <= g.y - oben;
        if (r.height() + 2 * rand > g.y - oben || oben + rand + halb > g.y / 2) rand = 1;   // unter der Kopfzeile so hoch wie moeglich
        int weit = r.centerY() - Math.max(oben + rand + halb, Math.min(g.y - rand - halb, g.y / 2));   // Mitte des Bildschirms, sonst so nah daran, wie es geht
        if (BuildDebug.AN) Log.i("BAHN", "Mitte " + r + " verdeckt bis " + oben + " noch " + weit);
        if (!passt && r.height() > 40) { huelle.sage(getString(R.string.code_zu_gross)); if (bildVersuche++ < 3) h.postDelayed(mitte, 2500); return; }
        boolean da = ganz(w, c, g) != null;
        if (da && (Math.abs(weit) <= 2 || g.y > 400 || bildVersuche >= 5)) { steht = true; fensterchen(w); return; }
        if (++bildVersuche > 15) { bildVersuche = 0; nachher(1000); bildDa = false; return; }
        wische(c, weit, oben);
        h.postDelayed(mitte, 1000);
    }
    void schiebe(int weit) {
        android.graphics.Point g = new android.graphics.Point(); ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealSize(g);
        android.graphics.Path weg = new android.graphics.Path(); weg.moveTo(g.x / 2f, g.y / 2f + weit / 2f + Math.signum(weit) * 4); weg.lineTo(g.x / 2f, g.y / 2f - weit / 2f - Math.signum(weit) * 4);
        dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
            .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(weg, 0, 400)).build(), null, null);
    }
    /** Langsam wischen, sodass der Inhalt um so viele Pixel hochrueckt (negativ: hinunter). Tippt nichts an. */
    void wische(AccessibilityNodeInfo in, int weit) { wische(in, weit, 0); }
    void wische(AccessibilityNodeInfo in, int weit, int oben) {
        android.graphics.Rect r = new android.graphics.Rect(); in.getBoundsInScreen(r);
        android.graphics.Point g = new android.graphics.Point(); ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealSize(g);
        float unten = Math.min(g.y * 0.85f, r.bottom - 10), a = weit > 0 ? unten : Math.max(g.y * 0.4f, oben + 15), strecke = weit + Math.signum(weit) * android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        android.graphics.Path weg = new android.graphics.Path(); weg.moveTo(g.x / 2f, a); weg.lineTo(g.x / 2f, Math.max(60, a - strecke));
        dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
            .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(weg, 0, 500)).build(), null, null);
    }
    boolean checkin, checkinGedrueckt;   // Komfort Check-in: erst die Fahrt waehlen
    static final Pattern ZUG = Pattern.compile("^(?:mit|with) ([^·,]+?)(?: nach | to |,)");
    boolean ausFahrt;   // BahnCard aus dem Menue einer Fahrt: Zurueck fuehrt wieder zu den Fahrten
    /** Den DB Navigator auf seine Startseite holen; er liegt schon vorn. */
    void neuOeffnen() {
        Intent n = getPackageManager().getLaunchIntentForPackage(MainActivity.DB);
        if (n != null) startActivity(n.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        nachher(800);
    }
    Seiten.Fahrt zurueckZu;   // mit Punkt vom Ticket dieser Fahrt zur BahnCard: Punkt oder Zurueck fuehrt wieder zum Ticket
    Seiten.Fahrt gleich;      // diese Fahrt oeffnen und gleich ihr Ticket zeigen
    boolean gleichTicket;
    java.util.LinkedHashMap<String, Seiten.Fahrt> gemerkt; boolean gemerktVergangene;
    /** Punkt, waehrend ein Code zu sehen ist. false = nichts zu wechseln. */
    boolean wechseln() {
        if (was == MainActivity.BAHNCARD && zurueckZu != null) { karteZurueck(); return true; }
        if (was != MainActivity.FAHRTEN || offen == null) return false;
        Seiten.Fahrt f = offen; java.util.LinkedHashMap<String, Seiten.Fahrt> alle = new java.util.LinkedHashMap<>(reisen); boolean v = vergangene;
        auftrag(MainActivity.BAHNCARD); ausFahrt = true; zurueckZu = f; gemerkt = alle; gemerktVergangene = v;
        hin(); unterwegs = true; liste.invalidate(); neuOeffnen();
        return true;
    }
    void fertigGezeigt() {
        if (zurueckZu != null) {
            Seiten.Fahrt f = zurueckZu; java.util.LinkedHashMap<String, Seiten.Fahrt> alle = gemerkt; boolean v = gemerktVergangene;
            auftrag(MainActivity.FAHRTEN); gleich = f; reisen.putAll(alle); vergangene = v;
            hin(); unterwegs = true; liste.invalidate(); neuOeffnen(); return;
        }
        if (ausFahrt) { auftrag(MainActivity.FAHRTEN); hin(); unterwegs = true; liste.invalidate(); neuOeffnen(); return; }
        if (!kontrolle) { ende(getPackageName()); return; }
        ende(null);
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    /** Etwas zu kaufen auf der Seite? Nur Schaltflaechen und Kennungen zaehlen: im Text einer Fahrkarte stehen auch Preise. */
    static boolean kaufseite(AccessibilityNodeInfo w) {
        if (suche(w, "TESTTAG_PREISLASCHE") != null || suche(w, "angebote_") != null || suche(w, "gewaehltes_angebot") != null) return true;
        List<Ziel> z = new ArrayList<>(); sammeln(w, z);
        for (Ziel x : z) if (x.n != null && KAUFEN.matcher(x.alles).find()) return true;
        return false;
    }
    View licht;
    boolean lichtAbgelaufen;   // die 10 Minuten sind um: erst ein neuer Code macht wieder hell
    final Runnable dunkel = () -> { hell(false); lichtAbgelaufen = true; };
    /** Solange der Code zu sehen ist: volle Helligkeit, Schirm bleibt an, hoechstens 10 Minuten ab dem ersten Erscheinen.
     *  Das Ticket einer Fahrt ruft hell(true) bei jedem Durchlauf (alle 1,2 s): die Frist darf dabei nicht neu beginnen. */
    void hell(boolean an) {
        WindowManager m = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (!an) { h.removeCallbacks(dunkel); lichtAbgelaufen = false; if (licht != null) try { m.removeViewImmediate(licht); } catch (Exception ignored) { } licht = null; return; }
        if (licht != null || lichtAbgelaufen) return;
        h.removeCallbacks(dunkel); h.postDelayed(dunkel, 10 * 60000L);
        WindowManager.LayoutParams l = new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, PixelFormat.TRANSLUCENT);
        l.screenBrightness = 1f;
        View v = new View(this);
        try { m.addView(v, l); licht = v; } catch (Exception ignored) { }
    }
    void ersatz() {
        int w = was; boolean nicht = !ungueltig.isEmpty(); ende(null);
        startActivity(new Intent(this, MainActivity.class).putExtra("ersatz", w).putExtra("ungueltig", nicht).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** Baut die Zeilen der Seite; liefert den Index der Trennlinie (0 = keine). */
    int seite(AccessibilityNodeInfo w, List<Ziel> z, List<Punkt.Item> it) {
        fertig = true;
        AccessibilityNodeInfo weiter = suche(w, "TESTTAG_PREISLASCHE_PRIMARY_BUTTON"), ges = suche(w, "TESTTAG_PREISLASCHE_GESAMTPREIS_PREIS");
        Ziel kaufen = null;
        if (name != null && gewaehlt != null && !angaben) for (Ziel x : z) if (x.n != null && Seiten.KAUFKNOPF.matcher(x.alles).find()) kaufen = x;
        if (kaufen != null || weiter != null && name != null && gewaehlt != null) {   // Kaufen: Ziel, Tag und Zeiten, gross der Preis, darunter was gilt
            String g = ges == null ? null : erstes(PREIS, alles(ges)); if (g == null && kaufen != null) g = betrag(kaufen);
            if (g != null) preis = g;
            Punkt.Item ziel = new Punkt.Item(gewaehlt.text); ziel.still = true; it.add(ziel);
            Punkt.Item k = new Punkt.Item(kaufen == null ? getString(R.string.zahlung) : preis == null ? getString(R.string.kaufen) : getString(R.string.fuer_kaufen, preis),
                (gewaehlt.sub == null ? "" : gewaehlt.sub + "\n") + name, kaufen != null ? kaufen : new Ziel(weiter, alles(weiter), false));
            k.ueber = gewaehlt.ueber; it.add(k);
            String bc = getSharedPreferences("bahn", 0).getString("bahncard", null);
            if (bc != null) { Punkt.Item b = new Punkt.Item("BahnCard " + bc); b.still = true; it.add(b); }   // sichtbar, damit eine abgelaufene auffaellt
            if (bedingungen != null) for (String b : bedingungen) it.add(new Punkt.Item(b));
            if (kaufen != null) {
                if (zahlart != null) { Punkt.Item m = new Punkt.Item(zahlart, null, ANGABEN); m.ruhe = getString(R.string.mit, zahlart); m.ueber = getString(R.string.zahlungsart); it.add(m); }
                it.add(new Punkt.Item(getString(R.string.agb)));
            }
            return 0;
        }
        for (Ziel x : z) if (x.n == null && x.alles.startsWith("Jetzt einfach ein Kundenkonto")) {   // abgemeldet: nur der Weg zur Anmeldung
            it.add(new Punkt.Item(getString(R.string.anmelden), null, EINLOGGEN));
            return 0;
        }
        if (was == MainActivity.KAUF && verbindungen(z) > 0) {   // nur die Verbindungen; Suchfelder, Schalter und Hinweise hat Karten schon
            nurVerbindungen = true;
            for (Ziel x : z) if (istVerbindung(x)) it.add(verbindung(x, Seiten.preis(x.alles) != null ? Seiten.preis(x.alles) : erstes(PREIS, x.alles)));
            return 0;
        }
        fertig = false;
        if (was == MainActivity.FAHRTEN && suche(w, "TESTTAG_MEINE_REISEN_CONTENT_ROOT") != null) {
            for (Ziel x : z) bahncard(x.alles);
            fertig = true; plan = false;
            return fahrten(it);
        }
        if (mehr && suche(w, "reiseDetailsTabs") != null && android.os.SystemClock.uptimeMillis() - gedrueckt > 5000) mehr = false;   // ging nicht auf
        if (mehr && suche(w, "reiseDetailsTabs") != null) { unterwegs = true; liste.invalidate(); nachher(600); return 0; }
        if (was == MainActivity.FAHRTEN && suche(w, "reiseDetailsTabs") != null) {   // eine Fahrt: Ticket oder Reiseplan
            fertig = true;
            List<Seiten.Abschnitt> l = Seiten.plan(alles(w));
            if (plan && !l.isEmpty()) {
                for (Seiten.Abschnitt a : l) {   // wie in Karten: jede Zeile beginnt mit der Uhrzeit
                    String bis = getString(R.string.bis, a.an, a.nach);
                    Punkt.Item i = new Punkt.Item(a.ab + " " + a.zug, a.hin.equals(a.nach) ? bis : a.hin + "\n" + bis, null);
                    i.ueber = a.von.replaceFirst(" (Gl|Pl)\\..*", "") + (a.gleis == null ? "" : " · " + getString(R.string.gleis, a.gleis)); it.add(i);
                }
                Seiten.Abschnitt e = l.get(l.size() - 1);
                Punkt.Item i = new Punkt.Item(e.an); i.ueber = e.nach; i.ruhe = e.an + " " + e.nach; it.add(i);
                return 0;
            }
            if (checkin) {   // nur die Zuege, fuer die es ihn gibt; bei einem gleich weiter
                List<Punkt.Item> zuege = new ArrayList<>(); String zug = null, ab = null;
                for (Ziel x : z) {
                    Matcher m = ZUG.matcher(x.alles); if (m.find()) zug = m.group(1);
                    if (Seiten.ab(x.alles) != null) ab = Seiten.ab(x.alles);
                    if (x.n != null && x.alles.startsWith("Komfort Check-in")) { zuege.add(new Punkt.Item((zug == null ? x.alles : zug) + (ab == null ? "" : " · " + ab), null, x)); }
                }
                if (zuege.size() == 1 && !checkinGedrueckt) { checkinGedrueckt = true; vonSelbst(((Ziel) zuege.get(0).tag).n); unterwegs = true; liste.invalidate(); nachher(1500); return 0; }
                if (zuege.isEmpty() && !l.isEmpty()) { it.add(new Punkt.Item(getString(R.string.kein_checkin))); return 0; }
                if (zuege.isEmpty()) { unterwegs = true; liste.invalidate(); nachher(800); return 0; }
                it.addAll(zuege); return 0;
            }
            Punkt.Item ticket = null, karte = null, sonst = null;
            for (Ziel x : z) if (x.n != null) {
                if (ticket == null && beginnt(x.alles, "Ticket")) ticket = new Punkt.Item(getString(R.string.ticket), null, x);
                else if (karte == null && x.alles.equals("BahnCard")) karte = new Punkt.Item("BahnCard", null, x);
                else if (beginnt(x.alles, "Weitere Aktionen", "More actions")) sonst = new Punkt.Item(getString(R.string.aktionen), null, x);
            }
            if (ticket != null) it.add(ticket);
            if (!l.isEmpty()) it.add(new Punkt.Item(getString(R.string.plan), null, PLAN));
            if (karte != null) it.add(karte);
            if (sonst != null) it.add(sonst);
            if (!it.isEmpty()) return 0;
        }
        for (Ziel x : z) if (x.n != null && x.alles.matches("Erneut versuchen|Try again|Retry")) {   // sagen, was los ist, und einmal wiederholen lassen
            boolean netz = false; for (Ziel y : z) netz |= y.alles.matches("(?i)(Keine Internetverbindung|No internet connection).*");
            Punkt.Item m = new Punkt.Item(getString(R.string.nochmal), null, x); m.ueber = getString(netz ? R.string.kein_netz : R.string.bahn_hakt); it.add(m); return 0;
        }
        Punkt.Item zuletzt = null;
        for (Ziel x : z) {
            String t = x.alles;
            bahncard(t);
            if (beginnt(t, REITER) || t.startsWith("Dropdown Filter") || t.startsWith("Dropdown filter") || t.startsWith("Trip preview") || t.startsWith("Open/close trip preview") || t.startsWith("Reisevorschau") || beginnt(t, "Aktualisieren", "Schließen", "Zurück", "Nach oben", "Reisevorschau", "Über Link eingestiegen", "Weitere Optionen", "Refresh", "Close", "Back", "Navigate up", "Accessed via link", "Other options") || id0(x).equals("deepLinkHeader") || t.length() < 2) continue;
            String p = erstes(PREIS, t); if (p != null && x.n == null) preis = p;
            if (Seiten.ab(t) != null) { it.add(verbindung(x, p)); continue; }
            if ((t.startsWith("Einloggen oder registrieren") || t.startsWith("Log in or create account"))) t = getString(R.string.anmelden);
            if (x.feld) t = t.replaceFirst(LOESCHEN, "");
            if (t.matches("Entschädigung beantragen|Submit compensation request")) t = getString(R.string.entschaedigung); else if (t.matches("Rechnung öffnen|Open invoice")) t = getString(R.string.rechnung); else if (ZUM_STORNO.matcher(t).find()) t = getString(R.string.stornieren);
            if (t.length() > 3 && t.matches("[A-ZÄÖÜ][A-ZÄÖÜ ]+")) t = t.charAt(0) + t.substring(1).toLowerCase(java.util.Locale.getDefault());   // Knoepfe in Android-Dialogen
            int c = t.indexOf(" · ");
            if (x.n != null && t.matches("(Auftrag hinzufügen|Add order).*")) { zuletzt = new Punkt.Item(t, null, x); continue; }   // selten gebraucht: nicht vor die Fahrten
            it.add(new Punkt.Item(c < 0 ? t : t.substring(0, c), c < 0 ? null : t.substring(c + 3), x.n == null ? null : x));
        }
        if (zuletzt != null) it.add(zuletzt);
        return 0;
    }
    /** Unter „Reisen“: je Fahrt eine Zeile, gross das Ziel. Liefert die Trennlinie. */
    int fahrten(List<Punkt.Item> it) {
        for (Seiten.Fahrt f : reisen.values()) {
            Punkt.Item i = new Punkt.Item(f.nach, getString(R.string.ab, f.von), f);
            i.ueber = f.tag + (f.zeiten == null ? "" : " · " + f.zeiten); i.rechts = f.tag.substring(f.tag.indexOf(' ') + 1); it.add(i);
        }
        int linie = it.size();
        if (vergangene) it.add(new Punkt.Item(getString(R.string.vergangene), null, VERGANGEN));
        it.add(new Punkt.Item(getString(R.string.hinzufuegen), null, Pattern.compile("^(Auftrag hinzufügen|Add )")));
        return linie;
    }
    /** Steht unter Reisen eine BahnCard 25 oder 50, gilt sie fuer die naechste Uebergabe aus Karten: der Link nimmt sie sonst nicht mit. */
    void bahncard(String t) {
        if (was == MainActivity.KAUF) return;
        Matcher m = Pattern.compile("^BahnCard (25|50), ([12])(?:\\. Kl|(?:st|nd) class)").matcher(t);
        if (m.find()) getSharedPreferences("bahn", 0).edit().putString("bahncard", m.group(1)).putString("klasse", m.group(2)).apply();
    }
    /** Haelt die gewaehlte Verbindung fuer die Pruefseite fest: Ziel gross, darueber Tag und Zeiten. */
    void merken(Ziel x) {
        if (BuildDebug.AN) Log.i("BAHN", "Verbindung: " + x.alles);
        Punkt.Item v = verbindung(x, null);
        gewaehlt = new Punkt.Item(nach == null ? v.text : nach, Seiten.zuege(x.alles), null);
        gewaehlt.ueber = (tag == null ? "" : tag + " · ") + v.text;
    }
    static String id0(Ziel x) { return x.n == null ? "" : id(x.n); }

    Punkt.Item verbindung(Ziel x, String p) {
        String ab = Seiten.ab(x.alles), an = Seiten.an(x.alles);
        String zuege = Seiten.zuege(x.alles), um = Seiten.umstiege(x.alles); int[] d = Seiten.dauer(x.alles);
        String wie = d == null ? "" : d[0] > 0 ? getString(R.string.std_min, d[0], d[1]) : getString(R.string.min, d[1]);
        if (um != null && !um.equals("0")) wie += (wie.isEmpty() ? "" : " · ") + (um.equals("1") ? getString(R.string.ein_umstieg) : getString(R.string.umstiege, um));
        String sub = zuege == null ? (wie.isEmpty() ? null : wie) : wie.isEmpty() ? zuege : zuege.contains("›") ? zuege + "\n" + wie : zuege + " · " + wie;
        Punkt.Item i = new Punkt.Item(an == null ? ab : ab == null ? an : ab + " – " + an, sub, x);
        i.rechts = p; i.ueber = (tag == null ? "" : tag) + (p == null ? "" : (tag == null ? "" : " · ") + p); if (i.ueber.isEmpty()) i.ueber = null;
        return i;
    }

    static String erstes(Pattern m, String t) { Matcher x = m.matcher(t); return x.find() ? x.group(1) : null; }

    // ---------------------------------------------------------------- Angebote

    /** Am kleinen Bildschirm steht immer nur ein Teil eines Angebots im DB Navigator: von oben nach unten durchgehen.
     *  ziel 0 = alle einsammeln und als Liste zeigen, sonst: „Auswaehlen“ des Angebots mit dieser Nummer druecken. */
    void durchgehen(int ziel) {
        sucht = true; schritte = 0; laufend = 0;
        if (ziel == 0) { name = null; bedingungen = null; }   // neue Liste: noch kein Angebot gewaehlt
        h.removeCallbacks(neu); faellig = 0;
        h.post(() -> hoch(ziel, was));
    }
    void hoch(int ziel, int auftrag) {
        if (was != auftrag || !sucht) return;
        AccessibilityNodeInfo w = vorn(), l = suche(w, "angebote_list");
        // Mit vielen Angeboten ist die Seite Dutzende Schritte lang: erst wischen, bis das erste zu sehen ist
        if (l != null && suche(l, "angebote_item_") != null && suche(l, "angebote_item_root1") == null && schritte++ < 10) { schwung(l); h.postDelayed(() -> hoch(ziel, auftrag), 800); }
        else if (schritte++ < 25 && rollen(w, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) h.postDelayed(() -> hoch(ziel, auftrag), 200);
        else { schritte = 0; h.postDelayed(() -> runter(ziel, auftrag), 200); }
    }
    void runter(int ziel, int auftrag) {
        if (was != auftrag || !sucht) return;
        AccessibilityNodeInfo w = vorn();
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        // Knoten stehen in Baumreihenfolge: „angebote_item_root<Nr>“ umschliesst alles, was zu einem Angebot gehoert
        l.clear(); ordnen(w, l);
        for (AccessibilityNodeInfo n : l) {
            String i = id(n);
            if (i.startsWith("angebote_item_root")) {
                try { laufend = Integer.parseInt(i.substring(18)); } catch (NumberFormatException e) { laufend = 0; }
            } else if (i.startsWith("angebote_item_angebotsname")) {
                if (laufend > 0 && !angebote.containsKey(laufend)) { angebote.put(laufend, new String[]{alles(n), null, null}); regeln.put(laufend, new ArrayList<>()); }
            } else if (i.startsWith("db_argument_title")) {
                List<String> g = regeln.get(laufend); if (g != null && !g.contains(alles(n))) g.add(alles(n));
            } else if (i.startsWith("angebote_item_price") && angebote.get(laufend) != null && angebote.get(laufend)[1] == null) angebote.get(laufend)[1] = erstes(PREIS, alles(n));
            else if (i.startsWith("angebote_item_nichtbuchbar") && angebote.get(laufend) != null) { if (!alles(n).isEmpty()) angebote.get(laufend)[2] = alles(n); }
            else if (i.startsWith("angebote_item_select_button")) {
                if (ziel > 0 && laufend == ziel) { sucht = false; preis = angebote.get(ziel)[1]; name = angebote.get(ziel)[0]; bedingungen = regeln.get(ziel); if (!vonSelbst(n)) { leer = 2; nachher(0); } return; }
            }
        }
        boolean mehr = suche(w, "angebote_cluster_header_item2") == null && schritte++ < 60 && rollen(w, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        if (mehr) { h.postDelayed(() -> runter(ziel, auftrag), 350); return; }
        sucht = false;
        if (angebote.isEmpty()) {   // laedt noch, bei schwachem Netz auch laenger: weiter warten, erst nach 20 s die Seite zeigen, wie sie ist
            if (android.os.SystemClock.uptimeMillis() - gedrueckt > 20000) leer = 2;
            nachher(700); return;
        }
        zeigeAngebote();
    }
    /** Nach Preis, das guenstigste zuerst. Nicht buchbare stehen grau darunter und lassen sich nicht waehlen. */
    void zeigeAngebote() {
        unterwegs = false;
        List<Integer> l = new ArrayList<>();
        for (java.util.Map.Entry<Integer, String[]> e : angebote.entrySet()) if (!Seiten.zeitkarte(e.getValue()[0])) l.add(e.getKey());
        java.util.Collections.sort(l, (a, b) -> {
            String[] x = angebote.get(a), y = angebote.get(b);
            return (x[2] == null) != (y[2] == null) ? (x[2] == null ? -1 : 1) : Long.compare(Seiten.cent(x[1]), Seiten.cent(y[1]));
        });
        List<Punkt.Item> it = new ArrayList<>(); boolean buchbar = false;
        for (int nr : l) {
            String[] a = angebote.get(nr);
            if (a[2] != null) { Punkt.Item x = new Punkt.Item(a[0]); x.rechts = getString(R.string.spaeter); x.still = true; it.add(x); continue; }
            if (BuildDebug.AN) Log.i("BAHN", "Regeln " + a[0] + ": " + regeln.get(nr));
            Punkt.Item x = new Punkt.Item(a[1] == null ? a[0] : a[1], Seiten.kurz(regeln.get(nr)), nr);
            if (a[1] != null) { x.ruhe = x.ueber = a[0]; x.rechts = a[1]; }
            it.add(x); buchbar = true;
        }
        if (!buchbar) it.clear();   // nur der Hinweis in der Mitte
        zeige(it, null, 0);
        liste.leer = buchbar ? null : getString(l.isEmpty() ? R.string.kein_angebot : R.string.erst_spaeter);
        liste.invalidate();
    }
    final java.util.TreeMap<Integer, List<String>> regeln = new java.util.TreeMap<>();   // Nummer -> Zugbindung, Storno …
    List<String> bedingungen;
    String name;               // gewaehltes Angebot
    Punkt.Item gewaehlt;       // gewaehlte Verbindung, wie sie im DB Navigator steht
    static void ordnen(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> l) {
        if (n == null) return;
        if (id(n).startsWith("angebote_item_") || id(n).startsWith("db_argument_title")) l.add(n);
        for (int i = 0; i < n.getChildCount(); i++) ordnen(n.getChild(i), l);
    }

    // ---------------------------------------------------------------- Zeigen und Druecken

    void zeige(List<Punkt.Item> it, String frage, int trenner) {
        StringBuilder b = new StringBuilder().append(frage);
        for (Punkt.Item i : it) b.append('|').append(i.text).append('/').append(i.sub).append('/').append(i.ueber);
        if (b.toString().equals(alt)) { ziele(it); return; }
        alt = b.toString();
        if (BuildDebug.AN) for (Punkt.Item i : it) Log.i("BAHN", (i.tag == null ? "    " : "[K] ") + i.text + " / " + i.sub + " / " + i.ueber);
        int sel = 0;
        Punkt.Item jetzt = liste.current();
        if (jetzt != null && bewegt) for (int i = 0; i < it.size(); i++) if (it.get(i).text.equals(jetzt.text)) sel = i;
        String wort = was == MainActivity.CHECKIN ? "check-in|einchecken" : was == MainActivity.BAHNCARD ? "bahncard" : was == MainActivity.DTICKET ? "deutschland-?ticket|d-ticket"
            : was == MainActivity.KAUF && abfahrt != null ? "^" + abfahrt + " –" : null;   // nicht eindeutig: bei der gesuchten Abfahrt anfangen
        if (sel == 0 && wort != null) for (int i = it.size() - 1; i >= 0; i--) if (Pattern.compile(wort, Pattern.CASE_INSENSITIVE).matcher(it.get(i).text).find()) sel = i;
        if (gerollt != 0 && !it.isEmpty()) { sel = gerollt > 0 ? 0 : it.size() - 1; gerollt = 0; }   // nach dem Rollen auf die erste neue Zeile
        if (frage != null) { sel = 0; gerollt = 0; }   // Rueckfrage: immer auf Nein, auch wenn eben gerollt wurde
        if (anker != null && !it.isEmpty()) {
            int a = -1; for (int i = 0; i < it.size(); i++) if (it.get(i).text.equals(anker)) a = i;
            sel = a < 0 ? 0 : Math.max(0, Math.min(it.size() - 1, a + ankerRichtung)); anker = null;
        }
        if (neueFahrt != null && was == MainActivity.FAHRTEN && !it.isEmpty()) { for (int i = it.size() - 1; i >= 0; i--) if (neueFahrt.startsWith(it.get(i).text) || it.get(i).text.startsWith(neueFahrt)) sel = i; neueFahrt = null; }
        if (offen != null && neueFahrt == null && !bewegt) for (int i = 0; i < it.size(); i++) if (it.get(i).tag instanceof Seiten.Fahrt && ((Seiten.Fahrt) it.get(i).tag).schluessel().equals(offen.schluessel())) sel = i;
        zeilen = it; liste.leer = null;
        liste.set(it, sel);
        if (frage != null) liste.frage = frage;
        if (trenner > 0) liste.trenner = trenner;
    }
    List<Punkt.Item> zeilen = new ArrayList<>();
    /** Gleiche Seite, frische Knoten: die Ziele austauschen, ohne neu zu zeichnen. */
    void ziele(List<Punkt.Item> it) { zeilen = it; }

    /** Einzige Stelle, die im DB Navigator drueckt. ja = die Rueckfrage wurde bejaht. Ohne Ja nie auf etwas, das Geld
     *  kostet; geprueft wird die Flaeche, die den Druck wirklich bekommt. false = nicht gedrueckt. */
    boolean druecken(final AccessibilityNodeInfo n, final boolean ja) {
        final String text = alles(n);
        if (vorn() == null || !ja && kostet(n)) return false;
        gedrueckt = android.os.SystemClock.uptimeMillis(); bewegt = false; anmeldung = EINLOGGEN.matcher(text).find() || text.matches("(?i).*\\b(log ?in|sign ?in)\\b.*"); fremdVersuche = 0;
        if (n.isVisibleToUser() && klick(n)) { nachher(900); return true; }
        n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
        // Nach dem Rollen kann derselbe Knoten etwas anderes zeigen: dann nicht druecken, sondern die Seite neu zeigen
        final int auftrag = was;
        h.postDelayed(() -> {
            if (was != auftrag) return;
            if (vorn() != null && n.refresh() && alles(n).equals(text) && (ja ? preise().equals(gefragtPreise) : !kostet(n))) klick(n);
            nachher(900);
        }, 500);
        return true;
    }
    /** Druck, den der Dienst selbst ausloest: nie auf etwas, das Geld kostet (dann steht die Seite da, und OK fragt nach). */
    boolean vonSelbst(AccessibilityNodeInfo n) { return druecken(n, false); }
    static boolean kostet(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo k = klickbar(n);
        if (storniert(alles(n)) || k != null && storniert(alles(k))) return true;
        return GELD.matcher(ohneKarte(alles(n))).find() || k != null && GELD.matcher(ohneKarte(alles(k))).find();
    }
    /** Bei Verbundtarifen steht „Ticket kaufen“ schon auf der Karte der Verbindung; ein Druck darauf oeffnet nur deren Einzelheiten. */
    static String ohneKarte(String t) {
        return Seiten.ab(t) != null && Seiten.an(t) != null ? t.replaceFirst("(?i) · (Ticket kaufen|Buy ticket)$", "") : t;
    }
    static AccessibilityNodeInfo klickbar(AccessibilityNodeInfo n) {
        for (AccessibilityNodeInfo x = n; x != null; x = x.getParent()) if (x.isClickable()) return x;
        return null;
    }
    static boolean klick(AccessibilityNodeInfo n) { AccessibilityNodeInfo k = klickbar(n); return k != null && k.performAction(AccessibilityNodeInfo.ACTION_CLICK); }
    static boolean rollen(AccessibilityNodeInfo n, int wie) {
        if (n == null) return false;
        for (int i = 0; i < n.getChildCount(); i++) if (rollen(n.getChild(i), wie)) return true;
        return n.isScrollable() && n.performAction(wie);
    }

    boolean taste(int c, KeyEvent e) {
        if (was < 0) return c != KeyEvent.KEYCODE_HOME;   // schon auf dem Weg hinaus
        // Gehalten zaehlt nur einmal: sonst drueckte OK auf der naechsten Seite gleich weiter, und Zurueck fiele durch mehrere Seiten
        if (e.getRepeatCount() > 0 && (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_BACK)) return true;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                int d = c == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1; bewegt = true;
                // Am Rand der Liste erst die Seite dahinter weiterrollen, die Liste zeigt immer nur ihren sichtbaren Teil; geht das nicht mehr, springt sie herum
                if (nurVerbindungen && fragtNach == null && !unterwegs && !zeilen.isEmpty() && (d > 0 ? liste.selected() >= zeilen.size() - 1 : liste.selected() <= 0)) { blaettern(d); return true; }
                boolean rand = d > 0 ? liste.selected() >= zeilen.size() - 1 : liste.selected() <= 0;
                if (rand && fragtNach == null && !fertig && !unterwegs && !(!zeilen.isEmpty() && zeilen.get(0).tag instanceof Integer)
                    && rollen(vorn(), d > 0 ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) { gerollt = d; nachher(400); }
                // Manche Formulare melden nicht, dass sie rollen: einmal schieben. Aendert sich nichts, springt die Liste herum
                else if (rand && fragtNach == null && !fertig && !unterwegs && !(!zeilen.isEmpty() && zeilen.get(0).tag instanceof Integer) && formular && !alt.equals(geschoben)) { geschoben = alt; schiebe(60 * d); nachher(900); }
                else liste.move(d);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: ok(); return true;
            case KeyEvent.KEYCODE_BACK: zurueck(); return true;
            default: return false;
        }
    }

    void ok() {
        int i = liste.selected();
        if (fragtNach != null) {
            if (stornoGefragt && i != 1) { nichtStornieren(); return; }
            Ziel k = fragtNach; fragtNach = null; stornoGefragt = false; alt = "";
            vorKauf.clear(); text(vorn(), vorKauf);
            // Ja gilt nur fuer das, was gefragt wurde: Schaltflaeche noch da und unveraendert, Preis noch derselbe
            if (i != 1 || vorn() == null || !k.n.refresh() || !alles(k.n).equals(k.alles) || !preise().equals(gefragtPreise) || !druecken(k.n, true)) nachher(0);
            else if (Seiten.KAUFKNOPF.matcher(k.alles).find()) kaufSeit = android.os.SystemClock.uptimeMillis();
            else if (storniert(k.alles)) { stornoSeit = android.os.SystemClock.uptimeMillis(); zweites = false; nachher(1000); }
            return;
        }
        if (i < zeilen.size() && (zeilen.get(i).tag == ANSEHEN || zeilen.get(i).tag == ZU_FAHRTEN)) {
            boolean fahrten = zeilen.get(i).tag == ZU_FAHRTEN; meldungDa = false; alt = "";
            if (fahrten) { vonKarten = true; auftrag(MainActivity.FAHRTEN); } else { zahlungGedrueckt = true; rueck = "angebote"; rueckVersuche = 0; gesprungen = true; nachher(0); }
            return;
        }
        if (i < zeilen.size() && zeilen.get(i).tag instanceof Integer) {
            int nr = (Integer) zeilen.get(i).tag;
            unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); durchgehen(nr); return;
        }
        if (i < zeilen.size() && zeilen.get(i).tag instanceof Seiten.Fahrt) {
            offen = (Seiten.Fahrt) zeilen.get(i).tag; plan = false; mehr = false; checkinGedrueckt = false;
            String s = offen.schluessel();
            sucht = true; unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); zurFahrt(s, 40, false); return;
        }
        if (i < zeilen.size() && zeilen.get(i).tag instanceof Ziel && was == MainActivity.FAHRTEN && beginnt(((Ziel) zeilen.get(i).tag).alles, "Ticket") && suche(vorn(), "reiseDetailsTabs") != null) {
            zumTicket = android.os.SystemClock.uptimeMillis(); gedrueckt = 1;
            unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(0); return;
        }
        if (i < zeilen.size() && zeilen.get(i).tag instanceof Ziel && was == MainActivity.FAHRTEN && ((Ziel) zeilen.get(i).tag).alles.equals("BahnCard") && suche(vorn(), "reiseDetailsTabs") != null) {
            // Unter den Reitern einer Fahrt verdeckt die Bahn den Code auf dem kleinen Bildschirm zu einem Drittel: die eigene Seite der BahnCard nehmen
            auftrag(MainActivity.BAHNCARD); ausFahrt = true; hin(); unterwegs = true; liste.invalidate(); neuOeffnen(); return;
        }
        if (i < zeilen.size() && zeilen.get(i).tag == ANGABEN) {   // die ganze Seite der Bahn: Zahlungsart, Gutschein, Reisende
            angaben = true; alt = ""; sucht = true; anfang(15); return;
        }
        if (i < zeilen.size() && zeilen.get(i).tag == PLAN) { plan = true; nachher(0); return; }
        if (i < zeilen.size() && zeilen.get(i).tag instanceof Pattern) { sucht = true; finden((Pattern) zeilen.get(i).tag, 40); return; }
        if (i >= zeilen.size() || !(zeilen.get(i).tag instanceof Ziel)) return;
        Ziel x = (Ziel) zeilen.get(i).tag;
        if (NUR_BROWSER.matcher(x.alles).find()) { sage(getString(R.string.nur_browser)); return; }   // gar nicht erst druecken: am MP02 braucht der Browser Sekunden und blitzt auf
        if (beginnt(x.alles, "Weitere Aktionen", "More actions")) mehr = true;
        abgelehnt = false;
        if (!x.n.refresh() || !alles(x.n).equals(x.alles)) { nachher(0); return; }   // die Seite ist schon weiter als die Liste: erst neu zeigen
        if (x.feld) { tippen(x); return; }   // beruehrt den DB Navigator nicht: getippt wird auf einer eigenen Seite
        String was0 = ohneKarte(x.alles);
        boolean kauf = GELD.matcher(was0).find() || was0.toLowerCase(java.util.Locale.ROOT).contains("buchen");
        if (kauf || storniert(x.alles) || KAUFEN.matcher(was0).find() || kostet(x.n) || bezahlseite() && !Seiten.ZUR_ZAHLUNG.matcher(x.alles).find()) {
            fragtNach = x;
            List<Punkt.Item> it = new ArrayList<>();
            it.add(new Punkt.Item(getString(R.string.nein))); it.add(new Punkt.Item(getString(R.string.ja)));
            gefragtPreise = preise();
            String b = betrag(x);
            zeige(it, storniert(x.alles) ? getString(R.string.storno_frage) : !kauf ? getString(R.string.kaufen_unklar) : b == null ? getString(R.string.kaufen_ohne) : getString(R.string.kaufen_frage, b), 0);
            return;
        }
        if (istVerbindung(x)) {   // gleich zu den Angeboten: die Einzelheiten stehen schon in der Zeile
            merken(x); gesprungen = false; selbstGewaehlt = true;
            abfahrt = Seiten.ab(x.alles); ankunft = Seiten.an(x.alles);
        }
        if (!druecken(x.n, false)) nachher(0);
        else if (istVerbindung(x)) { unterwegs = true; zeige(new ArrayList<>(), null, 0); liste.invalidate(); nachher(1500); }
    }

    static void felder(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> l) {
        if (n == null) return;
        if (n.isEditable()) { l.add(n); return; }
        for (int i = 0; i < n.getChildCount(); i++) felder(n.getChild(i), l);
    }
    void tippen(Ziel x) {
        String steht = s(x.n.getText()), name = x.alles.replaceFirst(LOESCHEN, "");
        if (name.startsWith(steht + " · ")) name = name.substring(steht.length() + 3); else steht = "";   // nur die Beschriftung
        tippt = x; feldName = name; einsetzen = null; versuche = 0; tippenDa = false; zurueck = false;
        tastatur(true);
        startActivity(new Intent(this, Tippen.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("name", name).putExtra("text", x.n.isPassword() ? "" : steht).putExtra("geheim", x.n.isPassword()));
    }
    /** Von Tippen: null = abgebrochen. */
    void getippt(String text) { if (tippt == null) return; zurueck = true; einsetzen = text; hin(); unterwegs = true; liste.invalidate(); nachher(300); }
    /** Der DB Navigator hat sich inzwischen gedreht, der Knoten kann neu sein: dasselbe Feld an der Beschriftung suchen. */
    boolean setzen(AccessibilityNodeInfo w) {
        List<AccessibilityNodeInfo> l = new ArrayList<>(); felder(w, l);
        AccessibilityNodeInfo n = null; int treffer = 0;
        for (AccessibilityNodeInfo f : l) { String a = alles(f).replaceFirst(LOESCHEN, ""); if (a.equals(feldName) || a.endsWith(" · " + feldName)) { n = f; treffer++; } }
        if (treffer > 1) n = tippt.n.refresh() ? tippt.n : null;   // zwei Felder heissen gleich: nur das gedrueckte, sonst keins
        if (treffer > 1 && n == null) return false;
        if (n == null) {   // gerade nicht im Bild
            if (!rollen(w, versuche < 4 ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) schiebe(versuche < 4 ? 60 : -60);
            return false;
        }
        if (versuche > 0 && s(n.getText()).startsWith(s(einsetzen)) || versuche > 4 && !s(n.getText()).isEmpty()) return true;   // steht drin
        android.os.Bundle b = new android.os.Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, einsetzen);
        n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        return n.isPassword();   // sonst beim naechsten Mal nachsehen, ob es angekommen ist
    }
    /** Die Tastatur des DB Navigators braucht hier niemand; offen verdeckt sie die halbe Seite, und verdeckte Felder fehlen dann in der Liste. */
    void tastatur(boolean an) { getSoftKeyboardController().setShowMode(an ? SHOW_MODE_AUTO : SHOW_MODE_HIDDEN); }

    java.util.Set<String> gefragtPreise = new java.util.TreeSet<>();   // alle Preise der Seite, als gefragt wurde
    /** Alle Preise, die gerade auf der Seite stehen. */
    java.util.Set<String> preise() {
        java.util.Set<String> l = new java.util.TreeSet<>();
        Matcher m = PREIS.matcher(alles(vorn()));
        while (m.find()) l.add(m.group(1));
        return l;
    }
    /** Hier kann jeder Druck Geld kosten: Gesamtpreis auf der Seite, Angebot schon gewaehlt, oder eine eingebettete Seite mit Preis
     *  (Zahlungsanbieter). Die Reiter und die Liste der Verbindungen gehoeren nicht dazu. */
    boolean bezahlseite() {
        AccessibilityNodeInfo w = vorn();
        return suche(w, "TESTTAG_PREISLASCHE") != null || suche(w, "gewaehltes_angebot") != null || name != null || eingebettet(w) && !preise().isEmpty();
    }
    static boolean eingebettet(AccessibilityNodeInfo n) {
        if (n == null) return false;
        if (s(n.getClassName()).endsWith("WebView")) return true;
        for (int i = 0; i < n.getChildCount(); i++) if (eingebettet(n.getChild(i))) return true;
        return false;
    }
    /** Preis fuer die Rueckfrage: der auf der Schaltflaeche, sonst der Gesamtpreis, sonst der einzige auf der Seite. Mehrere
     *  verschiedene: null, dann fragt die Liste ohne Preis, statt einen falschen zu nennen. */
    String betrag(Ziel x) {
        String p = erstes(PREIS, x.alles);
        if (p != null) return p;
        AccessibilityNodeInfo w = vorn(), g = suche(w, "TESTTAG_PREISLASCHE_GESAMTPREIS_PREIS");
        if (g != null && (p = erstes(PREIS, alles(g))) != null) return p;
        java.util.Set<String> alle = preise();
        return alle.size() == 1 ? alle.iterator().next() : null;
    }

    static final Pattern NUR_BROWSER = Pattern.compile("^(Entschädigung|Submit compensation|Claim compensation|Compensation)", Pattern.CASE_INSENSITIVE);
    static final Pattern EINLOGGEN = Pattern.compile("einloggen|anmelden", Pattern.CASE_INSENSITIVE);
    /** Schaltflaeche weiter unten auf der Seite: hinrollen und druecken. */
    void finden(Pattern wort, int noch) {
        List<Ziel> z = new ArrayList<>(); sammeln(vorn(), z);
        for (Ziel x : z) if (x.n != null && wort.matcher(x.alles).find() && !KAUFEN.matcher(x.alles).find()) { sucht = false; if (!vonSelbst(x.n)) nachher(0); return; }
        if (noch > 0 && rollen(vorn(), AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) h.postDelayed(() -> finden(wort, noch - 1), 350);
        else { sucht = false; nachher(300); }
    }

    void zurueck() {
        if (startet) { if (kontrolle) fertigGezeigt(); else ende(getPackageName()); return; }
        if (fragtNach != null && stornoGefragt) { nichtStornieren(); return; }
        if (fragtNach != null) { fragtNach = null; alt = ""; nachher(0); return; }
        if (zumTicket > 0) { zumTicket = 0; alt = ""; nachher(0); return; }
        if (meldungDa) { meldungDa = false; alt = ""; rueck = "angebote"; rueckVersuche = 0; gesprungen = true; nachher(0); return; }
        AccessibilityNodeInfo w = vorn();
        if (plan) { plan = false; nachher(0); return; }
        if (angaben) { angaben = false; zahlSchritt = 0; alt = ""; nachher(0); return; }
        if (mehr) mehr = false;
        schalterDa = false;
        if (was == MainActivity.KAUF && name != null && kaufSeit == 0 && suche(w, "angebote_") == null) { sucht = false; rueck = "angebote"; rueckVersuche = 0; gesprungen = true; nachher(0); return; }
        if (was == MainActivity.KAUF && selbstGewaehlt && verbindungen(ziele()) == 0) {   // zurueck zu den Verbindungen, aus denen gewaehlt wurde
            sucht = false; angebote.clear(); selbstGewaehlt = false; rueck = "liste"; rueckVersuche = 0; gesprungen = true; nachher(0); return;
        }
        List<Ziel> z = new ArrayList<>(); sammeln(w, z);
        int reiter = 0; for (Ziel x : z) if (x.n != null && beginnt(x.alles, REITER)) reiter++;
        boolean auswahl = false;   // die Verbindungen, zwischen denen man waehlen muss: davor liegt nur noch Karten
        for (Ziel x : z) if (istVerbindung(x)) auswahl = true;
        if (was == MainActivity.KAUF && (auswahl || suche(w, "angebote_") != null || reiter >= 2)) { ende("de.schlenstedt.mp02.karte"); return; }
        if (reiter >= 2) { ende(vonKarten ? "de.schlenstedt.mp02.karte" : getPackageName()); return; }
        // Die Zurueck-Taste geht an das Fenster mit dem Fokus: unsere Liste gibt ihn kurz ab.
        zurueckTaste(); nachher(1000);
        String vorher = stand(z); int auftrag = was;
        h.removeCallbacks(zurueckPruefen); zurueckPruefen = () -> {   // Formulare (Rechnung) schlucken die Taste: dann den Pfeil der Seite druecken
            if (was != auftrag || huelle == null || huelle.zeigtCode) return;
            List<Ziel> j = ziele(); if (!stand(j).equals(vorher)) return;
            for (Ziel x : j) if (x.n != null && x.alles.matches("Zurück|Schließen|Back|Close|Navigate up|Nach oben")) { if (BuildDebug.AN) Log.i("BAHN", "Pfeil " + x.alles); x.n.performAction(AccessibilityNodeInfo.ACTION_CLICK); nachher(800); return; }
        };
        h.postDelayed(zurueckPruefen, 2200);
    }
    Runnable zurueckPruefen = () -> { };
    static String stand(List<Ziel> z) { StringBuilder b = new StringBuilder(); for (Ziel x : z) b.append(x.alles).append('|'); return b.toString(); }
}
