package de.schlenstedt.mp02.start;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import de.schlenstedt.mp02.ui.Punkt;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Was der Startbildschirm zeigt (Einstellungen der Startseite, Datei „wahl“):
 *  Menue           je App oben / im Ordner „Anwendungen“ / ausgeblendet, dazu die Reihenfolge der Apps oben.
 *                  Gespeichert wird nur, was man selbst geaendert hat; fuer alle anderen Apps gilt die Vorgabe
 *                  (standard: die alte feste Liste VORN, Punkt-Apps mit kuckuck-Gegenstueck und Werkzeuge ausgeblendet),
 *                  auch fuer spaeter installierte.
 *  Meldungen       je App: zeigt der Startbildschirm ihre Benachrichtigungen? Vorgabe: selbst installierte Apps ja,
 *                  vorinstallierte (System-)Apps nein.
 */
final class Wahl {
    static final String OBEN = "oben", ORDNER = "ordner", AUS = "aus";
    static final String RECHNER = "de.schlenstedt.mp02.rechner";

    /** Je Gruppe: eigene App vor Punkts App. Ist eine fruehere installiert, sind die spaeteren als Vorgabe ausgeblendet. */
    static final String[][] GRUPPEN = {
        {Start.TELEFON, "com.android.dialer"},
        {Start.NACHRICHTEN, "com.android.mms", "com.android.messaging"},
        {Start.KONTAKTE, "com.android.contacts"},
        {Start.WECKER, "com.android.deskclock"},
        {Start.NOTIZEN, "com.android.simnote"},
        {RECHNER, "com.android.calculator2"},
        {"de.schlenstedt.mp02.kalender", "ch.punkt.mp02.calendar", "com.android.calendar"},
        {"de.schlenstedt.mp02.hoeren", "com.android.music"},
        {Start.HELFER, Start.SETTINGS},
    };

    /** Vorgabe fuer „oben“, in dieser Reihenfolge (wie Punkts eigenes Menue). */
    static final List<String> VORN = Arrays.asList(
        Start.TELEFON, "com.android.dialer", Start.NACHRICHTEN, "com.android.mms", "com.android.messaging",
        Start.KONTAKTE, "com.android.contacts",
        "de.schlenstedt.mp02.kalender", "ch.punkt.mp02.calendar", "com.android.calendar",
        Start.WECKER, "com.android.deskclock", Start.NOTIZEN, "com.android.simnote",
        RECHNER, "com.android.calculator2", Start.HELFER, Start.SETTINGS);

    /** MP02: Telefon, Nachrichten und Kontakte liegen auf Anruftaste, F1 und F3 (wie bei Punkt), im Menue als Vorgabe aus. */
    static final Set<String> TASTEN = new HashSet<>(Arrays.asList(
        Start.TELEFON, "com.android.dialer", Start.NACHRICHTEN, "com.android.mms", "com.android.messaging",
        Start.KONTAKTE, "com.android.contacts"));

    /** Werkzeuge ohne Nutzen im Menue eines Tastentelefons: als Vorgabe ausgeblendet, ohne Benachrichtigungen. */
    static final Set<String> WERKZEUG = new HashSet<>(Arrays.asList(
        "io.github.sspanak.tt9",            // Einstellungen der Tastatur Traditional T9
        "org.chromium.webview_shell",       // WebView Browser Tester
        "com.android.widgetpreview", "com.android.development", "com.android.customlocale2",
        "com.android.quicksearchbox", "com.android.stk"));

    /** Nie in den Benachrichtigungen: das System selbst und Telefon/SMS (verpasste Anrufe und SMS zaehlt der Startbildschirm selbst). */
    static final Set<String> NIE = new HashSet<>(Arrays.asList(
        "android", "com.android.systemui", Start.TELEFON, Start.NACHRICHTEN, "com.android.dialer", "com.android.mms",
        "com.android.messaging", "com.android.server.telecom"));

    private Wahl() { }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("wahl", Context.MODE_PRIVATE); }

    // ---------- Apps ----------

    static final class App {
        final String pkt, name;
        final Intent start;
        App(String pkt, String name, Intent start) { this.pkt = pkt; this.name = name; this.start = start; }
    }

    /** Alle Apps mit einem Eintrag fuer den Startbildschirm (ausser diesem), je Paket einmal, nach Namen geordnet. */
    static List<App> apps(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, App> m = new LinkedHashMap<>();
        List<ResolveInfo> l;
        try { l = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0); }
        catch (Exception e) { l = Collections.emptyList(); }
        for (ResolveInfo r : l) {
            String p = r.activityInfo.packageName;
            if (p.equals(c.getPackageName()) || !r.activityInfo.applicationInfo.enabled) continue;
            // Mehrere Eintraege je Paket (Helfer: Einstellungen und Ersteinrichtung): der mit dem Namen der App gewinnt
            if (m.containsKey(p) && !String.valueOf(r.loadLabel(pm)).equals(String.valueOf(r.activityInfo.applicationInfo.loadLabel(pm)))) continue;
            Intent s = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(p, r.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            CharSequence n = r.loadLabel(pm);
            m.put(p, new App(p, n == null ? p : n.toString(), s));
        }
        List<App> a = new ArrayList<>(m.values());
        final Collator co = Collator.getInstance();
        Collections.sort(a, (x, y) -> co.compare(x.name, y.name));
        return a;
    }

    static Set<String> pakete(List<App> apps) {
        Set<String> s = new HashSet<>();
        for (App a : apps) s.add(a.pkt);
        return s;
    }

    static String standard(String p, Set<String> da) {
        if (WERKZEUG.contains(p) || ersetzt(p, da)) return AUS;
        if (Punkt.MP02 && TASTEN.contains(p)) return AUS;
        return VORN.contains(p) ? OBEN : ORDNER;
    }

    /** Eine Punkt- bzw. Android-App, deren kuckuck-Gegenstueck installiert ist (frueher in ihrer Gruppe). */
    static boolean ersetzt(String p, Set<String> da) {
        for (String[] g : GRUPPEN) {
            int i = Arrays.asList(g).indexOf(p);
            for (int j = 0; j < i; j++) if (da.contains(g[j])) return true;
        }
        return false;
    }

    /** Selbst gewaehlt, sonst die Vorgabe. */
    static String zustand(Context c, String p, Set<String> da) {
        String z = sp(c).getString("m:" + p, null);
        return z != null ? z : standard(p, da);
    }

    /** Pakete oben im Menue, in ihrer Reihenfolge (nur installierte): erst die selbst geordneten, dann die Vorgabe. */
    static List<String> oben(Context c, Set<String> da) {
        List<String> r = new ArrayList<>();
        for (String p : reihe(c)) if (da.contains(p) && OBEN.equals(zustand(c, p, da)) && !r.contains(p)) r.add(p);
        for (String p : VORN) if (da.contains(p) && OBEN.equals(zustand(c, p, da)) && !r.contains(p)) r.add(p);
        return r;
    }

    static List<String> reihe(Context c) {
        List<String> r = new ArrayList<>();
        for (String p : sp(c).getString("reihe", "").split("\n")) if (!p.isEmpty()) r.add(p);
        return r;
    }

    static void setze(Context c, String p, String z, Set<String> da) {
        List<String> r = oben(c, da);   // die jetzige Reihenfolge festhalten
        if (OBEN.equals(z)) { if (!r.contains(p)) r.add(p); } else r.remove(p);
        sp(c).edit().putString("m:" + p, z).putString("reihe", String.join("\n", r)).apply();
    }

    /** Eine App oben um d Plaetze verschieben; false am Rand. */
    static boolean verschiebe(Context c, String p, int d, Set<String> da) {
        List<String> r = oben(c, da);
        int i = r.indexOf(p), j = i + d;
        if (i < 0 || j < 0 || j >= r.size()) return false;
        Collections.swap(r, i, j);
        sp(c).edit().putString("reihe", String.join("\n", r)).apply();
        return true;
    }

    /** Einmal nach dem Update: Apps, die frueher mit # ins Menue geholt wurden (Datei „menue“), stehen weiter oben. */
    static void uebernehmen(Context c) {
        SharedPreferences alt = c.getSharedPreferences("menue", Context.MODE_PRIVATE);
        Set<String> zeigen = alt.getStringSet("zeigen", null);
        if (zeigen == null) return;
        List<App> apps = apps(c);
        Set<String> da = pakete(apps);
        for (App a : apps) if (zeigen.contains(a.pkt)) setze(c, a.pkt, OBEN, da);
        alt.edit().remove("zeigen").apply();
    }

    /** Den Hinweis zum Verschieben nur beim ersten Mal zeigen. */
    static boolean ersterSchub(Context c) {
        if (sp(c).getBoolean("schubGezeigt", false)) return false;
        sp(c).edit().putBoolean("schubGezeigt", true).apply();
        return true;
    }

    // ---------- Benachrichtigungen ----------

    static boolean nie(Context c, String p) { return p.equals(c.getPackageName()) || NIE.contains(p); }

    static boolean meldet(Context c, String p) {
        if (nie(c, p)) return false;
        SharedPreferences s = sp(c);
        return s.contains("n:" + p) ? s.getBoolean("n:" + p, false) : !system(c, p) && !WERKZEUG.contains(p);
    }

    static void meldet(Context c, String p, boolean an) { sp(c).edit().putBoolean("n:" + p, an).apply(); }

    private static final Map<String, Boolean> SYSTEM = new HashMap<>();
    private static final Map<String, String> NAMEN = new HashMap<>();

    /** Vorinstalliert (auch aktualisiert)? Unbekannte Pakete gelten als System: lieber still als laut. */
    static boolean system(Context c, String p) {
        synchronized (SYSTEM) {
            Boolean b = SYSTEM.get(p);
            if (b != null) return b;
            try {
                ApplicationInfo ai = c.getPackageManager().getApplicationInfo(p, 0);
                b = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            } catch (Exception e) { return true; }
            SYSTEM.put(p, b);
            return b;
        }
    }

    /** Name einer App fuer Benachrichtigungen; ohne Namen das Paket. */
    static String name(Context c, String p) {
        synchronized (NAMEN) {
            String n = NAMEN.get(p);
            if (n != null) return n;
            try {
                PackageManager pm = c.getPackageManager();
                n = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0)));
            } catch (Exception e) { return p; }
            NAMEN.put(p, n);
            return n;
        }
    }
}
