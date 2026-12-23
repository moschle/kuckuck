package de.schlenstedt.mp02.wecker;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Uhr wie das Punkt-Original (DeskClock): Wecker, Timer, Stoppuhr.
 * Wecker: Alles löschen, Neu, dann die Wecker; Punkt auf einem Wecker = Menue (Ausschalten/Anschalten, Bearbeiten, Löschen).
 * Ein Kreis am Ende der Zeile sagt an oder aus (Weckerliste, Tage, Auswahllisten); Werte stehen in der Zeile, gewaehlt gross.
 * Bearbeiten: Zeit, Wiederholung, Weckton (alle Toene aus /system/media/audio, mit Probehoeren) und die Optionen.
 * Zeit stellen: hoch/runter oder Ziffern, Punkt = weiter. Nichts laeuft im Takt, ausser der sichtbaren Anzeige.
 * Dazu wie bei Mudita je Wecker oder als Standard: Anschwellen, Vorwecken, Schlummern (mit Hoechstzahl), Vibration;
 * und die Schlafenszeit (Zubettgehen/Aufwachen fuer Mo–Fr und Sa–So, Nicht stoeren, Einschlafen mit …).
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final int HAUPT = 0, WECKER = 1, MENUE = 2, STELLEN = 3, TON = 4, GROSS = 5;
    // Wochentage lang: R.array.days_long; ORDNER: Punkts Tonordner
    static final String[] ORDNER = {"alarms", "ringtones", "notifications", "ui"};

    interface Wahl { void nimm(String eintrag); }
    interface Zahl { void nimm(int wert); }

    final Handler h = new Handler();
    Punkt.Liste liste;
    Stellen stellen;
    Gross gross;
    TextView titel, toast;
    int modus = HAUPT, selHaupt, selWecker;
    Plan.W w; // in Bearbeitung
    Wahl wahl;
    Runnable menueZurueck;
    MediaPlayer probe;
    boolean uhrZeigen; // Gross zeigt Stoppuhr (sonst laufenden Timer)
    boolean global; // Einstellungen gelten dem Standard (sonst dem Wecker w)
    Plan.W std;     // Standard in Bearbeitung
    Runnable tonZurueck;
    float k;

    boolean gleich;        // dieselbe Seite mit neuem Wert: auffrischen statt hereinschieben
    boolean neuVonHaupt, neuVonAussen;   // von wo aus „Neuer Wecker“ geoeffnet wurde: dorthin fuehrt Zurueck
    boolean timerMenue;   // Menue des laufenden Timers: der Titel zaehlt mit, wie bei Punkt
    final Runnable titelLauf = new Runnable() {
        @Override public void run() {
            if (!timerMenue || modus != MENUE) return;
            if (timerRest() <= 0 && timerEnde() <= System.currentTimeMillis()) { haupt(); return; }
            liste.ueberschrift = gross.rest(); liste.invalidate();
            h.postDelayed(this, 1000);
        }
    };

    final Runnable toastWeg = () -> toast.setVisibility(View.GONE);

    TextView text(float px, int farbe) {
        TextView t = new TextView(this);
        t.setTypeface(Punkt.FONT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * k);
        t.setTextColor(farbe);
        t.setSingleLine(true);
        return t;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        k = Punkt.scale(this);
        liste = new Punkt.Liste(this);
        stellen = new Stellen(this);
        gross = new Gross(this);
        titel = text(24, Punkt.FG);
        titel.setPadding(Punkt.FOCUS_X, (int) (10 * k), 5, (int) (10 * k));
        toast = text(24, Punkt.FG);   // wie Punkts Meldung: allein und mittig, Zeilengroesse
        toast.setGravity(Gravity.CENTER); toast.setSingleLine(false);
        toast.setPadding(Punkt.ROW_X, 0, Punkt.ROW_X, 0);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(stellen);
        root.addView(gross);
        root.addView(titel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        root.addView(toast, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        toast.setVisibility(View.GONE);
        haupt();
        oeffne(getIntent());
        // „Guten Morgen“ liest /sdcard/MP02 (Wetter, Termine); ohne die Erlaubnis zeigt es nur Gruss und Akku
        erlaubnis(false, android.Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); oeffne(i); }

    /** Der Helfer verweist hierher („Sanft wecken“ und Schlafenszeit wohnen jetzt im Wecker). */
    void oeffne(Intent i) {
        String seite = i == null ? null : i.getStringExtra("seite");
        if ("einstellungen".equals(seite)) einstellungen(0);
        else if ("schlafenszeit".equals(seite)) schlafenszeit(0);
        else if (i != null && i.getIntExtra("timer", 0) > 0) {
            long ms = i.getIntExtra("timer", 0) * 1000L;
            Plan.sp(this).edit().putLong("timerDauer", ms).putLong("timer", System.currentTimeMillis() + ms).putLong("timerRest", 0).apply();
            Plan.planen(this);
            uhrZeigen = false;
            zeige(GROSS);
        } else if (i != null && i.hasExtra("neu")) {
            neu(); neuVonAussen = true; w.name = i.getStringExtra("neu");
        } else if (i != null && i.hasExtra("wiederholung")) {
            int id = i.getIntExtra("wiederholung", -1);
            for (Plan.W x : Plan.laden(this)) if (x.id == id) { w = x; nachNeu = true; wiederholung(); break; }
        }
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        titel.setBackgroundColor(Punkt.BG);
        toast.setBackgroundColor(Punkt.BG);
        if (modus == HAUPT) haupt();
        else if (modus == WECKER) wecker(liste.selected());
        else if (modus == GROSS) gross.weiter();
        else if (timerMenue) h.post(titelLauf);
    }

    @Override protected void onPause() { super.onPause(); stoppeProbe(); h.removeCallbacks(gross.tick); h.removeCallbacks(titelLauf); }

    void zeige(int m) {
        if (modus == TON && m != TON) stoppeProbe();
        modus = m;
        timerMenue = false; h.removeCallbacks(titelLauf);
        liste.setVisibility(m == STELLEN || m == GROSS ? View.GONE : View.VISIBLE);
        stellen.setVisibility(m == STELLEN ? View.VISIBLE : View.GONE);
        gross.setVisibility(m == GROSS ? View.VISIBLE : View.GONE);
        titel.setVisibility(m == MENUE && titel.getText().length() > 0 ? View.VISIBLE : View.GONE);
        (m == STELLEN ? stellen : m == GROSS ? gross : (View) liste).requestFocus();
        if (m == GROSS) gross.weiter(); else h.removeCallbacks(gross.tick);
    }

    void melde(String s) {
        toast.setText(s);
        toast.setVisibility(View.VISIBLE);
        h.removeCallbacks(toastWeg);
        h.postDelayed(toastWeg, 3000);
    }

    static String zwei(long n) { return String.format(Locale.ROOT, "%02d", n); }

    static String hms(long ms) { long s = ms / 1000; return zwei(s / 3600) + ":" + zwei(s / 60 % 60) + ":" + zwei(s % 60); }

    /** Liste zeigen; Punkts Uhr setzt die Auswahl hoeher als der Startbildschirm (am MP02 gemessen). */
    void setze(List<Punkt.Item> it, int sel, int grund) {
        liste.grund = grund;
        if (gleich) liste.auffrischen(it, sel); else liste.set(it, sel);
        gleich = false;
        liste.versatz = -4;
        liste.hint = "";
    }

    /** Wertzeile wie in Punkts Einstellungen: ungewaehlt „Name Wert“, gewaehlt der Name klein ueber dem grossen Wert. */
    static Punkt.Item wert(String name, String wert, Object tag) {
        Punkt.Item it = new Punkt.Item(wert, null, tag);
        it.ueber = name; it.zusammen = true; it.kurz = name;
        return it;
    }

    /** Zeile mit Kreis am Ende: gefuellt = an, Ring = aus. */
    static Punkt.Item kreis(String text, boolean an, Object tag) {
        Punkt.Item it = new Punkt.Item(text, null, tag);
        it.haken = an ? 2 : 1;
        return it;
    }

    String anAus(boolean an) { return getString(an ? R.string.on : R.string.off); }

    void menue(String t, List<String> e, int sel, Wahl wa, Runnable zurueck) {
        List<Punkt.Item> it = new ArrayList<>();
        for (String s : e) it.add(new Punkt.Item(s));
        setze(it, sel, 0);
        titel.setText(""); liste.ueberschrift = t == null || t.isEmpty() ? null : t;   // Titel wie bei Punkt direkt ueber der Auswahl
        if (e.size() == 2 && e.get(0).equals(getString(R.string.no))) { liste.frage = t; titel.setText(""); }   // Rueckfrage wie bei Punkt: grauer Grund
        wahl = wa; menueZurueck = zurueck;
        zeige(MENUE);
    }

    /** Menue mit zweiter Zeile (Wert) je Eintrag; wa bekommt den tag (String) des Eintrags. */
    void menueMit(String t, List<Punkt.Item> it, int sel, Wahl wa, Runnable zurueck) {
        setze(it, sel, 0);
        titel.setText(""); liste.ueberschrift = t == null || t.isEmpty() ? null : t;   // Titel wie bei Punkt direkt ueber der Auswahl
        wahl = e -> { Punkt.Item x = liste.current(); if (x != null) wa.nimm((String) x.tag); };
        menueZurueck = zurueck;
        zeige(MENUE);
    }

    void frage(String t, Runnable ja, Runnable nein) {
        final String jaText = getString(R.string.yes);
        menue(t, Arrays.asList(getString(R.string.no), jaText), 0, e -> (jaText.equals(e) ? ja : nein).run(), nein);
    }

    long timerEnde() { return Plan.sp(this).getLong("timer", 0); }
    /** Angehaltener Timer: verbleibende Zeit (sonst 0). */
    long timerRest() { return Plan.sp(this).getLong("timerRest", 0); }
    void timerStellen() {
        long d = Plan.sp(this).getLong("timerDauer", 0) / 1000;
        stellen.start(null, new int[]{(int) (d / 3600), (int) (d / 60 % 60), (int) (d % 60)}, new int[]{23, 59, 59}, new String[]{getString(R.string.unit_h), getString(R.string.unit_min), getString(R.string.unit_s)}, 77, 2);
    }

    // ---------- Hauptliste (ClockMain) ----------

    void haupt() {
        // nur die Namen, wie bei Punkt; Zustaende stehen auf den Seiten selbst
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.alarm), null, "wecker"));
        it.add(new Punkt.Item(getString(R.string.world_clock), null, "welt"));
        it.add(new Punkt.Item(getString(R.string.timer), null, "timer"));
        it.add(new Punkt.Item(getString(R.string.stopwatch), null, "uhr"));
        it.add(new Punkt.Item(getString(R.string.bedtime), null, "schlaf"));
        it.add(new Punkt.Item(getString(R.string.settings), null, "einst"));
        setze(it, selHaupt, 0);
        zeige(HAUPT);
    }

    // ---------- Wecker (AlarmMain) ----------

    void wecker(int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.delete_all), null, "alle"));
        it.add(new Punkt.Item(getString(R.string.new_alarm), null, "neu"));
        for (Plan.W x : Plan.laden(this)) it.add(kreis(zeile(x), x.an || Plan.schlummert(this, x.id) > 0, x));
        setze(it, sel < 0 ? 1 : sel, Punkt.SCHWARZ);   // wie Punkt: beginnt auf „Neu“
        if (it.size() > 2) liste.trenner = 2;
        zeige(WECKER);
    }

    void zurWecker() {
        int sel = -1;
        List<Plan.W> l = Plan.laden(this);
        for (int i = 0; w != null && i < l.size(); i++) if (l.get(i).id == w.id) sel = i + 2;
        wecker(sel >= 0 ? sel : selWecker);
    }

    void sichern() {
        List<Plan.W> l = Plan.laden(this);
        boolean da = false;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == w.id) { l.set(i, w); da = true; }
        if (!da) l.add(w);
        Plan.speichern(this, l);
        Plan.planen(this);
    }

    /** Zeile eines Weckers; schlummert er, steht da, wann er wieder klingelt. */
    String zeile(Plan.W x) {
        long s = Plan.schlummert(this, x.id);
        if (s == 0) return Plan.zeile(this, x);
        java.util.Calendar c = java.util.Calendar.getInstance(); c.setTimeInMillis(s);
        return Punkt.uhr(this, c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE)) + " " + getString(R.string.snoozing);
    }

    void weckerMenue() { weckerMenue(0); }

    /** Wie bei Punkt: Ausschalten, Löschen, Bearbeiten; nach dem Schalten bleibt das Menue stehen und das Wort wechselt. */
    void weckerMenue(int sel) {
        final String bearb = getString(R.string.edit), loesch = getString(R.string.delete);
        final boolean an = w.an || Plan.schlummert(this, w.id) > 0;   // ein einmaliger ist nach dem Klingeln aus, schlummert aber noch
        menue(zeile(w), Arrays.asList(getString(an ? R.string.turn_off : R.string.turn_on), loesch, bearb), sel, e -> {
            if (e.equals(bearb)) bearbeiten(0);
            else if (e.equals(loesch)) {
                List<Plan.W> l = Plan.laden(this);
                for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == w.id) l.remove(i);
                Plan.speichern(this, l);
                Plan.schlummerAus(this, w.id, false);
                Plan.planen(this);
                w = null;
                wecker(l.isEmpty() ? 1 : Math.min(selWecker, l.size() + 1));
            } else {
                w.an = !an;
                if (!w.an) Plan.schlummerAus(this, w.id, false);
                sichern();
                gleich = true;
                weckerMenue(0);
            }
        }, this::zurWecker);
        liste.grund = Punkt.SCHWARZ;   // bei Punkt ein Fenster ohne eigenen Grund ueber der schwarzen Weckerliste (CustomDialog, nicht der graue ChoiceDialog)
    }

    void bearbeiten(int sel) {
        global = false;
        List<Punkt.Item> it = new ArrayList<>();
        it.add(wert(getString(R.string.time), Punkt.uhr(this, w.h, w.m), "zeit"));
        it.add(wert(getString(R.string.repeat), Plan.tage(this, w.tage), "tage"));
        it.add(wert(getString(R.string.alarm_sound), w.ton.isEmpty() ? getString(R.string.as_default) : tonName(w.ton), "ton"));
        it.add(new Punkt.Item(getString(R.string.ringing_page), null, "klingeln"));
        menueMit(null, it, sel, e -> {
            if (e.equals("klingeln")) klingeln(0);
            else if (e.equals("zeit")) stellen.start(null, new int[]{w.h, w.m}, new int[]{23, 59}, new String[]{"", ""}, 75, 1);
            else if (e.equals("tage")) wiederholung();
            else if (e.equals("ton")) { tonZurueck = () -> bearbeiten(2); toene(); }
        }, this::zurWecker);   // Grund wie bei Punkt (AlarmEditSet: sim_background); schwarz sind dort nur Weckerliste und Zeiteingabe
    }

    /** Wie dieser eine Wecker klingelt: Anschwellen, Vorwecken, Schlummern, Vibration (sonst wie der Standard). */
    void klingeln(int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        optionenZeilen(it, w);
        menueMit(null, it, sel, e -> { int s = liste.selected(); option(e, () -> klingeln(s)); }, () -> bearbeiten(3));
        liste.grund = Punkt.SCHWARZ;   // dieselben Zeilen wie in den Einstellungen der Uhr: schwarz wie dort
    }

    // ---------- Anschwellen, Vorwecken, Schlummern, Vibration (je Wecker oder Standard) ----------

    static final String[] OPT = {"anschwellen", "vorwecken", "schlummer", "wiederholen", "vibration"};
    String[] optName() { return getResources().getStringArray(R.array.option_names); } // Anschwellen, Vorwecken, Schlummern, …

    static int[] werte(String o) {
        switch (o) {
            case "anschwellen": return Plan.ANSCHWELLEN;
            case "vorwecken": return Plan.VORWECKEN;
            case "schlummer": return Plan.SCHLUMMER;
            case "wiederholen": return Plan.WIEDERHOLEN;
            default: return new int[]{1, 0};
        }
    }

    String wertText(String o, int v) {
        String aus = getString(R.string.off);
        switch (o) {
            case "anschwellen": return v == 0 ? getString(R.string.swell_off) : v < 60 ? getString(R.string.over_s, v) : getString(R.string.over_min, v / 60);
            case "vorwecken": return v == 0 ? aus : getString(R.string.gong_before, v);
            case "schlummer": return v == 0 ? aus : getString(R.string.n_min, v);
            case "wiederholen": return v == 0 ? getString(R.string.unlimited) : v + "×";
            default: return anAus(v == 1);
        }
    }

    static int hole(Plan.W x, String o) {
        switch (o) {
            case "anschwellen": return x.anschwellen;
            case "vorwecken": return x.vorwecken;
            case "schlummer": return x.schlummer;
            case "wiederholen": return x.wiederholen;
            default: return x.vibration;
        }
    }

    static void setze(Plan.W x, String o, int v) {
        switch (o) {
            case "anschwellen": x.anschwellen = v; break;
            case "vorwecken": x.vorwecken = v; break;
            case "schlummer": x.schlummer = v; break;
            case "wiederholen": x.wiederholen = v; break;
            default: x.vibration = v;
        }
    }

    Plan.W ziel() { return global ? std : w; }

    void zielSichern() {
        if (global) { Plan.standardSichern(this, std); Plan.planen(this); }
        else sichern();
    }

    void optionenZeilen(List<Punkt.Item> it, Plan.W x) {
        for (int i = 0; i < OPT.length; i++) {
            int v = hole(x, OPT[i]);
            it.add(wert(optName()[i], v < 0 ? getString(R.string.as_default) : wertText(OPT[i], v), OPT[i]));
        }
    }

    /** Auswahlliste fuer eine Option; beim einzelnen Wecker zuerst „Wie Standard“. */
    void option(String o, Runnable zurueck) {
        int i = Arrays.asList(OPT).indexOf(o);
        if (i < 0) { zurueck.run(); return; }
        final int[] v = werte(o);
        final List<Integer> wahlWerte = new ArrayList<>();
        List<Punkt.Item> it = new ArrayList<>();
        int aktuell = hole(ziel(), o), sel = 0;
        if (!global) { wahlWerte.add(-1); it.add(kreis(getString(R.string.as_default), aktuell < 0, "w")); }
        for (int x : v) {
            if (x == aktuell) sel = it.size();
            wahlWerte.add(x);
            it.add(kreis(wertText(o, x), x == aktuell, "w"));
        }
        menueMit(optName()[i], it, sel, e -> {
            setze(ziel(), o, wahlWerte.get(liste.selected()));
            zielSichern();
            Punkt.Liste.zurueck();
            zurueck.run();
        }, zurueck);
        liste.grund = Punkt.SCHWARZ;
    }

    /** Auswahlliste mit Titel und Kreisen fuer einen gespeicherten Wert. */
    void auswahl(String t, String[] namen, int aktuell, Zahl nimm, Runnable zurueck) {
        List<Punkt.Item> it = new ArrayList<>();
        for (int i = 0; i < namen.length; i++) it.add(kreis(namen[i], i == aktuell, "w"));
        menueMit(t, it, Math.max(0, aktuell), e -> { int i = liste.selected(); Punkt.Liste.zurueck(); nimm.nimm(i); }, zurueck);
        liste.grund = Punkt.SCHWARZ;
    }

    // ---------- Einstellungen (Standard fuer alle Wecker) ----------

    void einstellungen(int sel) {
        global = true;
        std = Plan.standard(this);
        List<Punkt.Item> it = new ArrayList<>();
        it.add(wert(getString(R.string.alarm_sound), std.ton.isEmpty() ? getString(R.string.system_alarm_sound) : tonName(std.ton), "ton"));
        optionenZeilen(it, std);
        it.add(wert(getString(R.string.good_morning), anAus(Schlaf.opt(this, Schlaf.GUTEN_MORGEN)), Schlaf.GUTEN_MORGEN));
        menueMit(null, it, sel, e -> {
            int s = liste.selected();
            if (e.equals("ton")) { tonZurueck = () -> einstellungen(0); toene(); }
            else if (e.equals(Schlaf.GUTEN_MORGEN)) { umschalten(e); gleich = true; einstellungen(s); }
            else if (e.equals("vibration")) { std.vibration = 1 - std.vibration; zielSichern(); gleich = true; einstellungen(s); }   // an/aus wechselt gleich
            else option(e, () -> einstellungen(s));
        }, this::haupt);
        liste.grund = Punkt.SCHWARZ;
    }

    void umschalten(String key) { Plan.sp(this).edit().putBoolean(key, !Schlaf.opt(this, key)).apply(); }

    // ---------- Schlafenszeit ----------

    /** An/aus, die beiden Naechte als grosse Zeiten, Einschlafen; was nachts sonst geschieht, steht auf einer eigenen Seite mit Kreisen. */
    void schlafenszeit(int sel) {
        SharedPreferences sp = Plan.sp(this);
        boolean an = Schlaf.an(this);
        List<Punkt.Item> it = new ArrayList<>();
        it.add(wert(getString(R.string.bedtime), anAus(an), Schlaf.AN));
        it.add(wert(getString(R.string.mon_fri), Schlaf.hm(this, Schlaf.bett(this, false)) + "–" + Schlaf.hm(this, Schlaf.auf(this, false)), "wt"));
        it.add(wert(getString(R.string.sat_sun), Schlaf.hm(this, Schlaf.bett(this, true)) + "–" + Schlaf.hm(this, Schlaf.auf(this, true)), "we"));
        int e = sp.getInt(Schlaf.EINSCHLAFEN, 0);
        final String[] einschlafen = getResources().getStringArray(R.array.fall_asleep_names);
        it.add(wert(getString(R.string.fall_asleep_with), einschlafen[e], Schlaf.EINSCHLAFEN));
        if (e > 0) it.add(wert(getString(R.string.off_after), getString(R.string.n_min, sp.getInt(Schlaf.EINSCHLAFEN_MIN, 30)), Schlaf.EINSCHLAFEN_MIN));
        it.add(new Punkt.Item(getString(R.string.at_night), null, "nachts"));
        menueMit(null, it, sel, x -> {
            int s = liste.selected();
            if (x.equals("wt") || x.equals("we")) schlafZeiten(x.equals("we"), 0);
            else if (x.equals("nachts")) nachts(0);
            else if (x.equals(Schlaf.EINSCHLAFEN)) auswahl(getString(R.string.fall_asleep_with), einschlafen, e, i -> {
                sp.edit().putInt(Schlaf.EINSCHLAFEN, i).apply(); schlafenszeit(s);
            }, () -> schlafenszeit(s));
            else if (x.equals(Schlaf.EINSCHLAFEN_MIN)) {
                final int[] m = Schlaf.EINSCHLAFEN_MINUTEN;
                String[] n = new String[m.length];
                for (int i = 0; i < m.length; i++) n[i] = getString(R.string.n_min, m[i]);
                auswahl(getString(R.string.off_after), n, Arrays.binarySearch(m, sp.getInt(Schlaf.EINSCHLAFEN_MIN, 30)), i -> {
                    sp.edit().putInt(Schlaf.EINSCHLAFEN_MIN, m[i]).apply(); schlafenszeit(s);
                }, () -> schlafenszeit(s));
            } else {
                sp.edit().putBoolean(Schlaf.AN, !an).apply();
                Plan.planen(this);
                gleich = true;
                schlafenszeit(s);
                if (!an && !de.schlenstedt.mp02.ui.Stille.darf(this))
                    melde(getString(R.string.dnd_not_allowed));
            }
        }, this::haupt);
        liste.grund = Punkt.SCHWARZ;
    }

    /** Was zur Schlafenszeit geschieht: Kreise wie in Punkts Tagesauswahl, OK schaltet. */
    void nachts(int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        it.add(kreis(getString(R.string.reminder), Schlaf.opt(this, Schlaf.VORHER), Schlaf.VORHER));
        it.add(kreis(getString(R.string.screen_dark_warm), Schlaf.opt(this, Schlaf.DIMMEN), Schlaf.DIMMEN));
        it.add(kreis(getString(R.string.wifi_data_off), Schlaf.opt(this, Schlaf.FUNK), Schlaf.FUNK));
        menueMit(getString(R.string.at_night), it, sel, x -> { umschalten(x); Plan.planen(this); gleich = true; nachts(liste.selected()); },
            () -> schlafenszeit(Plan.sp(this).getInt(Schlaf.EINSCHLAFEN, 0) > 0 ? 5 : 4));
        liste.grund = Punkt.SCHWARZ;
    }

    void schlafZeiten(boolean we, int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        final String wk = we ? Schlaf.WECKEN_WE : Schlaf.WECKEN;
        it.add(wert(getString(R.string.go_to_bed), Schlaf.hm(this, Schlaf.bett(this, we)), "bett"));
        it.add(wert(getString(R.string.wake_up), Schlaf.hm(this, Schlaf.auf(this, we)), "auf"));
        it.add(wert(getString(R.string.ringing), anAus(Schlaf.opt(this, wk)), wk));
        menueMit(null, it, sel, x -> {
            if (x.equals(wk)) { umschalten(wk); Plan.planen(this); gleich = true; schlafZeiten(we, 2); return; }
            int v = x.equals("bett") ? Schlaf.bett(this, we) : Schlaf.auf(this, we);
            int zweck = (x.equals("bett") ? 3 : 4) + (we ? 2 : 0);
            stellen.start(getString(x.equals("bett") ? R.string.go_to_bed : R.string.wake_up), new int[]{v / 60, v % 60}, new int[]{23, 59}, new String[]{"", ""}, 75, zweck);
        }, () -> schlafenszeit(we ? 2 : 1));
        liste.grund = Punkt.SCHWARZ;
    }

    static final String[] SCHLAF_KEY = {Schlaf.WT_BETT, Schlaf.WT_AUF, Schlaf.WE_BETT, Schlaf.WE_AUF};

    boolean nachNeu;
    /** Neuer Wecker fertig: zur Liste, mit der Meldung wie bisher. */
    void neuFertig() {
        nachNeu = false; zurWecker();
        melde(getString(R.string.alarm_time, Punkt.uhr(this, w.h, w.m) + ", " + Plan.bis(this, Plan.naechste(w, System.currentTimeMillis()))));
    }
    void nachWiederholung() { if (nachNeu) neuFertig(); else { Punkt.Liste.zurueck(); bearbeiten(1); } }
    void wiederholung() {
        int t = w.tage, sel = t == 0 ? 0 : t == 0x7f ? 1 : t == 0x1f ? 2 : t == 0x60 ? 3 : 4;
        final String[] optionen = {getString(R.string.once), getString(R.string.every_day), getString(R.string.weekdays), getString(R.string.weekend), getString(R.string.choose_days)};
        List<Punkt.Item> it = new ArrayList<>();
        for (int i = 0; i < optionen.length; i++) it.add(kreis(optionen[i], i == sel, String.valueOf(i)));
        menueMit(null, it, sel, e -> {
            int j = Integer.parseInt(e);
            if (j == 4) { tage(1); return; }
            w.tage = j == 0 ? 0 : j == 1 ? 0x7f : j == 2 ? 0x1f : 0x60;
            sichern();
            nachWiederholung();
        }, this::nachWiederholung);   // Grund wie bei Punkt (AlarmRepeat: sim_background), nicht schwarz
    }

    /** Tage bestimmen: Einstellen oben, darunter die Tage mit Kreis (wie AlarmDefineDay); beginnt auf Montag, der gruene Hoerer sichert auch. */
    void tage(int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.set_time), null, "fertig"));
        String[] tageLang = getResources().getStringArray(R.array.days_long);
        for (int i = 0; i < 7; i++) it.add(kreis(tageLang[i], (w.tage & (1 << i)) != 0, "tag"));
        menueMit(null, it, sel, x -> {
            int i = liste.selected() - 1;
            if (i < 0) { tageFertig(); return; }
            w.tage ^= 1 << i;
            gleich = true;
            tage(i + 1);
        }, () -> { sichern(); wiederholung(); });   // Zurueck: eine Ebene, die Tage gelten
    }
    void tageFertig() { sichern(); nachWiederholung(); }

    String tonName(String pfad) {
        String n = new File(pfad).getName();
        int p = n.lastIndexOf('.');
        return (p > 0 ? n.substring(0, p) : n).replace('_', ' ');
    }

    void toene() {
        List<Punkt.Item> it = new ArrayList<>();
        int sel = 0;
        String aktuell = ziel().ton;
        it.add(kreis(getString(global ? R.string.system_alarm_sound : R.string.as_default), aktuell.isEmpty(), ""));
        for (String o : ORDNER) {
            File[] f = new File("/system/media/audio/" + o).listFiles();
            if (f == null) continue;
            Arrays.sort(f);
            for (File x : f) {
                if (!x.isFile()) continue;
                if (x.getPath().equals(aktuell)) sel = it.size();
                it.add(kreis(tonName(x.getPath()), x.getPath().equals(aktuell), x.getPath()));
            }
        }
        setze(it, sel, Punkt.SCHWARZ);
        liste.ueberschrift = getString(R.string.alarm_sound);
        zeige(TON);
        probe();
    }

    void probe() {
        stoppeProbe();
        Punkt.Item it = liste.current();
        if (it == null || ((String) it.tag).isEmpty()) return;
        try {
            probe = new MediaPlayer();
            probe.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            probe.setDataSource((String) it.tag);
            probe.prepare();
            probe.start();
        } catch (Exception e) { stoppeProbe(); }
    }

    void stoppeProbe() { if (probe != null) { try { probe.release(); } catch (Exception ignored) { } probe = null; } }

    /** Ergebnis von „Zeit stellen“. zweck 0 = neuer Wecker, 1 = Wecker einstellen, 2 = Timer. */
    void gestellt(int zweck, int[] v) {
        if (zweck >= 3) { // Schlafenszeit: 3/4 Mo–Fr Bett/Auf, 5/6 Sa–So
            Plan.sp(this).edit().putInt(SCHLAF_KEY[zweck - 3], v[0] * 60 + v[1]).apply();
            Plan.planen(this);
            schlafZeiten(zweck >= 5, zweck % 2 == 1 ? 0 : 1);
            return;
        }
        if (zweck == 2) {
            long ms = (v[0] * 3600L + v[1] * 60L + v[2]) * 1000;
            if (ms == 0) { haupt(); return; }
            Plan.sp(this).edit().putLong("timerDauer", ms).putLong("timer", System.currentTimeMillis() + ms).apply();
            Plan.planen(this);
            uhrZeigen = false;
            zeige(GROSS);
            return;
        }
        w.h = v[0]; w.m = v[1];
        w.an = true;   // wie Punkt: wer die Zeit stellt, will geweckt werden
        sichern();
        if (zweck == 0) { nachNeu = true; wiederholung(); }   // wie Punkt: nach der Zeit die Wiederholung
        else bearbeiten(0);
    }

    void stellenAbbrechen(int zweck) {
        if (zweck >= 3) schlafZeiten(zweck >= 5, zweck % 2 == 1 ? 0 : 1);
        else if (zweck == 1) bearbeiten(0); else if (zweck == 0) { if (neuVonAussen) finish(); else if (neuVonHaupt) haupt(); else zurWecker(); } else haupt();
    }

    // ---------- Tasten ----------

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (zuviel(e)) return true;
        if (toast.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN && (!e.isSystem() || e.getKeyCode() == KeyEvent.KEYCODE_BACK)) {
            h.removeCallbacks(toastWeg); toastWeg.run();   // die Meldung deckt alles zu: der erste Druck nimmt sie nur weg
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (modus == STELLEN) return stellen.taste(c) || super.onKeyDown(c, e);
        if (modus == GROSS) return gross.taste(c) || super.onKeyDown(c, e);
        Punkt.Item it = liste.current();
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                if (liste.move(c == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1) && modus == TON) probe();
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (modus == HAUPT) return super.onKeyDown(c, e);
                if (modus == WECKER) haupt();
                else if (modus == MENUE) menueZurueck.run();
                else if (modus == TON) tonZurueck.run();
                return true;
            case KeyEvent.KEYCODE_CALL:   // in der Tagesauswahl wie „Einstellen“ (AlarmDefineDay)
                if (modus == MENUE && liste.size() > 0 && it != null && "tag".equals(it.tag)) { tageFertig(); return true; }
                return super.onKeyDown(c, e);
            case KeyEvent.KEYCODE_POUND: // Abkuerzung: neuer Wecker
                if (modus == WECKER) selWecker = liste.selected(); else if (modus == HAUPT) selHaupt = liste.selected();
                if (modus == WECKER || modus == HAUPT) neu();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (it == null) return true;
                if (modus == MENUE) wahl.nimm(it.text);
                else if (modus == TON) { ziel().ton = (String) it.tag; zielSichern(); Punkt.Liste.zurueck(); tonZurueck.run(); }
                else if (modus == HAUPT) {
                    selHaupt = liste.selected();
                    if ("wecker".equals(it.tag)) wecker(-1);
                    else if ("timer".equals(it.tag)) {
                        if (timerEnde() > System.currentTimeMillis() || timerRest() > 0) { uhrZeigen = false; zeige(GROSS); }
                        else timerStellen();
                    } else if ("schlaf".equals(it.tag)) schlafenszeit(0);
                    else if ("einst".equals(it.tag)) einstellungen(0);
                    else if ("welt".equals(it.tag) && !Punkt.MP02) startActivity(new Intent(this, Welt.class));   // andere Telefone: eigene Weltuhr
                    else if ("welt".equals(it.tag)) { try { startActivity(new Intent().setClassName("com.android.deskclock", "com.android.deskclock.worldclock.WorldClockActivity")); } catch (Exception ex) { startActivity(new Intent(this, Welt.class)); } }   // Punkts Uhr ist nach dem Einrichten ausgeblendet
                    else { uhrZeigen = true; zeige(GROSS); }
                } else if (modus == WECKER) {
                    selWecker = liste.selected();
                    if ("alle".equals(it.tag)) {
                        if (Plan.laden(this).isEmpty()) return true;
                        frage(getString(R.string.delete_all_alarms_q), () -> { Plan.speichern(this, new ArrayList<Plan.W>()); Plan.schlummerAus(this, 0, true); Plan.planen(this); w = null; wecker(1); }, () -> wecker(selWecker));
                    } else if ("neu".equals(it.tag)) neu();
                    else { w = (Plan.W) it.tag; weckerMenue(); }
                }
                return true;
            default: return super.onKeyDown(c, e);
        }
    }

    void neu() {
        neuVonHaupt = modus == HAUPT; neuVonAussen = false;
        w = new Plan.W();
        w.id = Plan.neueId(this);
        java.util.Calendar jetzt = java.util.Calendar.getInstance();   // wie Punkt: beginnt bei der jetzigen Zeit
        w.h = jetzt.get(java.util.Calendar.HOUR_OF_DAY); w.m = jetzt.get(java.util.Calendar.MINUTE);
        stellen.start(null, new int[]{w.h, w.m}, new int[]{23, 59}, new String[]{"", ""}, 75, 0);
    }

    // ---------- Zeit stellen (AlarmActivityMP02 / TimerActivity) ----------

    /** Zahlenfelder (Std:Min bzw. Std:Min:Sek) gross; hoch/runter oder zwei Ziffern je Feld; Punkt = weiter. */
    final class Stellen extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] wert = new int[2], max = new int[2];
        String[] namen = new String[2];
        int feld, getippt, zweck, groesse;
        String wort;   // steht mittig unter der Zeit (Schlafenszeit: welche der beiden Zeiten), null = nichts

        Stellen(Context c) { super(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        void start(String t, int[] v, int[] m, String[] n, int px, int z) {
            wort = t; wert = v; max = m; namen = n; groesse = px; zweck = z; feld = 0; getippt = 0;
            zeige(STELLEN);
            invalidate();
        }

        boolean taste(int c) {
            if (c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) {
                int d = c - KeyEvent.KEYCODE_0;
                if (getippt > 0 && wert[feld] * 10 > max[feld]) getippt = 0;   // „7“ bei den Minuten kann nicht weitergehen: neu beginnen
                int neu = getippt == 0 ? d : wert[feld] * 10 + d;
                if (neu > max[feld]) return true;   // „29“ Uhr gibt es nicht: die Ziffer gilt nicht, statt still 23 daraus zu machen
                wert[feld] = neu;
                getippt++;
                if ((getippt >= 2 || wert[feld] * 10 > max[feld]) && feld < wert.length - 1) { feld++; getippt = 0; }
                else if (getippt >= 2) getippt = 0;
            } else if (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN) {
                int n = max[feld] + 1;
                wert[feld] = (wert[feld] + (c == KeyEvent.KEYCODE_DPAD_UP ? 1 : n - 1)) % n;
                getippt = 0;
            } else if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {
                if (feld < wert.length - 1) { feld++; getippt = 0; }
                else { gestellt(zweck, wert); return true; }
            } else if (c == KeyEvent.KEYCODE_BACK) {
                if (feld > 0) { feld--; getippt = 0; }
                else { stellenAbbrechen(zweck); return true; }
            } else return false;
            invalidate();
            return true;
        }

        /** Wie Punkts „Neuer Alarm“ und Timer, am echten MP02 fotografiert (live.sh): schwarzer Grund, die ganze Zeit
         *  77 gross und mittig (Grundlinie 136), das gewaehlte Feld weiss, die anderen Felder und die Doppelpunkte grau;
         *  beim Timer unter jedem Feld „Std. / Min. / Sek.“ (24, Grundlinie 176), das gewaehlte Wort weiss. */
        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.schwarz());
            c.translate(0, Punkt.tiefer(this, k));   // andere Telefone: auf die Ankerlinie (MP02: 0)
            int n = wert.length;
            float g = 77 * k;
            StringBuilder alles = new StringBuilder();
            for (int i = 0; i < n; i++) alles.append(i > 0 ? ":" : "").append(zwei(wert[i]));
            p.setTextSize(g);
            while (p.measureText(alles.toString()) > getWidth() - 10 && g > 30) { g -= 3; p.setTextSize(g); }
            float x = (getWidth() - p.measureText(alles.toString())) / 2f, y = 136 * k;
            for (int i = 0; i < n; i++) {
                p.setTextSize(g);
                if (i > 0) { p.setColor(0xff989898); c.drawText(":", x, y, p); x += p.measureText(":"); }
                String z = zwei(wert[i]);
                float zw = p.measureText(z);
                p.setColor(i == feld ? Punkt.FG : 0xff989898);
                c.drawText(z, x, y, p);
                if (!namen[i].isEmpty()) {
                    p.setTextSize(Punkt.ROW_T * k);
                    c.drawText(namen[i], x + (zw - p.measureText(namen[i])) / 2, 176 * k, p);
                }
                x += zw;
            }
            if (wort != null) { p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.FG); mitte(c, wort, getWidth() / 2f, 176 * k); }
        }

        void mitte(Canvas c, String t, float m, float y) { c.drawText(t, m - p.measureText(t) / 2, y, p); }
    }

    // ---------- Laufender Timer / Stoppuhr (TimerOngoingActivity / StopwatchActivity) ----------

    /** Grosse Zeit (77 px, HH:MM:SS); zeichnet einmal je Sekunde, nur solange sichtbar. */
    final class Gross extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Runnable tick = new Runnable() {
            @Override public void run() {
                invalidate();
                if (modus != GROSS) return;
                if (!uhrZeigen && timerRest() > 0) return;   // angehalten
                if (!uhrZeigen && timerEnde() <= System.currentTimeMillis()) { haupt(); return; } // der Alarm uebernimmt
                if (uhrZeigen && !laeuft()) return;
                long ms = uhrZeigen ? zeit() : timerEnde() - System.currentTimeMillis();
                h.postDelayed(this, 1000 - ms % 1000 + 5);
            }
        };

        Gross(Context c) { super(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        String rest() { return hms(timerRest() > 0 ? timerRest() + 999 : Math.max(0, timerEnde() - System.currentTimeMillis() + 999)); }

        long basis() { return Plan.sp(getContext()).getLong("uhrBasis", 0); }
        long summe() { return Plan.sp(getContext()).getLong("uhrSumme", 0); }
        boolean laeuft() { long b = basis(); return b > 0 && b <= SystemClock.elapsedRealtime(); }
        long zeit() { return summe() + (laeuft() ? SystemClock.elapsedRealtime() - basis() : 0); }

        void weiter() { h.removeCallbacks(tick); h.post(tick); }

        boolean taste(int c) {
            if (c == KeyEvent.KEYCODE_BACK) { haupt(); return true; }
            if (!uhrZeigen) {
                if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {   // wie Punkt: Pause / Weiter
                    android.content.SharedPreferences sp = Plan.sp(MainActivity.this);
                    long rest = sp.getLong("timerRest", 0);
                    if (rest > 0) sp.edit().putLong("timer", System.currentTimeMillis() + rest).putLong("timerRest", 0).apply();
                    else {   // nur einen laufenden Timer anhalten; ein abgelaufener bleibt dem Ablauf ueberlassen
                        long bleibt = timerEnde() - System.currentTimeMillis();
                        if (bleibt <= 0) return true;
                        sp.edit().putLong("timerRest", Math.max(1000, bleibt)).putLong("timer", 0).apply();
                    }
                    Plan.planen(MainActivity.this); weiter(); invalidate();
                    return true;
                }
                if (c != KeyEvent.KEYCODE_DPAD_DOWN) return false;
                final String zurueck = getString(R.string.reset), ende = getString(R.string.cancel);
                menue(rest(), Arrays.asList(zurueck, ende), 0, e -> {
                    Plan.sp(MainActivity.this).edit().putLong("timer", 0).putLong("timerRest", 0).apply(); Plan.planen(MainActivity.this);
                    if (e.equals(zurueck)) timerStellen(); else haupt();
                }, () -> zeige(GROSS));
                liste.grund = Punkt.SCHWARZ;   // ueber der schwarzen Timerseite
                timerMenue = true;
                h.postDelayed(titelLauf, 1000);
                return true;
            }
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {
                if (laeuft()) Plan.sp(getContext()).edit().putLong("uhrSumme", zeit()).putLong("uhrBasis", 0).apply();
                else Plan.sp(getContext()).edit().putLong("uhrBasis", SystemClock.elapsedRealtime()).apply();
                weiter();
            } else if (c == KeyEvent.KEYCODE_0) {
                if (!laeuft()) Plan.sp(getContext()).edit().putLong("uhrSumme", 0).apply();
                invalidate();
            } else return false;
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            // wie Punkts Stoppuhr und laufender Timer (am MP02 fotografiert): schwarzer Grund, nur die Zeit, 77 gross, mittig
            c.drawColor(Punkt.schwarz());
            c.translate(0, Punkt.tiefer(this, k));
            String t = uhrZeigen ? hms(zeit()) : rest();
            float g = 77 * k;
            p.setTextSize(g);
            while (p.measureText(t) > getWidth() - 10 && g > 30) { g -= 3; p.setTextSize(g); }
            p.setColor(Punkt.FG);   // wie bei Punkt: die Zeit ist immer weiss
            c.drawText(t, (getWidth() - p.measureText(t)) / 2, 136 * k, p);
            if (!uhrZeigen && Plan.sp(getContext()).getLong("timer", 0) == 0 && Plan.sp(getContext()).getLong("timerRest", 0) > 0) {   // angehalten klingelt er nie: das muss man sehen
                String a = getString(R.string.paused);
                p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.FG); c.drawText(a, (getWidth() - p.measureText(a)) / 2, 50 * k, p);
            }
            if (!uhrZeigen) { p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM); c.drawText(getString(R.string.reset), Punkt.ROW_X, 200 * k, p); }
        }
    }
}
