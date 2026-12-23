package de.schlenstedt.mp02.tickets;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/**
 * Fahrkartenkontrolle: sofort der passende Code, hell und wach, auch ueber der Sperre (Startbildschirm und Sperre: * lang).
 * Punkt oder runter = naechster Code, hoch = voriger, Zurueck = fertig. Ueber der Sperre ist von hier aus sonst nichts erreichbar;
 * geht der Bildschirm aus, ist die Ansicht zu.
 */
public class Kontrolle extends de.schlenstedt.mp02.ui.Seite {
    /** So lange vor der Abfahrt und nach der Ankunft gilt eine Fahrt als laufend (frueh am Zug, Verspaetung). */
    static final int VORHER_MIN = 60, NACHHER_MIN = 120;
    /** So lange bleibt der Bildschirm nach dem letzten Tastendruck an, danach gilt die uebliche Zeit. */
    private static final long WACH_MS = 10 * 60000L;

    private List<Pass> codes = new ArrayList<>();
    private int i;
    private Bild bild;
    private final Handler h = new Handler();
    private final Runnable muede = () -> getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    private final BroadcastReceiver aus = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent in) { finish(); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        Punkt.fenster(this);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 1f; // Lesegeraete brauchen Kontrast
        getWindow().setAttributes(lp);
        bild = new Bild(this);
        setContentView(bild);
        registerReceiver(aus, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        neu();
    }

    @Override protected void onNewIntent(Intent in) { super.onNewIntent(in); setIntent(in); neu(); }
    @Override protected void onResume() {
        super.onResume(); Punkt.fenster(this);
        // Andere Telefone: der Rand um den Inhalt ebenfalls hell, sonst stoesst der Code an eine dunkle Kante
        if (!Punkt.MP02) getWindow().getDecorView().setBackgroundColor(umgekehrt() ? 0xff000000 : 0xffffffff);
    }
    private boolean umgekehrt() { return android.provider.Settings.Secure.getInt(getContentResolver(), "accessibility_display_inversion_enabled", 0) == 1; }
    @Override protected void onDestroy() { unregisterReceiver(aus); h.removeCallbacks(muede); super.onDestroy(); }

    private void neu() {
        List<Pass> alle = new ArrayList<>();
        File[] fs = PdfImport.dir(this).listFiles();
        if (fs != null) { Arrays.sort(fs); for (File f : fs) { Pass p = Pass.read(f); if (p != null && !p.message.isEmpty()) alle.add(p); } }
        codes = reihe(alle, LocalDateTime.now());
        i = 0;
        if (nachBahn()) return;
        zeige();
    }

    private boolean oeffneBahn() {
        try { startActivity(new Intent().setClassName("de.schlenstedt.mp02.bahn", "de.schlenstedt.mp02.bahn.MainActivity").putExtra("kontrolle", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { return false; }
        finish();
        return true;
    }

    /** Das Deutschlandticket zeigt der DB Navigator selbst, ueber die Bahn-App: ein gespeichertes Bild gilt bei der Kontrolle nicht
     *  sicher. Laeuft gerade eine gebuchte Fahrt, steht deren Fahrkarte vorn und bleibt hier. Mit PIN gesperrt: auch hier. */
    private boolean nachBahn() {
        if (getIntent().getBooleanExtra("kopie", false) || !codes.isEmpty() && !codes.get(0).deutschlandticket()) return false;
        KeyguardManager k = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        String hilfen = android.provider.Settings.Secure.getString(getContentResolver(), "enabled_accessibility_services");
        if (k.isKeyguardLocked() && k.isKeyguardSecure() || hilfen == null || !hilfen.contains("de.schlenstedt.mp02.bahn/")
            || getPackageManager().getLaunchIntentForPackage("de.hafas.android.db") == null) return false;
        if (!k.isKeyguardLocked()) return oeffneBahn();
        // Ueber der Sperre zeigt sich der DB Navigator nicht: ohne PIN erst aufschliessen, klappt das nicht, bleibt es bei der Kopie
        bild.post(() -> k.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() { if (!oeffneBahn()) zeige(); }
            @Override public void onDismissCancelled() { zeige(); }
            @Override public void onDismissError() { zeige(); }
        }));
        return true;
    }

    private void zeige() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        h.removeCallbacks(muede);
        h.postDelayed(muede, WACH_MS);
        bild.setze(codes.isEmpty() ? null : codes.get(i));
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        int d = c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : c == KeyEvent.KEYCODE_DPAD_UP ? -1 : 0;
        if (d != 0) {
            if (e.getRepeatCount() == 0 && !codes.isEmpty()) { i = (i + d + codes.size()) % codes.size(); zeige(); }
            return true;
        }
        if (c == KeyEvent.KEYCODE_BACK) { finish(); return true; }
        // ueber der Sperre fuehrt keine andere Taste weiter
        return ((KeyguardManager) getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked() || super.onKeyDown(c, e);
    }

    // ---------- Welcher Code zuerst ----------

    /**
     * Auf einer gebuchten Fahrt: Fahrkarte, BahnCard, Deutschlandticket. Sonst: Deutschlandticket, Fahrkarten von heute, BahnCard.
     * Abgelaufene Karten fehlen; von mehreren Deutschlandtickets gilt das, das zuerst ablaeuft (das neue liegt oft schon da).
     */
    static List<Pass> reihe(List<Pass> alle, LocalDateTime jetzt) {
        List<Pass> laufend = new ArrayList<>(), heute = new ArrayList<>(), r = new ArrayList<>();
        Pass karte = null, dticket = null;
        for (Pass p : alle) {
            if (!p.tag.isEmpty()) {
                if (laeuft(p, jetzt)) laufend.add(p); else if (amTag(p, jetzt.toLocalDate())) heute.add(p);
            } else if (p.expired()) continue;
            else if (p.bahnCard()) { if (karte == null || p.expires > karte.expires) karte = p; }
            else if (p.deutschlandticket() && (dticket == null || ende(p) < ende(dticket))) dticket = p;
        }
        java.util.Comparator<Pass> nachZeit = (a, b) -> (a.tag + a.zeit).compareTo(b.tag + b.zeit);
        laufend.sort(nachZeit); heute.sort(nachZeit);
        if (!laufend.isEmpty()) {
            r.addAll(laufend);
            if (karte != null) r.add(karte);
            if (dticket != null) r.add(dticket);
            r.addAll(heute);
        } else {
            if (dticket != null) r.add(dticket);
            r.addAll(heute);
            if (karte != null) r.add(karte);
        }
        return r;
    }

    private static long ende(Pass p) { return p.expires > 0 ? p.expires : Long.MAX_VALUE; }

    /** Gerade unterwegs: je Reisetag von der ersten Abfahrt bis zur letzten Ankunft. Ohne Zugzeiten zaehlt der ganze Tag. */
    static boolean laeuft(Pass p, LocalDateTime jetzt) {
        Map<LocalDate, LocalDateTime[]> tage = new java.util.HashMap<>();
        for (int n = 0; n < p.zuege.length(); n++) {
            JSONObject z = p.zuege.optJSONObject(n);
            if (z == null) continue;
            try {
                LocalDate t = LocalDate.parse(z.optString("tag").isEmpty() ? p.tag : z.optString("tag"));
                LocalDateTime ab = t.atTime(uhr(z.optString("ab"))), an = t.atTime(uhr(z.optString("an")));
                if (an.isBefore(ab)) an = an.plusDays(1); // ueber Mitternacht
                LocalDateTime[] v = tage.get(t);
                if (v == null) tage.put(t, new LocalDateTime[]{ab, an});
                else { if (ab.isBefore(v[0])) v[0] = ab; if (an.isAfter(v[1])) v[1] = an; }
            } catch (java.time.DateTimeException e) { return amTag(p, jetzt.toLocalDate()); }
        }
        if (tage.isEmpty()) return amTag(p, jetzt.toLocalDate());
        for (LocalDateTime[] v : tage.values())
            if (!jetzt.isBefore(v[0].minusMinutes(VORHER_MIN)) && !jetzt.isAfter(v[1].plusMinutes(NACHHER_MIN))) return true;
        return false;
    }

    private static LocalTime uhr(String s) { return LocalTime.parse(s.length() == 4 ? "0" + s : s); }

    /** Reisetag heute: Hin- oder Rueckfahrt; ohne Zuege die ganze Spanne. */
    static boolean amTag(Pass p, LocalDate heute) {
        String h = heute.toString();
        if (p.zuege.length() == 0) return p.tag.compareTo(h) <= 0 && p.bis.compareTo(h) >= 0;
        for (int n = 0; n < p.zuege.length(); n++) {
            JSONObject z = p.zuege.optJSONObject(n);
            if (z != null && h.equals(z.optString("tag"))) return true;
        }
        return p.tag.equals(h) || p.bis.equals(h);
    }

    // ---------- Zeichnen ----------

    /** Code und Name mittig, Kaestchen aus ganzen Bildpunkten und so gross wie moeglich; darunter der Name, wenn er sie nicht verkleinert. */
    private final class Bild extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private BitMatrix m;
        private boolean striche, qr, aztec;
        private String name = "";

        Bild(Context c) { super(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        void setze(Pass t) {
            m = null;
            name = getString(R.string.no_ticket_now);
            if (t != null) try {
                name = t.title;
                BarcodeFormat f = Pass.art(t.format);
                qr = f == BarcodeFormat.QR_CODE;
                aztec = f == BarcodeFormat.AZTEC; // kommt ohne hellen Rand aus
                striche = !aztec && !qr && f != BarcodeFormat.PDF_417;
                Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
                hints.put(EncodeHintType.CHARACTER_SET, t.encoding);
                hints.put(EncodeHintType.MARGIN, 0);
                m = new MultiFormatWriter().encode(t.message, f, 1, 1, hints); // natuerliche Groesse, gezeichnet wird mit ganzen Bildpunkten
            } catch (Exception e) { name = getString(R.string.code_unreadable); }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            // Mit Androids Farbumkehr umgekehrt zeichnen, damit der Code trotzdem dunkel auf hell steht
            boolean um = umgekehrt();
            int dunkel = um ? 0xffffffff : 0xff000000, hell = um ? 0xff000000 : 0xffffffff;
            float k = Punkt.scale(getContext());
            int W = getWidth(), H = getHeight(), zeile = Math.round(34 * k);
            c.drawColor(hell);
            p.setAntiAlias(false); p.setColor(dunkel);
            boolean text = true;
            float grund = m == null ? H / 2f + 8 * k : H - 10 * k;
            if (m != null) {
                int rand = qr ? 4 : aztec ? 0 : 2, n = m.getWidth(), hoch = m.getHeight(); // heller Rand in Kaestchen
                if (striche) {
                    int g = Math.max(1, W / (n + 20)), x0 = (W - n * g) / 2, y1 = H - zeile - Math.round(12 * k);
                    for (int x = 0; x < n; x++) if (m.get(x, 0)) c.drawRect(x0 + x * g, 12 * k, x0 + (x + 1) * g, y1, p);
                } else {
                    int ohne = Math.min(W / (n + 2 * rand), H / (hoch + 2 * rand)), mit = Math.min(W / (n + 2 * rand), (H - zeile) / (hoch + 2 * rand));
                    text = mit >= Math.min(ohne, 3); // ab 3 Bildpunkten je Kaestchen reicht die Groesse, dann hat der Name Vorrang
                    int g = Math.max(1, text ? mit : ohne);
                    int frei = (text ? H - zeile : H) - hoch * g;
                    int x0 = Math.max(0, (W - n * g) / 2), y0 = Math.max(0, frei / 2);
                    grund = y0 + hoch * g + 27 * k;
                    for (int y = 0; y < hoch; y++) for (int x = 0; x < n; x++)
                        if (m.get(x, y)) c.drawRect(x0 + x * g, y0 + y * g, x0 + (x + 1) * g, y0 + (y + 1) * g, p);
                }
            }
            p.setAntiAlias(true);
            p.setTextSize(Punkt.ROW_T * k);
            String s = Punkt.fit(p, name, W - 2 * Punkt.FOCUS_X * k);
            if (text) c.drawText(s, (W - p.measureText(s)) / 2, grund, p);
        }
    }
}
