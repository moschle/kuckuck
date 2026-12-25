package de.schlenstedt.mp02.chat;

import android.Manifest;
import android.app.NotificationManager;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.InputType;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Faden;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Richtung;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Chat: Signal, Telegram & Co. ueber die eigene Matrix-Gateway, im Stil der Nachrichten-App.
 *
 * Liste: Gespraeche, neueste oben, Zaehler fuer Ungelesenes. Punkt oeffnet. Letzte Zeile „Archiv“ (falls es
 * archivierte gibt): eigene Liste, Zurueck fuehrt zur Chatliste. Archivierte zaehlen und melden sich nicht.
 * Gespraech: hoch/runter von Nachricht zu Nachricht (oben: aeltere laden), unten raus oder # = schreiben,
 * * = Spraakbericht aufnehmen, Punkt = Aktionen (abspielen, Bild ansehen, antworten). Zurueck = Liste.
 * Schreiben: Punkt sendet, Zurueck behaelt den Entwurf.
 * Aufnahme: Punkt sendet, Zurueck fragt „Aufnahme verwerfen?“. Nach zwei Minuten oder einer Unterbrechung bleibt sie liegen,
 * bis man sie sendet oder verwirft; von selbst geht nichts hinaus.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final int LISTE = 0, FADEN = 1, SCHREIBEN = 2, MENUE = 3, AUFNAHME = 4, BILD = 5, LEER = 6;
    static final long MAX_AUFNAHME = 2 * 60 * 1000;

    final ExecutorService bg = Executors.newSingleThreadExecutor();
    final Handler h = new Handler();
    Gw gw;
    Zeilen zeilen;
    Faden fadenView;
    Punkt.Liste liste;
    Eingabe eingabe;
    TextView toast;
    Punkt.Liste hinweis;   // nicht eingerichtet: wie Punkts leere Listen (Zeile gross, Erklaerung als gewoehnliche Zeile)
    LinearLayout spalte, box;
    Anzeige anzeige;
    ImageView bild;
    int modus = LISTE;
    static final Object ARCHIV = new Object();   // Marke der Zeile „Archiv“
    boolean archiv;                              // die Liste zeigt das Archiv

    // Zustand
    JSONArray raeume = new JSONArray();
    long version;
    String raum, raumName = "", vorher; // offenes Gespraech, Name, Token fuer aeltere Nachrichten
    final List<Faden.B> nachrichten = new ArrayList<>();
    // gemeinsam fuer alle Instanzen: wer die App waehrend des Sendens neu oeffnet, findet den Text sonst als Entwurf und schickt ihn doppelt
    static final Map<String, String> entwuerfe = new HashMap<>();
    static final java.util.Set<String> unterwegs = new java.util.HashSet<>();
    boolean laedtAelter;
    static final Map<String, String[]> gescheitert = new HashMap<>();       // Raum -> {Text, txn}: gleicher Text noch einmal = gleiche txn, kommt nie doppelt an
    static final java.util.Set<String> spracheUnterwegs = new java.util.HashSet<>();   // Raeume, in die gerade eine Sprachnachricht hinausgeht
    static final Map<String, String> wartend = new HashMap<>();   // Raum -> Text, der gerade gesendet wird: steht schon im Verlauf
    Runnable menueZurueck;   // Zurueck aus Menue oder Rueckfrage, null = Gespraech
    boolean behalten;        // eine unterbrochene Aufnahme liegt noch da: beim Zurueckkommen sagen
    int anfrage;             // nur die juengste Foto-/Abspiel-Anfrage darf noch etwas zeigen
    volatile boolean sichtbar;
    Thread warter;
    List<Runnable> aktionen = new ArrayList<>();

    // Aufnahme / Wiedergabe
    MediaRecorder rec;
    MediaPlayer play;
    File aufnahme;
    long aufnahmeStart;
    String spieltEvent;

    TextView text(float px, int farbe) {
        TextView t = new TextView(this);
        t.setTypeface(Punkt.FONT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * Punkt.scale(this));
        t.setTextColor(farbe);
        return t;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        zeilen = new Zeilen(this);
        fadenView = new Faden(this);
        liste = new Punkt.Liste(this);
        anzeige = new Anzeige();
        bild = new ImageView(this);
        bild.setScaleType(ImageView.ScaleType.FIT_CENTER);
        eingabe = new Eingabe(this, getString(R.string.write_message));
        eingabe.setHintTextColor(Punkt.FAINT);
        eingabe.setBackground(null);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Punkt.ROW_X - 4, 0, 5, 12);
        box.addView(eingabe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spalte = new LinearLayout(this);
        spalte.setOrientation(LinearLayout.VERTICAL);
        spalte.addView(fadenView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        spalte.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hinweis = new Punkt.Liste(this);
        toast = text(24, Punkt.FG);   // wie Punkts Meldung: allein und mittig, Zeilengroesse
        toast.setGravity(Gravity.CENTER);
        toast.setPadding(Punkt.ROW_X, 0, Punkt.ROW_X, 0);
        toast.setSingleLine(false);
        FrameLayout root = new FrameLayout(this);
        root.addView(zeilen);
        root.addView(spalte);
        root.addView(liste);
        root.addView(anzeige);
        root.addView(bild);
        root.addView(hinweis, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(toast, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        toast.setVisibility(View.GONE);
        String[] rechte = {Manifest.permission.RECORD_AUDIO, Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE};
        erlaubnis(false, rechte);
        for (Map.Entry<String, ?> e : getSharedPreferences("entwuerfe", MODE_PRIVATE).getAll().entrySet()) if (!unterwegs.contains(e.getKey())) entwuerfe.put(e.getKey(), String.valueOf(e.getValue()));
        zeige(LISTE);
        aufraeumen();
        vonMeldung(getIntent());
    }

    /** Entwurf merken (leer = loeschen); er ueberlebt auch das Schliessen der App. */
    void entwurf(String r, String t) {
        if (r == null) return;
        // commit statt apply: Auflegen beendet die Anwendung sofort (Punkts System), ein spaeteres Schreiben ginge verloren
        if (t == null || t.trim().isEmpty()) { entwuerfe.remove(r); getSharedPreferences("entwuerfe", MODE_PRIVATE).edit().remove(r).commit(); }
        else { entwuerfe.put(r, t); getSharedPreferences("entwuerfe", MODE_PRIVATE).edit().putString(r, t).commit(); }
    }

    /** Aus der Mitteilung: das eine Gespraech mit Neuem oeffnen, sonst die Liste. */
    void vonMeldung(android.content.Intent i) {
        if (i == null || !i.hasExtra("meldung")) return;
        i.removeExtra("meldung");
        String r = i.getStringExtra("raum");
        gw = Gw.laden(this);
        if (gw == null) return;
        archiv = false;
        if (r != null) oeffnen(r, i.getStringExtra("name")); else { raum = null; zeige(LISTE); }
    }

    @Override protected void onNewIntent(android.content.Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (modus == SCHREIBEN) entwurf(raum, eingabe.getText().toString());
        vonMeldung(i);
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { verbinden(); }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        toast.setBackgroundColor(Punkt.BG);
        bild.setBackgroundColor(Punkt.BG);
        sichtbar = true;
        Melder.appOffen = true;
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(Melder.JOB);
        verbinden();
        if (behalten) { behalten = false; if (modus == FADEN) aufnahmeFrage(); }
    }

    @Override protected void onPause() {
        super.onPause();
        sichtbar = false;
        h.removeCallbacks(nochmal);
        Melder.appOffen = false;
        if (modus == SCHREIBEN && raum != null) entwurf(raum, eingabe.getText().toString());
        if (rec != null) { behalten = aufnahmeHalten(); zeige(FADEN); }   // Anruf, dunkler Bildschirm: die Aufnahme bleibt liegen
        spielStop();
        if (warter != null) warter.interrupt();
        warter = null;
    }

    @Override protected void onDestroy() { bg.shutdown(); super.onDestroy(); }

    /** Zugangsdaten laden, Liste holen und solange sichtbar auf Neues warten. */
    void verbinden() {
        gw = Gw.laden(this);
        Melder.planen(this);
        if (gw == null) { zeige(LEER); { String[] t = getString(R.string.not_set_up, Gw.DATEI).split("\n", 2); hinweis.set(java.util.Collections.singletonList(new Punkt.Item(t[0].replaceAll("\\.$", ""), t.length > 1 ? t[1] : null, null)), 0); } if (Gw.abgelehnt) { Gw.abgelehnt = false; melde(getString(R.string.access_file_rejected, Gw.DATEI)); } return; }
        if (Gw.abgelehnt) { Gw.abgelehnt = false; melde(getString(R.string.access_file_rejected, Gw.DATEI)); }
        if (modus == LEER) zeige(LISTE);
        if (zeilen.current() == null || raeume.length() == 0 && zeilen.current().tag == null) zeilen.set(java.util.Collections.singletonList(new Zeilen.Z(getString(R.string.loading), null, 0, false, null)), 0, -1);
        ladeListe();
        if (modus == FADEN || modus == SCHREIBEN) ladeFaden(false);
        if (warter == null) {
            final Gw g = gw;
            warter = new Thread(() -> {
                long seit = version;
                while (sichtbar && !Thread.currentThread().isInterrupted()) {
                    try {
                        long v = g.warten(seit, 50);
                        if (v != seit) {
                            seit = v;
                            if (!sichtbar) return;      // App inzwischen geschlossen
                            runOnUiThread(() -> { if (!sichtbar) return; ladeListe(); if (raum != null) ladeFaden(false); });
                        }
                    } catch (Exception e) {
                        try { Thread.sleep(15000); } catch (InterruptedException x) { return; }
                    }
                }
            });
            warter.start();
        }
    }

    void zeige(int m) {
        if (modus != m) druck.wechsel();
        modus = m;
        boolean schreibt = m == SCHREIBEN;
        fadenView.aktiv(!schreibt);   // wie in den Nachrichten: beim Schreiben steht der Verlauf klein da
        zeilen.setVisibility(m == LISTE ? View.VISIBLE : View.GONE);
        spalte.setVisibility(m == FADEN || schreibt ? View.VISIBLE : View.GONE);
        box.setVisibility(schreibt ? View.VISIBLE : View.GONE);
        liste.setVisibility(m == MENUE ? View.VISIBLE : View.GONE);
        anzeige.setVisibility(m == AUFNAHME ? View.VISIBLE : View.GONE);
        bild.setVisibility(m == BILD ? View.VISIBLE : View.GONE);
        hinweis.setVisibility(m == LEER ? View.VISIBLE : View.GONE);
        // Ausserhalb des Antwortfelds darf die Tastatur keine Verbindung zum (versteckten) Feld behalten: sonst faengt
        // die Punkt-Tastatur * (Sonderzeichen) ab, bevor die App die Taste sieht.
        android.view.inputmethod.InputMethodManager imm =
            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        eingabe.setFocusable(schreibt);
        eingabe.setFocusableInTouchMode(schreibt);
        if (schreibt) {
            eingabe.requestFocus(); eingabe.setSelection(eingabe.getText().length());
            imm.restartInput(eingabe);
        } else {
            eingabe.hideKeyboard();
            View f = m == LISTE ? zeilen : m == FADEN ? fadenView : m == MENUE ? liste : m == AUFNAHME ? anzeige : m == BILD ? bild : hinweis;
            f.setFocusable(true);
            f.requestFocus();
            imm.restartInput(f);
        }
    }

    final Runnable toastWeg = () -> toast.setVisibility(View.GONE);

    void melde(String s) {
        toast.setText(s);
        toast.setVisibility(View.VISIBLE);
        h.removeCallbacks(toastWeg);
        h.postDelayed(toastWeg, 3000);
    }

    void fehler(Exception e) {
        if (e instanceof Gw.Fehler && ((Gw.Fehler) e).code == 401) melde(getString(R.string.no_access));
        else if (e instanceof Gw.Fehler && ((Gw.Fehler) e).code == 403) melde(getString(R.string.blocked_by_access));
        else melde(getString(R.string.no_connection));
        if (raeume.length() == 0 && (zeilen.current() == null || zeilen.current().tag == null)) // noch nie geladen: nicht leer stehen bleiben
            zeilen.set(java.util.Collections.singletonList(new Zeilen.Z(getString(R.string.no_connection), null, 0, false, null)), 0, -1);
        if (raum != null && nachrichten.isEmpty()) zeile(getString(R.string.no_connection));
    }

    /** Leeres Gespraech: eine Zeile sagt, warum (laedt noch, keine Verbindung). */
    void zeile(String s) { fadenView.set(raumName, java.util.Collections.singletonList(new Faden.B(-1, s, "", false, 0)), -1); }

    // ---------------------------------------------------------------- Liste

    static String dienst(String s) {
        switch (s) {
            case "signal": return "Signal";
            case "telegram": return "Telegram";
            case "whatsapp": return "WhatsApp";
            case "": return "Matrix";
            default: return s;
        }
    }

    String wann(long ts) {
        Calendar c = Calendar.getInstance(), heute = Calendar.getInstance();
        c.setTimeInMillis(ts);
        boolean gleich = c.get(Calendar.YEAR) == heute.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == heute.get(Calendar.DAY_OF_YEAR);
        return new SimpleDateFormat(Punkt.stunden(this, gleich ? "HH:mm" : "d MMM HH:mm"), Locale.getDefault()).format(new Date(ts));
    }

    final Runnable nochmal = () -> { if (sichtbar) { ladeListe(); if (raum != null && nachrichten.isEmpty()) ladeFaden(false); } };

    void ladeListe() {
        h.removeCallbacks(nochmal);
        final Gw g = gw;
        if (g == null) return;
        bg.execute(() -> {
            try {
                JSONObject o = g.raeume();
                runOnUiThread(() -> {
                    raeume = o.optJSONArray("rooms");
                    if (raeume == null) raeume = new JSONArray();
                    version = Math.max(version, o.optLong("version"));
                    zeigeListe();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    fehler(e);
                    h.removeCallbacks(nochmal);      // von selbst wieder versuchen: sonst bliebe „Keine Verbindung“ bis zur naechsten Nachricht stehen
                    if (sichtbar) h.postDelayed(nochmal, 10000);
                });
            }
        });
    }

    void zeigeListe() {
        Zeilen.Z alt = zeilen.current();
        Object altTag = alt == null ? null : alt.tag;
        List<Zeilen.Z> l = new ArrayList<>();
        int sel = 0, ungelesen = 0, archivierte = 0;
        for (int i = 0; i < raeume.length(); i++) { JSONObject r = raeume.optJSONObject(i); if (r == null) continue; if (r.optBoolean("archived")) archivierte++; else ungelesen += Math.max(0, r.optInt("unread")); }
        if (archivierte == 0) archiv = false;
        Melder.zaehler(this, ungelesen);
        for (int i = 0; i < raeume.length(); i++) {
            JSONObject r = raeume.optJSONObject(i);
            if (r == null) continue;
            String id = r.optString("id");
            dienste.put(id, r.optString("service"));
            if (r.optBoolean("archived") != archiv) continue;
            String sub = dienst(r.optString("service")) + (r.optLong("ts") > 0 ? " · " + wann(r.optLong("ts")) : "") + " · " + vorschau(r.optString("preview"));
            boolean entwurf = entwuerfe.get(id) != null && !entwuerfe.get(id).trim().isEmpty();
            if (id.equals(altTag)) sel = l.size();
            l.add(new Zeilen.Z(de.schlenstedt.mp02.ui.Kontakte.name(this, r.optString("name")), sub, r.optInt("unread"), entwurf, id));
        }
        if (!archiv && archivierte > 0) {
            if (altTag == ARCHIV) sel = l.size();
            l.add(new Zeilen.Z(getString(R.string.archive), null, 0, false, ARCHIV));
        }
        if (l.isEmpty()) l.add(new Zeilen.Z(getString(R.string.no_chats), null, 0, false, null));
        zeilen.set(l, sel, -1);
    }

    /** Zwischen Chatliste und Archiv wechseln; zurueck steht die Auswahl wieder auf „Archiv“. */
    void archivZeigen(boolean a) {
        archiv = a;
        zeilen.set(java.util.Collections.singletonList(new Zeilen.Z("", null, 0, false, a ? null : ARCHIV)), 0, -1);
        zeigeListe();
    }

    /** Anruftaste/„Anrufen“: Nummer aus den Kontakten (oder der Name ist selbst eine Nummer). */
    void anrufen(String wer) {
        String n = de.schlenstedt.mp02.ui.Kontakte.nummer(this, wer);
        if (n == null) { melde(getString(R.string.no_number)); return; }
        boolean direkt = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        try { startActivity(new android.content.Intent(direkt ? android.content.Intent.ACTION_CALL : android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", n, null))); }
        catch (Exception e) { melde(getString(R.string.no_number)); }
    }

    String vorschau(String p) { return vorschau(this, p); }

    static String vorschau(android.content.Context c, String p) {
        if (p.startsWith("🎤")) return c.getString(R.string.voice_message);
        if (p.startsWith("🖼")) return c.getString(R.string.photo);
        if (p.startsWith("🎞")) return c.getString(R.string.video);
        if (p.startsWith("🔒")) return c.getString(R.string.locked);
        return p;
    }

    // ---------------------------------------------------------------- Gespraech

    void oeffnen(String id, String name) {
        raum = id; raumName = name; vorher = null;
        nachrichten.clear();
        zeile(getString(R.string.loading));
        zeige(FADEN);
        ladeFaden(true);
    }

    void schliessen() {
        if (!nachrichten.isEmpty()) for (int i = 0; i < raeume.length(); i++) {   // gelesen: der Zaehler geht sofort weg, nicht erst mit der Antwort
            JSONObject x = raeume.optJSONObject(i);
            if (x != null && raum != null && raum.equals(x.optString("id"))) try { x.put("unread", 0); } catch (Exception ignored) { }
        }
        raum = null;
        spielStop();
        zeige(LISTE);
        if (raeume.length() > 0) zeigeListe();   // auch das „D“ eines neuen Entwurfs
        ladeListe();
    }

    /** Eine Seite holen. Leere Seiten mit Weiter-Token (nur Reaktionen im Verlauf) ueberspringen. */
    JSONObject seite(Gw g, String r, String v) throws Exception {
        JSONObject o = g.nachrichten(r, v);
        for (int i = 0; i < 20 && r.equals(raum); i++) {
            JSONArray a = o.optJSONArray("messages");
            String weiter = o.optString("before", "");
            if ((a != null && a.length() > 0) || weiter.isEmpty() || weiter.equals(v)) break;
            v = weiter;
            o = g.nachrichten(r, v);
        }
        return o;
    }

    /** Neueste Nachrichten holen (ersetzt den Faden; aeltere bleiben ueber 'vorher' erreichbar). */
    void ladeFaden(final boolean erstesMal) {
        final String r = raum;
        final Gw g = gw;
        if (r == null || g == null) return;
        bg.execute(() -> {
            try {
                JSONObject o = seite(g, r, null);
                final List<Faden.B> l = bloecke(o.optJSONArray("messages"));
                final String weiter = o.optString("before", "");
                // gelesen vermerken (letzte Nachricht)
                if (!l.isEmpty()) try { g.gelesen(r, l.get(l.size() - 1).eid); } catch (Exception ignored) { }
                runOnUiThread(() -> {
                    if (!r.equals(raum)) return;
                    String alteWahl = fadenView.gewaehlt() == null ? null : fadenView.gewaehlt().eid;
                    boolean amEnde = fadenView.fokus < 0 || fadenView.fokus >= nachrichten.size() - 1;
                    // schon geladene aeltere Nachrichten behalten, solange die neuen lueckenlos daran anschliessen
                    int ab = -1;
                    if (!erstesMal && !l.isEmpty())
                        for (int i = 0; i < nachrichten.size(); i++) if (nachrichten.get(i).eid.equals(l.get(0).eid)) { ab = i; break; }
                    if (ab >= 0) nachrichten.subList(ab, nachrichten.size()).clear();
                    else { nachrichten.clear(); vorher = weiter; }
                    nachrichten.addAll(l);
                    if (wartend.containsKey(r)) nachrichten.add(ausgehend(r));
                    int start = -1;
                    if (!erstesMal && !amEnde && alteWahl != null)
                        for (int i = 0; i < nachrichten.size(); i++) if (nachrichten.get(i).eid.equals(alteWahl)) start = i;
                    if (nachrichten.isEmpty()) zeile(getString(R.string.start_of_chat)); else fadenView.set(raumName, new ArrayList<>(nachrichten), start);
                });
            } catch (Exception e) { runOnUiThread(() -> fehler(e)); }
        });
    }

    /** Aeltere Nachrichten vorn anfuegen (oben aus dem Faden heraus). */
    void ladeAelter() {
        final String r = raum, v = vorher;
        final Gw g = gw;
        if (r == null || g == null || v == null || v.isEmpty() || laedtAelter) { if (v != null && v.isEmpty()) melde(getString(R.string.start_of_chat)); return; }
        laedtAelter = true;
        melde(getString(R.string.loading));
        bg.execute(() -> {
            try {
                JSONObject o = seite(g, r, v);
                final List<Faden.B> l = bloecke(o.optJSONArray("messages"));
                final String weiter = o.optString("before", "");
                runOnUiThread(() -> {
                    laedtAelter = false;
                    if (!r.equals(raum)) return;
                    nachrichten.addAll(0, l);
                    vorher = weiter;
                    fadenView.set(raumName, new ArrayList<>(nachrichten), Math.max(0, l.size() - 1));
                    if (l.isEmpty()) melde(getString(weiter.isEmpty() ? R.string.start_of_chat : R.string.loading));
                });
            } catch (Exception e) { runOnUiThread(() -> { laedtAelter = false; fehler(e); }); }
        });
    }

    /** Die Nachricht, die gerade hinausgeht, als letzte im Verlauf. */
    Faden.B ausgehend(String r) { return new Faden.B(-2, wartend.get(r), getString(R.string.sending), true, 0); }

    List<Faden.B> bloecke(JSONArray a) {
        List<Faden.B> l = new ArrayList<>();
        if (a == null) return l;
        Set<String> andere = new HashSet<>();
        for (int i = 0; i < a.length(); i++) { JSONObject m = a.optJSONObject(i); if (m != null && !m.optBoolean("own")) andere.add(m.optString("from")); }
        boolean gruppe = andere.size() > 1; // Absender nur zeigen, wenn mehrere schreiben
        for (int i = 0; i < a.length(); i++) {
            JSONObject m = a.optJSONObject(i);
            if (m == null) continue;
            String art = m.optString("kind", "text"), body = m.optString("body");
            String t;
            switch (art) {
                case "voice": t = "🎤 " + getString(R.string.voice_message) + dauer(m.optInt("length_ms")); break;
                case "audio": t = "🎵 " + body + dauer(m.optInt("length_ms")); break;
                case "image": t = "🖼 " + getString(R.string.photo) + groesse(m.optInt("size")); break;
                case "video": t = "🎞 " + getString(R.string.video) + groesse(m.optInt("size")); break;
                case "file": t = "📎 " + body + groesse(m.optInt("size")); break;
                case "locked": t = "🔒 " + getString(R.string.locked); break;
                case "emote": t = "* " + m.optString("from") + " " + body; break;
                default: t = body;
            }
            boolean ich = m.optBoolean("own");
            String kopf = (gruppe && !ich ? Richtung.name(m.optString("from")) + " · " : "") + wann(m.optLong("ts"));
            Faden.B b = new Faden.B(i, t, kopf, ich, 0);
            b.eid = m.optString("id"); b.art = art; b.medium = !m.optString("media").isEmpty();
            l.add(b);
        }
        return l;
    }

    static String dauer(int ms) { if (ms <= 0) return ""; int s = (ms + 500) / 1000; return String.format(Locale.ROOT, " %d:%02d", s / 60, s % 60); }

    static String groesse(int b) { return b <= 0 ? "" : b < 1024 * 1024 ? " (" + (b + 1023) / 1024 + " kB)" : String.format(Locale.ROOT, " (%.1f MB)", b / 1048576f); }

    /** Punkt auf einer Nachricht: was man damit tun kann. */
    void nachrichtMenue() {
        final Faden.B b = fadenView.gewaehlt();
        List<Punkt.Item> it = new ArrayList<>();
        aktionen = new ArrayList<>();
        menueZurueck = null;
        if (liegt(raum) != null) {
            it.add(new Punkt.Item(getString(R.string.resend_voice))); aktionen.add(this::liegendeSenden);
            it.add(new Punkt.Item(getString(R.string.discard_voice))); aktionen.add(() -> verwerfenFragen(this::nachrichtMenue));
        }
        if (b != null && b.medium && ("voice".equals(b.art) || "audio".equals(b.art))) {
            it.add(new Punkt.Item(getString(R.string.play))); aktionen.add(() -> abspielen(b));
        }
        if (b != null && b.medium && "image".equals(b.art)) {
            it.add(new Punkt.Item(getString(R.string.view_photo))); aktionen.add(() -> bildZeigen(b));
        }
        it.add(new Punkt.Item(getString(R.string.reply))); aktionen.add(this::schreiben);
        if (de.schlenstedt.mp02.ui.Kontakte.nummer(this, raumName) != null) { it.add(new Punkt.Item(getString(R.string.call))); aktionen.add(() -> anrufen(raumName)); }
        it.add(new Punkt.Item(getString(R.string.record_voice))); aktionen.add(this::aufnahmeStart);
        it.add(new Punkt.Item(getString(R.string.refresh))); aktionen.add(() -> { zeige(FADEN); ladeFaden(false); });
        liste.set(it, 0);
        liste.hint = "";
        zeige(MENUE);
    }

    // ---------------------------------------------------------------- Schreiben

    void schreiben() {
        eingabe.setSingleLine(false);
        eingabe.setMaxLines(4);
        eingabe.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        String e = entwuerfe.get(raum);
        eingabe.setText(e == null ? "" : e);
        zeige(SCHREIBEN);
    }

    int zeile(boolean letzte) {
        Layout l = eingabe.getLayout();
        if (l == null) return 0;
        return letzte ? l.getLineCount() - 1 : l.getLineForOffset(eingabe.getSelectionStart());
    }

    long gesendetUm;   // gleich nach dem Senden ruft die Anruftaste nicht an

    void senden() {
        final String t = eingabe.getText().toString().trim();
        if (t.isEmpty()) { melde(getString(R.string.please_enter_message)); return; }
        gesendetUm = SystemClock.uptimeMillis();
        final String[] alt = gescheitert.remove(raum);
        final String r = raum, txn = alt != null && alt[0].equals(t) ? alt[1] : UUID.randomUUID().toString();
        final Gw g = gw;
        entwurf(r, t);           // erst nach dem Senden vergessen
        entwuerfe.remove(r);
        unterwegs.add(r);
        eingabe.setText("");
        wartend.put(r, t);
        nachrichten.add(ausgehend(r));
        fadenView.set(raumName, new ArrayList<>(nachrichten), -1);
        zeige(FADEN);
        bg.execute(() -> {
            try {
                g.senden(r, t, txn);
                runOnUiThread(() -> { wartend.remove(r); unterwegs.remove(r); if (!entwuerfe.containsKey(r)) entwurf(r, null); if (sichtbar) ladeFaden(false); });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    unterwegs.remove(r);
                    wartend.remove(r);
                    if (r.equals(raum)) {
                        for (int i = nachrichten.size() - 1; i >= 0; i--) if (nachrichten.get(i).id == -2) nachrichten.remove(i);
                        if (nachrichten.isEmpty()) zeile(getString(R.string.no_connection)); else fadenView.set(raumName, new ArrayList<>(nachrichten), -1);
                    } else if (raum == null) zeigeListe();
                    gescheitert.put(r, new String[]{t, txn});
                    if (modus == SCHREIBEN && r.equals(raum) && !isDestroyed()) {   // schon beim naechsten Text: den alten davorsetzen, nichts geht verloren
                        String neu = eingabe.getText().toString();
                        eingabe.setText(neu.trim().isEmpty() ? t : t + "\n" + neu);
                        eingabe.setSelection(eingabe.getText().length());
                    } else {
                        String neu = entwuerfe.get(r);
                        entwurf(r, neu == null || neu.trim().isEmpty() || neu.equals(t) ? t : t + "\n" + neu);
                    }
                    melde(getString(R.string.not_sent));
                });
            }
        });
    }

    // ---------------------------------------------------------------- Spraakbericht

    final java.util.HashMap<String, String> dienste = new java.util.HashMap<>();
    String aufnahmeMime = "audio/mp4";

    void aufnahmeStart() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            zeige(FADEN);
            erbitten(2, Manifest.permission.RECORD_AUDIO);
            return;
        }
        if (spracheUnterwegs.contains(raum)) { zeige(FADEN); melde(getString(R.string.sending)); return; }   // die vorige ist noch nicht hinaus
        spielStop();
        de.schlenstedt.mp02.ui.Ton.nehmen(this);
        // Signal nimmt Sprachnachrichten nur als AAC (ADTS) an, Telegram u. a. als MP4/M4A
        boolean adts = "signal".equals(dienste.get(raum));
        aufnahmeMime = adts ? "audio/aac" : "audio/mp4";
        aufnahme = new File(getFilesDir(), "aufnahme" + System.currentTimeMillis() + (adts ? ".aac" : ".m4a"));
        try {
            rec = new MediaRecorder();
            rec.setAudioSource(de.schlenstedt.mp02.ui.Punkt.rauschfilter(this) ? MediaRecorder.AudioSource.VOICE_COMMUNICATION : MediaRecorder.AudioSource.MIC); // Rauschfilter: Androids Sprachvorverarbeitung (Rauschunterdrueckung, Pegel, Echo)
            rec.setOutputFormat(adts ? MediaRecorder.OutputFormat.AAC_ADTS : MediaRecorder.OutputFormat.MPEG_4);
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            rec.setAudioSamplingRate(16000);
            rec.setAudioChannels(1);
            rec.setAudioEncodingBitRate(32000);
            rec.setMaxDuration((int) MAX_AUFNAHME);
            rec.setOnInfoListener((r, what, extra) -> { if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED && r == rec && aufnahmeHalten()) aufnahmeFrage(); });   // voll: anhalten, senden muss man selbst
            rec.setOutputFile(aufnahme.getPath());
            rec.prepare();
            rec.start();
        } catch (Exception e) {
            if (rec != null) rec.release();
            rec = null;
            de.schlenstedt.mp02.ui.Ton.lassen(this);
            zeige(FADEN);
            melde(getString(R.string.mic_unavailable));
            return;
        }
        aufnahmeStart = SystemClock.elapsedRealtime(); aufnahmeRaum = raum;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        zeige(AUFNAHME);
        h.post(tick);
    }

    final Runnable tick = new Runnable() {
        @Override public void run() {
            if (modus != AUFNAHME) return;
            anzeige.invalidate();
            h.postDelayed(this, 250);
        }
    };

    boolean aufnahmeStop() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (rec == null) return false;
        boolean ok = true;
        try { rec.stop(); } catch (Exception e) { ok = false; } // zu kurz
        rec.release();
        rec = null;
        de.schlenstedt.mp02.ui.Ton.lassen(this);
        return ok;
    }

    // Eine fertige, noch nicht gesendete Aufnahme je Gespraech: Datei, Laenge, Art. Ueberlebt auch das Ende der App.
    String aufnahmeRaum;
    SharedPreferences liegend() { return getSharedPreferences("sprache", MODE_PRIVATE); }

    /** {Pfad, Laenge in ms, Art} oder null. */
    String[] liegt(String r) {
        String s = r == null || spracheUnterwegs.contains(r) ? null : liegend().getString(r, null);
        String[] t = s == null ? null : s.split("\n");
        return t != null && t.length == 3 && new File(t[0]).isFile() ? t : null;
    }

    void liegenLassen(String r, File f, long ms, String mime) {
        String[] alt = liegt(r);
        if (alt != null && !alt[0].equals(f.getPath())) weg(new File(alt[0]));
        liegend().edit().putString(r, f.getPath() + "\n" + ms + "\n" + mime).commit();
    }

    static void weg(File f) { if (f != null && f.exists() && !f.delete()) f.deleteOnExit(); }

    /** Aufnahmen, zu denen es keinen Vermerk mehr gibt (App mitten in der Aufnahme beendet). */
    void aufraeumen() {
        String da = liegend().getAll().values().toString();
        File[] l = getFilesDir().listFiles((d, n) -> n.startsWith("aufnahme"));
        if (l != null) for (File f : l) if (!da.contains(f.getPath())) weg(f);
    }

    /** Aufnahme beenden und liegen lassen; false = zu kurz, dann ist sie weg. */
    boolean aufnahmeHalten() {
        final long ms = SystemClock.elapsedRealtime() - aufnahmeStart;
        if (!aufnahmeStop() || ms < 700) { weg(aufnahme); return false; }
        liegenLassen(aufnahmeRaum, aufnahme, Math.min(ms, MAX_AUFNAHME), aufnahmeMime);
        return true;
    }

    /** Was mit der liegenden Aufnahme geschieht. Zurueck laesst sie liegen, sie steht dann im Menue des Gespraechs. */
    void aufnahmeFrage() {
        String[] a = liegt(raum);
        if (a == null) { zeige(FADEN); return; }
        List<Punkt.Item> it = new ArrayList<>();
        aktionen = new ArrayList<>(); menueZurueck = null;
        Punkt.Item s = new Punkt.Item(getString(R.string.resend_voice));
        s.ueber = getString(R.string.voice_message) + dauer((int) Long.parseLong(a[1]));
        it.add(s); aktionen.add(this::liegendeSenden);
        it.add(new Punkt.Item(getString(R.string.discard_voice))); aktionen.add(() -> verwerfenFragen(this::aufnahmeFrage));
        liste.set(it, 0);
        liste.hint = "";
        zeige(MENUE);
    }

    void liegendeSenden() {
        String[] a = liegt(raum);
        zeige(FADEN);
        if (a != null) spracheSenden(raum, new File(a[0]), Long.parseLong(a[1]), a[2]);
    }

    /** „Aufnahme verwerfen?“, Nein vorn. Laeuft sie noch, laeuft sie nach Nein einfach weiter. */
    void verwerfenFragen(final Runnable nein) {
        List<Punkt.Item> it = new ArrayList<>();
        aktionen = new ArrayList<>(); menueZurueck = nein;
        it.add(new Punkt.Item(getString(R.string.no))); aktionen.add(nein);
        it.add(new Punkt.Item(getString(R.string.yes))); aktionen.add(() -> {
            if (rec != null) { aufnahmeStop(); weg(aufnahme); }
            else { String[] a = liegt(raum); if (a != null) { weg(new File(a[0])); liegend().edit().remove(raum).commit(); } }
            zeige(FADEN);
            melde(getString(R.string.discarded));
        });
        liste.set(it, 0);
        liste.frage = getString(R.string.discard_voice) + "?";
        liste.hint = "";
        zeige(MENUE);
    }

    /** Nach Nein: laeuft die Aufnahme noch, zurueck zu ihr, sonst fragen, was mit ihr geschieht. */
    void aufnahmeWeiter() {
        if (rec == null) { aufnahmeFrage(); return; }
        zeige(AUFNAHME);
        h.removeCallbacks(tick); h.post(tick);
    }

    void aufnahmeSenden() {
        boolean ok = aufnahmeHalten();
        zeige(FADEN);
        if (ok) liegendeSenden(); else melde(getString(R.string.too_short));
    }

    void spracheSenden(final String r, final File f, final long ms, final String mime) {
        final Gw g = gw;
        spracheUnterwegs.add(r);
        melde(getString(R.string.sending));
        bg.execute(() -> {
            try {
                g.sprache(r, f, ms, mime);
                weg(f);
                runOnUiThread(() -> { spracheUnterwegs.remove(r); if (liegt(r) == null) liegend().edit().remove(r).commit(); if (sichtbar) ladeFaden(false); });
            } catch (Exception e) { runOnUiThread(() -> { spracheUnterwegs.remove(r); melde(getString(R.string.voice_not_sent)); }); }
        });
    }

    void abspielen(final Faden.B b) {
        zeige(FADEN);
        spielStop();
        final String r = raum;
        final Gw g = gw;
        final File f = new File(getCacheDir(), "spiel.m4a");
        final int nr = ++anfrage;
        melde(getString(R.string.loading));
        bg.execute(() -> {
            try {
                g.medium(r, b.eid, f);
                runOnUiThread(() -> {
                    if (nr != anfrage || !sichtbar || modus != FADEN || !r.equals(raum)) return;   // inzwischen woanders
                    try {
                        play = new MediaPlayer();
                        play.setDataSource(f.getPath());
                        play.setOnCompletionListener(m -> spielStop());
                        play.prepare();
                        de.schlenstedt.mp02.ui.Ton.nehmen(this);
                        play.start();
                        spieltEvent = b.eid;
                        melde(getString(R.string.playing));
                    } catch (Exception e) { spielStop(); melde(getString(R.string.not_playable)); }
                });
            } catch (Exception e) { runOnUiThread(() -> fehler(e)); }
        });
    }

    void spielStop() {
        if (play != null) { try { play.release(); } catch (Exception ignored) { } play = null; de.schlenstedt.mp02.ui.Ton.lassen(this); }
        spieltEvent = null;
        File f = new File(getCacheDir(), "spiel.m4a");
        if (f.exists() && !f.delete()) f.deleteOnExit(); // keine leserlichen Bijlagen liegen lassen
    }

    // ---------------------------------------------------------------- Foto

    void bildZeigen(final Faden.B b) {
        zeige(FADEN);
        final String r = raum;
        final Gw g = gw;
        final File f = new File(getCacheDir(), "bild");
        final int nr = ++anfrage;
        melde(getString(R.string.loading));
        bg.execute(() -> {
            try {
                g.medium(r, b.eid, f);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                int s = 1;
                while (o.outWidth / (s * 2) >= 320 && o.outHeight / (s * 2) >= 240) s *= 2;
                o = new BitmapFactory.Options();
                o.inSampleSize = s;
                final Bitmap bm = BitmapFactory.decodeFile(f.getPath(), o);
                if (!f.delete()) f.deleteOnExit();
                runOnUiThread(() -> {
                    if (nr != anfrage || !sichtbar || modus != FADEN || !r.equals(raum)) return;   // inzwischen woanders
                    toast.setVisibility(View.GONE);
                    if (bm == null) { melde(getString(R.string.not_viewable)); return; }
                    bild.setImageBitmap(bm);
                    zeige(BILD);
                });
            } catch (Exception e) { runOnUiThread(() -> fehler(e)); }
        });
    }

    // ---------------------------------------------------------------- Tasten

    final de.schlenstedt.mp02.ui.Druck druck = new de.schlenstedt.mp02.ui.Druck();

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (zuviel(e)) return true;
        if (druck.alt(e)) return true;
        if (toast.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && (!e.isSystem() || e.getKeyCode() == KeyEvent.KEYCODE_BACK)) {
            h.removeCallbacks(toastWeg); toastWeg.run();   // die Meldung deckt alles zu: ein Druck nimmt sie weg; im Schreibfeld, bei „Lädt…“ und zum Anhalten wirkt er zugleich
            if (modus != SCHREIBEN && !toast.getText().toString().endsWith("…") && !(play != null && e.getKeyCode() == KeyEvent.KEYCODE_BACK)) return true;
        }
        if (modus == SCHREIBEN && e.getAction() == KeyEvent.ACTION_DOWN) {
            int c = e.getKeyCode();
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) { senden(); return true; }
            if (c == KeyEvent.KEYCODE_CALL) {   // wie bei Punkt: sendet, im leeren Feld ruft sie an
                if (e.getRepeatCount() > 0 || SystemClock.uptimeMillis() - gesendetUm < 1500) return true;
                if (eingabe.getText().toString().trim().isEmpty()) anrufen(raumName); else senden();
                return true;
            }
            if (c == KeyEvent.KEYCODE_BACK) { entwurf(raum, eingabe.getText().toString()); zeige(FADEN); return true; }
            if (c == KeyEvent.KEYCODE_DPAD_UP && zeile(false) == 0) { entwurf(raum, eingabe.getText().toString()); zeige(FADEN); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    int schreibenBeimLoslassen = -1;

    @Override public boolean onKeyLongPress(int c, KeyEvent e) {
        if (c == KeyEvent.KEYCODE_1 && modus == FADEN) { aufnahmeStart(); return true; }
        return super.onKeyLongPress(c, e);
    }

    @Override public boolean onKeyUp(int c, KeyEvent e) {
        if (c == schreibenBeimLoslassen) {
            schreibenBeimLoslassen = -1;
            if (modus == FADEN) schreiben();
            return true;
        }
        return super.onKeyUp(c, e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (modus) {
            case LISTE:
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: zeilen.move(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: zeilen.move(1); return true;
                    case KeyEvent.KEYCODE_STAR: if (e.getRepeatCount() > 0) return true; ladeListe(); melde(getString(R.string.refreshing)); return true;
                    case KeyEvent.KEYCODE_CALL: { Zeilen.Z z = zeilen.current(); if (z != null && z.tag instanceof String) anrufen(z.text); return true; }
                    case KeyEvent.KEYCODE_BACK: if (!archiv) break; archivZeigen(false); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                        Zeilen.Z z = zeilen.current();
                        if (z != null && z.tag == ARCHIV) archivZeigen(true);
                        else if (z != null && z.tag != null) oeffnen((String) z.tag, z.text);
                        return true;
                    }
                }
                break;
            case FADEN:
                switch (c) {
                    case KeyEvent.KEYCODE_CALL: anrufen(raumName); return true;
                    case KeyEvent.KEYCODE_DPAD_UP: if (!fadenView.bewegen(-1)) ladeAelter(); return true;
                    // Antwortfeld erst beim Loslassen oeffnen: sonst bekommt die Tastatur das Loslassen (# oeffnet dort ein Menue)
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (!fadenView.bewegen(1)) { e.startTracking(); schreibenBeimLoslassen = c; } return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: nachrichtMenue(); return true;
                    case KeyEvent.KEYCODE_POUND: e.startTracking(); schreibenBeimLoslassen = c; return true;
                    case KeyEvent.KEYCODE_1: e.startTracking(); return true; // lang: Sprachnachricht (Mikrofon auf der 1)
                    case KeyEvent.KEYCODE_BACK: if (play != null) spielStop(); else schliessen(); return true;   // erst anhalten, dann zur Liste
                }
                break;
            case MENUE:
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
                    case KeyEvent.KEYCODE_BACK: if (menueZurueck != null) menueZurueck.run(); else zeige(FADEN); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                        int i = liste.selected();
                        if (i >= 0 && i < aktionen.size()) aktionen.get(i).run();
                        return true;
                    }
                }
                break;
            case AUFNAHME:
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: aufnahmeSenden(); return true;
                    case KeyEvent.KEYCODE_BACK: verwerfenFragen(this::aufnahmeWeiter); return true;
                }
                return true;
            case BILD:
                if (c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_DPAD_CENTER) { bild.setImageBitmap(null); zeige(FADEN); return true; }
                return true;
        }
        return super.onKeyDown(c, e);
    }

    /** Aufnahmeanzeige wie Punkts Stoppuhr. */
    final class Anzeige extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k = Punkt.scale(MainActivity.this);

        Anzeige() { super(MainActivity.this); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        @Override protected void onDraw(Canvas c) {
            // wie Punkts Stoppuhr: Zeit gross und mittig, darunter grau der Raum, davor der Zustandspunkt (nimmt auf)
            long ms = SystemClock.elapsedRealtime() - aufnahmeStart;
            String t = dauer((int) ms).trim();
            Punkt.zeit(c, this, p, k, t.isEmpty() ? "0:00" : t, raumName, true);
            postInvalidateDelayed(500);
        }
    }
}
