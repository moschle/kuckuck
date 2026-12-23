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
    boolean confirm;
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

    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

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
        int n = store.getInt("n", 0), added = 0;
        boolean ok = false;
        SharedPreferences.Editor e = store.edit();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
            String l;
            while ((l = br.readLine()) != null) {
                if (Totp.parse(l) == null) continue;
                e.putString("u" + n++, l.trim());
                added++;
            }
            ok = true;
        } catch (Exception ignored) { }
        // Nur bei vollstaendig gelesener Datei uebernehmen und loeschen – sonst gingen Geheimnisse verloren
        if (!ok || !e.putInt("n", n).commit()) { liste.status(getString(R.string.file_unreadable)); return; }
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
        long now = System.currentTimeMillis();
        List<Punkt.Item> it = new ArrayList<>();
        int sel = liste.selected();
        for (int i = 0; i < list.size(); i++) {
            Totp t = list.get(i);
            // Gewaehlte Zeile: Code gross, darunter Dienst und Restzeit; uebrige: nur der Dienst
            if (i == sel) { String code = t.code(now); it.add(new Punkt.Item(code == null ? getString(R.string.error) : code, t.label() + " · " + t.left(now) + " s", t)); }
            else it.add(new Punkt.Item(t.label()));
        }
        if (it.isEmpty()) it.add(new Punkt.Item(getString(R.string.no_codes), getString(R.string.no_codes_sub), null));
        liste.set(it, sel);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (c != KeyEvent.KEYCODE_0 && confirm) { confirm = false; liste.status(""); } // Rueckfrage verfaellt
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); fill(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); fill(); return true;
            case KeyEvent.KEYCODE_0:
                if (list.isEmpty()) return true;
                if (confirm) { remove(liste.selected()); confirm = false; liste.status(getString(R.string.removed)); }
                else { confirm = true; liste.status(getString(R.string.again_0_to_remove)); }
                fill();
                return true;
            default: return super.onKeyDown(c, e);
        }
    }
}
