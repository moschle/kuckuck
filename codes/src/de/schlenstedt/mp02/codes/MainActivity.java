package de.schlenstedt.mp02.codes;

import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * Codes: Zwei-Faktor-Codes im Stil des Punkt-Menues. Die gewaehlte Zeile zeigt den Code gross,
 * darunter Dienst und verbleibende Sekunden. Kein Internet, keine Sicherung nach aussen.
 * Einrichten: otpauth://-Adressen zeilenweise in Download/codes.txt legen; die App uebernimmt sie und loescht die Datei.
 * 0 zweimal = Eintrag entfernen.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    SharedPreferences store;
    final List<Totp> list = new ArrayList<>();
    Punkt.Liste liste;
    Totp frage; // Rueckfrage „entfernen?“ zu diesem Eintrag, null = Liste
    int stelle;
    final Handler h = new Handler();
    final Runnable tick = new Runnable() {
        @Override public void run() {
            fill();
            long now = System.currentTimeMillis();
            h.postDelayed(this, 1000 - now % 1000); // genau zum Sekundenwechsel, nur bei offenem Bildschirm
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_SECURE);
        Punkt.fenster(this);
        store = getSharedPreferences("codes", MODE_PRIVATE);
        liste = new Punkt.Liste(this);
        setContentView(liste);
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        importFile();
        load();
        h.post(tick);
    }

    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); if (frage != null) { frage = null; zurListe(); } }

    void load() {
        list.clear();
        int n = store.getInt("n", 0);
        for (int i = 0; i < n; i++) {
            Totp t = Totp.parse(store.getString("u" + i, ""));
            if (t != null) list.add(t);
        }
    }

    void importFile() {
        File f = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "codes.txt");
        if (!f.exists()) return;
        int n = store.getInt("n", 0), added = 0, fremd = 0;
        java.util.Set<String> da = new java.util.HashSet<>();
        for (int i = 0; i < n; i++) da.add(store.getString("u" + i, ""));
        boolean ok = false;
        SharedPreferences.Editor e = store.edit();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
            String l;
            while ((l = br.readLine()) != null) {
                l = l.replace("\uFEFF", "").trim();
                if (l.isEmpty() || da.contains(l)) continue;
                if (Totp.parse(l) == null) { fremd++; continue; }
                da.add(l);
                e.putString("u" + n++, l);
                added++;
            }
            ok = true;
        } catch (Exception ignored) { }
        // Nur bei vollstaendig gelesener Datei uebernehmen und loeschen – sonst gingen Geheimnisse verloren
        if (!ok || !e.putInt("n", n).commit()) { liste.status(getString(R.string.file_unreadable)); return; }
        // Nicht jede Zeile verstanden: die Datei bleibt, sonst waeren diese Geheimnisse verloren
        if (fremd > 0) { liste.status(getResources().getQuantityString(R.plurals.lines_unknown, fremd, fremd)); return; }
        // Die Datei enthaelt die Geheimnisse im Klartext: sofort loeschen
        if (!f.delete()) liste.status(getString(R.string.delete_by_hand));
        else if (added > 0) liste.status(getString(R.string.imported, added));
    }

    void remove(int i) {
        List<String> keep = new ArrayList<>();
        int n = store.getInt("n", 0);
        for (int j = 0; j < n; j++) if (j != i) keep.add(store.getString("u" + j, ""));
        SharedPreferences.Editor e = store.edit().clear();
        for (int j = 0; j < keep.size(); j++) e.putString("u" + j, keep.get(j));
        e.putInt("n", keep.size()).commit();
        load();
    }

    void fill() {
        if (frage != null) return;
        long now = System.currentTimeMillis();
        List<Punkt.Item> it = new ArrayList<>();
        int sel = liste.selected();
        for (int i = 0; i < list.size(); i++) {
            Totp t = list.get(i);
            // Gewaehlte Zeile: Code gross, darunter Dienst und Restzeit; uebrige: nur der Dienst
            if (i == sel) { String code = t.code(now); it.add(new Punkt.Item(code == null ? getString(R.string.error) : code, name(t) + " · " + t.left(now) + " s", t)); }
            else it.add(new Punkt.Item(name(t)));
        }
        if (it.isEmpty()) it.add(new Punkt.Item(getString(R.string.no_codes), getString(R.string.no_codes_sub), null));
        liste.auffrischen(it);   // Codes wechseln an Ort und Stelle
    }

    /** Der Dienst; hat man dort mehrere Konten, steht das Konto dabei. */
    String name(Totp t) {
        for (Totp x : list) if (x != t && x.label().equals(t.label()) && !t.name.isEmpty() && !t.name.equals(t.label())) return t.label() + " " + t.name;
        return t.label();
    }

    /** Nach der Rueckfrage: die Liste wieder an derselben Stelle. */
    void zurListe() {
        List<Punkt.Item> it = new ArrayList<>();
        for (Totp t : list) it.add(new Punkt.Item(name(t)));
        liste.set(it, stelle);
        fill();
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (frage != null) {
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BACK: {
                    boolean ja = c != KeyEvent.KEYCODE_BACK && liste.selected() == 1;
                    if (ja) { remove(list.indexOf(frage)); liste.status(getString(R.string.removed)); }
                    frage = null;
                    zurListe();
                    return true;
                }
                default: return super.onKeyDown(c, e);
            }
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); fill(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); fill(); return true;
            case KeyEvent.KEYCODE_0:
                if (list.isEmpty()) return true;
                stelle = liste.selected();
                frage = list.get(stelle);
                liste.fragen(getString(R.string.remove_q, name(frage)), null, null);
                return true;
            default: return super.onKeyDown(c, e);
        }
    }
}
