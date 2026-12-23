package de.schlenstedt.mp02.karten;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Html;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;

/**
 * Anki-Karten im Stil des Punkt-Menues. Sammlung und Abgleich mit AnkiWeb liegen bei AnkiDroid;
 * diese App liest und beantwortet die faelligen Karten ueber AnkiDroids offizielle Schnittstelle.
 * Stapel: die Liste zeigt nur die oberste Ebene, ohne Archiv. Punkt = lernen; bei einem Oberstapel oeffnet Punkt seine Seite:
 * zuerst „Alle zusammen“ (lernt ihn mit allen Unterstapeln), darunter die Unterstapel. Zurueck = eine Ebene hoeher. * = mit AnkiWeb abgleichen (wie "neu laden" in den anderen Apps; # geht weiterhin). Karte: Punkt = Antwort zeigen,
 * dann 1 nochmal · 2 schwer · 3 gut · 4 leicht (fehlt ein Knopf, gilt die Taste nicht); hoch/runter blaettert langen Text.
 * Laeuft nur, solange sie offen ist; kein Netz, kein Hintergrund.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final String AUTH = "com.ichi2.anki.flashcards";
    static final String PERM = "com.ichi2.anki.permission.READ_WRITE_DATABASE";
    static final Uri DECKS = Uri.parse("content://" + AUTH + "/decks");
    static final Uri SCHED = Uri.parse("content://" + AUTH + "/schedule");
    static final Uri SELECTED = Uri.parse("content://" + AUTH + "/selected_deck");
    String[] names() { return getResources().getStringArray(R.array.ease_names); } // "", nochmal, schwer, gut, leicht

    Punkt.Liste liste;
    Karte karte;
    float k;
    long deck = -1;
    List<Stapel> stapel = new ArrayList<>(); // zuletzt gelesen, ohne Archiv
    long ort;  // offener Oberstapel, 0 = oberste Ebene
    long wahl; // Stapel, auf dem die Auswahl steht
    boolean stapelDa; // die Liste zeigt gerade Stapel (und keine Meldung)
    long note; int ord, buttons; String[] next = new String[0];
    CharSequence frage = "", antwort = "";
    boolean offen; long seit; int done;
    boolean gefragt; // Zugriff auf AnkiDroid nur einmal erfragen: sonst kaeme der Dialog nach jedem Nein sofort wieder
    // Alle Aufrufe an AnkiDroid (anderer Prozess, startet notfalls kalt) laufen nacheinander in einem Hintergrund-Thread
    final ExecutorService anki = Executors.newSingleThreadExecutor();
    int lauf; // zaehlt hoch, wenn man das Lernen verlaesst: eine Karte, die noch unterwegs ist, springt dann nicht mehr auf
    volatile boolean laeuft; // Antwort/Karte wird gerade geholt: Zifferntasten ignorieren

    /** Naechste Karte, im Hintergrund gelesen. */
    static final class Naechste { long note = -1; int ord, buttons; String[] next = new String[0]; CharSequence frage = "", antwort = ""; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        k = Punkt.scale(this);
        liste = new Punkt.Liste(this);
        karte = new Karte(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(karte);
        setContentView(root);
        karte.setVisibility(View.GONE);
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        karte.invalidate();
        if (karte.getVisibility() != View.VISIBLE) showDecks();
    }

    @Override protected void onDestroy() { anki.shutdownNow(); super.onDestroy(); }

    void hinten(Runnable r) { try { anki.execute(r); } catch (Exception ignored) { } } // nach onDestroy: nichts mehr

    boolean ready() {
        try { getPackageManager().getPackageInfo("com.ichi2.anki", 0); } catch (Exception e) {
            info(getString(R.string.ankidroid_missing), getString(R.string.install_once)); return false;
        }
        if (checkSelfPermission(PERM) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            if (!gefragt) { gefragt = true; requestPermissions(new String[]{PERM}, 1); }
            info(getString(R.string.anki_access), getString(R.string.please_allow)); return false;
        }
        return true;
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) { showDecks(); }

    void info(String a, String b) {
        stapelDa = false;
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(a, b, null));
        liste.set(it, 0);
        liste.hint = "";
    }

    // ---------- Stapel ----------

    void showDecks() {
        karte.setVisibility(View.GONE);
        liste.setVisibility(View.VISIBLE);
        liste.requestFocus();
        if (!ready()) return;
        if (liste.size() == 0) info(getString(R.string.loading), null);
        // Abfrage im Hintergrund: sie startet notfalls den grossen AnkiDroid-Prozess, das darf die Tasten nicht blockieren
        hinten(this::ladeDecks);
    }

    void ladeDecks() {
        List<Stapel> alle = new ArrayList<>();
        boolean fehler = false;
        try (Cursor c = getContentResolver().query(DECKS, null, null, null, null)) {
            while (c != null && c.moveToNext()) {
                int[] n = counts(c.getString(c.getColumnIndex("deck_count")));
                alle.add(new Stapel(c.getLong(c.getColumnIndex("deck_id")), c.getString(c.getColumnIndex("deck_name")), n[2], n[0] + n[1]));
            }
        } catch (Exception e) { fehler = true; }
        final List<Stapel> l = Stapel.ordnen(alle);
        final boolean ff = fehler;
        runOnUiThread(() -> {
            if (karte.getVisibility() == View.VISIBLE) return; // inzwischen beim Lernen
            if (ff) { info(getString(R.string.open_ankidroid), getString(R.string.start_once_back)); return; }
            if (l.isEmpty()) { info(getString(R.string.no_decks), getString(R.string.star_sync)); return; }
            merken(); // inzwischen weitergeblaettert: Auswahl behalten
            stapel = l;
            zeigeStapel();
        });
    }

    void merken() {
        Punkt.Item it = liste.current();
        if (stapelDa && it != null && it.tag instanceof Long) wahl = (Long) it.tag;
    }

    /** Eine Ebene des Stapelbaums: oben die Oberstapel, auf der Seite eines Oberstapels zuerst er selbst als Ganzes. */
    void zeigeStapel() {
        Stapel o = Stapel.mit(stapel, ort);
        if (o == null || !o.ober) { ort = 0; o = null; } // nach einem Abgleich kann er fehlen
        List<Punkt.Item> it = new ArrayList<>();
        if (o != null) {
            Punkt.Item ganz = zeile(o, getString(R.string.learn_all));
            ganz.ueber = o.kurz;
            it.add(ganz);
        }
        for (Stapel s : Stapel.unter(stapel, ort)) it.add(zeile(s, s.kurz));
        int sel = 0;
        for (int i = 0; i < it.size(); i++) if (it.get(i).tag.equals(wahl)) sel = i;
        liste.set(it, sel);
        if (o != null) liste.trenner = 1; // Linie wie bei Punkt: oben die Handlung, darunter der Inhalt
        liste.hint = getString(R.string.star_sync); // Tastenhinweis
        stapelDa = true;
        liste.invalidate();
    }

    Punkt.Item zeile(Stapel s, String text) {
        Punkt.Item i = new Punkt.Item(text, s.summe() == 0 ? getString(R.string.done_for_today) : getString(R.string.new_due, s.neu, s.faellig), s.id);
        if (s.summe() > 0) i.rechts = String.valueOf(s.summe());
        return i;
    }

    /** Punkt auf einem Stapel: Oberstapel oeffnen, sonst lernen. */
    void waehlen() {
        Punkt.Item it = liste.current();
        if (!stapelDa && it != null) { // Hinweis statt Stapel: OK fuehrt weiter, statt nichts zu tun
            if (getString(R.string.open_ankidroid).equals(it.text)) {
                Intent i = getPackageManager().getLaunchIntentForPackage("com.ichi2.anki");
                if (i != null) startActivity(i);
            } else if (getString(R.string.anki_access).equals(it.text)) requestPermissions(new String[]{PERM}, 1);
            return;
        }
        if (laeuft || !stapelDa || it == null) return;
        merken();
        Stapel s = Stapel.mit(stapel, wahl);
        if (s != null && s.ober && s.id != ort) { ort = s.id; zeigeStapel(); }
        else start(wahl);
    }

    /** Zurueck: eine Ebene hoeher; false, wenn schon ganz oben. */
    boolean hoeher() {
        Stapel o = Stapel.mit(stapel, ort);
        if (laeuft || !stapelDa || o == null) return false;
        wahl = ort;
        ort = o.eltern;
        zeigeStapel();
        return true;
    }

    /** "[lernen, wiederholen, neu]" aus AnkiDroid. */
    static int[] counts(String s) {
        int[] r = new int[3];
        try { JSONArray a = new JSONArray(s); for (int i = 0; i < 3 && i < a.length(); i++) r[i] = a.getInt(i); } catch (Exception ignored) { }
        return r;
    }

    /** Abgleich mit AnkiWeb uebernimmt AnkiDroid selbst. */
    void sync() {
        try {
            Intent i = new Intent("com.ichi2.anki.DO_SYNC");
            i.setPackage("com.ichi2.anki");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(i);
            liste.status(getString(R.string.sync_started));
        } catch (Exception e) { liste.status(getString(R.string.sync_failed)); }
    }

    // ---------- Lernen ----------

    void start(final long id) {
        if (laeuft) return;
        deck = id;
        final int l = ++lauf;
        done = 0; // „n Karten gelernt“ zaehlt je Stapel
        laeuft = true;
        hinten(() -> {
            try { ContentValues v = new ContentValues(); v.put("deck_id", id); getContentResolver().update(SELECTED, v, null, null); } catch (Exception ignored) { }
            final Naechste n = holen(id);
            runOnUiThread(() -> { if (l == lauf) zeigen(n); });
        });
    }

    void abbrechen() { lauf++; laeuft = false; }

    /** Im Hintergrund: naechste faellige Karte des Stapels lesen. */
    Naechste holen(long deck) {
        Naechste n = new Naechste();
        try (Cursor c = getContentResolver().query(SCHED, null, "limit=?,deckID=?", new String[]{"1", String.valueOf(deck)}, null)) {
            if (c != null && c.moveToFirst()) {
                n.note = c.getLong(c.getColumnIndex("note_id"));
                n.ord = c.getInt(c.getColumnIndex("ord"));
                n.buttons = c.getInt(c.getColumnIndex("button_count"));
                JSONArray a = new JSONArray(c.getString(c.getColumnIndex("next_review_times")));
                n.next = new String[a.length()];
                for (int i = 0; i < a.length(); i++) n.next[i] = a.getString(i);
            }
        } catch (Exception ignored) { n.note = -1; }
        if (n.note < 0) return n;
        Uri u = Uri.parse("content://" + AUTH + "/notes/" + n.note + "/cards/" + n.ord);
        try (Cursor c = getContentResolver().query(u, new String[]{"question_simple", "answer_pure"}, null, null, null)) {
            if (c != null && c.moveToFirst()) { n.frage = plain(c.getString(0)); n.antwort = plain(c.getString(1)); }
        } catch (Exception ignored) { }
        return n;
    }

    /** Im UI-Thread: Karte zeigen oder, wenn nichts mehr faellig ist, zurueck zu den Stapeln. */
    void zeigen(Naechste n) {
        laeuft = false;
        if (isDestroyed()) return;
        note = n.note;
        if (note < 0) { showDecks(); liste.status(getString(R.string.deck_done, done)); return; }
        ord = n.ord; buttons = n.buttons; next = n.next; frage = n.frage; antwort = n.antwort;
        offen = false;
        seit = SystemClock.elapsedRealtime();
        karte.top = 0;
        liste.setVisibility(View.GONE);
        karte.setVisibility(View.VISIBLE);
        karte.requestFocus();
        karte.invalidate();
    }

    /** HTML der Karte in schlichten Text; Bilder und Ton bleiben weg. */
    static CharSequence plain(String html) {
        if (html == null) return "";
        html = html.replaceAll("(?is)<style.*?</style>|<script.*?</script>|\\[sound:[^\\]]*\\]|<img[^>]*>", "");
        String s = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString();
        return s.replaceAll("[ \\t\\u00a0]+", " ").replaceAll("\\s*\\n\\s*\\n+", "\n").trim();
    }

    /** Taste -> Ankis Knopf (1..buttons), 0 = Taste hat keinen Knopf. 2 Knoepfe: 1/3, 3 Knoepfe: 1/3/4. */
    int ease(int key) {
        if (buttons >= 4) return key >= 1 && key <= 4 ? key : 0;
        if (buttons == 3) return key == 1 ? 1 : key == 3 ? 2 : key == 4 ? 3 : 0;
        return key == 1 ? 1 : key == 3 ? 2 : 0;
    }

    /** Anzeigename des Knopfs hinter einer Taste, nach Ankis Bedeutung. */
    String label(int key) {
        int e = ease(key);
        if (e == 0) return null;
        String[] NAMES = names();
        String name = buttons >= 4 ? NAMES[e] : e == 1 ? NAMES[1] : e == 2 ? NAMES[3] : NAMES[4];
        // Schmaler Bildschirm: Abstand statt Name, wenn Anki ihn liefert ("1 <1m · 2 6m · 3 1d · 4 4d")
        return key + " " + (e - 1 < next.length && !next[e - 1].isEmpty() ? next[e - 1] : name);
    }

    void answer(int key) {
        if (laeuft) return;
        laeuft = true;
        final ContentValues v = new ContentValues();
        v.put("note_id", note);
        v.put("ord", ord);
        v.put("answer_ease", ease(key));
        v.put("time_taken", Math.min(60000, SystemClock.elapsedRealtime() - seit));
        final long d = deck;
        final int l = lauf;
        hinten(() -> {
            boolean ok;
            try { getContentResolver().update(SCHED, v, null, null); ok = true; } catch (Exception ignored) { ok = false; }
            final boolean fok = ok;
            final Naechste n = holen(d);
            runOnUiThread(() -> { if (l != lauf) { if (karte.getVisibility() != View.VISIBLE) showDecks(); return; } if (fok) done++; zeigen(n); });   // verlassen: die Zahlen am Stapel auffrischen
        });
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (karte.getVisibility() == View.VISIBLE) {
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                    if (!offen) { offen = true; karte.top = 0; karte.invalidate(); } return true;
                case KeyEvent.KEYCODE_1: case KeyEvent.KEYCODE_2: case KeyEvent.KEYCODE_3: case KeyEvent.KEYCODE_4: {
                    int key = c - KeyEvent.KEYCODE_0;
                    if (offen && !laeuft && ease(key) > 0) answer(key);
                    return true;
                }
                case KeyEvent.KEYCODE_DPAD_DOWN: karte.scroll(1); return true;
                case KeyEvent.KEYCODE_DPAD_UP: karte.scroll(-1); return true;
                case KeyEvent.KEYCODE_BACK: abbrechen(); showDecks(); return true;
                default: return super.onKeyDown(c, e);
            }
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: waehlen(); return true;
            case KeyEvent.KEYCODE_BACK:
                if (laeuft) { abbrechen(); return true; }   // Karte wird noch geholt: hier bleiben
                return hoeher() || super.onKeyDown(c, e);
            case KeyEvent.KEYCODE_STAR: case KeyEvent.KEYCODE_POUND: sync(); return true;
            default: return super.onKeyDown(c, e);
        }
    }

    /** Karte: Frage mittig, nach Punkt darunter die Antwort (grau), unten die Tasten mit naechsten Abstaenden. */
    final class Karte extends View {
        final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final Paint line = new Paint();
        int top;

        Karte(Context c) {
            super(c);
            setFocusable(true);
            setDefaultFocusHighlightEnabled(false);
            big.setTypeface(Punkt.FONT); big.setTextSize(Punkt.ROW_T * k);
            small.setTypeface(Punkt.FONT); small.setColor(Punkt.DIM); small.setTextSize(Punkt.ROW_T * k);
            line.setColor(Punkt.FAINT);
        }

        void scroll(int d) { top = Math.max(0, top + d * (int) (Punkt.ROW_H * k)); invalidate(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth() - 2 * Punkt.FOCUS_X - 6, foot = (int) (40 * k), gap = (int) (14 * k);
            big.setColor(Punkt.FG);
            StaticLayout q = new StaticLayout(frage, big, w, Layout.Alignment.ALIGN_CENTER, 1f, 0f, false);
            StaticLayout a = offen ? new StaticLayout(antwort, big, w, Layout.Alignment.ALIGN_CENTER, 1f, 0f, false) : null;
            int total = q.getHeight() + (a == null ? 0 : gap * 2 + a.getHeight());
            int area = getHeight() - foot;
            top = Math.min(top, Math.max(0, total - area));
            int y = total < area ? (area - total) / 2 : -top;
            c.save();
            c.clipRect(0, 0, getWidth(), area);
            c.translate(Punkt.FOCUS_X + 3, y);
            q.draw(c);
            if (a != null) {
                c.translate(0, q.getHeight() + gap);
                c.drawRect(w / 4f, 0, w * 3 / 4f, 1, line);
                c.translate(0, gap);
                big.setColor(Punkt.DIM);
                a.draw(c);
            }
            c.restore();
            StringBuilder sb = new StringBuilder();
            if (!offen) sb.append(getString(R.string.dot_answer));
            else for (int i = 1; i <= 4; i++) { String l = label(i); if (l != null) sb.append(sb.length() > 0 ? " · " : "").append(l); }
            small.setTextSize(Punkt.ROW_T * k);   // vier Antworten muessen ganz zu lesen sein
            for (float g = Punkt.ROW_T; g > 14 && small.measureText(sb.toString()) > getWidth() - 2 * Punkt.FOCUS_X; ) small.setTextSize(--g * k);
            c.drawText(Punkt.fit(small, sb.toString(), getWidth() - 2 * Punkt.FOCUS_X), Punkt.FOCUS_X, getHeight() - 14 * k, small);
        }
    }
}
