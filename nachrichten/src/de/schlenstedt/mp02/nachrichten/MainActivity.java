package de.schlenstedt.mp02.nachrichten;

import android.Manifest;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.text.InputType;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Apps;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Faden;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Nachrichten (SMS) als Standard-App, aufgebaut wie das Punkt-Original (com.android.mms):
 * Liste: Vorlagen, Neue Nachricht, dann die Konversationen (Zaehler fuer Ungelesenes, D = Entwurf).
 * Konversation: Sprechblasen; hoch/runter von Nachricht zu Nachricht (lange seitenweise, 2 Zeilen bleiben),
 * Punkt = Menue zur Nachricht, # oder runter am Ende = Schreibfeld, Anruftaste = anrufen.
 * Schreibfeld: Punkt sendet, hoch/runter bewegt den Cursor zeilenweise; unten weiter = Menue
 * (Senden an …, Als Entwurf speichern, …), oben weiter = zurueck zu den Nachrichten, Zurueck = Entwurf.
 * Verbesserungen: eine Mitteilung je Nachricht (ein Ton), Datenbank nur im Hintergrund, kein Abfragen im Takt.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    int vorlageNr = -1; // bearbeitete Vorlage (-1 = neue)
    static final int LISTE = 0, FADEN = 1, SCHREIBEN = 2, NUMMER = 3, VORLAGE_NEU = 4, MENUE = 5, KONTAKTE = 6, VORLAGEN = 7, LESEN = 8;
    static final String TRENN = "\u001e";

    interface Wahl { void nimm(String eintrag); }

    static final class Kopf {
        long id; final String nr; final long datum; int neu;
        Kopf(long id, String nr, long datum) { this.id = id; this.nr = nr; this.datum = datum; }
    }

    final ExecutorService bg = Executors.newSingleThreadExecutor();
    final Handler h = new Handler();
    SharedPreferences prefs;
    Zeilen zeilen;
    Faden fadenView;
    Lesen lesen;
    Punkt.Liste liste;
    Eingabe eingabe;
    TextView titel, sendenAn, toast;
    LinearLayout spalte, box;
    GradientDrawable blase;
    int modus = LISTE;
    long faden = -1, gewaehlt = -1, umzugVon = -1; // umzugVon: Faden, dessen Entwurf zum neuen Empfaenger umzieht
    String nr = "", name = "", mitText; // mitText: Text fuer die naechste neue Nachricht (Weiterleiten, Vorlage, Teilen)
    boolean einfuegen, gefragt;
    Wahl wahl;
    boolean hinZurOffenen;       // Liste nach einer Konversation: die Auswahl steht auf ihr, sonst bleibt sie, wo sie war
    Runnable kontakteZurueck;    // Weiterleiten: Zurueck fuehrt wieder ins Menue der Nachricht
    Runnable menueZurueck, menueHoch;
    List<Punkt.Item> kontakte;
    // Neue Nachricht wie bei Punkt (NewMultiPickContactsSendActivity): „Nummer hinzufuegen“ und „Suchen“ sind Eingabezeilen
    // in der Liste, darunter die Kontakte mit Kaestchen; „Speichern“ erscheint oben, sobald jemand angehakt ist.
    Eingabe feld;
    String such = "", nrFeld = "";
    final LinkedHashMap<String, String> haken = new LinkedHashMap<>();   // Nummer -> Name
    final List<String> mehrere = new ArrayList<>();   // weitere Empfaenger der naechsten Nachricht
    boolean feldBau;

    final Runnable neuLaden = () -> {
        if (modus == FADEN || modus == SCHREIBEN) ladeFaden(false);
        else if (modus == LISTE) ladeListe();
    };
    final Runnable toastWeg = () -> toast.setVisibility(View.GONE);
    final ContentObserver beobachter = new ContentObserver(h) {
        @Override public void onChange(boolean self) { h.removeCallbacks(neuLaden); h.postDelayed(neuLaden, 300); }
    };

    /** Kontakt umbenannt, neu oder geloescht (auch durch den Abgleich): Namen sofort neu. */
    final Runnable namenNeu = () -> {
        Sms.vergessen();
        kontakte = null;
        if (modus == KONTAKTE) ladeKontakte();
        else if (modus == FADEN || modus == SCHREIBEN) {   // nur bei anderem Namen neu laden, sonst spraenge der Verlauf ans Ende
            final String n = nr, alt = name;
            bg.execute(() -> { if (!Sms.name(this, n).equals(alt)) runOnUiThread(neuLaden); });
        } else neuLaden.run();
    };
    final ContentObserver kontaktBeobachter = new ContentObserver(h) {
        @Override public void onChange(boolean self) { h.removeCallbacks(namenNeu); h.postDelayed(namenNeu, 700); }
    };

    TextView text(float px, int farbe) {
        TextView t = new TextView(this);
        t.setTypeface(Punkt.FONT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * Punkt.scale(this));
        t.setTextColor(farbe);
        t.setSingleLine(true);
        return t;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        prefs = getSharedPreferences("nachrichten", MODE_PRIVATE);
        zeilen = new Zeilen(this);
        fadenView = new Faden(this);
        lesen = new Lesen(this);
        liste = new Punkt.Liste(this);
        eingabe = new Eingabe(this, getString(R.string.new_message));
        eingabe.setHintTextColor(Punkt.FAINT);
        sendenAn = text(24, Punkt.DIM);
        sendenAn.setPadding((int) (Punkt.ROW_X * Punkt.scale(this)), 0, 5, 0);
        sendenAn.setIncludeFontPadding(false);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final float k = Punkt.scale(this);
        // Punkts Schreibfeld: Blase wie eine eigene Nachricht, 1 px Umriss, Ecken 12, oben rechts spitz, bis sieben Zeilen
        blase = new GradientDrawable();
        blase.setStroke(Math.max(1, Math.round(k)), Punkt.FG);
        float ecke = 12 * k;
        blase.setCornerRadii(new float[]{ecke, ecke, 0, 0, ecke, ecke, ecke, ecke});
        eingabe.setBackground(blase);
        eingabe.setPadding((int) (15 * k), 0, (int) (10 * k), (int) (4 * k));
        eingabe.setLineSpacing(-7.2f * k, 1);
        box.setPadding(0, 0, 0, (int) (14 * k));
        LinearLayout.LayoutParams feldLage = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        feldLage.setMargins((int) (30 * k), (int) (4 * k), (int) (5 * k), (int) (6 * k));
        box.addView(eingabe, feldLage);
        box.addView(sendenAn);
        spalte = new LinearLayout(this);
        spalte.setOrientation(LinearLayout.VERTICAL);
        spalte.addView(fadenView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        spalte.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        titel = text(24, Punkt.FG);
        titel.setPadding(Punkt.FOCUS_X, (int) (10 * Punkt.scale(this)), 5, (int) (10 * Punkt.scale(this)));
        toast = text(24, Punkt.FG);   // wie Punkts Meldung: allein und mittig, Zeilengroesse
        toast.setGravity(Gravity.CENTER); toast.setSingleLine(false);
        toast.setPadding(Punkt.ROW_X, 0, Punkt.ROW_X, 0);
        FrameLayout root = new FrameLayout(this);
        root.addView(zeilen);
        root.addView(spalte);
        root.addView(liste);
        root.addView(lesen);
        feld = new Eingabe(this, "");
        feld.setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.FOCUS_T * Punkt.scale(this));
        feld.setHintTextColor(Punkt.FAINT);
        feld.setBackground(null);
        feld.setPadding(Punkt.FOCUS_X, 0, 5, 0);
        feld.setIncludeFontPadding(false);
        feld.setVisibility(View.GONE);
        feld.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            public void onTextChanged(CharSequence a, int b, int c, int d) { }
            public void afterTextChanged(android.text.Editable e) {
                if (feldBau || modus != KONTAKTE) return;
                Punkt.Item it = liste.current();
                if (it == null || !it.feld) return;
                if ("such".equals(it.tag)) { such = e.toString(); empfaenger("such", false); } else nrFeld = e.toString();
            }
        });
        root.addView(feld, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (Punkt.FOCUS_H * Punkt.scale(this)), Gravity.TOP));
        root.addView(titel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        root.addView(toast, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        toast.setVisibility(View.GONE);
        zeige(LISTE);
        fragtRechte = erlaubnis(!darf(), RECHTE);
        absicht(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); absicht(i); }

    static final String[] RECHTE = {Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS,
        Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.WRITE_EXTERNAL_STORAGE};
    boolean fragtRechte;   // erst die Rechte, dann die Frage nach der Standard-App: nie zwei Fenster uebereinander

    boolean darf() { return checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED; }

    @Override protected void nachErlaubnis() { fragtRechte = false; standard(); }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { fragtRechte = false; neuLaden.run(); h.post(this::standard); }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        Sicherung.planen(this);
        Sms.vergessen(); kontakte = null; // Kontakte koennen inzwischen umbenannt oder neu angelegt sein
        titel.setBackgroundColor(Punkt.BG);
        toast.setBackgroundColor(Punkt.BG);
        Sms.offen = modus == FADEN || modus == SCHREIBEN ? faden : -1;
        getContentResolver().registerContentObserver(Telephony.Sms.CONTENT_URI, true, beobachter);
        try { getContentResolver().registerContentObserver(ContactsContract.AUTHORITY_URI, true, kontaktBeobachter); } catch (Exception ignored) { }
        if (modus == KONTAKTE) ladeKontakte();
        if (!fragtRechte) standard();
        neuLaden.run();
    }

    void standard() {
        if (!isFinishing() && !gefragt && !getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(this))) {
            gefragt = true; // einmal je Start anbieten, diese App zur Standard-App zu machen
            try { startActivity(new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, getPackageName())); }
            catch (Exception ignored) { }
        }
    }

    @Override protected void onPause() {
        super.onPause();
        Sms.offen = -1;
        getContentResolver().unregisterContentObserver(beobachter);
        getContentResolver().unregisterContentObserver(kontaktBeobachter);
        h.removeCallbacks(neuLaden);
        h.removeCallbacks(namenNeu);
        if (modus == SCHREIBEN) entwurf(eingabe.getText().toString()); // nichts verlieren, wenn ein Anruf kommt
    }

    @Override protected void onDestroy() { bg.shutdown(); super.onDestroy(); }

    /** Aus einer anderen App geoeffnet („Als SMS senden“, „Nachricht senden“): Zurueck fuehrt wieder dorthin, nicht in die eigene Liste. */
    boolean vonAussen;

    void zeige(int m) {
        if (m == LISTE) { mehrere.clear(); vonAussen = false; }
        if (modus != m) druck.wechsel();
        modus = m;
        fadenView.aktiv(m != SCHREIBEN);
        boolean schreibt = m == SCHREIBEN || m == NUMMER || m == VORLAGE_NEU;
        lesen.setVisibility(m == LESEN ? View.VISIBLE : View.GONE);
        zeilen.setVisibility(m == LISTE ? View.VISIBLE : View.GONE);
        spalte.setVisibility(m == FADEN || schreibt ? View.VISIBLE : View.GONE);
        fadenView.setVisibility(m == FADEN || m == SCHREIBEN ? View.VISIBLE : View.GONE);
        box.setVisibility(schreibt ? View.VISIBLE : View.GONE);
        if (schreibt) feldForm(m == VORLAGE_NEU);
        sendenAn.setVisibility(m == SCHREIBEN || m == VORLAGE_NEU ? View.VISIBLE : View.GONE);
        liste.setVisibility(m == MENUE || m == KONTAKTE || m == VORLAGEN ? View.VISIBLE : View.GONE);
        if (m != KONTAKTE) { feld.setVisibility(View.GONE); feld.hideKeyboard(); }
        titel.setVisibility(m == MENUE && titel.getText().length() > 0 ? View.VISIBLE : View.GONE);
        Sms.offen = m == FADEN || m == SCHREIBEN ? faden : -1;   // auf der Leseseite sieht man Neues nicht, dann mit Mitteilung
        if (schreibt) { eingabe.requestFocus(); eingabe.setSelection(eingabe.getText().length()); }
        else { eingabe.hideKeyboard(); (m == LISTE ? zeilen : m == FADEN ? fadenView : m == LESEN ? lesen : (View) liste).requestFocus(); }
    }

    void melde(String s) {
        toast.setText(s);
        toast.setVisibility(View.VISIBLE);
        h.removeCallbacks(toastWeg);
        h.postDelayed(toastWeg, 3000);
    }

    /** Menue im Punkt-Stil (wie TwoLineMenuAdapter/ChoiceDialog des Originals), Titel optional. */
    void menue(String t, List<String> eintraege, int sel, Wahl w, Runnable zurueck, Runnable hoch) {
        List<Punkt.Item> it = new ArrayList<>();
        for (String s : eintraege) it.add(new Punkt.Item(s));
        liste.set(it, sel);
        liste.hint = "";
        titel.setText(""); liste.ueberschrift = t == null || t.isEmpty() ? null : t;   // Titel wie bei Punkt direkt ueber der Auswahl
        if (eintraege.size() == 2 && eintraege.contains(getString(R.string.no))) { liste.frage = t; titel.setText(""); }   // Rueckfrage wie bei Punkt: grauer Grund
        wahl = w; menueZurueck = zurueck; menueHoch = hoch;
        zeige(MENUE);
    }

    /** Rueckfrage mit Nein vorn, wie in allen Apps. */
    void frage(String t, Runnable ja, Runnable nein) {
        final String jaText = getString(R.string.yes);
        menue(t, Arrays.asList(getString(R.string.no), jaText), 0, e -> (jaText.equals(e) ? ja : nein).run(), nein, null);
    }

    /** Aufruf von aussen: sms:/smsto:-Adresse, Text teilen, oder Tippen auf die Mitteilung. */
    void absicht(Intent i) {
        if (i == null) return;
        vonAussen = false;
        final long f = i.getLongExtra("faden", -1);
        String text = i.getStringExtra("sms_body");
        if (text == null && Intent.ACTION_SEND.equals(i.getAction())) text = i.getStringExtra(Intent.EXTRA_TEXT);
        String an = Sms.nummer(i.getData());
        if (f >= 0) {
            mitText = null; umzugVon = -1; kontakteZurueck = null;   // eine angefangene Auswahl gehoert nicht ins andere Gespraech
            bg.execute(() -> {
                String n = null;
                try (Cursor q = getContentResolver().query(Telephony.Sms.CONTENT_URI, new String[]{Telephony.Sms.ADDRESS},
                        Telephony.Sms.THREAD_ID + "=?", new String[]{String.valueOf(f)}, Telephony.Sms.DATE + " DESC")) {
                    if (q != null && q.moveToFirst()) n = q.getString(0);
                } catch (Exception ignored) { }
                final String nn = n;
                if (nn != null) runOnUiThread(() -> oeffnen(f, nn));
            });
        } else if (an != null) { vonAussen = true; mitText = text; mehrere.clear(); neuAn(an); }
        else if (text != null) { vonAussen = true; mitText = text; kontakte(); }
        else if (i.getBooleanExtra("liste", false) && modus != LISTE) { mitText = null; umzugVon = -1; kontakteZurueck = null; gewaehlt = -1; zeige(LISTE); }   // „2 neue Nachrichten“ am Startbildschirm: zur Liste, nicht ins zuletzt offene Gespraech
        setIntent(new Intent()); // nicht noch einmal ausfuehren
    }

    // ---------- Liste ----------

    String wann(long d) {
        Calendar c = Calendar.getInstance(), heute = Calendar.getInstance();
        c.setTimeInMillis(d);
        boolean gleich = c.get(Calendar.YEAR) == heute.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == heute.get(Calendar.DAY_OF_YEAR);
        return new SimpleDateFormat(Punkt.stunden(this, gleich ? "HH:mm" : getString(R.string.date_time_pattern)), Locale.getDefault()).format(new Date(d));
    }

    /** Beim ersten Oeffnen erst die juengsten Gespraeche (sofort etwas zu sehen), gleich danach alle. */
    void ladeListe() {
        if (zeilen.z.isEmpty()) ladeListe(ERSTE);
        ladeListe(0);
    }

    static final int ERSTE = 40;   // so viele Nachrichten liest der erste Schritt; reicht fuer mehr als einen Bildschirm
    int teilSel = -1;              // Auswahl, die der erste Schritt gesetzt hat; -1 = keiner

    void ladeListe(final int hoechstens) {
        bg.execute(() -> {
            LinkedHashMap<Long, Kopf> m = new LinkedHashMap<>();
            java.util.HashMap<String, Kopf> dienste = new java.util.HashMap<>();   // „SumUp“ und „SUMUP“ sind ein Gespraech
            try (Cursor q = getContentResolver().query(Telephony.Sms.CONTENT_URI,
                    new String[]{Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.TYPE, Telephony.Sms.READ, Telephony.Sms.DATE},   // ohne Texte: die Liste zeigt keine
                    null, null, Telephony.Sms.DATE + " DESC" + (hoechstens > 0 ? " LIMIT " + hoechstens : ""))) {
                while (q != null && q.moveToNext()) {
                    long t = q.getLong(0);
                    Kopf k = m.get(t);
                    if (k == null) {
                        String a = q.getString(1), s = Sms.dienst(a) ? a.toLowerCase(Locale.ROOT) : null;
                        k = s == null ? null : dienste.get(s);
                        if (k == null) { k = new Kopf(t, a, q.getLong(4)); if (s != null) dienste.put(s, k); }
                        else k.id = Math.min(k.id, t);   // feste Kennung (Entwurf, Auswahl), egal wer zuletzt schrieb
                        m.put(t, k);
                    }
                    if (q.getInt(2) == Telephony.Sms.MESSAGE_TYPE_INBOX && q.getInt(3) == 0) k.neu++;
                }
            } catch (Exception ignored) { }
            if (hoechstens > 0 && m.isEmpty()) return;   // der zweite Schritt sagt, ob es wirklich keine gibt
            final java.util.Set<Kopf> koepfe = new java.util.LinkedHashSet<>(m.values());
            List<String> nummern = new ArrayList<>();
            for (Kopf k : koepfe) nummern.add(k.nr);
            Sms.namenLaden(this, nummern);
            final List<Zeilen.Z> l = new ArrayList<>();
            l.add(new Zeilen.Z(getString(R.string.templates), null, 0, false, "vorlagen"));
            l.add(new Zeilen.Z(getString(R.string.new_message), null, 0, false, "neu"));
            int sel = m.isEmpty() ? 1 : 2;
            for (Kopf k : koepfe) {
                if (k.id == gewaehlt) sel = l.size();
                l.add(new Zeilen.Z(Sms.name(this, k.nr), null, k.neu, prefs.contains("t" + k.id), k, Punkt.kurzDatum(this, k.datum)));
            }
            if (!darf()) l.add(new Zeilen.Z(zeileErlauben(), null, 0, false, "erlauben"));
            else if (m.isEmpty()) l.add(new Zeilen.Z(getString(R.string.no_conversations), null, 0, false, null));
            final int s = sel;
            runOnUiThread(() -> {
                int n = s;
                if (hoechstens == 0 && hinZurOffenen) hinZurOffenen = false;
                else if (hoechstens == 0 && !zeilen.z.isEmpty() && (teilSel < 0 || zeilen.sel != teilSel)) {   // nachgeladen: Auswahl behalten
                    Zeilen.Z z = zeilen.current();
                    n = zeilen.sel;
                    if (z != null && z.tag instanceof Kopf) for (int i = 0; i < l.size(); i++)
                        if (l.get(i).tag instanceof Kopf && ((Kopf) l.get(i).tag).id == ((Kopf) z.tag).id) n = i;
                }
                teilSel = hoechstens > 0 ? s : -1;
                zeilen.set(l, n, 2);
            });
        });
    }

    // ---------- Konversation ----------

    void oeffnen(long id, String nummer) {
        mehrere.clear();   // weitere Empfaenger gehoeren nur zur Nachricht, in der sie gewaehlt wurden
        faden = id; nr = nummer == null ? "" : nummer; Sms.offenNr = nr; name = Sms.NAMEN.containsKey(nr) ? Sms.NAMEN.get(nr) : nr;
        fadenView.set(name, new ArrayList<Faden.B>(), -1);
        zeige(FADEN);
        ladeFaden(true);
    }

    void schliessen() {
        final boolean weg = vonAussen;
        if (faden >= 0) { gewaehlt = faden; hinZurOffenen = true; }
        faden = -1;
        zeige(LISTE);
        if (weg) { finish(); return; }
        ladeListe();
    }

    String entwurf() { return prefs.getString("t" + faden, ""); }

    void entwurf(String s) {
        if (faden < 0) return;
        // commit statt apply: Auflegen beendet die Anwendung sofort (Punkts System), ein spaeteres Schreiben ginge verloren
        if (s == null || s.trim().isEmpty()) prefs.edit().remove("t" + faden).remove("w" + faden).commit();
        else if (mehrere.isEmpty()) prefs.edit().putString("t" + faden, s).remove("w" + faden).commit();
        else prefs.edit().putString("t" + faden, s).putString("w" + faden, String.join(TRENN, mehrere)).commit();   // weitere Empfaenger gehoeren dazu
    }

    /** Nachrichten im Hintergrund lesen; ungelesenZuerst: bei der ersten ungelesenen anfangen, sonst bei der letzten. */
    void ladeFaden(final boolean ungelesenZuerst) {
        final long f = faden;
        final String n0 = nr;
        if (f < 0) return;
        bg.execute(() -> {
            final String wer = Sms.name(this, n0);
            final List<Faden.B> l = new ArrayList<>();
            int neu = -1;
            long davor = 0; boolean davorIch = false;
            try (Cursor q = getContentResolver().query(Telephony.Sms.CONTENT_URI,
                    new String[]{Telephony.Sms._ID, Telephony.Sms.BODY, Telephony.Sms.TYPE, Telephony.Sms.DATE, Telephony.Sms.READ},
                    Sms.wo(n0), Sms.woWerte(f, n0), Telephony.Sms.DATE + " ASC")) {
                while (q != null && q.moveToNext()) {
                    int typ = q.getInt(2);
                    if (typ == Telephony.Sms.MESSAGE_TYPE_DRAFT) continue;
                    boolean ich = typ != Telephony.Sms.MESSAGE_TYPE_INBOX;
                    long zeit = q.getLong(3);   // Datum wie bei Punkt nur einmal je Folge innerhalb einer Minute
                    String kopf = !l.isEmpty() && ich == davorIch && zeit - davor < 60000 ? "" : wann(zeit);
                    davor = zeit; davorIch = ich;
                    if (typ == Telephony.Sms.MESSAGE_TYPE_FAILED) kopf = getString(R.string.not_sent);
                    else if (typ == Telephony.Sms.MESSAGE_TYPE_OUTBOX || typ == Telephony.Sms.MESSAGE_TYPE_QUEUED) kopf = getString(R.string.sending);
                    if (neu < 0 && !ich && q.getInt(4) == 0) neu = l.size();
                    Faden.B x = new Faden.B(q.getLong(0), q.getString(1), kopf, ich, typ);
                    if (kopf.isEmpty()) x.wann = wann(zeit);
                    l.add(x);
                }
            } catch (Exception ignored) { }
            try { // gelesen vermerken
                ContentValues v = new ContentValues();
                v.put(Telephony.Sms.READ, 1); v.put(Telephony.Sms.SEEN, 1);
                getContentResolver().update(Telephony.Sms.CONTENT_URI, v,
                    Sms.wo(n0) + " AND " + Telephony.Sms.READ + "=0", Sms.woWerte(f, n0));
            } catch (Exception ignored) { }
            Sms.leise(this);
            final int start = ungelesenZuerst ? neu : -1;
            runOnUiThread(() -> {
                if (faden != f) return;
                boolean gleich = start < 0 && wer.equals(fadenView.titel) && l.size() == fadenView.b.size() && !l.isEmpty();
                for (int i = 0; gleich && i < l.size(); i++) {
                    Faden.B x = l.get(i), y = fadenView.b.get(i);
                    gleich = x.id == y.id && x.typ == y.typ && x.kopf.equals(y.kopf) && java.util.Objects.equals(x.text, y.text);
                }
                int wo = start, da = fadenView.start >= 0 ? fadenView.start : fadenView.fokus;
                if (!ungelesenZuerst && da >= 0 && da < fadenView.b.size() - 1) {   // die gelesene Nachricht bleibt gewaehlt; auf der juengsten geht es mit der neuen weiter
                    wo = Math.min(da, l.size() - 1);
                    for (int i = 0; i < l.size(); i++) if (l.get(i).id == fadenView.b.get(da).id) wo = i;
                }
                name = wer;
                if (modus != VORLAGE_NEU) anZeigen();
                if (!gleich) fadenView.set(wer, l, wo);
                if (ungelesenZuerst && start < 0 && modus == FADEN) schreiben();   // wie Punkt: ohne Ungelesenes gleich ins Schreibfeld
            });
        });
    }

    void schreiben() {
        eingabe.setSingleLine(false);
        eingabe.setMaxLines(7);
        eingabe.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        eingabe.setHint(getString(R.string.new_message));
        String t = entwurf(), w = prefs.getString("w" + faden, "");
        if (mehrere.isEmpty() && !t.isEmpty() && !w.isEmpty()) for (String n : w.split(TRENN)) { mehrere.add(n); Sms.name(this, n); }
        if (mitText != null) { t = t.isEmpty() ? mitText : t + " " + mitText; mitText = null; }
        eingabe.setText(t);
        anZeigen();
        zeige(SCHREIBEN);
    }

    int zeile(boolean letzte) {
        Layout l = eingabe.getLayout();
        if (l == null) return 0;
        return letzte ? l.getLineCount() - 1 : l.getLineForOffset(eingabe.getSelectionStart());
    }

    long gesendetUm;

    void senden() {
        final String t = eingabe.getText().toString().trim();
        if (t.isEmpty()) { melde(getString(R.string.please_enter_message)); return; }
        gesendetUm = android.os.SystemClock.uptimeMillis();
        entwurf("");
        eingabe.setText("");
        zeige(SCHREIBEN);   // wie Punkt: nach dem Senden steht man wieder im leeren Feld
        melde(getString(R.string.sending));
        final String an = nr;
        final List<String> weitere = new ArrayList<>(mehrere);
        mehrere.clear();
        bg.execute(() -> {
            Sms.senden(getApplicationContext(), an, t);
            for (String w : weitere) Sms.senden(getApplicationContext(), w, t);   // mehrere Empfaenger: je eine SMS
            runOnUiThread(() -> ladeFaden(false));
        });
    }

    /** Menue unter dem Schreibfeld (wie im Original: Senden an …, Als Entwurf speichern, …). */
    void schreibMenue() { schreibMenue(null); }

    /** vor = Eintrag, der gewaehlt ist (nach Nein in der Rueckfrage), null = Senden. */
    void schreibMenue(String vor) {
        final String text = eingabe.getText().toString();
        entwurf(text);   // solange das Menue offen ist, sichert onPause nichts
        final String kopf = getString(R.string.send_to, "").trim(), zeile = sendenAn.getText().toString(),
            wem = zeile.startsWith(kopf) ? zeile.substring(kopf.length()).trim() : name,   // bei mehreren Empfaengern alle Namen
            alsEntwurf = getString(R.string.save_as_draft),
            zuKontakten = getString(R.string.add_to_contacts), empfaenger = getString(R.string.edit_recipient), vorlage = getString(R.string.template);
        List<String> e = new ArrayList<>(Arrays.asList(wem, alsEntwurf));
        if (name.equals(nr)) e.add(zuKontakten);
        e.addAll(Arrays.asList(empfaenger, vorlage, getString(R.string.delete_conversation)));
        menue(null, e, 0, w -> {
            if (w.equals(wem)) { zeige(SCHREIBEN); senden(); }
            else if (w.equals(alsEntwurf)) { entwurf(text); zeige(FADEN); if (!text.trim().isEmpty()) melde(getString(R.string.saved_as_draft)); }
            else if (w.equals(zuKontakten)) {
                entwurf(text);
                zeige(FADEN);
                if (!Apps.starte(this, new Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, nr), Apps.KONTAKTE)) melde(getString(R.string.no_contacts_app));
            } else if (w.equals(empfaenger)) {
                // Text zieht zum neuen Empfaenger um; bis der gewaehlt ist, bleibt er als Entwurf hier (Abbrechen verliert nichts)
                entwurf(text); umzugVon = faden; mitText = text.trim().isEmpty() ? null : text; kontakte(false);
            }
            else if (w.equals(vorlage)) { entwurf(text); vorlagen(true); }
            else frage(getString(R.string.delete_conversation_q), () -> loeschen(faden, nr), () -> schreibMenue(w));
        }, () -> zeige(SCHREIBEN), () -> zeige(SCHREIBEN));
        // „Senden an“ steht bei der Auswahl klein ueber dem Namen, sonst passt der Name nicht in die Zeile
        List<Punkt.Item> it = new ArrayList<>();
        Punkt.Item an = new Punkt.Item(wem);
        an.ueber = kopf; an.zusammen = true;
        it.add(an);
        for (String s : e.subList(1, e.size())) it.add(new Punkt.Item(s));
        liste.set(it, Math.max(0, e.indexOf(vor)));
    }

    /** Mitteltaste auf einer Nachricht: erst die Leseseite, dort mit runter oder der Mitteltaste das Menue (ConversationSingleMessage). */
    void lesen() {
        Faden.B x = fadenView.gewaehlt();
        if (x == null) { schreiben(); return; }
        lesen.set(x, getString(R.string.forward));
        zeige(LESEN);
    }

    void nachrichtMenue(final Faden.B x) { nachrichtMenue(x, null); }

    void nachrichtMenue(final Faden.B x, String vor) {
        final String weiterleiten = getString(R.string.forward), anrufenText = getString(R.string.call),
            nochmal = getString(R.string.retry), alsNotiz = getString(R.string.save_as_note), nutzen = getString(R.string.use_content);
        final List<String> inhalt = inhalt(x.text);
        List<String> e = new ArrayList<>();
        if (x.typ == Telephony.Sms.MESSAGE_TYPE_FAILED) e.addAll(Arrays.asList(weiterleiten, nochmal));
        else e.add(weiterleiten);
        if (!inhalt.isEmpty()) e.add(nutzen);
        e.addAll(Arrays.asList(alsNotiz, anrufenText, getString(R.string.delete)));
        final Uri u = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, x.id);
        final Runnable zurueck = () -> zeige(LESEN);
        menue(null, e, Math.max(0, e.indexOf(vor)), w -> {
            if (w.equals(weiterleiten)) { mitText = x.text; kontakte(); kontakteZurueck = () -> nachrichtMenue(x, weiterleiten); }
            else if (w.equals(nutzen)) menue(null, inhalt, 0, this::nutzen, () -> nachrichtMenue(x, nutzen), null);
            else if (w.equals(anrufenText)) { zeige(FADEN); anrufen(nr); }
            else if (w.equals(nochmal)) frage(getString(R.string.retry_q), () -> {
                zeige(FADEN);
                melde(getString(R.string.sending));
                final String an = nr;
                bg.execute(() -> {
                    try { getContentResolver().delete(u, null, null); } catch (Exception ignored) { }
                    Sms.senden(getApplicationContext(), an, x.text);
                });
            }, () -> nachrichtMenue(x, nochmal));
            else if (w.equals(alsNotiz)) { zeige(FADEN); bg.execute(() -> notiz(x.text)); }
            else frage(getString(R.string.delete_message_q), () -> {
                zeige(FADEN);
                bg.execute(() -> { try { getContentResolver().delete(u, null, null); } catch (Exception ignored) { } });
            }, () -> nachrichtMenue(x, w));
        }, zurueck, zurueck);
    }

    /** Nummern, Adressen im Netz und E-Mail-Adressen aus dem Text, in der Reihenfolge des Textes. */
    static List<String> inhalt(String t) {
        java.util.TreeMap<Integer, String> m = new java.util.TreeMap<>();
        if (t != null) {
            boolean[] weg = new boolean[t.length()];
            for (java.util.regex.Pattern p : new java.util.regex.Pattern[]{android.util.Patterns.EMAIL_ADDRESS, android.util.Patterns.WEB_URL, TELEFON}) {
                java.util.regex.Matcher f = p.matcher(t);
                while (f.find()) {
                    if (weg[f.start()] || weg[f.end() - 1]) continue;
                    for (int i = f.start(); i < f.end(); i++) weg[i] = true;
                    if (!m.containsValue(f.group())) m.put(f.start(), f.group());
                }
            }
        }
        return new ArrayList<>(m.values());
    }

    static final java.util.regex.Pattern TELEFON = java.util.regex.Pattern.compile("(?<![\\w.])\\+?[0-9][0-9 /()-]{4,}[0-9](?![\\w.]*[0-9])");

    void nutzen(String s) {
        zeige(FADEN);
        if (android.util.Patterns.EMAIL_ADDRESS.matcher(s).matches()) oeffne(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", s, null)));
        else if (TELEFON.matcher(s).matches()) {
            if (!Apps.starte(this, new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", s.replaceAll("[^0-9+]", ""), null)), Apps.TELEFON)) melde(getString(R.string.no_phone_app));
        } else oeffne(new Intent(Intent.ACTION_VIEW, Uri.parse(s.matches("(?i)[a-z]+://.*") ? s : "http://" + s)));
    }

    void oeffne(Intent i) { try { startActivity(i); } catch (Exception ex) { melde(getString(R.string.no_app)); } }

    /** Text als .txt in /sdcard/Notizen ablegen (dort liest ihn die App Notizen). */
    void notiz(String t) {
        File d = new File(Environment.getExternalStorageDirectory(), "Notizen");
        boolean ok = d.isDirectory() || d.mkdirs();
        if (ok) {
            File f = new File(d, new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date()) + ".txt");
            try (OutputStream o = new FileOutputStream(f)) { o.write(t.getBytes(StandardCharsets.UTF_8)); }
            catch (Exception e) { ok = false; }
        }
        final boolean gut = ok;
        runOnUiThread(() -> melde(getString(gut ? R.string.saved_as_note : R.string.save_failed)));
    }

    void anrufen(String n) {
        if (n == null || n.isEmpty()) return;
        if (Sms.dienst(n)) { melde(getString(R.string.no_number_service)); return; }   // „SumUp“ ist keine Rufnummer
        // wie Punkt: Anrufen ruft direkt an (ohne Erlaubnis: Waehlfeld mit der Nummer)
        try { if (checkSelfPermission(android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED) { startActivity(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", n, null))); return; } } catch (Exception ignored) { }
        if (!Apps.starte(this, new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)), Apps.TELEFON)) melde(getString(R.string.no_phone_app));
    }

    void loeschen(final long id, final String an) {
        prefs.edit().remove("t" + id).remove("w" + id).apply();
        faden = -1;
        zeige(LISTE);
        bg.execute(() -> {
            try { getContentResolver().delete(Uri.withAppendedPath(Telephony.Threads.CONTENT_URI, String.valueOf(id)), null, null); }
            catch (Exception e) {
                try { getContentResolver().delete(Telephony.Sms.CONTENT_URI, Telephony.Sms.THREAD_ID + "=?", new String[]{String.valueOf(id)}); }
                catch (Exception ignored) { }
            }
            if (Sms.dienst(an)) try { getContentResolver().delete(Telephony.Sms.CONTENT_URI, Sms.wo(an), Sms.woWerte(id, an)); }
            catch (Exception ignored) { }
            runOnUiThread(this::ladeListe);
        });
    }

    // ---------- Empfaenger, Vorlagen ----------

    /** Nummern, die nur auf der SIM stehen und in der Auswahl verborgen sind. */
    final java.util.Set<String> simNummern = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Neue Nachricht wie bei Punkt: ohne Kreise, die erste Wahl gilt sofort. Weitere kommen ueber „Empfaenger bearbeiten“ dazu. */
    void kontakte() { kontakte(true); }

    boolean erster = true;

    void kontakte(boolean erster) {
        this.erster = erster; kontakteZurueck = null;
        such = ""; nrFeld = ""; haken.clear();
        if (!erster) {
            haken.put(nr, name);
            for (String w : mehrere) haken.put(w, Sms.NAMEN.containsKey(w) ? Sms.NAMEN.get(w) : w);
        }
        zeige(KONTAKTE);
        empfaenger("such", true);
        if (kontakte == null) ladeKontakte();
    }

    /** Unter welcher Schreibweise die Nummer schon ausgewaehlt ist; null = nicht. */
    String gewaehlteNr(String n) {
        if (haken.containsKey(n)) return n;
        for (String g : haken.keySet()) if (android.telephony.PhoneNumberUtils.compare(g, n)) return g;
        return null;
    }

    /** Mitteltaste auf einem Kontakt (oder der eingetippten Nummer). */
    void nimm(String n, String wer) {
        if (erster) { haken.clear(); haken.put(n, wer); speichern(); return; }
        String g = gewaehlteNr(n);
        if (g != null) haken.remove(g); else haken.put(n, wer);
        empfaenger(n, false);   // ohne Empfaenger faellt nur „Speichern“ weg; Punkt fragt hier nach dem Loeschen der Konversation, das waere beim Tauschen eine Falle
    }

    void ladeKontakte() {
        bg.execute(() -> {
            final List<Punkt.Item> k = new ArrayList<>();
            java.util.Set<Long> weg = de.schlenstedt.mp02.ui.Kontakte.verborgen(this);
            try (Cursor q = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.CONTACT_ID},
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC")) {
                while (q != null && q.moveToNext()) if (q.getString(1) != null) {
                    if (weg.contains(q.getLong(2))) simNummern.add(q.getString(1));
                    k.add(new Punkt.Item(q.getString(0) == null ? q.getString(1) : q.getString(0), null, q.getString(1)));
                }
            } catch (Exception ignored) { }
            for (int i = 0; i < k.size(); i++)   // zwei Nummern unter einem Namen: gewaehlt steht die Nummer darunter
                if (i > 0 && k.get(i - 1).text.equals(k.get(i).text) || i + 1 < k.size() && k.get(i + 1).text.equals(k.get(i).text))
                    k.set(i, new Punkt.Item(k.get(i).text, (String) k.get(i).tag, k.get(i).tag));
            runOnUiThread(() -> {
                kontakte = k;
                if (modus == KONTAKTE) { Punkt.Item c = liste.current(); empfaenger(c == null ? "such" : c.tag, false); }
            });
        });
    }

    /** Liste der Empfaengerauswahl neu aufbauen; waehle = tag der Zeile, die gewaehlt bleibt. */
    void empfaenger(Object waehle, boolean neu) {
        List<Punkt.Item> it = new ArrayList<>();
        if (!erster && !haken.isEmpty()) { Punkt.Item sp = new Punkt.Item(getString(R.string.save), null, "speichern"); sp.rechts = String.valueOf(haken.size()); it.add(sp); }
        Punkt.Item n = new Punkt.Item(nrFeld.isEmpty() ? getString(R.string.add_number) : nrFeld, null, "nr"); n.feld = true; it.add(n);
        Punkt.Item f = new Punkt.Item(such.isEmpty() ? getString(R.string.search) : such, null, "such"); f.feld = true; it.add(f);
        String s = such.trim().toLowerCase(Locale.getDefault());
        List<String> fremd = new ArrayList<>(haken.keySet());   // ausgewaehlt, aber kein Kontakt: eigene Zeilen oben
        if (kontakte != null) for (Punkt.Item k : kontakte) fremd.remove(gewaehlteNr((String) k.tag));
        if (!erster && kontakte != null) for (String g : fremd) { Punkt.Item x = new Punkt.Item(haken.get(g), null, g); x.haken = 2; it.add(x); }
        if (kontakte != null) for (Punkt.Item k : kontakte) {
            String nr0 = (String) k.tag;
            if (s.isEmpty() && simNummern.contains(nr0) && gewaehlteNr(nr0) == null) continue; // nur ueber die Suche
            if (!s.isEmpty() && !k.text.toLowerCase(Locale.getDefault()).contains(s) && !nr0.replace(" ", "").contains(s)) continue;
            Punkt.Item x = new Punkt.Item(k.text, k.sub, nr0);
            if (!erster) x.haken = gewaehlteNr(nr0) != null ? 2 : 1;
            it.add(x);
        }
        int sel = 0;
        for (int i = 0; i < it.size(); i++) if (waehle != null && waehle.equals(it.get(i).tag)) sel = i;
        if (neu) liste.set(it, sel); else liste.auffrischen(it, sel);   // beim Tippen und Nachladen bleibt die Seite stehen
        liste.hint = "";
        liste.versatz = VERSATZ;
        feldZeigen();
    }

    static final int VERSATZ = 9;   // Punkts Empfaengerauswahl steht 9 Punkte tiefer als seine anderen Listen (am MP02 gemessen)

    /** Ist eine Eingabezeile gewaehlt, steht dort das Textfeld (40 gross, wie Punkts EditText2 mit Fokus). */
    void feldZeigen() {
        Punkt.Item it = liste.current();
        if (modus != KONTAKTE || it == null || !it.feld) { feld.setVisibility(View.GONE); feld.hideKeyboard(); liste.requestFocus(); return; }
        boolean nr0 = "nr".equals(it.tag);
        feldBau = true;
        int art = nr0 ? InputType.TYPE_CLASS_PHONE : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        if (feld.getInputType() != art) feld.setInputType(art);   // jedes Setzen startet die Tastatur neu, mitten im Wort
        // Wie bei Punkt: auf Deutsch (und Niederlaendisch) ist der Hinweis im Feld 34 statt 40 gross, damit er passt
        android.text.SpannableString hin = new android.text.SpannableString(getString(nr0 ? R.string.add_number : R.string.search));
        String sp = Locale.getDefault().getLanguage();
        if (sp.equals("de") || sp.equals("nl")) hin.setSpan(new android.text.style.AbsoluteSizeSpan((int) (34 * Punkt.scale(this))), 0, hin.length(), 0);
        feld.setHint(hin);
        String t = nr0 ? nrFeld : such;
        if (!t.equals(feld.getText().toString())) { feld.setText(t); feld.setSelection(feld.getText().length()); }
        feldBau = false;
        float k = Punkt.scale(this);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) feld.getLayoutParams();
        int top = (int) ((Punkt.kopf(liste.getHeight() / k) + VERSATZ) * k);
        if (lp.topMargin != top) { lp.topMargin = top; feld.setLayoutParams(lp); }
        feld.setVisibility(View.VISIBLE);
        feld.requestFocus();
    }

    /** Speichern: an die angehakten Empfaenger schreiben (der erste bekommt den Verlauf, die anderen je eine SMS). */
    void speichern() {
        if (haken.isEmpty()) return;
        List<String> n = new ArrayList<>(haken.keySet());
        mehrere.clear(); mehrere.addAll(n.subList(1, n.size()));
        neuAn(n.get(0));
    }

    /** Aus „Empfaenger bearbeiten“ geht es zurueck in die Nachricht, sonst zur Liste. */
    void empfaengerZurueck() {
        mitText = null; umzugVon = -1;
        if (kontakteZurueck != null) { Runnable r = kontakteZurueck; kontakteZurueck = null; r.run(); return; }
        if (!erster && faden >= 0) schreiben(); else if (vonAussen) { zeige(LISTE); finish(); } else { zeige(LISTE); ladeListe(); }
    }

    /** „Senden an …“ mit allen Namen. */
    void anZeigen() {
        StringBuilder b = new StringBuilder(name);
        for (String w : mehrere) b.append(", ").append(Sms.NAMEN.containsKey(w) ? Sms.NAMEN.get(w) : haken.containsKey(w) ? haken.get(w) : w);
        sendenAn.setText(getString(R.string.send_to, b.toString()));
    }

    void neuAn(final String an) {
        bg.execute(() -> {
            long id = -1;
            try { id = Telephony.Threads.getOrCreateThreadId(this, an); } catch (Exception ignored) { }
            final long t = id;
            runOnUiThread(() -> {
                if (t < 0) { zeige(LISTE); melde(getString(R.string.number_not_possible)); return; }
                if (umzugVon >= 0) { prefs.edit().remove("t" + umzugVon).remove("w" + umzugVon).apply(); umzugVon = -1; } // Entwurf ist mit umgezogen
                final List<String> weitere = new ArrayList<>(mehrere);   // oeffnen() vergisst sie
                oeffnen(t, an);
                mehrere.addAll(weitere);
                if (weitere.isEmpty()) prefs.edit().remove("w" + t).apply();   // abgewaehlt
                schreiben();
            });
        });
    }

    List<String> vorlagenText() { return vorlagenText(this, prefs); }

    static List<String> vorlagenText(android.content.Context c, android.content.SharedPreferences prefs) {
        String s = prefs.getString("vorlagen", null);
        if (s == null) return new ArrayList<>(Arrays.asList(c.getResources().getStringArray(R.array.default_templates)));
        return s.isEmpty() ? new ArrayList<String>() : new ArrayList<String>(Arrays.asList(s.split(TRENN)));
    }

    void vorlagenSichern(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(b.length() > 0 ? TRENN : "").append(s);
        prefs.edit().putString("vorlagen", b.toString()).apply();
    }

    /** Menue „Speichern · Löschen“ einer Vorlage wie bei Punkt, auch bei einer neuen. */
    void vorlageMenue(final String t) { vorlageMenue(t, 0); }

    void vorlageMenue(final String t, int sel) {
        final int i = vorlageNr; final boolean ins = einfuegen;
        final String sp = getString(R.string.save), lo = getString(R.string.delete);
        final Runnable weg = () -> { List<String> v = vorlagenText(); if (i >= 0 && i < v.size()) v.remove(i); vorlagenSichern(v); vorlageNr = -1; vorlagen(ins); };
        menue(null, Arrays.asList(sp, lo), sel, x -> {
            if (t.isEmpty() && i < 0) weg.run();
            else if (x.equals(lo) || t.isEmpty()) frage(getString(R.string.delete_template_q), weg, () -> vorlageMenue(t, x.equals(lo) ? 1 : 0));
            else { List<String> v = vorlagenText(); if (i >= 0 && i < v.size()) v.set(i, t); else v.add(t); vorlagenSichern(v); vorlageNr = -1; vorlagen(ins, i >= 0 ? i : v.size() - 1); }
        }, () -> zeige(VORLAGE_NEU), () -> zeige(VORLAGE_NEU));
    }

    /** Das Schreibfeld als Blase (Nachricht) oder als freie Seite mit „Speichern“ unten (Vorlage). */
    void feldForm(boolean vorlage) {
        final float k = Punkt.scale(this);
        LinearLayout.LayoutParams f = (LinearLayout.LayoutParams) eingabe.getLayoutParams(), b = (LinearLayout.LayoutParams) box.getLayoutParams();
        eingabe.setBackground(vorlage ? null : blase);
        eingabe.setGravity(vorlage ? Gravity.TOP : Gravity.CENTER_VERTICAL);
        eingabe.setPadding(vorlage ? 0 : (int) (15 * k), 0, (int) (10 * k), (int) (4 * k));
        f.setMargins((int) ((vorlage ? 10 : 30) * k), (int) ((vorlage ? 24 : 4) * k), (int) (5 * k), (int) (6 * k));
        f.height = vorlage ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT; f.weight = vorlage ? 1 : 0;
        b.height = vorlage ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
        eingabe.setLayoutParams(f); box.setLayoutParams(b);
        if (vorlage) sendenAn.setText(getString(R.string.save));
    }

    void vorlagen(boolean insText) { vorlagen(insText, 0); }

    /** wahl = Vorlage, die gewaehlt ist. */
    void vorlagen(boolean insText, int wahl) {
        einfuegen = insText;
        List<Punkt.Item> it = new ArrayList<>();
        List<String> v = vorlagenText();
        if (!insText || v.isEmpty()) it.add(new Punkt.Item(getString(R.string.new_template), null, null));   // beim Einfuegen wie bei Punkt nur die Vorlagen, wenn es welche gibt
        for (int i = 0; i < v.size(); i++) it.add(new Punkt.Item(v.get(i), null, i));
        liste.set(it, v.isEmpty() ? 0 : Math.max(0, Math.min(wahl, v.size() - 1)) + (insText ? 0 : 1));
        if (!insText && !v.isEmpty()) liste.trenner = 1;
        liste.hint = getString(R.string.hint_0_delete_template);
        zeige(VORLAGEN);
    }

    // ---------- Tasten ----------

    final de.schlenstedt.mp02.ui.Druck druck = new de.schlenstedt.mp02.ui.Druck();

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (zuviel(e)) return true;
        if (druck.alt(e)) return true;
        if (toast.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && (!e.isSystem() || e.getKeyCode() == KeyEvent.KEYCODE_BACK)) {
            h.removeCallbacks(toastWeg); toastWeg.run();   // die Meldung deckt alles zu: ein Druck nimmt sie weg, im Schreibfeld wirkt er zugleich
            if (box.getVisibility() != View.VISIBLE) return true;
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_CALL && (e.getRepeatCount() > 0 || android.os.SystemClock.uptimeMillis() - gesendetUm < 1500)) return true;   // gehalten oder doppelt gedrueckt: nicht senden und gleich danach anrufen
        if (modus == KONTAKTE && feld.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN) {
            int c = e.getKeyCode();
            Punkt.Item it = liste.current();
            if (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (liste.move(c == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1)) feldZeigen();
                return true;
            }
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {
                if (it != null && "nr".equals(it.tag) && !nrFeld.trim().isEmpty()) {
                    String n = nrFeld.trim();
                    nrFeld = "";
                    if (erster || gewaehlteNr(n) == null) nimm(n, n); else empfaenger("nr", false);
                }
                return true;
            }
            if (c == KeyEvent.KEYCODE_BACK) { empfaengerZurueck(); return true; }
            if (c == KeyEvent.KEYCODE_CALL) { speichern(); return true; }
        }
        if (box.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN) {
            int c = e.getKeyCode();
            String t = eingabe.getText().toString().trim();
            if (c == KeyEvent.KEYCODE_CALL && modus == SCHREIBEN) { if (t.isEmpty()) anrufen(nr); else senden(); return true; }   // wie Punkt: sendet, im leeren Feld ruft sie an
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {
                if (modus == SCHREIBEN) schreibMenue();   // wie Punkt: erst das Menue, „Senden“ ist vorgewaehlt
                else if (modus == NUMMER) { if (t.isEmpty()) melde(getString(R.string.to)); else neuAn(t); }
                else vorlageMenue(t);
                return true;
            }
            if (c == KeyEvent.KEYCODE_BACK) {
                if (modus == SCHREIBEN) {
                    entwurf(eingabe.getText().toString());
                    boolean weg = vonAussen;
                    schliessen();
                    if (!t.isEmpty()) { if (weg) Punkt.toast(this, getString(R.string.saved_as_draft)); else melde(getString(R.string.saved_as_draft)); }
                } else if (modus == NUMMER) kontakte();
                else vorlagen(einfuegen, vorlageNr);
                return true;
            }
            if (modus == SCHREIBEN && c == KeyEvent.KEYCODE_DPAD_UP && zeile(false) == 0) { // oben raus: zurueck zu den Nachrichten
                entwurf(eingabe.getText().toString());
                zeige(FADEN);
                return true;
            }
            if (modus == SCHREIBEN && c == KeyEvent.KEYCODE_DPAD_DOWN && zeile(false) >= zeile(true)) { schreibMenue(); return true; }
            if (modus == VORLAGE_NEU && c == KeyEvent.KEYCODE_DPAD_DOWN && zeile(false) >= zeile(true)) { vorlageMenue(t); return true; }
            if (modus == VORLAGE_NEU && c == KeyEvent.KEYCODE_CALL && !t.isEmpty()) { List<String> v = vorlagenText(); if (vorlageNr >= 0 && vorlageNr < v.size()) v.set(vorlageNr, t); else v.add(t); vorlagenSichern(v); vorlagen(einfuegen, vorlageNr >= 0 ? vorlageNr : v.size() - 1); return true; }   // Anruftaste speichert
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (modus) {
            case FADEN:
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: fadenView.bewegen(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (!fadenView.bewegen(1)) schreiben(); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: lesen(); return true;
                    case KeyEvent.KEYCODE_POUND: schreiben(); return true;
                    case KeyEvent.KEYCODE_CALL: anrufen(nr); return true;
                    case KeyEvent.KEYCODE_BACK: schliessen(); return true;   // eine Ebene zurueck: zur Liste (Punkt geht erst ins Schreibfeld)
                    default: return super.onKeyDown(c, e);
                }
            case LESEN: {
                Faden.B x = fadenView.gewaehlt();
                if (c == KeyEvent.KEYCODE_BACK || x == null) { zeige(FADEN); ladeFaden(false); return true; }
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: lesen.blaettern(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (!lesen.blaettern(1)) nachrichtMenue(x); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: nachrichtMenue(x); return true;
                    case KeyEvent.KEYCODE_CALL: anrufen(nr); return true;
                    default: return super.onKeyDown(c, e);
                }
            }
            case MENUE: case KONTAKTE: case VORLAGEN: {
                Punkt.Item it = liste.current();
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                        if (modus == MENUE && liste.selected() == 0 && menueHoch != null) { menueHoch.run(); return true; }
                        liste.move(-1); if (modus == KONTAKTE) feldZeigen(); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); if (modus == KONTAKTE) feldZeigen(); return true;
                    case KeyEvent.KEYCODE_BACK:
                        if (modus == MENUE) menueZurueck.run();
                        else if (modus == VORLAGEN && einfuegen) schreiben();
                        else if (modus == KONTAKTE) empfaengerZurueck();
                        else { mitText = null; zeige(LISTE); ladeListe(); }
                        return true;
                    case KeyEvent.KEYCODE_0: case KeyEvent.KEYCODE_DEL:
                        if (modus == VORLAGEN && it != null && it.tag != null) {
                            final int i = (Integer) it.tag;
                            final boolean ins = einfuegen;
                            frage(getString(R.string.delete_template_q), () -> { List<String> v = vorlagenText(); if (i < v.size()) v.remove(i); vorlagenSichern(v); vorlagen(ins, i); }, () -> vorlagen(ins, i));
                        }
                        return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                        if (it == null) return true;
                        if (modus == MENUE) wahl.nimm(it.text);
                        else if (modus == KONTAKTE) {
                            if ("speichern".equals(it.tag)) speichern();
                            else if (it.tag instanceof String && !it.feld) {
                                nimm((String) it.tag, it.text);
                            }
                        } else if (it.tag == null) {
                            eingabe.setSingleLine(false);
                            eingabe.setMaxLines(7);
                            eingabe.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                            eingabe.setHint(getString(R.string.new_template));
                            eingabe.setText("");
                            vorlageNr = -1;
                            zeige(VORLAGE_NEU);
                        } else if (einfuegen) { mitText = it.text; schreiben(); }
                        else {   // wie Punkt: aus der Vorlagenliste wird bearbeitet, verschickt wird nur aus dem Schreibmenue
                            eingabe.setSingleLine(false);
                            eingabe.setMaxLines(7);
                            eingabe.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                            eingabe.setHint(getString(R.string.new_template));
                            eingabe.setText(it.text);
                            eingabe.setSelection(it.text.length());
                            vorlageNr = (Integer) it.tag;
                            zeige(VORLAGE_NEU);
                        }
                        return true;
                    default: return super.onKeyDown(c, e);
                }
            }
            case LISTE: {
                Zeilen.Z z = zeilen.current();
                Kopf k = z != null && z.tag instanceof Kopf ? (Kopf) z.tag : null;
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: zeilen.move(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: zeilen.move(1); return true;
                    case KeyEvent.KEYCODE_POUND: case KeyEvent.KEYCODE_F1: kontakte(); return true;   // F1 wie Punkt: neue Nachricht
                    case KeyEvent.KEYCODE_F3:   // wie Punkt: Kontakt zur Konversation zeigen bzw. anlegen
                        if (k != null) try { startActivity(new Intent(android.provider.ContactsContract.Intents.SHOW_OR_CREATE_CONTACT, Uri.parse("tel:" + k.nr))); } catch (Exception ignored) { }
                        return true;
                    case KeyEvent.KEYCODE_CALL: if (k != null) anrufen(k.nr); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                        if (z == null) return true;
                        if ("vorlagen".equals(z.tag)) vorlagen(false);
                        else if ("neu".equals(z.tag)) kontakte();
                        else if ("erlauben".equals(z.tag)) erbitten(1, RECHTE);
                        else if (k != null) oeffnen(k.id, k.nr);
                        return true;
                    case KeyEvent.KEYCODE_0: case KeyEvent.KEYCODE_DEL:
                        if (k == null) return true;
                        final long id = k.id;
                        gewaehlt = id;
                        frage(getString(R.string.delete_conversation_q), () -> loeschen(id, k.nr), () -> { zeige(LISTE); ladeListe(); });
                        return true;
                    default: return super.onKeyDown(c, e);
                }
            }
            default: return super.onKeyDown(c, e);
        }
    }
}
