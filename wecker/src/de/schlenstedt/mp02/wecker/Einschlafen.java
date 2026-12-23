package de.schlenstedt.mp02.wecker;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Zur Schlafenszeit: „Einschlafen mit …“ – Klangraum (Fokus) oder Hoerbuch (Hoeren), jeweils mit Schlaf-Timer.
 * Erscheint nur, wenn in der Schlafenszeit eingeschaltet. Punkt startet, Zurueck/0 = nichts. Nach 2 Minuten geht es von selbst weg.
 */
public class Einschlafen extends de.schlenstedt.mp02.ui.Seite {
    Punkt.Liste liste;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        setContentView(liste);
        int wahl = Plan.sp(this).getInt(Schlaf.EINSCHLAFEN, 1);
        List<Punkt.Item> it = new ArrayList<>();
        String[] namen = getResources().getStringArray(R.array.fall_asleep_names);   // nichts, Klangraum, Hoerbuch
        it.add(new Punkt.Item(namen[1], null, "klang"));
        it.add(new Punkt.Item(namen[2], null, "buch"));
        it.add(new Punkt.Item(namen[0], null, "nichts"));
        liste.set(it, wahl == 2 ? 1 : 0);
        liste.ueberschrift = getString(R.string.fall_asleep_with);
        liste.requestFocus();
        liste.postDelayed(this::finish, 120000);
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); liste.invalidate(); }

    void starte(String was) {
        int min = Plan.sp(this).getInt(Schlaf.EINSCHLAFEN_MIN, 30);
        Intent i = null;
        if ("klang".equals(was)) i = new Intent().setComponent(new ComponentName("de.schlenstedt.mp02.fokus", "de.schlenstedt.mp02.fokus.MainActivity"))
            .putExtra("klangraum", true).putExtra("minuten", min);
        else if ("buch".equals(was)) i = new Intent().setComponent(new ComponentName("de.schlenstedt.mp02.hoeren", "de.schlenstedt.mp02.hoeren.MainActivity"))
            .putExtra("schlaf", min);
        if (i != null) {
            try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception e) { liste.status(getString("klang".equals(was) ? R.string.focus_not_installed : R.string.listen_not_installed)); return; }
        }
        finish();
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (liste.current() != null) starte((String) liste.current().tag);
                return true;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_0: finish(); return true;
            default: return super.onKeyDown(c, e);
        }
    }
}
