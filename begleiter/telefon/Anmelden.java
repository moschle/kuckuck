import android.accessibilityservice.AccessibilityServiceInfo; import android.app.UiAutomation; import android.os.*; import android.util.Base64; import android.view.accessibility.AccessibilityNodeInfo; import java.io.*; import java.util.List; import org.json.*;
/** Fuellt die offene Anmeldung von AnkiDroid, laeuft als Shell (app_process). Der Text wird direkt ins Feld gesetzt, nicht getippt: Getipptes
 *  laeuft durch die Tastatur, und T9 macht daraus andere Zeichen (am MP02 z. B. aus dem @). Eingabe: eine Base64-Zeile {"u":E-Mail,"p":Passwort}.
 *  Gibt nur ein Wort aus, nie die Werte. Gedrueckt wird „Anmelden“ erst, wenn die E-Mail richtig zurueckgelesen ist. */
public class Anmelden {
    static final String P = "com.ichi2.anki";
    static UiAutomation ui;
    static AccessibilityNodeInfo feld(String id) throws Exception {
        for (int i = 0; i < 20; i++) {
            AccessibilityNodeInfo w = ui.getRootInActiveWindow();
            if (w != null && P.contentEquals(w.getPackageName())) { List<AccessibilityNodeInfo> l = w.findAccessibilityNodeInfosByViewId(P + ":id/" + id); if (l.size() == 1) return l.get(0); }
            Thread.sleep(150);
        }
        return null;
    }
    static boolean setzen(AccessibilityNodeInfo n, String s) {
        Bundle b = new Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, s);
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }
    static String tun(String u, String p) throws Exception {
        AccessibilityNodeInfo m = feld("username"), k = feld("password"), a = feld("login_button");
        if (m == null || k == null || a == null || !m.isEditable() || !k.isEditable() || !k.isPassword()) return "nicht-offen";
        if (!setzen(m, u) || !setzen(k, p)) return "nicht-gesetzt";
        Thread.sleep(400);
        m = feld("username"); k = feld("password"); a = feld("login_button");
        if (m == null || k == null || a == null || !u.contentEquals(m.getText() == null ? "" : m.getText())) return "falsch";
        if (k.getText() != null && k.getText().length() != p.length()) return "falsch"; // vom Passwort zeigt Android nur Punkte, also nur die Laenge
        return a.isEnabled() && a.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? "ok" : "druecken";
    }
    interface Tat { String tun(JSONObject o) throws Exception; }
    /** Verbindet die Bedienungshilfe, liest die Eingabezeile, gibt das Ergebniswort aus. */
    static void mit(int merkmale, Tat t) {
        String r;
        try {
            JSONObject o = new JSONObject(new String(Base64.decode(new BufferedReader(new InputStreamReader(System.in)).readLine(), 0), "UTF-8"));
            HandlerThread h = new HandlerThread("ui"); h.start();
            Class<?> v = Class.forName("android.app.IUiAutomationConnection");
            ui = (UiAutomation) UiAutomation.class.getConstructor(Looper.class, v).newInstance(h.getLooper(), Class.forName("android.app.UiAutomationConnection").getConstructor().newInstance());
            UiAutomation.class.getMethod("connect", int.class).invoke(ui, 1); // 1: die Bedienungshilfe von kuckuck (Tasten) laeuft weiter
            try {
                AccessibilityServiceInfo i = ui.getServiceInfo(); i.flags |= merkmale; ui.setServiceInfo(i);
                r = t.tun(o);
            } finally { UiAutomation.class.getMethod("disconnect").invoke(ui); }
        } catch (Throwable e) { r = "fehler " + e.getClass().getSimpleName(); }
        System.out.println(r); System.exit(r.equals("ok") ? 0 : 1);
    }
    public static void main(String[] args) { mit(AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS, new Tat() { public String tun(JSONObject o) throws Exception { return Anmelden.tun(o.getString("u"), o.getString("p")); } }); }
}
