package de.schlenstedt.mp02.start;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Einstellungen der Startseite (aus dem Statusmenue):
 *  Uebersicht   Menue (n oben) · Benachrichtigungen (n an / kein Zugriff)
 *  Apps         alle Apps: oben in Menue-Reihenfolge, Linie, dann alle anderen A–Z; ausgeblendete sagen es rechts
 *  App          fuer eine App: Oben / In Anwendungen / Ausgeblendet, dazu Verschieben (nur oben)
 *  Schieben     hoch/runter verschiebt die App unter den Apps oben, Punkt oder Zurueck beendet
 *  Melden       je App an/aus; ohne Zugriff zuerst „Zugriff erlauben“
 */
public class Einstellungen extends de.schlenstedt.mp02.ui.Seite {
    static final int UEBERSICHT = 0, APPS = 1, APP = 2, SCHIEBEN = 3, MELDEN = 4;
    static final String ZUGRIFF = " zugriff", VERSCHIEBEN = " verschieben";

    int ansicht = UEBERSICHT;
    Punkt.Liste liste;
    String app;   // Paket in App und Schieben
    boolean weiter;   // Rueckkehr nach dunklem Bildschirm: Auswahl bleibt
    int uebersichtSel, appsSel, meldenSel;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        setContentView(liste);
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        weiter = liste.size() > 0; zeige(ansicht); weiter = false;   // auch nach der Rueckkehr aus Androids Zugriffs-Einstellung
        liste.requestFocus();
    }

    void zeige(int a) {
        ansicht = a;
        switch (a) {
            case UEBERSICHT: uebersicht(); break;
            case APPS: apps(app); break;
            case APP: einzeln(weiter ? liste.selected() : -1); break;
            case SCHIEBEN: apps(app); break;
            case MELDEN: melden(); break;
        }
    }

    // ---------- Uebersicht ----------

    void uebersicht() {
        List<Wahl.App> apps = Wahl.apps(this);
        int oben = Wahl.oben(this, Wahl.pakete(apps)).size();
        String an;
        if (!Meldungen.zugriff(this)) an = getString(R.string.no_access);
        else { int n = 0; for (String p : meldePakete(apps)) if (Wahl.meldet(this, p)) n++; an = getString(R.string.n_on, n); }
        List<Punkt.Item> it = new ArrayList<>();
        it.add(fakt(getString(R.string.menu), getString(R.string.n_on_top, oben), "apps"));
        it.add(fakt(getString(R.string.notifications), an, "melden"));
        liste.set(it, uebersichtSel);
    }

    /** Zeile mit einer Tatsache: gewaehlt steht sie weiss darueber, sonst rechts in der Zeile (DESIGN.md, Regel 5). */
    static Punkt.Item fakt(String text, String fakt, Object tag) {
        Punkt.Item i = new Punkt.Item(text, null, tag);
        i.ueber = fakt; i.rechts = fakt;
        return i;
    }

    // ---------- Apps im Menue ----------

    /** Liste aller Apps; waehlt die App w (Paket), sonst die gemerkte Zeile. */
    void apps(String w) {
        List<Wahl.App> apps = Wahl.apps(this);
        Set<String> da = Wahl.pakete(apps);
        Map<String, Wahl.App> nach = new HashMap<>();
        for (Wahl.App x : apps) nach.put(x.pkt, x);
        List<Punkt.Item> it = new ArrayList<>();
        List<String> oben = Wahl.oben(this, da);
        for (String p : oben) it.add(appZeile(nach.get(p), Wahl.OBEN));
        for (Wahl.App x : apps) {
            String z = Wahl.zustand(this, x.pkt, da);
            if (!Wahl.OBEN.equals(z)) it.add(appZeile(x, z));
        }
        int sel = appsSel;
        if (w != null) for (int i = 0; i < it.size(); i++) if (w.equals(it.get(i).tag)) sel = i;
        if (ansicht == SCHIEBEN && sel < it.size()) it.get(sel).ueber = getString(R.string.moving);
        liste.set(it, sel);
        if (!oben.isEmpty() && oben.size() < it.size()) liste.trenner = oben.size();
        appsSel = liste.selected();
    }

    Punkt.Item appZeile(Wahl.App a, String z) {
        Punkt.Item i = new Punkt.Item(a.name, null, a.pkt);
        i.ueber = getString(Wahl.OBEN.equals(z) ? R.string.on_top : Wahl.AUS.equals(z) ? R.string.hidden : R.string.in_applications);
        if (Wahl.AUS.equals(z)) i.rechts = getString(R.string.hidden_short);
        return i;
    }

    // ---------- Eine App ----------

    void einzeln(int sel) {
        List<Wahl.App> apps = Wahl.apps(this);
        Set<String> da = Wahl.pakete(apps);
        String name = app;
        for (Wahl.App x : apps) if (x.pkt.equals(app)) name = x.name;
        String z = Wahl.zustand(this, app, da);
        List<Punkt.Item> it = new ArrayList<>();
        it.add(wahl(R.string.on_top, Wahl.OBEN, z));
        it.add(wahl(R.string.in_applications, Wahl.ORDNER, z));
        it.add(wahl(R.string.hidden, Wahl.AUS, z));
        if (Wahl.OBEN.equals(z) && Wahl.oben(this, da).size() > 1) it.add(new Punkt.Item(getString(R.string.move), null, VERSCHIEBEN));
        if (sel < 0) for (int i = 0; i < 3; i++) if (it.get(i).tag.equals(z)) sel = i;   // beginnt auf dem, was gilt
        liste.set(it, sel);
        liste.ueberschrift = name;
    }

    Punkt.Item wahl(int text, String z, String jetzt) {
        Punkt.Item i = new Punkt.Item(getString(text), null, z);
        i.haken = z.equals(jetzt) ? 2 : 1;
        return i;
    }

    // ---------- Benachrichtigungen je App ----------

    /** Apps fuer die Benachrichtigungs-Wahl: alle Apps im Menue und alle, die gerade etwas melden; ohne die nie gezeigten,
     *  ohne Werkzeuge und ohne Punkt-Apps, deren kuckuck-Gegenstueck installiert ist (sonst stuende z. B. „Rechner“ doppelt da). */
    List<String> meldePakete(List<Wahl.App> apps) {
        Set<String> da = Wahl.pakete(apps);
        List<String> p = new ArrayList<>();
        for (Wahl.App a : apps) p.add(a.pkt);
        for (StatusBarNotification s : Meldungen.alle()) if (!p.contains(s.getPackageName())) p.add(s.getPackageName());
        List<String> r = new ArrayList<>();
        for (String q : p) if (!Wahl.nie(this, q) && !Wahl.WERKZEUG.contains(q) && !Wahl.ersetzt(q, da)) r.add(q);
        return r;
    }

    void melden() {
        List<Punkt.Item> it = new ArrayList<>();
        if (!Meldungen.zugriff(this)) it.add(new Punkt.Item(getString(R.string.allow_access), getString(R.string.allow_access_sub), ZUGRIFF));
        List<Punkt.Item> apps = new ArrayList<>();
        for (String p : meldePakete(Wahl.apps(this))) {
            Punkt.Item i = new Punkt.Item(Wahl.name(this, p), null, p);
            i.haken = Wahl.meldet(this, p) ? 2 : 1;
            apps.add(i);
        }
        final Collator co = Collator.getInstance();
        Collections.sort(apps, (a, b) -> co.compare(a.text, b.text));
        it.addAll(apps);
        liste.set(it, meldenSel);
    }

    void zugriffErlauben() {
        Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        try {
            if (getPackageManager().resolveActivity(i, 0) != null) { startActivity(i); return; }
        } catch (Exception ignored) { }
        liste.status(getString(R.string.access_on_computer)); // MP02: Punkts Einstellungen haben die Seite nicht
    }

    // ---------- Tasten ----------

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: bewege(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: bewege(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (e.getRepeatCount() == 0) punkt();
                return true;
            case KeyEvent.KEYCODE_BACK: zurueck(); return true;
        }
        return super.onKeyDown(c, e);
    }

    void bewege(int d) {
        if (ansicht == SCHIEBEN) {
            if (Wahl.verschiebe(this, app, d, Wahl.pakete(Wahl.apps(this)))) apps(app);
            return;
        }
        liste.move(d);
        merke();
    }

    void merke() {
        if (ansicht == UEBERSICHT) uebersichtSel = liste.selected();
        else if (ansicht == APPS) appsSel = liste.selected();
        else if (ansicht == MELDEN) meldenSel = liste.selected();
    }

    void punkt() {
        Punkt.Item it = liste.current();
        if (it == null) return;
        String t = String.valueOf(it.tag);
        switch (ansicht) {
            case UEBERSICHT:
                if (t.equals("apps")) { app = null; zeige(APPS); } else zeige(MELDEN);
                break;
            case APPS:
                app = t; zeige(APP);
                break;
            case APP:
                if (t.equals(VERSCHIEBEN)) { zeige(SCHIEBEN); if (Wahl.ersterSchub(this)) liste.status(getString(R.string.move_how)); break; }
                Wahl.setze(this, app, t, Wahl.pakete(Wahl.apps(this)));
                einzeln(liste.selected());
                break;
            case SCHIEBEN:
                ansicht = APPS; apps(app); app = null;
                break;
            case MELDEN:
                if (t.equals(ZUGRIFF)) { zugriffErlauben(); break; }
                Wahl.meldet(this, t, !Wahl.meldet(this, t));
                melden();
                break;
        }
    }

    void zurueck() {
        switch (ansicht) {
            case UEBERSICHT: finish(); break;
            case APPS: case MELDEN: zeige(UEBERSICHT); break;
            case APP: case SCHIEBEN: ansicht = APPS; apps(app); app = null; break;
        }
    }
}
