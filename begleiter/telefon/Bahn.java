import android.accessibilityservice.AccessibilityServiceInfo; import android.graphics.Rect; import android.view.accessibility.AccessibilityNodeInfo; import java.util.*;
/** Fuellt die Anmeldeseite der Bahn, die gerade in Fennec offen ist (Verbindung und Eingabe wie in Anmelden.java). Eingabe {"u":E-Mail,"p":Passwort};
 *  ohne "u" wird nur nachgesehen, mit "nur":true gefuellt und nicht gedrueckt. E-Mail und Passwort duerfen auf einer Seite stehen oder nacheinander kommen.
 *  Geschrieben wird nur, solange die Adresszeile accounts.bahn.de zeigt, vor jedem Feld neu geprueft. Gibt nur ein Wort aus, nie die Werte. */
public class Bahn {
    static final String P = "org.mozilla.fennec_fdroid", HOST = "accounts.bahn.de";
    static final List<String> WEITER = Arrays.asList("einloggen/registrieren", "weiter", "anmelden", "einloggen", "continue", "next", "log in", "login", "sign in");

    /** Was gerade zu sehen ist: Felder und Knopf der Seite, dazu alles ausserhalb, was wie eine Adresse aussieht. */
    static class Blick {
        boolean fennec; List<String> adressen = new ArrayList<>(); List<AccessibilityNodeInfo> text = new ArrayList<>(), geheim = new ArrayList<>(), knopf = new ArrayList<>(), rollbar = new ArrayList<>();
        Blick() {
            AccessibilityNodeInfo w = Anmelden.ui.getRootInActiveWindow();
            fennec = w != null && P.contentEquals(w.getPackageName()); if (fennec) gehen(w, false, 0);
        }
        void gehen(AccessibilityNodeInfo n, boolean seite, int tiefe) {
            if (n == null || tiefe > 60) return;
            CharSequence k = n.getClassName(); seite |= k != null && "android.webkit.WebView".contentEquals(k);
            String t = (n.getText() == null ? "" : n.getText()) + " " + (n.getContentDescription() == null ? "" : n.getContentDescription());
            Rect r = new Rect(); n.getBoundsInScreen(r);
            if (!seite) for (String s : t.split("\\s+")) { s = s.replaceAll("^[a-z]+://|[.,:;]+$", "").replaceAll("[/?#].*$", ""); if (s.contains(".")) adressen.add(s.toLowerCase(Locale.ROOT)); }
            if (seite && n.isScrollable()) rollbar.add(n);
            if (seite && r.width() != 0) {
                if (n.isPassword()) geheim.add(n);
                else if (n.isEditable()) text.add(n);
                else if (k != null && k.toString().endsWith("Button") && !k.toString().endsWith("RadioButton") && WEITER.contains(t.trim().toLowerCase(Locale.ROOT))) knopf.add(n);
            }
            for (int i = 0; i < n.getChildCount(); i++) gehen(n.getChild(i), seite, tiefe + 1);
        }
        /** Den Seitentitel bestimmt die Seite selbst. Darum muss jede sichtbare Adresse zur Bahn gehoeren, eine richtige allein genuegt nicht. */
        boolean bahn() { for (String a : adressen) if (!a.equals("bahn.de") && !a.endsWith(".bahn.de")) return false; return fennec && adressen.contains(HOST); }
    }
    /** Wartet auf eine ausfuellbare Seite, mit passwort auf die mit dem Passwortfeld. */
    static Blick warten(int ms, boolean passwort) throws Exception {
        long ende = System.currentTimeMillis() + ms; Blick b;
        for (int i = 1; ; i++) {
            b = new Blick(); if (passwort ? b.bahn() && b.geheim.size() == 1 : lage(b) == null) return b;
            if (System.currentTimeMillis() >= ende) return b;
            if (i % 4 == 0 && b.bahn()) rollen(b, i / 4 % 6 < 3 != passwort); // was ausserhalb des Bildschirms liegt, fehlt im Baum
            Thread.sleep(300);
        }
    }
    static void rollen(Blick b, boolean hoch) { for (AccessibilityNodeInfo n : b.rollbar) if (n.performAction(hoch ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return; }
    static String lage(Blick b) { return !b.fennec ? "nicht-offen" : !b.bahn() ? "fremd" : b.text.size() + b.geheim.size() == 0 ? "nicht-offen" : b.text.size() > 1 || b.geheim.size() > 1 ? "unklar" : null; }
    static String stand(AccessibilityNodeInfo n) { n.refresh(); return n.getText() == null ? "" : n.getText().toString(); }
    /** Den einen Knopf suchen, notfalls nach unten rollen, und druecken. */
    static boolean druecken() throws Exception {
        for (int i = 0; i < 6; i++) {
            Blick b = new Blick(); if (!b.bahn() || b.knopf.size() > 1) return false;
            if (b.knopf.size() == 1) return b.knopf.get(0).isEnabled() && b.knopf.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);
            rollen(b, false); Thread.sleep(600);
        }
        return false;
    }

    static String tun(String u, String p, boolean nur) throws Exception {
        Blick b = warten(1200, false); if (b.fennec && lage(b) != null) b = warten(8000, false); String l = lage(b); if (l != null) return l;
        if (u.isEmpty()) return "ok";
        if (b.text.size() == 1) {
            if (!Anmelden.setzen(b.text.get(0), u)) return "nicht-gesetzt";
            Thread.sleep(500); b = new Blick(); if ((l = lage(b)) != null) return l;
            if (b.text.size() != 1 || !stand(b.text.get(0)).equals(u)) return "falsch";
            if (b.geheim.isEmpty()) {
                if (nur) return "ok";
                if (!druecken()) return "weiter";
                b = warten(15000, true); if (!b.fennec || !b.bahn()) return "fremd"; if (b.geheim.size() != 1) return "kein-passwort";
                if ((l = lage(b)) != null) return l; // mehrere Textfelder: eher das Anlegen eines Kontos als die Anmeldung
            }
        }
        if (b.geheim.size() != 1 || !b.bahn()) return "fremd";
        if (!Anmelden.setzen(b.geheim.get(0), p)) return "nicht-gesetzt";
        Thread.sleep(500); b = new Blick(); if ((l = lage(b)) != null) return l;
        if (b.geheim.size() != 1) return "falsch";
        String s = stand(b.geheim.get(0)); if (!s.isEmpty() && s.length() != p.length()) return "falsch"; // zu sehen sind nur Punkte, also nur die Laenge
        return nur || druecken() ? "ok" : "druecken";
    }
    public static void main(String[] args) { Anmelden.mit(AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS, new Anmelden.Tat() { public String tun(org.json.JSONObject o) throws Exception { return Bahn.tun(o.optString("u"), o.optString("p"), o.optBoolean("nur")); } }); }
}
