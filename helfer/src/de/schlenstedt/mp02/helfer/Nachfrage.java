package de.schlenstedt.mp02.helfer;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.List;

/**
 * Androids Nachfrage beim Aktualisieren („Abbrechen“ und „Installieren“ nebeneinander) ist mit den Tasten des MP02 nicht zu
 * bestaetigen: hoch und runter erreichen nur „Abbrechen“, nach rechts gibt es keine Taste. Darum stellt der Helfer die
 * Auswahl auf „Installieren“. Er drueckt nicht: das macht der Mensch mit der Punkt-Taste, Zurueck lehnt ab.
 * Nur auf Ruf der App „Aktualisieren“ (gleiche Signatur), fuer genau eine Nachfrage und nur, wenn darin die angekuendigte App steht.
 */
final class Nachfrage extends BroadcastReceiver {
    static final String KOMMT = "de.schlenstedt.mp02.helfer.NACHFRAGE", RECHT = Flug.RECHT;
    private static final String FRAGE = "com.android.packageinstaller", JA = FRAGE + ":id/ok_button";
    private static final long SCHRITT = 150, FRIST = 10000;

    private final AccessibilityService dienst;
    private final Handler h = new Handler();
    private final Runnable schritt = this::schritt;
    private boolean laeuft;
    private long bis;
    private String name;    // App, um die es gehen muss

    Nachfrage(AccessibilityService d) {
        dienst = d;
        d.registerReceiver(this, new IntentFilter(KOMMT), RECHT, null);
    }

    void ende() {
        try { dienst.unregisterReceiver(this); } catch (Exception ignored) { }
        fertig();
    }

    /** Antwort RESULT_OK heisst: der Helfer ist da und wartet auf die Nachfrage. */
    @Override public void onReceive(Context c, Intent i) {
        AccessibilityServiceInfo info = dienst.getServiceInfo();
        if (!Punkt.MP02 || info == null || (info.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT) == 0) return;
        String n = i.getStringExtra("name");
        if (n == null || n.trim().isEmpty()) return;
        name = n.trim();
        bis = SystemClock.uptimeMillis() + FRIST;
        if (!laeuft) {
            laeuft = true;
            info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            dienst.setServiceInfo(info);
            h.postDelayed(schritt, SCHRITT);
        }
        if (isOrderedBroadcast()) setResultCode(android.app.Activity.RESULT_OK);
    }

    private void schritt() {
        if (!laeuft) return;
        boolean gestellt = false;
        try { gestellt = stellen(); } catch (Exception ignored) { }   // Fenster baut sich gerade auf: beim naechsten Mal
        if (gestellt || SystemClock.uptimeMillis() > bis) fertig(); else h.postDelayed(schritt, SCHRITT);
    }

    private boolean stellen() {
        AccessibilityNodeInfo w = dienst.getRootInActiveWindow();
        if (w == null || !FRAGE.contentEquals(w.getPackageName())) return false;
        if (!nennt(w)) return false;
        List<AccessibilityNodeInfo> ja = w.findAccessibilityNodeInfosByViewId(JA);
        if (ja == null || ja.isEmpty() || !ja.get(0).isEnabled()) return false;
        return ja.get(0).isFocused() || ja.get(0).performAction(AccessibilityNodeInfo.ACTION_FOCUS);
    }

    private boolean nennt(AccessibilityNodeInfo w) {
        for (AccessibilityNodeInfo k : w.findAccessibilityNodeInfosByText(name))
            if (k.getText() != null && name.equals(k.getText().toString().trim())) return true;
        return false;
    }

    private void fertig() {
        h.removeCallbacks(schritt);
        if (!laeuft) return;
        laeuft = false;
        AccessibilityServiceInfo info = dienst.getServiceInfo();
        if (info == null) return;
        info.flags &= ~AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        dienst.setServiceInfo(info);
    }
}
