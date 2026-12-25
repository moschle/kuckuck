package de.schlenstedt.mp02.notizen;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.text.InputType;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Apps;
import de.schlenstedt.mp02.ui.Bestaetigung;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Notizen wie das Punkt-Original (SimNote), aber als einfache .txt-Dateien in /sdcard/Notizen (per USB lesbar, abgleichbar).
 * Liste: Alles löschen, Neue Notiz, dann die Notizen. Punkt = lesen; lesen: hoch/runter blaettert (2 Zeilen bleiben),
 * runter am Ende oder Punkt = Menue (Bearbeiten, Erinnerung, Als SMS senden, Löschen).
 * Schreiben: hoch/runter bewegt den Cursor zeilenweise (im Original nur zeichenweise), unten weiter oder Punkt = Menue
 * (Speichern, Löschen), oben im Menue = zurueck ins Feld; Zurueck speichert.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final File DIR = new File(Environment.getExternalStorageDirectory(), "Notizen");
    static final int LISTE = 0, LESEN = 1, SCHREIBEN = 2, MENUE = 3;

    interface Wahl { void nimm(String eintrag); }

    final ExecutorService bg = Executors.newSingleThreadExecutor();
    final Handler h = new Handler();
    Punkt.Liste liste;
    Seite seite;
    Eingabe feld;
    LinearLayout box;
    TextView titel, toast;
    Bestaetigung haken;
    File waehle;     // nach dem Speichern steht die Auswahl auf dieser Notiz
    int ersteWahl;   // im Menue: 1, wenn der Notiztext als stille Zeile darueber steht
    int modus = LISTE, selListe = -1;
    File offen; // gelesene bzw. bearbeitete Notiz; null = neue
    boolean schreibt;   // im Feld steht Text, auch waehrend das Menue darueber liegt
    boolean ueberZurueck;     // Speichern kam von der Zurueck-Taste
    boolean nichtGesichert;   // Speichern schlug gerade fehl
    Wahl wahl;
    Runnable menueZurueck, menueHoch;
    float k;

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
        seite = new Seite(this);
        feld = new Eingabe(this, "");   // wie Punkt: leeres Blatt, kein Platzhalter
        feld.setSingleLine(false);
        feld.setGravity(Gravity.TOP | Gravity.START);
        feld.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        feld.setImeOptions(EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        feld.setHorizontallyScrolling(false);
        feld.setMaxLines(6); feld.setMinLines(5);   // „Speichern“ steht wie bei Punkt unten (Grundlinie um 213)
        feld.setBackground(null);
        feld.setHintTextColor(Punkt.FAINT);
        feld.setPadding(5, (int) (15 * k), (int) (19 * k), 0);
        TextView speichern = text(24, Punkt.DIM);
        speichern.setText(getString(R.string.save));
        speichern.setPadding(Punkt.ROW_X, (int) (8 * k), 5, (int) (15 * k));
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(feld, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(speichern);
        titel = text(24, Punkt.FG);
        titel.setPadding(Punkt.FOCUS_X, (int) (10 * k), 5, (int) (10 * k));
        toast = text(24, Punkt.FG);   // wie Punkts Meldung: allein und mittig, Zeilengroesse
        toast.setGravity(Gravity.CENTER); toast.setSingleLine(false);
        toast.setPadding(Punkt.ROW_X, 0, Punkt.ROW_X, 0);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(seite);
        root.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        root.addView(titel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        root.addView(toast, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        haken = new Bestaetigung(this);
        root.addView(haken);
        setContentView(root);
        toast.setVisibility(View.GONE);
        erlaubnis(true, Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        zeige(LISTE);
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { if (modus == LISTE) fuellen(selListe); }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        titel.setBackgroundColor(Punkt.BG);
        toast.setBackgroundColor(Punkt.BG);
        box.setBackgroundColor(Punkt.BG);
        if (modus == LISTE) fuellen(selListe);
    }

    @Override protected void onPause() {
        super.onPause();
        if (modus == LISTE && liste.size() > 0) selListe = liste.selected();
        if (schreibt) speichern(false); // nichts verlieren, wenn ein Anruf kommt
    }

    @Override protected void onDestroy() { bg.shutdown(); super.onDestroy(); }

    void zeige(int m) {
        modus = m;
        liste.setVisibility(m == LISTE || m == MENUE ? View.VISIBLE : View.GONE);
        seite.setVisibility(m == LESEN ? View.VISIBLE : View.GONE);
        box.setVisibility(m == SCHREIBEN ? View.VISIBLE : View.GONE);
        titel.setVisibility(m == MENUE && titel.getText().length() > 0 ? View.VISIBLE : View.GONE);
        if (m == SCHREIBEN) feld.requestFocus();
        else { feld.hideKeyboard(); (m == LESEN ? seite : (View) liste).requestFocus(); }
    }

    void melde(String s) {
        toast.setText(s);
        toast.setVisibility(View.VISIBLE);
        h.removeCallbacks(toastWeg);
        h.postDelayed(toastWeg, 3000);
    }

    /** still = grauer Notiztext ueber der ersten Wahl, wie in Punkts Menue; nicht waehlbar. */
    void menue(String t, String still, List<String> e, int sel, Wahl w, Runnable zurueck, Runnable hoch) {
        List<Punkt.Item> it = new ArrayList<>();
        ersteWahl = still == null || still.isEmpty() ? 0 : 1;
        if (ersteWahl == 1) { Punkt.Item s = new Punkt.Item(still); s.still = true; it.add(s); }
        for (String s : e) it.add(new Punkt.Item(s));
        liste.set(it, sel + ersteWahl);
        liste.hint = "";
        titel.setText(""); liste.ueberschrift = t == null || t.isEmpty() ? null : t;   // Titel wie bei Punkt direkt ueber der Auswahl
        if (e.size() == 2 && e.contains(getString(R.string.no)) && e.contains(getString(R.string.yes))) { liste.frage = t; titel.setText(""); }   // Rueckfrage wie bei Punkt: grauer Grund
        wahl = w; menueZurueck = zurueck; menueHoch = hoch;
        zeige(MENUE);
    }

    // ---------- Dateien ----------

    static String lesen(File f) {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) { return ""; }
    }

    String titel(File f) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            for (String z; (z = r.readLine()) != null; ) if (!z.trim().isEmpty()) return z.trim();
        } catch (IOException ignored) { }
        return getString(R.string.empty_note);
    }

    static final String ZEIT = "yyyy-MM-dd_HH-mm-ss";

    /** Wann angelegt: steht im Dateinamen; fremde Dateien nach ihrer Aenderungszeit. */
    static String angelegt(File f) {
        String n = f.getName();
        return n.matches("\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d.*") ? n.substring(0, 19) : new SimpleDateFormat(ZEIT, Locale.ROOT).format(new Date(f.lastModified()));
    }

    void scan(File f) { MediaScannerConnection.scanFile(getApplicationContext(), new String[]{f.getPath()}, null, null); } // per USB sichtbar

    File[] dateien() {
        File[] f = DIR.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".txt"));
        return f == null ? new File[0] : f;
    }

    void fuellen(final int sel) {
        bg.execute(() -> {
            List<File> l = new ArrayList<File>(Arrays.asList(dateien()));
            Collections.sort(l, (a, c) -> angelegt(c).compareTo(angelegt(a)));   // wie bei Punkt: Bearbeiten verschiebt nicht
            final List<Punkt.Item> it = new ArrayList<>();
            it.add(new Punkt.Item(getString(R.string.delete_all), null, "alle"));
            it.add(new Punkt.Item(getString(R.string.new_note), null, "neu"));
            for (File x : l) it.add(new Punkt.Item(titel(x), null, x));
            runOnUiThread(() -> {
                if (modus != LISTE) return;
                int s = sel < 0 ? 1 : sel;   // wie bei Punkt: beginnt auf „Neue Notiz“
                for (int i = 2; waehle != null && i < it.size(); i++) if (waehle.equals(it.get(i).tag)) s = i;
                waehle = null;
                liste.set(it, s);
                liste.trenner = 2; // Linie unter „Neue Notiz“ wie bei Punkt
                liste.hint = "";
            });
        });
    }

    void zurListe() { offen = null; schreibt = false; zeige(LISTE); fuellen(selListe); }

    // ---------- Lesen (NotePreviewActivity) ----------

    void oeffnen(File f, boolean amEnde) {
        offen = f; schreibt = false;
        List<String> b = new ArrayList<>();
        List<Integer> a = new ArrayList<>();
        b.add(lesen(f)); a.add(0);
        seite.fuss = getString(R.string.edit);
        seite.set(b, a, amEnde ? Seite.ENDE : Seite.ANFANG);
        zeige(LESEN);
    }

    void leseMenue() { leseMenue(0); }

    void leseMenue(int auswahl) {
        final File f = offen;
        final String bearbeiten = getString(R.string.edit), alsSms = getString(R.string.send_as_sms), erinnerung = getString(R.string.add_reminder);
        menue(null, titel(f), Arrays.asList(bearbeiten, erinnerung, alsSms, getString(R.string.delete)), auswahl, e -> {
            if (e.equals(bearbeiten)) schreiben(f);
            else if (e.equals(erinnerung)) {   // wie Punkt: Erinnerung zur Notiz, gestellt in der Uhr (klingelt mit dem Notiztitel)
                String t = lesen(f).trim(); int nl = t.indexOf('\n'); if (nl > 0) t = t.substring(0, nl); if (t.length() > 40) t = t.substring(0, 40);
                if (!Apps.starte(this, new Intent(android.provider.AlarmClock.ACTION_SET_ALARM).putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, t), Apps.WECKER)) melde(getString(R.string.no_clock_app));
            }
            else if (e.equals(alsSms)) {
                zeige(LESEN);
                if (!Apps.starte(this, new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", lesen(f)), Apps.NACHRICHTEN)) melde(getString(R.string.no_messages_app));
            } else loeschenFragen(f, () -> leseMenue(3));
        }, () -> zeige(LESEN), () -> zeige(LESEN));   // dieselbe Lesestelle wie vorher
    }

    void loeschenFragen(final File f, final Runnable nein) {
        final String ja = getString(R.string.yes);
        menue(getString(R.string.delete_note_q), null, Arrays.asList(getString(R.string.no), ja), 0, e -> {   // Nein vorn, wie in allen Apps, wenn Ja etwas loescht
            if (!e.equals(ja)) { nein.run(); return; }
            boolean weg = f == null || f.delete();
            if (f != null && weg) scan(f);
            selListe = Math.max(1, selListe - 1);
            zurListe();
            if (!weg) melde(getString(R.string.delete_failed));   // sonst wie bei Punkt ohne Meldung
        }, nein, null);
    }

    // ---------- Schreiben (NoteEditActivity) ----------

    void schreiben(File f) {
        offen = f; schreibt = true; nichtGesichert = false;
        feld.setText(f == null ? "" : lesen(f));
        zeige(SCHREIBEN);
        feld.setSelection(feld.getText().length());
    }

    void schreibMenue() { schreibMenue(0); }

    void schreibMenue(int auswahl) {
        final String t = feld.getText().toString();
        final String sichern = getString(R.string.save);
        menue(null, t.trim().split("\n")[0], Arrays.asList(sichern, getString(R.string.delete)), auswahl, e -> {
            if (e.equals(sichern)) speichern(true);
            else if (offen == null) zurListe();   // noch nichts gespeichert: wie bei Punkt ohne Rueckfrage
            else loeschenFragen(offen, () -> schreibMenue(1));
        }, () -> zeige(SCHREIBEN), () -> zeige(SCHREIBEN));
    }

    /** Speichern; schliessen = danach die Notiz lesen. Leerer Text legt nichts an und aendert nichts. */
    void speichern(boolean schliessen) {
        String t = feld.getText().toString();
        if (t.trim().isEmpty()) {
            if (schliessen) { if (offen != null) oeffnen(offen, false); else zurListe(); }
            return;
        }
        if (!DIR.exists() && !DIR.mkdirs()) { nichtGesichert(schliessen, R.string.storage_unreachable); return; }
        File ziel = offen != null ? offen : new File(DIR, new SimpleDateFormat(ZEIT, Locale.ROOT).format(new Date()) + ".txt");
        File neu = new File(DIR, ziel.getName() + ".neu");   // erst ganz schreiben, dann ersetzen: der alte Text bleibt, wenn es scheitert
        boolean ok;
        try (OutputStream o = new FileOutputStream(neu)) { o.write(t.getBytes(StandardCharsets.UTF_8)); ok = true; }
        catch (IOException e) { ok = false; }
        ok = ok && neu.renameTo(ziel);
        if (!ok) { neu.delete(); nichtGesichert(schliessen, R.string.save_failed); return; }
        offen = ziel;
        scan(offen);
        if (!schliessen) return;
        waehle = offen; zurListe(); haken.zeige(getString(R.string.saved));   // wie Punkt: zurueck zur Liste, „Notiz gespeichert“
    }

    /** Der Text bleibt im Feld stehen; ein zweites Zurueck fragt, ob er verworfen werden soll. */
    void nichtGesichert(boolean schliessen, int meldung) {
        if (!schliessen) return;
        if (nichtGesichert && ueberZurueck) {
            final String ja = getString(R.string.yes);
            menue(getString(R.string.discard_changes), null, Arrays.asList(getString(R.string.no), ja), 0, e -> { if (e.equals(ja)) zurListe(); else zeige(SCHREIBEN); }, () -> zeige(SCHREIBEN), null);
            return;
        }
        nichtGesichert = true;
        zeige(SCHREIBEN);
        melde(getString(meldung));
    }

    int zeile(boolean letzte) {
        Layout l = feld.getLayout();
        if (l == null) return 0;
        return letzte ? l.getLineCount() - 1 : l.getLineForOffset(feld.getSelectionStart());
    }

    // ---------- Tasten ----------

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (zuviel(e)) return true;
        if (toast.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && (!e.isSystem() || e.getKeyCode() == KeyEvent.KEYCODE_BACK)) { h.removeCallbacks(toastWeg); toastWeg.run(); return true; }   // der Druck nimmt nur die Meldung weg
        if (modus == SCHREIBEN && e.getAction() == KeyEvent.ACTION_DOWN) {
            int c = e.getKeyCode();
            boolean leer = feld.getText().toString().trim().isEmpty();   // leeres Blatt: kein Menue, wie bei Punkt
            if (c == KeyEvent.KEYCODE_DPAD_CENTER) { if (!leer) schreibMenue(); return true; }
            if (c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_CALL) { ueberZurueck = c == KeyEvent.KEYCODE_BACK; speichern(true); ueberZurueck = false; return true; }   // Anruftaste speichert wie bei Punkt
            if (c == KeyEvent.KEYCODE_DPAD_DOWN && zeile(false) >= zeile(true)) { if (!leer) schreibMenue(); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (modus == SCHREIBEN) return super.onKeyDown(c, e);
        if (modus == LESEN) {
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: seite.blaettern(-1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: if (!seite.blaettern(1)) leseMenue(); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: leseMenue(); return true;
                case KeyEvent.KEYCODE_POUND: schreiben(offen); return true;
                case KeyEvent.KEYCODE_BACK: zurListe(); return true;
                default: return super.onKeyDown(c, e);
            }
        }
        Punkt.Item it = liste.current();
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (modus == MENUE && liste.selected() == ersteWahl && menueHoch != null) { menueHoch.run(); return true; }
                liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_BACK:
                if (modus == MENUE) { menueZurueck.run(); return true; }
                return super.onKeyDown(c, e);
            case KeyEvent.KEYCODE_POUND: if (modus == LISTE) { selListe = liste.selected(); schreiben(null); } return true;
            case KeyEvent.KEYCODE_F1:   // wie Punkt: Nachrichtentaste schickt die Notiz als SMS
                if (modus == LISTE && it != null && it.tag instanceof File
                    && !Apps.starte(this, new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", lesen((File) it.tag)), Apps.NACHRICHTEN))
                    melde(getString(R.string.no_messages_app));
                return true;
            case KeyEvent.KEYCODE_0: case KeyEvent.KEYCODE_DEL:
                if (modus == LISTE && it != null && it.tag instanceof File) { selListe = liste.selected(); loeschenFragen((File) it.tag, this::zurListe); }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (it == null) return true;
                if (modus == MENUE) { wahl.nimm(it.text); return true; }
                selListe = liste.selected();
                if ("neu".equals(it.tag)) schreiben(null);
                else if ("alle".equals(it.tag)) {
                    if (dateien().length == 0) { melde(getString(R.string.no_notes)); return true; }
                    final String ja = getString(R.string.yes);
                    menue(getString(R.string.delete_all_q), null, Arrays.asList(getString(R.string.no), ja), 0, x -> {
                        if (x.equals(ja)) for (File f : dateien()) if (f.delete()) scan(f);
                        selListe = 1;
                        zurListe();
                        if (x.equals(ja)) haken.zeige(getString(R.string.all_deleted));
                    }, this::zurListe, null);
                } else if (it.tag instanceof File) oeffnen((File) it.tag, false);   // sonst laedt die Liste noch
                return true;
            default: return super.onKeyDown(c, e);
        }
    }
}
