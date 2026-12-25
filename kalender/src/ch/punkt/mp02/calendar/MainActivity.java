package ch.punkt.mp02.calendar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Punkt;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Kalender im Stil der Punkt-Originalapp: Monatsraster mit Kalenderwochen, dazu Tagesansicht mit Terminen.
 * Tasten: Pfeil hoch/runter = Tag, 2/8 = Woche, 1/3 = Monat, 0 = heute, Punkt = Tag oeffnen, * = abgleichen.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    // Farben nicht kopieren, sondern beim Zeichnen aus Punkt lesen: der Helfer kann sie umschalten
    private static final long SYNC_AGE = 30 * 60000L;

    private Typeface font;
    private float k = 1f; // Schriftgroesse aus den Systemeinstellungen, wie in allen eigenen Apps
    private Calendar sel;
    private List<Ev> events = new ArrayList<>();
    private MonthView month;
    private DayView day;
    private View setup;
    private int mode; // 0 Monat, 1 Tag, 2 Einrichtung, 3 Aktionen zum Termin, 4 Formular, 5 Loeschen bestaetigen, 6 Aenderungen verwerfen?
    private volatile boolean syncing;
    private String status = "";
    // Bearbeiten: in Androids Kalenderspeicher (Agenda) oder direkt bei iCloud (Schreiben)
    private Punkt.Liste aktionen;
    private Ev offen;                  // Termin in Aktionen/Formular; null = neu
    private android.widget.FrameLayout form;
    private Punkt.Liste fListe;
    private Eingabe fFeld;             // liegt auf der gewaehlten Zeile, wenn sie eine Eingabe ist
    private String fTitel, fOrt, fUid, fAnfang, fZeitAnfang;
    private Calendar fVon, fBis;       // erster und letzter Tag; fBis null = gleicher Tag
    private int fBeginn, fEnde;        // Minuten seit Mitternacht; fBeginn -1 = ganztaegig
    private int fErin;                 // Minuten vorher, Ev.KEINE = ohne
    private boolean fMeldung, schreibt;
    private List<Agenda.Kal> kalender = new ArrayList<>();
    private int kalPos;
    private final android.os.Handler h = new android.os.Handler();
    private final Runnable neuLaden = new Runnable() { @Override public void run() { neuLaden(); } };
    private final android.database.ContentObserver beobachter = new android.database.ContentObserver(h) {
        @Override public void onChange(boolean selbst) { h.removeCallbacks(neuLaden); h.postDelayed(neuLaden, 600); }
    };
    private boolean beobachtet;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        k = Punkt.scale(this);
        font = Punkt.FONT; // Systemschrift wie alle Punkt-Apps (einheitliches Bild, keine eigene Schriftdatei laden)
        sel = today();
        month = new MonthView(this);
        day = new DayView(this);   // die Termine liest onResume im Hintergrund, das Monatsblatt steht sofort da
        // Kalenderspeicher (Termine lesen/schreiben, falls vorhanden) und /sdcard/MP02/heute.txt („Guten Morgen“ im
        // Wecker); ohne die jeweilige Erlaubnis faellt nur das Betreffende weg
        List<String> wunsch = new ArrayList<>();
        if (Agenda.vorhanden(this)) { // ohne Kalenderspeicher (Punkt-Firmware) nicht danach fragen
            wunsch.add(android.Manifest.permission.READ_CALENDAR);
            wunsch.add(android.Manifest.permission.WRITE_CALENDAR);
        }
        wunsch.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        wunsch.add(android.Manifest.permission.READ_CONTACTS); // Geburtstage
        erlaubnis(false, wunsch.toArray(new String[0]));
        // Extra „einrichten“ (Ersteinrichtung im Helfer): gleich die Anmeldung zeigen, auch wenn schon eingerichtet
        boolean einrichten = getIntent() != null && getIntent().getBooleanExtra("einrichten", false);
        show(Sync.bereit(this) && !einrichten ? 0 : 2);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        // Zugriff auf den Kalenderspeicher neu erhalten: von dort lesen, Erinnerungen und Auftrag neu stellen
        stand++; events = Sync.load(this);
        Erinnerung.plan(this, events);
        Erinnerung.job(this);
        beobachten(true);
        if (mode == 2 && Sync.bereit(this)) show(0); else refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this); // Farbe kann im Helfer geaendert worden sein
        if (setup != null) setup.setBackgroundColor(Punkt.BG);
        if (verlassen != null && mode <= 1 && !verlassen.equals(today())) { sel = today(); if (mode == 1) day.open(); refresh(); }   // am naechsten Tag wieder auf heute
        beobachten(true);
        laden(aktiv -> {
            if (aktiv) return;   // der Sync-Adapter haelt den Speicher aktuell
            long last = Sync.prefs(this).getLong("last", 0);
            if (mode != 2 && !schreibt && Sync.hasLogin(this) && (System.currentTimeMillis() - last > SYNC_AGE || !Sync.kenntKalender(this))) sync(false);
        });
    }

    /** Zaehlt jeden neuen Stand von events: Ein aelterer Lesevorgang im Hintergrund darf keinen neueren ueberschreiben. */
    private int stand;
    private boolean geplant;
    private Calendar verlassen;   // der Tag, an dem die App zuletzt sichtbar war

    /** Termine im Hintergrund lesen (am MP02 mehrere hundert Millisekunden), beim ersten Mal auch Erinnerungen und Auftrag stellen. */
    private void laden(java.util.function.Consumer<Boolean> danach) {
        final int nr = ++stand;
        final boolean planen = !geplant;
        geplant = true;
        new Thread(() -> {
            final boolean aktiv = Agenda.aktiv(this);
            final List<Ev> neu = Sync.load(this);
            if (planen) { Erinnerung.plan(this, neu); Erinnerung.job(this); }
            runOnUiThread(() -> {
                if (nr != stand || isDestroyed()) return;
                events = neu;
                if (mode == 1) day.aktualisieren();
                refresh();
                if (danach != null) danach.accept(aktiv);
            });
        }).start();
    }

    @Override protected void onPause() {
        super.onPause();
        stand++;   // ein noch laufendes Lesen verwerfen, onResume liest neu
        verlassen = today();
        beobachten(false);
    }

    /** Aenderungen im Kalenderspeicher (Abgleich des Sync-Adapters) nur verfolgen, solange die App sichtbar ist. */
    private void beobachten(boolean an) {
        if (an == beobachtet) return;
        if (an) {
            if (!Agenda.vorhanden(this) || !Agenda.darfLesen(this)) return;
            getContentResolver().registerContentObserver(android.provider.CalendarContract.CONTENT_URI, true, beobachter);
        } else getContentResolver().unregisterContentObserver(beobachter);
        beobachtet = an;
    }

    /** Termine neu aus dem Speicher lesen; Tagesansicht behaelt ihre Auswahl. */
    private void neuLaden() {
        laden(aktiv -> { if (aktiv && syncing) { syncing = false; status = ""; refresh(); } });
    }

    static Calendar today() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    /** Monat oder Tag zeigen, mit Fokus: Ohne ihn meint die Tastatur, das eben verschwundene Textfeld sei noch offen, und schluckt die Mitteltaste. */
    private void blatt(View v) {
        v.setFocusable(true); v.setFocusableInTouchMode(true); v.setDefaultFocusHighlightEnabled(false);
        setContentView(v);
        v.requestFocus();
    }

    private void show(int m) {
        mode = m;
        if (m == 0) blatt(month);
        else if (m == 1) { day.open(); blatt(day); }
        else if (m == 2) setContentView(setup = buildSetup());
    }

    private final de.schlenstedt.mp02.ui.Druck druck = new de.schlenstedt.mp02.ui.Druck();

    /** Zurueck in die Tagesansicht, Auswahl auf dem Termin, der gerade bearbeitet wurde (sonst die erste Zeile). */
    private void zurTagesansicht(Ev ziel) {
        druck.wechsel();
        if (fFeld != null) fFeld.hideKeyboard();   // sonst haelt die Tastatur das verschwundene Feld fuer offen und schluckt die Mitteltaste
        mode = 1;
        day.open();
        if (ziel != null) day.waehle(ziel);
        blatt(day);
    }

    /** Zurueck zum geoeffneten Termin (Einzelheiten), aus dem Aktionen, Rueckfrage oder Formular kamen. */
    private void zuEinzelheiten(Ev e) {
        zurTagesansicht(e);
        if (e != null) day.oeffne(); else day.aufNeu();   // aus „Neuer Termin“: wieder auf dieser Zeile
    }

    /** Aus dem Formular eine Ebene zurueck: in die Aktionen des Termins oder auf „Neuer Termin“. */
    private void formZu() { if (offen != null) zeigeAktionen(offen, 0); else zuEinzelheiten(null); }

    private boolean online() {
        NetworkInfo n = ((ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    private void sync(final boolean manual) {
        if (syncing) { if (manual) { status = getString(R.string.syncing); refresh(); } return; }   // laeuft schon von selbst: jetzt auch zeigen
        if (!online()) { if (manual) melde(getString(R.string.common_no_connection)); return; }
        if (Agenda.aktiv(this)) {
            // Der Sync-Adapter gleicht ab; der Beobachter liest danach neu. Meldung verschwindet spaetestens nach 8 s.
            Agenda.abgleichen(this);
            syncing = true;
            status = getString(R.string.syncing);
            refresh();
            h.postDelayed(new Runnable() { @Override public void run() { if (syncing) { syncing = false; status = ""; refresh(); } } }, 8000);
            return;
        }
        syncing = true;
        if (manual) { status = getString(R.string.syncing); refresh(); }   // von selbst: still, der Kalender bleibt sichtbar
        new Thread(new Runnable() {
            @Override public void run() {
                final String err = Sync.run(MainActivity.this);
                final List<Ev> fresh = Sync.load(MainActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        syncing = false;
                        stand++; events = fresh;
                        if (manual || gleichtAb()) status = "";   // von selbst: eine Meldung auf dem Bildschirm stehen lassen
                        if (mode == 1) day.aktualisieren();
                        boolean anmeldung = err != null && err.equals(getString(R.string.wrong_password));
                        if (anmeldung && (manual || events.isEmpty())) { status = err; show(2); status = ""; }   // sonst bleibt der gespeicherte Kalender nutzbar
                        else if (err != null && (manual || anmeldung)) melde(err);
                        else refresh();
                    }
                });
            }
        }).start();
    }

    private void refresh() {
        if (mode == 0) month.invalidate(); else if (mode == 1) day.invalidate();
    }

    /** Termine, die den Tag d beruehren. */
    List<Ev> on(Calendar d) {
        long s = d.getTimeInMillis();
        Calendar n = (Calendar) d.clone(); n.add(Calendar.DAY_OF_MONTH, 1);
        long e = n.getTimeInMillis();
        List<Ev> out = new ArrayList<>();
        for (Ev ev : events) {
            long end = Math.max(ev.end, ev.start + 1);
            if (ev.start < e && end > s) out.add(ev);
        }
        return out;
    }

    /**
     * Formular: hoch/runter/Punkt vor der Eingabe abfangen. Zurueck geht normal weiter: im Feld loescht es ein Zeichen
     * (Punkt-Tastatur), im leeren Feld verlaesst es das Formular. Waehrend ein Termin gespeichert wird, ruhen die Tasten.
     */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (druck.alt(e)) return true;
        int c = e.getKeyCode();
        boolean runter = e.getAction() == KeyEvent.ACTION_DOWN;
        if (schreibt && c != KeyEvent.KEYCODE_VOLUME_UP && c != KeyEvent.KEYCODE_VOLUME_DOWN) return true;
        if (mode == 4 && fMeldung) { if (runter) meldungWeg.run(); return true; }   // erste Taste raeumt nur die Meldung weg
        if (zuviel(e)) return true;
        if ((mode == 0 || mode == 1) && !status.isEmpty() && !gleichtAb() && runter && c != KeyEvent.KEYCODE_VOLUME_UP && c != KeyEvent.KEYCODE_VOLUME_DOWN && c != KeyEvent.KEYCODE_ENDCALL) {
            h.removeCallbacks(statusWeg); status = ""; refresh(); return true;   // ebenso in Monat und Tag
        }
        if (mode == 4 && (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN
                || c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_CALL)) {
            if (runter) formTaste(c);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int k, KeyEvent ev) {
        if (mode == 2) {
            if (k == KeyEvent.KEYCODE_BACK && Sync.bereit(this)) { show(0); return true; }   // schon eingerichtet: zurueck zum Kalender
            return super.onKeyDown(k, ev);
        }
        if (mode == 3 || mode == 5 || mode == 6) return listenTaste(k) || super.onKeyDown(k, ev);
        if (mode == 4) { if (k == KeyEvent.KEYCODE_BACK) { formVerlassen(); return true; } return super.onKeyDown(k, ev); }
        if (k == KeyEvent.KEYCODE_STAR) { sync(true); return true; }
        if (mode == 1) {
            if (day.key(k)) return true;
            if (k == KeyEvent.KEYCODE_BACK) { show(0); return true; }
            return super.onKeyDown(k, ev);
        }
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: sel.add(Calendar.DAY_OF_MONTH, -1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: sel.add(Calendar.DAY_OF_MONTH, 1); break;
            case KeyEvent.KEYCODE_2: sel.add(Calendar.DAY_OF_MONTH, -7); break;
            case KeyEvent.KEYCODE_8: sel.add(Calendar.DAY_OF_MONTH, 7); break;
            case KeyEvent.KEYCODE_1: sel.add(Calendar.MONTH, -1); break;
            case KeyEvent.KEYCODE_3: sel.add(Calendar.MONTH, 1); break;
            case KeyEvent.KEYCODE_0: sel = today(); break;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: show(1); return true;
            default: return super.onKeyDown(k, ev);
        }
        month.invalidate();
        return true;
    }

    // ---------------------------------------------------------------- Monatsansicht
    final class MonthView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final SimpleDateFormat head = new SimpleDateFormat("LLLL yyyy", Locale.getDefault());
        private final String[] wd;

        MonthView(Context c) {
            super(c);
            p.setTypeface(font);
            wd = getResources().getStringArray(R.array.weekdays_short);
        }

        @Override protected void onDraw(Canvas cv) {
            cv.drawColor(Punkt.BG);
            float w = getWidth(), h = getHeight();
            // Masse aus Punkts Kalender (activity_main): Wochenspalte 40, sieben Spalten zu 40, sechs Zeilen zu 28 ab 67,
            // Monat ab 44 = linke Kante von „MO“. Feste Groessen wie dort (px): groessere Ziffern passen nicht in den Kreis.
            // Schmalere Ansichten (andere Telefone): dasselbe Raster im Ganzen kleiner. Hohe Bildschirme strecken es nicht, darunter steht der gewaehlte Tag.
            float m = Math.min(1f, w / 320f), g = Math.min(k, 1f) * m, links = 40 * m, colW = (w - links) / 7f, rowH = Math.min((h - 72) / 6f, 32 * m);
            float radius = Math.min(13.5f * m, Math.min(rowH, colW) / 2 - 0.5f);   // Nachbarkreise beruehren sich nie
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(24 * Math.min(k, 1f)); p.setColor(Punkt.FG); p.setTextAlign(Paint.Align.LEFT);
            String title = head.format(sel.getTime());
            title = title.substring(0, 1).toUpperCase(Locale.getDefault()) + title.substring(1);
            cv.drawText(title, 44 * m, 30, p);
            // Wochentage
            p.setTextSize(19 * g); p.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 7; i++) { p.setColor(i == 6 ? Punkt.DIM : Punkt.FG); cv.drawText(wd[i], Math.round(links + colW * (i + 0.5f)), 61, p); }
            // Raster
            Calendar c = (Calendar) sel.clone();
            c.set(Calendar.DAY_OF_MONTH, 1);
            int spalte = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7, tage = c.getActualMaximum(Calendar.DAY_OF_MONTH);
            c.setFirstDayOfWeek(Calendar.MONDAY);
            c.setMinimalDaysInFirstWeek(4);
            Calendar now = today();
            for (int tag = 1, r = 0; tag <= tage; r++, spalte = 0) {
                float cy = Math.round(67 + rowH * (r + 0.5f)), grund = cy + 6;
                p.setTextSize(19 * g); p.setColor(Punkt.DIM);
                cv.drawText(String.format(Locale.ROOT, "%02d", c.get(Calendar.WEEK_OF_YEAR)), 20 * m, grund, p);
                p.setTextSize(19 * g);
                for (int i = spalte; i < 7 && tag <= tage; i++, tag++) {
                    float cx = Math.round(links + colW * (i + 0.5f));
                    int farbe = i == 6 ? Punkt.DIM : Punkt.FG;
                    if (same(c, sel)) {                     // gewaehlter Tag: voller Kreis (bei Punkt: heute)
                        p.setColor(Punkt.FG);
                        cv.drawCircle(cx, cy, radius, p);
                        farbe = Punkt.BG;
                    } else if (same(c, now)) {              // heute, wenn ein anderer Tag gewaehlt ist: derselbe Kreis als Ring
                        p.setColor(Punkt.FG); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1);
                        cv.drawCircle(cx, cy, radius, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                    p.setColor(farbe);
                    cv.drawText(String.valueOf(tag), cx, grund, p);
                    // Termine: ein Punkt mittig unter der Zahl, in ihrer Farbe: 3 Bildpunkte, 3 unter der Ziffer, 1 vor dem Ring
                    if (!on(c).isEmpty()) cv.drawCircle(cx + 0.5f, grund + 4.5f, 1.5f, p);
                    c.add(Calendar.DAY_OF_MONTH, 1);
                }
            }
            if (h > w) tag(cv, 44 * m, w, 67 + 6 * rowH + 36, h);
            statuszeile(cv, p, w, h);
        }

        /** Hohe Bildschirme: unter dem Monat die Termine des gewaehlten Tags, Beginn grau, Titel weiss, nur ganze Zeilen. */
        private void tag(Canvas cv, float x, float w, float y, float h) {
            p.setTextAlign(Paint.Align.LEFT); p.setTextSize(19 * Math.min(k, 1f));
            float spalte = x + p.measureText("00:00") + 12;
            SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());
            for (Ev e : on(sel)) {
                if (y > h - 6) return;
                boolean zeit = !e.allDay && e.start >= sel.getTimeInMillis();   // begann frueher oder ganztaegig: nur der Titel
                p.setColor(Punkt.DIM); if (zeit) cv.drawText(hm.format(e.start), x, y, p);
                p.setColor(Punkt.FG); cv.drawText(Punkt.fit(p, e.title.isEmpty() ? getString(R.string.untitled) : e.title, w - spalte), spalte, y, p);
                y += 28;
            }
        }
    }

    /** Meldung wie bei Punkt: steht kurz allein und mittig, hoechstens zwei Zeilen. */
    void statuszeile(Canvas cv, Paint p, float w, float h) {
        if (status.isEmpty()) return;
        p.setTextAlign(Paint.Align.LEFT);
        if (gleichtAb()) { Punkt.pulsUnten(cv, p, mode == 0 ? month : day, k); return; }
        cv.drawColor(Punkt.BG);
        Punkt.mittig(cv, p, w, h, k, status, Punkt.FG);
    }

    static boolean same(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    // ---------------------------------------------------------------- Tagesansicht
    /**
     * Oben der Tag, darunter je Termin Titel (20) und Zeit (16), der gewaehlte weiss, die uebrigen grau. Alles an einer
     * linken Kante, nur ganze Eintraege. Geoeffneter Termin: Titel, Zeit und Dauer, Ort, Kalender, Notiz; hoch/runter blaettert.
     * Bewusst nicht Punkts 40/24-Liste: So stehen vier Termine mit Beginn und Ende auf einen Blick da.
     */
    final class DayView extends View {
        private static final float X = 20, KOPF = 30, OBEN = 70, TITEL = 20, ZEIT = 16, ABSTAND = 45, ZEILE = 26, UNTEN = 12;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private List<Ev> list = new ArrayList<>();
        private int pos;
        private boolean detail;
        private int oben, sicht = 1, gesamt; // geoeffneter Termin: erste sichtbare Zeile, Zeilen je Seite, Zeilen insgesamt
        private final SimpleDateFormat dayFmt = new SimpleDateFormat(getString(R.string.day_pattern), Locale.getDefault());
        private final SimpleDateFormat kurz = new SimpleDateFormat(getString(R.string.day_short), Locale.getDefault());
        private final SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());

        DayView(Context c) { super(c); p.setTypeface(font); }

        private boolean plus; // Zeile „Neuer Termin“ am Ende (nur mit beschreibbarem Kalender im Kalenderspeicher)

        void open() { list = on(sel); plus = kannAnlegen(); pos = 0; detail = false; oben = 0; laufText = null; }

        int zeilen() { return list.size() + (plus ? 1 : 0); }

        private String titel(Ev e) { return e.title.isEmpty() ? getString(R.string.untitled) : e.title; }

        /** Nach neuem Laden: denselben Termin ausgewaehlt lassen (Detailansicht nur, wenn es ihn noch gibt). */
        void aktualisieren() {
            String uid = pos < list.size() ? list.get(pos).uid : null;
            list = on(sel); plus = kannAnlegen();
            int neu = -1;
            for (int i = 0; uid != null && i < list.size(); i++) if (uid.equals(list.get(i).uid)) { neu = i; break; }
            if (neu < 0) detail = false;
            pos = neu >= 0 ? neu : Math.max(0, Math.min(pos, zeilen() - 1));
            invalidate();
        }

        /** Mehrere Termine koennen gleich beginnen (ganztaegige immer): erst Beginn und Titel, sonst der Beginn allein. */
        void oeffne() { detail = pos < list.size(); oben = 0; invalidate(); }

        void aufNeu() { if (plus) pos = list.size(); invalidate(); }

        void waehle(Ev ziel) {
            for (int i = 0; i < list.size(); i++) if (list.get(i).start == ziel.start && list.get(i).title.equals(ziel.title)) { pos = i; return; }
            for (int i = 0; i < list.size(); i++) if (list.get(i).start == ziel.start) { pos = i; return; }
        }

        boolean key(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (detail) { blaettern(-1); return true; }
                    if (pos > 0) pos--; else { sel.add(Calendar.DAY_OF_MONTH, -1); open(); }
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (detail) { blaettern(1); return true; }
                    if (pos < zeilen() - 1) pos++; else { sel.add(Calendar.DAY_OF_MONTH, 1); open(); }
                    break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                    if (plus && pos == list.size()) { formular(null); return true; }
                    if (list.isEmpty()) break;
                    if (detail && (Agenda.aktiv(MainActivity.this) || !list.get(pos).href.isEmpty())) { zeigeAktionen(list.get(pos)); return true; }
                    detail = !detail; oben = 0;
                    break;
                case KeyEvent.KEYCODE_POUND:
                    // Verbindung zum Ort des Termins, Ankunft zum Beginn
                    if (detail && !list.get(pos).location.isEmpty()) {
                        Ev t = list.get(pos);
                        try {
                            startActivity(new android.content.Intent().setClassName("de.schlenstedt.mp02.karte", "de.schlenstedt.mp02.karte.MainActivity")
                                .putExtra("ziel", t.location).putExtra("an", t.start));
                        } catch (Exception x) { melde(getString(R.string.departures_not_installed)); }
                    }
                    return true;
                case KeyEvent.KEYCODE_5:
                    // Ort des Termins auf der Karte suchen (dort Punkt auf dem Treffer = Fussweg)
                    if (detail && !list.get(pos).location.isEmpty()) {
                        try {
                            startActivity(new android.content.Intent().setClassName("de.schlenstedt.mp02.karte", "de.schlenstedt.mp02.karte.MainActivity")
                                .putExtra("suche", list.get(pos).location));
                        } catch (Exception x) { melde(getString(R.string.maps_not_installed)); }
                        return true;
                    }
                    return false;
                case KeyEvent.KEYCODE_BACK:
                    if (!detail) return false;
                    detail = false;
                    break;
                default: return false;
            }
            invalidate();
            return true;
        }

        private String when(Ev e) {
            if (e.allDay) return getString(R.string.all_day);
            Calendar s = Calendar.getInstance(); s.setTimeInMillis(e.start);
            Calendar tag = (Calendar) sel.clone(); long an = tag.getTimeInMillis();
            tag.add(Calendar.DAY_OF_MONTH, 1); long aus = tag.getTimeInMillis();
            if (e.end > aus) return e.start <= an ? getString(R.string.all_day) : getString(R.string.from, hm.format(e.start));   // geht ueber diesen Tag hinaus
            if (!same(s, sel)) return getString(R.string.until, hm.format(e.end));
            return e.end > e.start ? hm.format(e.start) + "–" + hm.format(e.end) : hm.format(e.start);
        }

        /** Zeit und Dauer des ganzen Termins (nicht nur des gezeigten Tags) fuer die Einzelheiten. */
        private String zeitraum(Ev e) {
            Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
            a.setTimeInMillis(e.start); b.setTimeInMillis(Math.max(e.start, e.end - 1)); // Ende um Mitternacht zaehlt zum Vortag
            if (e.allDay) {
                if (same(a, b)) return getString(R.string.all_day);
                return kurz.format(a.getTime()) + " – " + kurz.format(b.getTime()) + ", " + getString(R.string.dur_days, Math.round((e.end - e.start) / 86400000f));
            }
            if (e.end <= e.start) return hm.format(e.start);
            long min = (e.end - e.start) / 60000;
            String d = min < 60 ? "" : getString(R.string.dur_h, min / 60);
            if (min % 60 != 0 || min < 60) d += (d.isEmpty() ? "" : " ") + getString(R.string.dur_min, min % 60);
            if (same(a, b)) return hm.format(e.start) + "–" + hm.format(e.end) + ", " + d;
            return kurz.format(e.start) + " " + hm.format(e.start) + " – " + kurz.format(e.end) + " " + hm.format(e.end) + ", " + d;
        }

        /** Seitenweise; die letzte Zeile der alten Seite steht oben auf der neuen. */
        private void blaettern(int d) {
            oben = Math.max(0, Math.min(Math.max(0, gesamt - sicht), oben + d * Math.max(1, sicht - 1)));
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            cv.drawColor(Punkt.BG);
            float w = getWidth(), h = getHeight();
            if (!status.isEmpty() && !gleichtAb()) { statuszeile(cv, p, w, h); return; }
            String rechts = detail ? einzelheiten(cv, w, h) : liste(cv, w, h);
            float platz = w - 2 * X;
            if (rechts != null) { // „2/6“: es gibt mehr, als auf den Bildschirm passt
                p.setTextSize(ZEIT * k); p.setColor(Punkt.DIM);
                float rw = p.measureText(rechts);
                cv.drawText(rechts, w - X - rw, KOPF * k, p);
                platz -= rw + 12;
            }
            p.setTextSize(24 * k); p.setColor(Punkt.FG);
            cv.drawText(Punkt.fit(p, dayFmt.format(sel.getTime()), platz), X, KOPF * k, p);
        }

        private String liste(Canvas cv, float w, float h) {
            int n = zeilen();
            float y = OBEN * k;
            if (list.isEmpty()) {
                p.setTextSize(TITEL * k); p.setColor(Punkt.DIM);
                cv.drawText(getString(R.string.no_events), X, y, p);
                if (plus) { p.setColor(Punkt.FG); cv.drawText(getString(R.string.ed_new_event), X, y + ABSTAND * k, p); }
                return null;
            }
            int passen = 1 + (int) Math.max(0, (h - (OBEN + 19) * k - UNTEN) / (ABSTAND * k));
            int first = Math.max(0, Math.min(pos - 1, n - passen));
            for (int i = first; i < n && i < first + passen; i++, y += ABSTAND * k) {
                boolean an = i == pos;
                p.setTextSize(TITEL * k); p.setColor(an ? Punkt.FG : Punkt.DIM);
                if (i == list.size()) { cv.drawText(getString(R.string.ed_new_event), X, y, p); continue; }
                Ev e = list.get(i);
                if (an) lauf(cv, titel(e), y, w - 2 * X); else cv.drawText(Punkt.fit(p, titel(e), w - 2 * X), X, y, p);
                p.setTextSize(ZEIT * k);
                cv.drawText(when(e), X, y + 19 * k, p);
            }
            return list.size() > passen && pos < list.size() ? (pos + 1) + "/" + list.size() : null;   // nur Termine zaehlen
        }

        private String einzelheiten(Canvas cv, float w, float h) {
            Ev e = list.get(pos);
            p.setTextSize(TITEL * k);
            List<String> z = new ArrayList<>();
            float b = w - 2 * X;
            umbruch(z, titel(e), b);
            int weiss = z.size();
            umbruch(z, zeitraum(e), b);
            if (!e.location.isEmpty()) umbruch(z, e.location, b);
            if (!e.cal.isEmpty()) umbruch(z, e.cal, b);
            int notiz = z.size();
            if (!e.note.isEmpty()) { z.add(""); umbruch(z, e.note, b); }
            sicht = 1 + (int) Math.max(0, (h - OBEN * k - UNTEN) / (ZEILE * k));
            gesamt = z.size();
            oben = Math.max(0, Math.min(oben, gesamt - sicht));
            float y = OBEN * k;
            for (int i = oben; i < gesamt && i < oben + sicht; i++, y += ZEILE * k) {
                p.setColor(i < weiss || i >= notiz ? Punkt.FG : Punkt.DIM);
                cv.drawText(z.get(i), X, y, p);
            }
            if (gesamt <= sicht) return null;
            int schritt = Math.max(1, sicht - 1);
            return ((oben + schritt - 1) / schritt + 1) + "/" + ((gesamt - sicht + schritt - 1) / schritt + 1);
        }

        /** Umbruch am Wortende; Absaetze bleiben, zu lange Woerter (Adressen im Netz) werden geteilt. */
        private void umbruch(List<String> out, String s, float b) {
            for (String absatz : s.split("\n", -1)) {
                String rest = absatz.trim();
                do {
                    int n = p.breakText(rest, true, b, null);
                    if (n < rest.length()) { int sp = rest.lastIndexOf(' ', n); if (sp > 0) n = sp; n = Math.max(1, n); }
                    out.add(rest.substring(0, n).trim());
                    rest = rest.substring(n).trim();
                } while (!rest.isEmpty());
            }
        }

        // Gewaehlter Titel zu lang: laeuft wie in Punkts Listen nach einer Pause zweimal durch, dann steht er gekuerzt
        private String laufText;
        private long laufSeit;

        private void lauf(Canvas cv, String s, float y, float b) {
            float tw = p.measureText(s);
            if (tw <= b) { laufText = null; cv.drawText(s, X, y, p); return; }
            long jetzt = android.os.SystemClock.uptimeMillis();
            if (!s.equals(laufText)) { laufText = s; laufSeit = jetzt; }
            float weg = tw + 40 * k;
            long pause = 1500, runde = pause + (long) (weg / (28 * k) * 1000), t = jetzt - laufSeit;
            long inRunde = t % runde - pause;
            if (t >= 2 * runde || inRunde < 0) {
                cv.drawText(Punkt.fit(p, s, b), X, y, p);
                if (t < 2 * runde) postInvalidateDelayed(-inRunde);
                return;
            }
            float x = X - weg * inRunde / (runde - pause);
            cv.save(); cv.clipRect(X, y - TITEL * k * 1.2f, X + b, y + TITEL * k * 0.4f);
            cv.drawText(s, x, y, p); cv.drawText(s, x + weg, y, p);
            cv.restore();
            postInvalidateDelayed(50);
        }
    }

    // ---------------------------------------------------------------- Bearbeiten
    private static final String BEARBEITEN = "bearbeiten", LOESCHEN = "loeschen";
    private static final String TITEL = "titel", DATUM = "datum", BEGINN = "beginn", ENDE = "ende", BIS = "bis", ORT = "ort",
        ERINNERUNG = "erinnerung", KALENDER = "kalender", SPEICHERN = "speichern";

    /** Kalender, in die eingetragen werden darf: aus Androids Speicher oder ueber die eigene iCloud-Anmeldung. */
    private List<Agenda.Kal> beschreibbar() {
        if (Agenda.aktiv(this)) return Agenda.darfSchreiben(this) ? Agenda.beschreibbar(this) : new ArrayList<Agenda.Kal>();
        return Sync.hasLogin(this) ? Sync.beschreibbar(this) : new ArrayList<Agenda.Kal>();
    }

    boolean kannAnlegen() { return !beschreibbar().isEmpty(); }

    private Punkt.Liste liste() {
        if (aktionen == null) aktionen = new Punkt.Liste(this);
        return aktionen;
    }

    /** Punkt im geoeffneten Termin: Bearbeiten oder Loeschen (Serien, Termine mit Gaesten und fremde Kalender nur ansehen). */
    private void zeigeAktionen(Ev e) { zeigeAktionen(e, 0); }

    private void zeigeAktionen(Ev e, int auswahl) {
        if (e.serie) { melde(getString(R.string.ed_series)); return; }
        if (e.gaeste) { melde(getString(R.string.ed_guests)); return; }
        if (!e.schreibbar || (Agenda.aktiv(this) && !Agenda.darfSchreiben(this))) { melde(getString(R.string.ed_read_only)); return; }
        offen = e;
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.ed_edit), null, BEARBEITEN));
        it.add(new Punkt.Item(getString(R.string.ed_delete), null, LOESCHEN));
        Punkt.Liste l = liste();
        l.status("");
        druck.wechsel();
        l.set(it, auswahl);
        mode = 3;
        setContentView(l);
        l.requestFocus();
    }

    /** Meldung kurz allein zeigen, danach wieder den Kalender. */
    private void melde(String s) {
        status = s; refresh();
        h.removeCallbacks(statusWeg); h.postDelayed(statusWeg, 4000);
    }
    private final Runnable statusWeg = this::statusWeg;

    private void statusWeg() { if (!gleichtAb()) { status = ""; refresh(); } }

    /** Steht gerade „Abgleich …“ da? Dann bleibt der Kalender sichtbar und bedienbar, unten pulst nur der Punkt. */
    private boolean gleichtAb() { return status.endsWith("…"); }

    /** Rueckfrage wie bei Punkt: grauer Grund, Nein zuerst. m = 5 loeschen, 6 Aenderungen verwerfen. */
    private void frage(int m) {
        druck.wechsel();
        Punkt.Liste l = liste();
        l.status("");
        l.fragen(getString(m == 5 ? R.string.ed_delete_question : R.string.ed_discard), getString(R.string.ed_no), getString(R.string.ed_yes));
        mode = m;
        setContentView(l);
        l.requestFocus();
    }

    private boolean listenTaste(int k) {
        Punkt.Liste l = liste();
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: l.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: l.move(1); return true;
            case KeyEvent.KEYCODE_BACK:
                if (mode == 6) formZeigen(); else if (mode == 5) zeigeAktionen(offen, 1); else zuEinzelheiten(offen);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                if (mode == 3) { if (LOESCHEN.equals(l.current().tag)) frage(5); else formular(offen); return true; }
                boolean ja = l.selected() == 1;
                if (mode == 6 && !ja) formZeigen();
                else if (mode == 5 && ja) loeschen();
                else if (mode == 5) zeigeAktionen(offen, 1);
                else formZu();
                return true;
            }
            default: return false;
        }
    }

    private void loeschen() {
        if (Agenda.aktiv(this)) {
            nachAenderung(getString(Agenda.loeschen(this, offen.id) ? R.string.ed_deleted : R.string.ed_save_failed), null);
            return;
        }
        final Ev e = offen;
        schreiben(liste(), getString(R.string.ed_deleting), getString(R.string.ed_deleted), null, () -> Schreiben.loeschen(this, e));
    }

    // ---------- Formular ----------
    /** Neuer Termin (e == null, am gewaehlten Tag) oder ein vorhandener. */
    private void formular(Ev e) {
        kalender = beschreibbar();
        if (kalender.isEmpty()) { melde(getString(R.string.ed_read_only)); return; }
        offen = e;
        kalPos = 0;
        fUid = java.util.UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
        fBis = null; fBeginn = fEnde = -1;
        if (e == null) {
            fTitel = fOrt = "";
            fVon = (Calendar) sel.clone();
            fErin = Ev.KEINE;
        } else {
            fTitel = e.title; fOrt = e.location;
            fVon = tag(e.start);
            fErin = e.erinnerung();
            Calendar letzter = tag(e.allDay ? Math.max(e.start, e.end - 1) : e.end);
            if (!e.allDay) { fBeginn = minute(e.start); fEnde = minute(e.end); }
            boolean ueberNacht = !e.allDay && fEnde <= fBeginn && e.end - e.start <= NACHT;
            if (!letzter.equals(fVon) && !ueberNacht) fBis = letzter;
            for (int i = 0; i < kalender.size(); i++) if (e.href.isEmpty() ? kalender.get(i).id == e.calId : kalender.get(i).url.equals(e.kal)) kalPos = i;
        }
        if (form == null) {
            form = new android.widget.FrameLayout(this);
            fListe = new Punkt.Liste(this);
            fFeld = new Eingabe(this, "").gross();
            // Die Tastatur meldet die Mitteltaste in einem Textfeld nur als „Fertig“, nicht als Taste
            fFeld.setOnEditorActionListener((v, a, ev) -> {
                if (mode != 4 || schreibt) return true;
                if (fMeldung) meldungWeg.run(); else formTaste(KeyEvent.KEYCODE_DPAD_CENTER);
                return true;
            });
            fFeld.setHighlightColor(0xff4a4a4a);   // markiertes Datum: grau statt Androids Farbe
            form.addView(fListe, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            form.addView(fFeld);
            fListe.addOnLayoutChangeListener((v, l0, t0, r0, b0, l1, t1, r1, b1) -> { if (b0 - t0 != b1 - t1) fFeld.post(() -> fFeld.aufAuswahl(fListe, 0)); });
        }
        fListe.set(zeilen(), 0);
        fZeitAnfang = zeitStand();
        fAnfang = formStand();
        formZeigen();
    }

    /** Bis zwoelf Stunden darf ein Termin ohne eigenen letzten Tag ueber Mitternacht gehen (22:00 bis 1:00). */
    private static final long NACHT = 12 * 3600000L;

    private static Calendar tag(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    private static int minute(long t) { Calendar c = Calendar.getInstance(); c.setTimeInMillis(t); return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE); }

    private static String uhr(int min) { return min < 0 ? "" : String.format(Locale.ROOT, "%02d:%02d", min / 60, min % 60); }

    private String zeitStand() { return fVon.getTimeInMillis() + "|" + (fBis == null ? 0 : fBis.getTimeInMillis()) + "|" + fBeginn + "|" + fEnde; }
    private String formStand() { return fTitel + "\n" + fOrt + "\n" + zeitStand() + "|" + fErin + "|" + kalPos; }

    private void formZeigen() {
        druck.wechsel();
        mode = 4;
        fMeldung = false;
        fListe.status("");
        setContentView(form);
        feldZeigen();
    }

    private static String datumText(Calendar c, String muster) { return c == null ? "" : new SimpleDateFormat(muster, Locale.getDefault()).format(c.getTime()); }

    private Punkt.Item zeile(String tag, int name, String wert, boolean feld) {
        Punkt.Item i = new Punkt.Item(wert, null, tag);
        i.ueber = getString(name); i.zusammen = true; i.feld = feld;
        if (wert.isEmpty()) i.kurz = i.ueber;
        return i;
    }

    private List<Punkt.Item> zeilen() {
        List<Punkt.Item> l = new ArrayList<>();
        l.add(zeile(TITEL, R.string.ed_f_title, fTitel, true));
        l.add(zeile(DATUM, R.string.ed_f_date, datumText(fVon, "EEE dd.MM.yyyy"), true));
        l.add(zeile(BEGINN, R.string.ed_f_start, fBeginn < 0 ? getString(R.string.ed_all_day) : uhr(fBeginn), true));
        if (fBeginn >= 0) l.add(zeile(ENDE, R.string.ed_f_end, uhr(fEnde), true));
        l.add(zeile(BIS, R.string.ed_f_last, datumText(fBis, "EEE dd.MM."), true));
        l.add(zeile(ORT, R.string.ed_f_location, fOrt, true));
        l.add(zeile(ERINNERUNG, R.string.ed_f_reminder, erinText(fErin), false));
        // Bei iCloud bleibt ein Termin in seinem Kalender; umziehen hiesse loeschen und neu anlegen
        if (kalender.size() > 1 && (offen == null || offen.href.isEmpty())) l.add(zeile(KALENDER, R.string.ed_f_calendar, kalender.get(kalPos).name, false));
        l.add(new Punkt.Item(getString(R.string.ed_save), null, SPEICHERN));
        return l;
    }

    private int[] erinWahl() {
        java.util.TreeSet<Integer> w = new java.util.TreeSet<>();
        if (fBeginn >= 0) for (int m : new int[]{0, 5, 10, 15, 30, 60, 120, 1440}) w.add(m);
        else { if (!Agenda.aktiv(this)) w.add(-540); w.add(900); }   // am Tag oder am Vortag um neun
        w.add(Ev.KEINE); w.add(fErin);
        int[] a = new int[w.size()]; int i = 0;
        for (int m : w) a[i++] = m;
        return a;
    }

    private String erinText(int m) {
        if (m == Ev.KEINE) return getString(R.string.ed_rem_none);
        if (fBeginn < 0) {
            int tage = (int) Math.ceil(m / 1440.0);
            String u = uhr(tage * 1440 - m);
            return tage <= 0 ? getString(R.string.ed_rem_day, u) : tage == 1 ? getString(R.string.ed_rem_eve, u) : getString(R.string.ed_rem_days_at, tage, u);
        }
        if (m == 0) return getString(R.string.ed_rem_start);
        if (m < 0) return getString(R.string.ed_rem_after, -m);
        if (m % 1440 == 0) return m == 1440 ? getString(R.string.ed_rem_day1) : getString(R.string.ed_rem_days, m / 1440);
        return m % 60 == 0 ? getString(R.string.ed_rem_h, m / 60) : getString(R.string.ed_rem_min, m);
    }

    /** Ist eine Eingabezeile gewaehlt, liegt dort das Textfeld; Datum und Zeit sind markiert, Tippen ersetzt sie. */
    private void feldZeigen() {
        Punkt.Item it = fListe.current();
        if (it == null || !it.feld || fMeldung || schreibt) {
            fFeld.setVisibility(View.GONE); fFeld.hideKeyboard(); fListe.requestFocus(); return;
        }
        String t, hin = ""; int typ = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        int tagTyp = InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE, zeitTyp = InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME;
        switch ((String) it.tag) {
            case TITEL: t = fTitel; break;
            case ORT: t = fOrt; break;
            case DATUM: t = datumText(fVon, "dd.MM.yyyy"); typ = tagTyp; break;
            case BIS: t = datumText(fBis, "dd.MM.yyyy"); typ = tagTyp; hin = getString(R.string.ed_same_day); break;
            case BEGINN: t = uhr(fBeginn); typ = zeitTyp; hin = getString(R.string.ed_all_day); break;
            default: t = uhr(fEnde); typ = zeitTyp; break;
        }
        fFeld.setInputType(typ);
        fFeld.setHint(hin);
        fFeld.setText(t);
        fFeld.setVisibility(View.VISIBLE);
        fFeld.aufAuswahl(fListe, 0);
        fFeld.requestFocus();
        fFeld.setSelection(t.length());
        // Erst markieren, wenn die Tastatur auf das neue Feld umgestellt hat: sie schliesst dabei ihr letztes Wort ab
        // und wuerde einen schon markierten Text durch nichts ersetzen.
        h.removeCallbacks(markieren);
        if (typ == tagTyp || typ == zeitTyp) { markiert = t; h.postDelayed(markieren, 200); }
    }

    private String markiert = "";
    private final Runnable markieren = () -> { if (mode == 4 && fFeld.isShown() && fFeld.getText().toString().equals(markiert)) fFeld.selectAll(); };

    /** Eingabe der gewaehlten Zeile uebernehmen; false (mit Meldung), wenn sie nicht stimmt. */
    private boolean uebernehmen() {
        Punkt.Item it = fListe.current();
        if (it == null || !it.feld) return true;
        String t = fFeld.getText().toString().trim();
        switch ((String) it.tag) {
            case TITEL: fTitel = t; break;
            case ORT: fOrt = t; break;
            case DATUM: {
                Calendar d = datum(t);
                if (d == null) { meldung(R.string.ed_bad_date); return false; }
                if (fBis != null) fBis.add(Calendar.DAY_OF_MONTH, (int) Math.round((d.getTimeInMillis() - fVon.getTimeInMillis()) / 86400000.0));   // die Laenge bleibt
                fVon = d;
                break;
            }
            case BIS: {
                Calendar d = t.isEmpty() ? null : datum(t);
                if (!t.isEmpty() && d == null) { meldung(R.string.ed_bad_date); return false; }
                if (d != null && d.before(fVon)) { meldung(R.string.ed_end_before); return false; }
                fBis = d == null || d.equals(fVon) ? null : d;
                break;
            }
            case BEGINN: {
                int[] z = t.isEmpty() ? null : zeit(t);
                if (!t.isEmpty() && z == null) { meldung(R.string.ed_bad_time); return false; }
                int neu = z == null ? -1 : z[0] * 60 + z[1];
                if ((neu < 0) != (fBeginn < 0)) {
                    fEnde = neu < 0 ? -1 : (neu + 60) % 1440;
                    fErin = neu < 0 ? Ev.KEINE : 15;
                } else if (neu >= 0 && fEnde >= 0) {   // das Ende wandert mit
                    int e = fEnde + neu - fBeginn;
                    if (fBis != null && (e < 0 || e >= 1440)) { fBis.add(Calendar.DAY_OF_MONTH, e < 0 ? -1 : 1); if (!fBis.after(fVon)) fBis = null; }
                    fEnde = (e + 1440) % 1440;
                }
                fBeginn = neu;
                break;
            }
            default: {
                int[] z = t.isEmpty() ? null : zeit(t);
                if (!t.isEmpty() && z == null) { meldung(R.string.ed_bad_time); return false; }
                fEnde = z == null ? (fBeginn + 60) % 1440 : z[0] * 60 + z[1];   // ohne Ende: eine Stunde
            }
        }
        fListe.auffrischen(zeilen());
        return true;
    }

    private void formTaste(int k) {
        Object tag = fListe.current() == null ? null : fListe.current().tag;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: if (uebernehmen() && fListe.move(-1)) feldZeigen(); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (uebernehmen() && fListe.move(1)) feldZeigen(); break;
            case KeyEvent.KEYCODE_CALL: if (uebernehmen()) speichern(); break;   // Anruftaste speichert wie bei Punkt
            default:
                if (SPEICHERN.equals(tag)) speichern();
                else if (KALENDER.equals(tag)) { kalPos = (kalPos + 1) % kalender.size(); fListe.auffrischen(zeilen()); }
                else if (ERINNERUNG.equals(tag)) {
                    int[] w = erinWahl(); int i = 0;
                    while (w[i] != fErin) i++;
                    fErin = w[(i + 1) % w.length];
                    fListe.auffrischen(zeilen());
                } else if (uebernehmen() && fListe.move(1)) feldZeigen();   // Punkt in einem Feld = weiter
        }
    }

    /** Zurueck im Formular: ungespeicherte Aenderungen erst nach Rueckfrage verwerfen. */
    private void formVerlassen() {
        Punkt.Item it = fListe.current();
        if (it != null && it.feld) {
            String t = fFeld.getText().toString().trim();
            if (TITEL.equals(it.tag)) fTitel = t; else if (ORT.equals(it.tag)) fOrt = t;
        }
        fFeld.hideKeyboard();
        if (formStand().equals(fAnfang)) formZu(); else { fListe.auffrischen(zeilen()); frage(6); }
    }

    private final Runnable meldungWeg = () -> { if (fMeldung && !schreibt) { fMeldung = false; fListe.status(""); if (mode == 4) feldZeigen(); } };

    /** Meldung allein und mittig; danach (oder mit der naechsten Taste) steht wieder dieselbe Zeile da. */
    private void meldung(String s) {
        fMeldung = true;
        feldZeigen();
        fListe.status(s);
        h.removeCallbacks(meldungWeg); h.postDelayed(meldungWeg, Punkt.Liste.HINWEIS_MS);
    }
    private void meldung(int s) { meldung(getString(s)); }

    private void waehle(String tag) {
        for (int i = 0; i < zeilen().size(); i++) if (tag.equals(zeilen().get(i).tag)) fListe.move(i - fListe.selected());
    }

    private void speichern() {
        if (fTitel.isEmpty()) { waehle(TITEL); meldung(R.string.ed_no_title); return; }
        final Ev e = new Ev();
        e.title = fTitel; e.location = fOrt; e.allDay = fBeginn < 0; e.erinnerung(fErin);
        if (offen != null) { e.id = offen.id; e.calId = offen.calId; }
        if (offen != null && zeitStand().equals(fZeitAnfang)) { e.start = offen.start; e.end = offen.end; }   // unveraendert, auch Sekunden
        else {
            Calendar bis = (Calendar) (fBis == null ? fVon : fBis).clone(), von = (Calendar) fVon.clone();
            if (e.allDay) bis.add(Calendar.DAY_OF_MONTH, 1);
            else {
                von.set(Calendar.HOUR_OF_DAY, fBeginn / 60); von.set(Calendar.MINUTE, fBeginn % 60);
                bis.set(Calendar.HOUR_OF_DAY, fEnde / 60); bis.set(Calendar.MINUTE, fEnde % 60);
                if (fBis == null && fEnde < fBeginn) {   // ueber Mitternacht; Ende = Beginn ist ein Termin ohne Dauer (etwa aus iCloud)
                    bis.add(Calendar.DAY_OF_MONTH, 1);
                    if (bis.getTimeInMillis() - von.getTimeInMillis() > NACHT) { waehle(ENDE); meldung(R.string.ed_end_before); return; }
                }
            }
            e.start = von.getTimeInMillis(); e.end = bis.getTimeInMillis();
        }
        final Agenda.Kal kal = kalender.get(kalPos);
        sel = (Calendar) fVon.clone();
        if (Agenda.aktiv(this)) {
            nachAenderung(getString(Agenda.speichern(this, e, kal.id) >= 0 ? R.string.ed_saved : R.string.ed_save_failed), e);
            return;
        }
        final Ev alt = offen; final String uid = fUid;
        schreiben(fListe, getString(R.string.ed_saving), getString(R.string.ed_saved), e, () -> {
            if (alt == null) { Schreiben.anlegen(this, e, kal, uid); Sync.prefs(this).edit().putString("zuletzt", kal.url).apply(); }
            else Schreiben.aendern(this, alt, e);
        });
    }

    private interface Auftrag { void run() throws Schreiben.Fehler; }

    /** Aenderung bei iCloud im Hintergrund. Klappt sie nicht, bleibt das Formular mit allen Eingaben stehen. */
    private void schreiben(final Punkt.Liste l, String laeuft, final String fertig, final Ev ziel, final Auftrag a) {
        schreibt = true;
        if (mode == 4) feldZeigen();
        l.status(laeuft);
        new Thread(() -> {
            Schreiben.Fehler f = null;
            try { a.run(); } catch (Schreiben.Fehler x) { f = x; }
            final Schreiben.Fehler fehler = f;
            final List<Ev> frisch = Sync.load(this);
            runOnUiThread(() -> {
                schreibt = false;
                l.status("");
                stand++; events = frisch;
                if (fehler != null && !fehler.veraltet && mode == 4) { meldung(fehler.getMessage()); return; }
                zurTagesansicht(fehler == null ? ziel : offen);
                melde(fehler == null ? fertig : fehler.getMessage());
                if (fehler != null && fehler.veraltet) sync(false);   // den Stand des Servers holen
            });
        }).start();
    }

    /** Nach Speichern/Loeschen in Androids Speicher: neu lesen, Erinnerungen stellen, gleich abgleichen, zurueck in die Tagesansicht. */
    private void nachAenderung(String meldung, Ev ziel) {
        stand++; events = Sync.load(this);
        Erinnerung.plan(this, events);
        Agenda.abgleichen(this);
        zurTagesansicht(ziel);
        melde(meldung);
    }

    /** „14.12.2026“, „14.12.26“, „14.12“, „14122026“, „1412“ (ohne Jahr: dieses, im Dezember meint „05.01“ aber den naechsten Januar). */
    static Calendar datum(String s) {
        String d = s.trim();
        int tagN, mon, jahr = Calendar.getInstance().get(Calendar.YEAR);
        boolean ohneJahr = true;
        try {
            String[] t = d.split("[.\\-/ ]+");
            if (t.length >= 2) {
                tagN = Integer.parseInt(t[0]); mon = Integer.parseInt(t[1]);
                if (t.length >= 3 && !t[2].isEmpty()) { jahr = Integer.parseInt(t[2]); ohneJahr = false; }
            } else if (d.length() == 8 || d.length() == 6 || d.length() == 4) {
                tagN = Integer.parseInt(d.substring(0, 2)); mon = Integer.parseInt(d.substring(2, 4));
                if (d.length() > 4) { jahr = Integer.parseInt(d.substring(4)); ohneJahr = false; }
            } else return null;
        } catch (NumberFormatException x) { return null; }
        if (jahr < 100) jahr += 2000;
        if (mon < 1 || mon > 12 || tagN < 1 || jahr < 1970 || jahr > 2200) return null;
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(jahr, mon - 1, 1);
        if (tagN > c.getActualMaximum(Calendar.DAY_OF_MONTH)) return null;
        c.set(Calendar.DAY_OF_MONTH, tagN);
        if (ohneJahr && c.getTimeInMillis() < System.currentTimeMillis() - 183 * 86400000L) c.add(Calendar.YEAR, 1);
        return c;
    }

    /** „14:30“, „14.30“, „1430“, „930“, „14“ -> {Stunde, Minute}; null = ungueltig. */
    static int[] zeit(String s) {
        String d = s.trim();
        int hh, mm;
        try {
            String[] t = d.split("[:.\\- ]+");
            if (t.length >= 2) { hh = Integer.parseInt(t[0]); mm = Integer.parseInt(t[1]); }
            else if (d.length() >= 3 && d.length() <= 4) { hh = Integer.parseInt(d.substring(0, d.length() - 2)); mm = Integer.parseInt(d.substring(d.length() - 2)); }
            else if (d.length() >= 1 && d.length() <= 2) { hh = Integer.parseInt(d); mm = 0; }
            else return null;
        } catch (NumberFormatException x) { return null; }
        return hh >= 0 && hh <= 23 && mm >= 0 && mm <= 59 ? new int[]{hh, mm} : null;
    }

    // ---------------------------------------------------------------- Einrichtung
    /** Einrichtung wie Punkts Eingabezeilen: Titel 24 weiss, gewaehlte Zeile 40 weiss, die anderen 24 grau; „Speichern“ als Zeile. */
    private View buildSetup() {
        final float k = Punkt.scale(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundColor(Punkt.BG);
        l.setPadding(0, (int) (14 * k), 0, 0);
        TextView t = new TextView(this);
        t.setText(status.isEmpty() ? getString(R.string.connect_icloud) : status);
        t.setTextColor(Punkt.FG); t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * k); t.setTypeface(font);
        t.setPadding((int) ((Punkt.FOCUS_X + 3) * k), 0, (int) (6 * k), (int) (4 * k));
        t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l.addView(t);
        final EditText user = field(getString(R.string.apple_id), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        user.setText(Sync.prefs(this).getString("user", ""));
        final EditText pass = field(getString(R.string.app_password), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final TextView speichern = new TextView(this);
        speichern.setText(getString(R.string.save)); speichern.setTypeface(font);
        speichern.setFocusable(true); speichern.setDefaultFocusHighlightEnabled(false);
        speichern.setOnFocusChangeListener((v, f) -> zeile(speichern, f));
        zeile(speichern, false);
        l.addView(user); l.addView(pass); l.addView(speichern);
        final long[] sprung = {0};   // die Tastatur meldet OK als „Weiter“ und als Taste: nur eine Zeile weiter, sonst waere das Passwort uebersprungen
        final java.util.function.Consumer<View> weiter = v -> {
            long jetzt = android.os.SystemClock.uptimeMillis();
            if (jetzt - sprung[0] < 200) return;
            sprung[0] = jetzt;
            (v == user ? pass : speichern).requestFocus();   // Punkt: weiter zur naechsten Zeile
        };
        TextView.OnEditorActionListener fertig = (v, a, ev) -> { weiter.accept(v); return true; };
        user.setOnEditorActionListener(fertig); pass.setOnEditorActionListener(fertig);
        View.OnKeyListener save = new View.OnKeyListener() {
            @Override public boolean onKey(View v, int c, KeyEvent e) {
                if (e.getAction() != KeyEvent.ACTION_DOWN || (c != KeyEvent.KEYCODE_DPAD_CENTER && c != KeyEvent.KEYCODE_ENTER)) return false;
                if (v != speichern) { weiter.accept(v); return true; }
                if (android.os.SystemClock.uptimeMillis() - sprung[0] < 200) return true;
                if (user.getText().toString().trim().isEmpty()) { user.requestFocus(); return true; }
                if (pass.getText().toString().trim().isEmpty()) { pass.requestFocus(); return true; }
                Sync.prefs(MainActivity.this).edit().putString("user", user.getText().toString().trim())
                        .putString("pass", pass.getText().toString().trim()).apply();
                status = "";
                show(0);
                Erinnerung.job(MainActivity.this);   // Abgleich im Hintergrund ab sofort, nicht erst beim naechsten Start
                sync(true);
                return true;
            }
        };
        user.setOnKeyListener(save); pass.setOnKeyListener(save); speichern.setOnKeyListener(save);
        return l;
    }

    /** Zeile wie in Punkts Listen: gewaehlt 40 weiss ab 5, sonst 24 grau ab 30. */
    private void zeile(TextView v, boolean gewaehlt) {
        float k = Punkt.scale(this);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, (gewaehlt ? Punkt.FOCUS_T : Punkt.ROW_T) * k);
        v.setTextColor(gewaehlt ? Punkt.FG : Punkt.DIM);
        if (v instanceof EditText) v.setHintTextColor(gewaehlt ? Punkt.FAINT : Punkt.DIM);
        v.setPadding((int) ((gewaehlt ? Punkt.FOCUS_X : Punkt.ROW_X) * k), 0, (int) (6 * k), 0);
        v.setMinHeight((int) ((gewaehlt ? Punkt.FOCUS_H : Punkt.ROW_H) * k));
    }

    private EditText field(String hint, int type) {
        final EditText e = new EditText(this);
        e.setBackground(null);
        e.setDefaultFocusHighlightEnabled(false);
        e.setHint(hint); e.setInputType(type); e.setSingleLine(true);
        e.setTypeface(font);
        e.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setOnFocusChangeListener((v, f) -> zeile(e, f));
        zeile(e, false);
        return e;
    }
}
