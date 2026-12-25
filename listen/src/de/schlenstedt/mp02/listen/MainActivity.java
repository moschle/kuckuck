package de.schlenstedt.mp02.listen;

import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Netz;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Listen (Einkauf, Erledigen …), abgeglichen ueber deinen Server – auch Claude und dein iPhone koennen eintragen.
 * Uebersicht: Punkt = Liste oeffnen. In der Liste: Punkt = abhaken, # = neuer Eintrag, 0 = Erledigtes entfernen (mit Rueckfrage), * = neu laden.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    SharedPreferences cache;
    Punkt.Liste liste;
    Eingabe eingabe;
    volatile JSONArray data = new JSONArray(); // wird im Hintergrund ersetzt, im UI gelesen
    String offen; // Name der geoeffneten Liste, null = Uebersicht
    int selOverview;
    boolean frage; // Rueckfrage „Erledigtes entfernen?“
    int stelle;
    volatile boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        cache = getSharedPreferences("listen", MODE_PRIVATE);
        liste = new Punkt.Liste(this);
        eingabe = new Eingabe(this, getString(R.string.new_entry));
        eingabe.setOnEditorActionListener((v, a, e) -> { senden(); return true; });
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(Punkt.ROW_X - 4, 8, 16, 0);
        box.addView(eingabe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(liste, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        eingabe.setVisibility(View.GONE);
        erlaubnis(false, Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        try { data = new JSONArray(cache.getString("daten", "[]")); } catch (Exception ignored) { }
        Netz.token(this); // Zugangsschluessel gleich beim Start aus Download uebernehmen (Datei liegt dort nur kurz)
        show();
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); liste.invalidate(); laden(); }

    void hint(String s) { liste.hint = s; liste.invalidate(); } // Tastenhinweis (nur mit Tastenhilfe)
    void status(String s) { liste.status(s); }               // Meldung, immer sichtbar

    /**
     * Netzaufruf im Hintergrund, danach Listen neu holen. Aenderungen kommen zuerst in den Ausgang (gespeichert) und bleiben
     * dort, bis der Server sie angenommen hat: ohne Netz gehen sie nicht verloren, sondern beim naechsten Abruf hinaus.
     * Der Server nimmt jede Aenderung auch doppelt hin (add ohne Dublette, toggle nur vom erwarteten Zustand aus).
     */
    final Object schloss = new Object();
    boolean nochmal;   // waehrend eines Abrufs kam eine Aenderung dazu

    JSONArray ausgang() { try { return new JSONArray(cache.getString("ausgang", "[]")); } catch (Exception e) { return new JSONArray(); } }

    void netz(String msg, String[] form) {
        if (form != null) synchronized (schloss) {
            JSONArray a = ausgang(); a.put(new JSONArray(java.util.Arrays.asList(form)));
            cache.edit().putString("ausgang", a.toString()).commit();
        }
        if (busy) { nochmal = true; return; }
        busy = true;
        status(msg);
        new Thread(() -> {
            String err = "";
            try {
                for (;;) {
                    String[] f;
                    synchronized (schloss) {
                        JSONArray a = ausgang();
                        if (a.length() == 0) break;
                        JSONArray x = a.getJSONArray(0); f = new String[x.length()];
                        for (int k = 0; k < f.length; k++) f[k] = x.getString(k);
                    }
                    Netz.call(this, null, f);
                    synchronized (schloss) { JSONArray a = ausgang(); a.remove(0); cache.edit().putString("ausgang", a.toString()).commit(); }
                }
                JSONObject o = new JSONObject(Netz.call(this, "a=listen"));
                data = o.getJSONArray("listen");
                cache.edit().putString("daten", data.toString()).apply();
            } catch (Exception e) { err = getString(e.getMessage() != null && e.getMessage().startsWith(getString(R.string.common_no_access)) ? R.string.no_connection_no_access : R.string.common_no_connection); }
            final boolean wartet; synchronized (schloss) { wartet = ausgang().length() > 0; }
            final String m = err.isEmpty() || !wartet ? err : err + ". " + getString(R.string.sent_later);
            runOnUiThread(() -> {
                busy = false; show(); status(m);
                boolean n = nochmal; nochmal = false;
                if (n && m.isEmpty()) netz(getString(R.string.saving), null);
            });
        }).start();
    }

    void laden() { netz(getString(R.string.loading), null); }

    JSONArray items(String name) {
        for (int i = 0; i < data.length(); i++) {
            JSONObject l = data.optJSONObject(i);
            if (l != null && name.equals(l.optString("name"))) return l.optJSONArray("items");
        }
        return new JSONArray();
    }

    void show() { show(liste.selected()); }   // aufgefrischt: die Auswahl bleibt, wo sie ist

    void show(int sel) {
        if (frage) return;   // erst antworten, dann auffrischen
        List<Punkt.Item> it = new ArrayList<>();
        if (offen == null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject l = data.optJSONObject(i);
                JSONArray its = l.optJSONArray("items");
                int open = 0;
                for (int j = 0; its != null && j < its.length(); j++) if (!its.optJSONObject(j).optBoolean("done")) open++;
                it.add(new Punkt.Item(l.optString("name"), open == 0 ? getString(R.string.empty) : getString(R.string.n_open, open), l.optString("name")));
            }
            if (it.isEmpty()) it.add(new Punkt.Item(getString(R.string.no_lists), getString(R.string.star_reload), null));
            liste.set(it, sel);
        } else {
            JSONArray its = items(offen);
            for (int j = 0; j < its.length(); j++) {
                JSONObject x = its.optJSONObject(j);
                boolean done = x.optBoolean("done");
                // Erledigtes bleibt sichtbar, aber mit Vermerk – wie abgehakt auf Papier
                it.add(new Punkt.Item(x.optString("t"), done ? getString(R.string.done) : null, new Object[]{j, x.optString("t"), done}));
            }
            if (it.isEmpty()) it.add(new Punkt.Item(getString(R.string.list_is_empty, offen), getString(R.string.hash_new_entry), null));
            liste.set(it, sel);
        }
    }

    void senden() {
        String t = eingabe.getText().toString().trim();
        eingabe.setText("");
        eingabe.hideKeyboard();
        eingabe.setVisibility(View.GONE);
        liste.requestFocus();
        if (!t.isEmpty() && offen != null) netz(getString(R.string.saving), new String[]{"a", "add", "liste", offen, "t", t});
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (zuviel(e)) return true;
        if (eingabe.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN) {
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) { senden(); return true; }
            if (k == KeyEvent.KEYCODE_BACK) { eingabe.setText(""); senden(); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (frage) {
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BACK: {
                    boolean ja = c != KeyEvent.KEYCODE_BACK && liste.selected() == 1;
                    frage = false;
                    show(stelle);
                    if (ja) netz(getString(R.string.cleaning_up), new String[]{"a", "aufraeumen", "liste", offen});
                    return true;
                }
                default: return super.onKeyDown(c, e);
            }
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_STAR: laden(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                Punkt.Item it = liste.current();
                if (it == null || it.tag == null) return true;
                if (offen == null) { selOverview = liste.selected(); offen = (String) it.tag; show(0); hint(getString(R.string.hash_new_entry)); }
                else { // Position plus Text und bisheriger Zustand: der Server trifft so auch nach Verschiebungen den richtigen Eintrag
                    Object[] x = (Object[]) it.tag;
                    netz(getString(R.string.saving), new String[]{"a", "toggle", "liste", offen, "i", String.valueOf(x[0]), "t", (String) x[1], "done", (Boolean) x[2] ? "1" : "0"});
                }
                return true;
            }
            case KeyEvent.KEYCODE_POUND:
                if (offen == null) return true;
                eingabe.setVisibility(View.VISIBLE);
                eingabe.requestFocus();
                return true;
            case KeyEvent.KEYCODE_0:
                if (offen == null) return true;
                stelle = liste.selected();
                for (int j = 0; j < items(offen).length(); j++) if (items(offen).optJSONObject(j).optBoolean("done")) frage = true;
                if (frage) liste.fragen(getString(R.string.remove_done_q), null, null); else status(getString(R.string.nothing_done));
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (offen == null) return super.onKeyDown(c, e);
                offen = null;
                show(selOverview);
                hint("");
                return true;
            default: return super.onKeyDown(c, e);
        }
    }
}
