package de.schlenstedt.mp02.helfer;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.List;

/**
 * Flugzeugmodus fuer den Startbildschirm. Schalten darf ihn nur das System: Die Einstellung liesse sich zwar schreiben,
 * aber die Nachricht an Funk, WLAN und Bluetooth darf keine App verschicken. Darum bedient der Helfer Punkts eigene
 * Seite (Einstellungen, Verbindungen, Flugzeugmodus) und deckt sie solange ab. Punkt merkt sich dabei auch die mobilen Daten.
 * Geht etwas schief, bleibt die Seite offen, und man schaltet dort selbst.
 */
final class Flug extends BroadcastReceiver {
    static final String SCHALTEN = "de.schlenstedt.mp02.helfer.FLUG", RECHT = "de.schlenstedt.mp02.SCHLAF";
    private static final String PUNKT = "com.android.settings", STAND = PUNKT + ":id/airplanemode_status";
    private static final long SCHRITT = 200, FRIST = 8000;

    private final AccessibilityService dienst;
    private final Handler h = new Handler();
    private final Runnable schritt = this::schritt;
    private Bild bild;
    private boolean laeuft, soll, gedrueckt;
    private long bis;
    private int blaettern;

    Flug(AccessibilityService d) {
        dienst = d;
        d.registerReceiver(this, new IntentFilter(SCHALTEN), RECHT, null);
    }

    void ende() {
        try { dienst.unregisterReceiver(this); } catch (Exception ignored) { }
        fertig();
    }

    static boolean an(Context c) { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1; }

    /** Antwort RESULT_OK heisst: der Helfer kuemmert sich. Sonst oeffnet der Startbildschirm die Einstellungen. */
    @Override public void onReceive(Context c, Intent i) {
        AccessibilityServiceInfo info = dienst.getServiceInfo();
        if (!Punkt.MP02 || info == null || (info.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT) == 0) return;
        if (!laeuft) {
            soll = i.getBooleanExtra("an", !an(c));
            if (soll != an(c)) {
                laeuft = true; gedrueckt = false; blaettern = 0;
                bis = SystemClock.uptimeMillis() + FRIST;
                info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
                dienst.setServiceInfo(info);
                abdecken(i.getParcelableExtra("bild"));
                h.postDelayed(this::hin, 80);   // erst wenn das Bild steht, sonst blitzt es schwarz
            }
        }
        if (isOrderedBroadcast()) setResultCode(android.app.Activity.RESULT_OK);
    }

    private void hin() {
        try {
            dienst.startActivity(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).setPackage(PUNKT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Exception e) { fertig(); return; }
        h.postDelayed(schritt, SCHRITT);
    }

    private void schritt() {
        if (!laeuft) return;
        if (((android.media.AudioManager) dienst.getSystemService(Context.AUDIO_SERVICE)).getMode() != android.media.AudioManager.MODE_NORMAL) { fertig(); return; }   // Anruf: nie verdecken
        if (an(dienst) == soll) { heim(); h.postDelayed(this::fertig, 400); return; }   // erst zurueck, dann aufdecken
        if (SystemClock.uptimeMillis() > bis) { fertig(); return; }   // Punkts Seite bleibt offen
        try { seite(); } catch (Exception ignored) { }                // Seite baut sich gerade um: beim naechsten Mal
        h.postDelayed(schritt, SCHRITT);
    }

    private void seite() throws Exception {
        AccessibilityNodeInfo w = dienst.getRootInActiveWindow();
        if (w == null || !PUNKT.contentEquals(w.getPackageName()) || gedrueckt) return;
        List<AccessibilityNodeInfo> stand = w.findAccessibilityNodeInfosByViewId(STAND);
        if (stand != null && !stand.isEmpty()) {
            // erst druecken, wenn die Seite den jetzigen Stand zeigt: ein Druck kehrt ihn um
            if (text(soll ? "airplanemode_off" : "airplanemode_on").contentEquals(wort(stand.get(0)))) gedrueckt = druecke(stand.get(0));
            return;
        }
        String titel = text("airplanemode_title");
        for (AccessibilityNodeInfo n : w.findAccessibilityNodeInfosByText(titel))
            if (titel.contentEquals(wort(n)) && druecke(n)) return;
        if (blaettern < 8) { blaettern++; blaettere(w); }             // die Zeile steht weiter unten
    }

    private static CharSequence wort(AccessibilityNodeInfo n) { return n.getText() == null ? "" : n.getText(); }

    /** Punkts eigener Text in der eingestellten Sprache. */
    private String text(String name) throws Exception {
        android.content.res.Resources r = dienst.getPackageManager().getResourcesForApplication(PUNKT);
        return r.getString(r.getIdentifier(name, "string", PUNKT));
    }

    private static boolean druecke(AccessibilityNodeInfo n) {
        for (; n != null; n = n.getParent()) if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }

    private static boolean blaettere(AccessibilityNodeInfo n) {
        if (n == null) return false;
        if (n.isScrollable()) return n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        for (int i = 0; i < n.getChildCount(); i++) if (blaettere(n.getChild(i))) return true;
        return false;
    }

    /** Zurueck ins Statusmenue, auf dieselbe Zeile. Als Absicht HOME und ohne Namen der App: sonst entstuende ein zweiter Startbildschirm. */
    private void heim() {
        try { dienst.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).putExtra("bleib", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)); }
        catch (Exception ignored) { }
    }

    private void fertig() {
        h.removeCallbacks(schritt);
        if (bild != null) try { ((WindowManager) dienst.getSystemService(Context.WINDOW_SERVICE)).removeView(bild); } catch (Exception ignored) { }
        bild = null;
        if (!laeuft) return;
        laeuft = false;
        AccessibilityServiceInfo info = dienst.getServiceInfo();
        if (info == null) return;
        info.flags &= ~AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        dienst.setServiceInfo(info);
    }

    /** Das Bild des Startbildschirms bleibt davor stehen, ohne Eingabe: Android wuerde sonst dieses Fenster statt Punkts Seite durchsuchen. */
    private void abdecken(Bitmap stand) {
        Bild b = new Bild(dienst, stand);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN, PixelFormat.OPAQUE);
        try { ((WindowManager) dienst.getSystemService(Context.WINDOW_SERVICE)).addView(b, lp); bild = b; } catch (Exception ignored) { }
    }

    private static final class Bild extends View {
        private final Bitmap b;
        Bild(Context c, Bitmap b) { super(c); this.b = b; setBackgroundColor(Punkt.SCHWARZ); }
        @Override protected void onDraw(Canvas c) { if (b != null) c.drawBitmap(b, 0, 0, null); }
    }
}
