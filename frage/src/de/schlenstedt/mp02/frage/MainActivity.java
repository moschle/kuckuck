package de.schlenstedt.mp02.frage;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Netz;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Richtung;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * Claude als Hilfe „wenn man nicht weiterkommt“: Frage tippen, Punkt senden, Antwort lesen (hoch/runter blaettert).
 * Laeuft ueber deinen Server; kann auch Eintraege auf deine Listen setzen („Milch auf die Einkaufsliste“).
 * # = neue Frage.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    SharedPreferences store;
    Eingabe eingabe;
    Antwort antwort;
    volatile boolean busy;
    LinearLayout box;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this); // liest die Farbe neu (frage hat keine Punkt.Liste, die das sonst tut)
        Netz.token(this);    // Zugangsschluessel gleich beim Start aus Download uebernehmen (Datei liegt dort nur kurz)
        store = getSharedPreferences("frage", MODE_PRIVATE);
        // Wie Punkts „Notiz schreiben“: leeres Blatt, Text 24 weiss ab 5, darunter grau die Handlung („Fragen“) bei 30
        float k = Punkt.scale(this);
        eingabe = new Eingabe(this, "");
        eingabe.setSingleLine(false);
        eingabe.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        eingabe.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        eingabe.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        eingabe.setHorizontallyScrolling(false);
        eingabe.setMaxLines(6); eingabe.setMinLines(5);
        eingabe.setBackground(null);
        eingabe.setPadding(5, (int) (15 * k), (int) (19 * k), 0);
        android.widget.TextView fragen = new android.widget.TextView(this);
        fragen.setTypeface(Punkt.FONT); fragen.setTextColor(Punkt.DIM);
        fragen.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * k);
        fragen.setText(getString(R.string.ask));
        fragen.setPadding(Punkt.ROW_X, (int) (8 * k), 5, (int) (15 * k));
        antwort = new Antwort(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Punkt.BG);
        box.addView(eingabe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(fragen);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(antwort);
        root.addView(box, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        antwort.set(store.getString("q", ""), store.getString("a", ""));
        if (store.getString("a", "").isEmpty()) eingabe.requestFocus(); else { box.setVisibility(View.GONE); antwort.requestFocus(); }
    }

    @Override protected void onResume() {
        super.onResume(); Punkt.fenster(this); antwort.invalidate();
        if (laufend != null && !busy) { busy = true; box.setVisibility(View.GONE); antwort.requestFocus(); antwort.set(laufend, ""); }
        if (busy) h.post(warten); else entwurf();
    }

    @Override protected void onPause() { super.onPause(); h.removeCallbacks(warten); }

    void senden() {
        final String q = eingabe.getText().toString().trim();
        if (q.isEmpty() || busy) return;
        busy = true;
        eingabe.hideKeyboard();
        eingabe.setText("");
        box.setVisibility(View.GONE);
        antwort.requestFocus();
        antwort.set(q, "");
        laufend = q;
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            SharedPreferences.Editor ed = app.getSharedPreferences("frage", MODE_PRIVATE).edit();
            try { ed.putString("q", q).putString("a", new JSONObject(Netz.call(app, null, "a", "frage", "q", q)).optString("antwort", app.getString(R.string.no_answer))); }
            catch (Exception e) { // die Frage bleibt im Feld stehen und laesst sich noch einmal senden
                ed.putString("entwurf", q).putString("fehler", app.getString(e.getMessage() != null && e.getMessage().startsWith(app.getString(R.string.common_no_access)) ? R.string.no_connection_no_access : R.string.common_no_connection));
            }
            ed.commit();
            laufend = null;
        }).start();
        h.post(warten);
    }

    /** Frage, auf deren Antwort noch gewartet wird: gilt auch, wenn man die App inzwischen verlassen hat. */
    static volatile String laufend;
    final android.os.Handler h = new android.os.Handler();
    final Runnable warten = new Runnable() { @Override public void run() { if (laufend != null) h.postDelayed(this, 300); else if (busy) fertig(); } };

    void fertig() {
        busy = false;
        antwort.set(store.getString("q", ""), store.getString("a", ""));
        entwurf();
    }

    /** Nicht gesendet: die Frage steht wieder im Feld. */
    void entwurf() {
        String t = store.getString("entwurf", "");
        if (t.isEmpty()) return;
        store.edit().remove("entwurf").apply();
        box.setVisibility(View.VISIBLE);
        eingabe.setText(t); eingabe.setSelection(t.length());
        eingabe.requestFocus();
        Punkt.toast(this, store.getString("fehler", getString(R.string.common_no_connection)));
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (zuviel(e)) return true;
        if (box.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN) {
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) { senden(); return true; }   // die Tastatur schickt OK als Eingabetaste weiter
            if (k == KeyEvent.KEYCODE_BACK && !antwort.empty()) { eingabe.hideKeyboard(); box.setVisibility(View.GONE); antwort.requestFocus(); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: antwort.scroll(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: antwort.scroll(1); return true;
            case KeyEvent.KEYCODE_POUND: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (busy) return true;   // erst die Antwort, dann die naechste Frage
                box.setVisibility(View.VISIBLE);
                eingabe.requestFocus();
                return true;
            default: return super.onKeyDown(c, e);
        }
    }

    /** Wie Punkts Notiz lesen: Text 24 ab 5 von links, die Frage grau, die Antwort weiss; hoch/runter blaettert seitenweise.
     *  Waehrend Claude antwortet, steht unter der Frage nur der pulsierende Punkt. */
    final class Antwort extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k = Punkt.scale(getContext());
        String q = "", a = "";
        final List<String> lines = new ArrayList<>();
        int frageZeilen, top, breite = -1;

        Antwort(Context c) { super(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        boolean empty() { return a.isEmpty() && !busy; }

        void set(String q, String a) { this.q = q; this.a = a; top = 0; breite = -1; invalidate(); }

        float zh() { return Punkt.ROW_T * k * 1.25f; }
        int sichtbar() { return Math.max(3, (int) (getHeight() / zh())); }

        void scroll(int d) {
            int max = Math.max(0, lines.size() - sichtbar());
            top = Math.max(0, Math.min(max, top + d * Math.max(1, sichtbar() - 2)));
            invalidate();
        }

        void wrap(String s, float w) {
            for (String para : s.split("\n", -1)) {
                String rest = para.trim();
                if (rest.isEmpty()) { lines.add(""); continue; }
                boolean vonRechts = Richtung.vonRechts(rest);
                while (!rest.isEmpty()) {
                    int n = p.breakText(rest, true, w, null);
                    if (n < rest.length()) { int sp = rest.lastIndexOf(' ', n); if (sp > 0) n = sp; }
                    lines.add(Richtung.zeile(rest.substring(0, Math.max(1, n)).trim(), vonRechts));
                    rest = rest.substring(Math.max(1, n)).trim();
                }
            }
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            p.setTextSize(Punkt.ROW_T * k);
            if (getWidth() != breite) {
                breite = getWidth(); lines.clear();
                float w = getWidth() - Punkt.FOCUS_X - 12 * k;
                if (!q.isEmpty()) wrap(q, w);
                frageZeilen = lines.size();
                if (!q.isEmpty() && !a.isEmpty()) { lines.add(""); frageZeilen++; }
                if (!a.isEmpty()) wrap(a, w);
            }
            int n = sichtbar();
            float y = 0;
            for (int i = top; i < Math.min(lines.size(), top + n); i++) {
                p.setColor(i < frageZeilen ? Punkt.DIM : Punkt.FG);
                y = 6 * k + (i - top + 1) * zh() - zh() * 0.22f;
                c.drawText(lines.get(i), Richtung.x(p, lines.get(i), Punkt.FOCUS_X, getWidth() - 12 * k), y, p);
            }
            if (busy) { Punkt.puls(c, p, Punkt.FOCUS_X + 5 * k, y + zh(), k); postInvalidateDelayed(50); }
            if (lines.size() > n) {   // Lage im Text: duenner Balken rechts, wie in Punkts Notizen
                float h = getHeight(), len = Math.max(8 * k, h * n / lines.size()), yy = (h - len) * top / Math.max(1, lines.size() - n);
                p.setColor(Punkt.FAINT);
                c.drawRect(getWidth() - 4 * k, yy, getWidth() - 1, yy + len, p);
            }
        }
    }
}
