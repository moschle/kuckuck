package de.schlenstedt.mp02.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.PathInterpolator;
import java.util.ArrayList;
import java.util.List;

/**
 * Gemeinsame Gestaltung aller eigenen Apps, abgenommen vom Punkt-Startbildschirm (SimLauncher):
 * Hintergrund #000e00, ausgewaehlte Zeile 40 px weiss bei x = 5, uebrige Zeilen 24 px in #81ffffff bei x = 30,
 * Zeilenhoehe 56 / 32 px, die ausgewaehlte Zeile steht immer 84 px unter dem oberen Rand, Wechsel mit 300 ms.
 */
public final class Punkt {
    // Farben: Punkt-Gruen (#000e00) oder echtes Schwarz, im Helfer waehlbar (Settings.Global mp02_farbe).
    // Nicht final: werden beim Start der App aus der Einstellung gelesen.
    public static int BG = 0xff000e00, FG = 0xffffffff, DIM = 0x81ffffff, FAINT = 0x40ffffff;
    public static final String FARBE = "mp02_farbe";
    // Signalfarbe (Settings.Global mp02_akzent): 0 = keine (weiss), 1 = Bernstein, 2 = Gruen, 3 = Blau.
    // Nur fuer Zustaende (arbeitet, laeuft, aktiv) – nie fuer Text oder Flaechen.
    public static final String AKZENT_KEY = "mp02_akzent";
    public static final int[] AKZENTE = {0xffffffff, 0xffef9f27, 0xff97c459, 0xff85b7eb};
    public static int AKZENT = 0xffffffff;
    /** Gestaltung (Installer Stufe 3, Einstellungen › Anzeige): 0 = wie Punkt (Standard), 1 = kuckucks eigene mit Punkten:
     *  Helligkeit, Waerme und Lautstaerke als Punktreihe statt als Zahl. Unabhaengig von der Signalfarbe. Auswahlkreise gibt es immer, auch Punkt hat sie.
     *  Der Schluessel heisst noch nach dem alten Schalter „Hinweise: Signalpunkt“, damit dessen Wert gilt. */
    public static final String GESTALTUNG = "mp02_ruhe_signal";
    private static boolean mitPunkten;
    public static boolean mitPunkten() { return mitPunkten; }
    static {
        try {
            Context c = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            if (c != null) { farben(c); schrift(c); }
            if (c instanceof android.app.Application) melden((android.app.Application) c);
        } catch (Throwable ignored) { }
    }

    // ---- Andere Telefone: Alle Apps sind fuer 320 Bildpunkte Breite gezeichnet (MP02). Auf einem Bildschirm mit anderer
    // Breite wird der Inhalt jedes Fensters als Ganzes vergroessert oder verkleinert, sodass wieder 320 Punkte in der
    // Breite Platz haben; in der Hoehe passen dann entsprechend mehr oder weniger Zeilen. Auf dem MP02 aendert sich nichts.
    public static final int BREITE = 320;
    static final float BREITE_MIN = 256, HOEHE_MAX = 388;   // 320 x 0,8 und 240 x phi
    private static boolean gemeldet;

    private static synchronized void melden(android.app.Application app) {
        if (gemeldet) return;
        gemeldet = true;
        app.registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
            public void onActivityStarted(android.app.Activity a) { anpassen(a); }
            public void onActivityResumed(android.app.Activity a) { anpassen(a); }
            public void onActivityPaused(android.app.Activity a) { }
            public void onActivityStopped(android.app.Activity a) { }
            public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
            public void onActivityDestroyed(android.app.Activity a) { }
        });
    }

    /** Passt den Fensterinhalt an die Bildschirmbreite an; darf beliebig oft aufgerufen werden. */
    public static void anpassen(android.app.Activity a) {
        if (a == null) return;
        schrift(a.getApplicationContext());
        melden(a.getApplication());
        final android.view.ViewGroup inhalt = (android.view.ViewGroup) a.findViewById(android.R.id.content);
        if (inhalt == null) return;
        if (inhalt.getTag() == null) {
            inhalt.setTag("kuckuck");
            if (!MP02) { a.getWindow().getDecorView().setBackgroundColor(BG); statusbalken(a); }
            inhalt.getViewTreeObserver().addOnGlobalLayoutListener(() -> massstab(inhalt));
        }
        massstab(inhalt);
    }

    /**
     * Andere Telefone: schlichter Statusbalken oben im Rand (unsere Fenster sind Vollbild, die Leiste des Telefons fehlt).
     * Uhrzeit links, Akku rechts, klein und grau wie Punkts Statusleiste; keine Linie, keine Symbole. Auf dem
     * Ruhebildschirm (grosse Uhr) nur der Akku. Auf kleinen Bildschirmen (Rand unter 24 Bildpunkten) entfaellt er.
     */
    /** Ruhebildschirm mit grosser Uhr: der Balken zeigt dann nur den Akku (setzt der Startbildschirm). */
    public static volatile boolean balkenOhneUhr;

    private static void statusbalken(final android.app.Activity a) {
        final View decor = a.getWindow().getDecorView();
        final Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
        android.graphics.drawable.Drawable d = new android.graphics.drawable.Drawable() {
            @Override public void draw(Canvas c) {
                float w = decor.getWidth(), rand = Math.round(w * RAND_TEIL);
                if (rand < 24 || decor.getHeight() < w) return; // nur Hochformat mit Platz im Rand
                bp.setTypeface(FONT); bp.setColor(DIM); bp.setTextSize(rand * 0.6f);
                float y = rand * 0.8f, x = rand * 1.25f; // links buendig mit der Auswahlzeile
                String zeit = uhrzeit(a);
                if (!balkenOhneUhr) c.drawText(zeit, x, y, bp);
                Zeichen.akku(c, bp, w - x, y, rand * 0.6f, akkuStand(a));
                if (netz < 0) netzHoeren(a);
                float rn = w - x - rand * 1.15f;
                if (netz > 0) { Zeichen.netz(c, bp, rn, y, rand * 0.6f, netz - 1); rn -= rand * 1.5f; }
                int wl = wlan(a);
                if (wl >= 0) Zeichen.wlan(c, bp, rn, y, rand * 0.6f, wl);
                decor.postInvalidateDelayed(60050 - System.currentTimeMillis() % 60000);
            }
            @Override public void setAlpha(int alpha) { }
            @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
        decor.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> d.setBounds(0, 0, r - l, b - t));
        d.setBounds(0, 0, Math.max(1, decor.getWidth()), Math.max(1, decor.getHeight()));
        decor.getOverlay().add(d);
    }

    private static int wlanStufe = -1; private static long wlanSeit;
    /** WLAN-Stufe 0..3, -1 = nicht verbunden (oder kein Recht). Hoechstens alle 30 s neu gefragt. */
    private static int wlan(Context c) {
        long jetzt = android.os.SystemClock.uptimeMillis();
        if (wlanSeit != 0 && jetzt - wlanSeit < 30000) return wlanStufe;
        wlanSeit = jetzt; wlanStufe = -1;
        try {
            if (c.checkSelfPermission(android.Manifest.permission.ACCESS_WIFI_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) return -1;
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            android.net.wifi.WifiInfo i = wm == null || !wm.isWifiEnabled() ? null : wm.getConnectionInfo();
            if (i != null && i.getSupplicantState() == android.net.wifi.SupplicantState.COMPLETED && i.getRssi() > -127) wlanStufe = android.net.wifi.WifiManager.calculateSignalLevel(i.getRssi(), 4);
        } catch (Exception ignored) { }
        return wlanStufe;
    }

    private static int akkuStand(Context c) {
        String t = akku(c).replace("%", "").trim();
        try { return Integer.parseInt(t); } catch (Exception e) { return -1; }
    }

    /** Netzstufe + 1 (1..5); 0 = keine SIM, -1 = noch nicht gefragt. Ein Zuhoerer fuer die ganze App, ohne Berechtigung. */
    private static volatile int netz = -1;
    private static void netzHoeren(Context ctx) {
        netz = 0;
        try {
            final android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) ctx.getApplicationContext().getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null || tm.getSimState() != android.telephony.TelephonyManager.SIM_STATE_READY) return;
            netz = 1;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> tm.listen(new android.telephony.PhoneStateListener() {
                @Override public void onSignalStrengthsChanged(android.telephony.SignalStrength s) { netz = 1 + s.getLevel(); }
            }, android.telephony.PhoneStateListener.LISTEN_SIGNAL_STRENGTHS));
        } catch (Exception ignored) { netz = 0; }
    }

    /** MP02 selbst: dort bleibt alles, wie es ist. */
    public static final boolean MP02 = android.os.Build.MODEL != null && android.os.Build.MODEL.toUpperCase(java.util.Locale.ROOT).contains("MP02")
        || new java.io.File("/data/local/tmp/mp02_satz").exists();   // Pruefschalter: im Simulator den MP02-Satz zeigen (Vergleich mit Punkts Originalen)

    // Telefone mit Tasten UND Touchscreen: Nach einer Beruehrung verschluckt Android den ersten Tastendruck, wenn keine
    // Ansicht den Fokus haelt. Deshalb duerfen unsere Ansichten den Fokus auch im Beruehrungsmodus behalten.
    private static void tastenfokus(android.view.ViewGroup inhalt) {
        ArrayList<View> l = new ArrayList<>();
        inhalt.addFocusables(l, View.FOCUS_DOWN, View.FOCUSABLES_ALL);
        for (View v : l) if (!v.isFocusableInTouchMode()) v.setFocusableInTouchMode(true);
        if (inhalt.findFocus() == null && !l.isEmpty()) l.get(0).requestFocus();
    }

    // ---- Satz fuer ANDERE Telefone (auf dem MP02 gilt Punkts Satz unveraendert: 320 x 240, Text ab 5 vom Rand) ----
    // Rand: Bildschirmbreite / phi^6 (rund 5,6 %) an allen vier Seiten; der Inhalt (320 Punkte breit) fuellt den Rest.
    // So steht nichts am Rand: Die ausgewaehlte Zeile beginnt bei Rand + 5, alles andere bei Rand + 30, rechts und
    // unten endet jeder Text am Rand. 480 breit: Rand 27, Massstab 1,33 – die Schrift ist damit so gross wie auf dem MP02.
    public static final float RAND_TEIL = 0.0699f;   // so steht die Auswahl 40 von 480 vom Rand (Entwurf „Satz fuers Hochformat“)

    private static void massstab(android.view.ViewGroup inhalt) {
        if (MP02) return;                                          // MP02: Punkts Satz, nichts anfassen
        int bw = inhalt.getWidth(), bh = inhalt.getHeight();
        if (bw <= 0 || bh <= 0) return;
        tastenfokus(inhalt);
        float rand = Math.round(bw * RAND_TEIL);
        // Massstab: Punkts Satz (320 breit) fuellt die Breite. Auf hohen Bildschirmen waere das zu klein und verloren
        // (viel leerer Grund unter wenigen Zeilen): dort waechst der Satz, bis die Seite hoechstens HOEHE_MAX Punkte hoch
        // ist (240 x phi), die Breite aber nie unter BREITE_MIN faellt. So bleibt die Komposition des MP02 – Auswahl auf
        // dem Goldenen Schnitt, graue Zeilen darueber und darunter – und wird nur groesser, nicht leerer.
        float iw = bw - 2 * rand, ih = bh - 2 * rand;
        float f = Math.min(iw / BREITE_MIN, Math.max(iw / BREITE, ih / HOEHE_MAX));
        int w = Math.round(iw / f), h = Math.round(ih / f);
        for (int i = 0; i < inhalt.getChildCount(); i++) {
            View v = inhalt.getChildAt(i);
            android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && (lp.width != w || lp.height != h)) { lp.width = w; lp.height = h; v.setLayoutParams(lp); }
            v.setPivotX(0); v.setPivotY(0); v.setScaleX(f); v.setScaleY(f);
            v.setTranslationX(rand); v.setTranslationY(rand);
        }
    }

    /**
     * Sonderansichten (Anruf, Wecker, Waehlfeld, Uhr), die auf dem MP02 von oben her gesetzt sind: auf hoeheren
     * Bildschirmen um so viel tiefer, dass ihre Auswahl auf derselben Ankerlinie steht wie in den Listen. MP02: 0.
     */
    public static float tiefer(View v, float k) { return (kopf(v.getHeight() / k) - HEAD) * k; }

    /** Steht das Telefon auf Deutsch? Fuer die wenigen Texte, die nicht in den Ressourcen einer App liegen. */
    public static boolean de() { return "de".equals(java.util.Locale.getDefault().getLanguage()); }
    public static String t(String deutsch, String englisch) { return de() ? deutsch : englisch; }

    /** Grundlinie der Ankerzeile: hier steht in Listen die Auswahl und in Ereignis-Bildschirmen das Relevante (Nummer, Uhrzeit). */
    public static float grund(View v, float k) { return (kopf(v.getHeight() / k) + FOCUS_H * 0.74f) * k; }

    /** Zustandspunkt in der Signalfarbe (ungelesen, klingelt, laedt), links neben einer Zeile der Schriftgroesse size. */
    public static void zustand(Canvas c, Paint p, float x, float grundlinie, float size, float k) { Zeichen.punkt(c, p, x, grundlinie, size, k); }

    /** Zustandszeile ueber der grossen Zeile, wie bei Punkt („Incoming call“, „Wi-Fi tethering is Off“): Zeilengroesse, weiss,
     *  auf der linken Kante. Mit punkt = true steht davor der Punkt in der Signalfarbe (bei Punkt ein kleiner Pfeil). */
    public static void zustandszeile(Canvas c, View v, Paint p, float k, String text, boolean punkt) {
        float y = grund(v, k) - 44 * k, x = FOCUS_X;
        if (punkt) { zustand(c, p, x, y, ROW_T * k, k); x += 15 * k; }
        p.setTextSize(ROW_T * k); p.setColor(FG);
        c.drawText(fit(p, text, v.getWidth() - x - FOCUS_X), x, y, p);
    }

    /** Kleiner Pfeil vor einer Zeile: 1 = eingehend, 2 = ausgehend, 3 = verpasst (siehe Zeichen.pfeil). */
    public static void pfeil(Canvas c, Paint p, float x, float grund, float s, float k, int art) { Zeichen.pfeil(c, p, x, grund, s, k, art); }

    /** Zeitpunkt rechts in Anruf- und Nachrichtenliste wie bei Punkt (PhoneCallDetailsHelper.getCallDate): heute die Uhrzeit,
     *  in den sechs Tagen davor der Wochentag, danach Tag und Monat, ab einem Jahr mit Jahreszahl. */
    public static String kurzDatum(Context c, long t) {
        java.util.Date d = new java.util.Date(t);
        java.util.Calendar g = java.util.Calendar.getInstance();
        if (t <= g.getTimeInMillis() && android.text.format.DateUtils.isToday(t)) return android.text.format.DateFormat.getTimeFormat(c).format(d);
        g.set(java.util.Calendar.HOUR_OF_DAY, 0); g.set(java.util.Calendar.MINUTE, 0); g.set(java.util.Calendar.SECOND, 0); g.set(java.util.Calendar.MILLISECOND, 0);
        java.util.Calendar woche = (java.util.Calendar) g.clone(), jahr = (java.util.Calendar) g.clone();
        woche.add(java.util.Calendar.DAY_OF_YEAR, -6); jahr.add(java.util.Calendar.YEAR, -1);
        boolean vorbei = t < g.getTimeInMillis();
        String muster = vorbei && t >= woche.getTimeInMillis() ? "EEE" : vorbei && t >= jahr.getTimeInMillis() ? "d MMM" : "d MMM yy";
        return new java.text.SimpleDateFormat(muster, java.util.Locale.getDefault()).format(d).replace(".", "");
    }

    /** Eine gestellte Uhrzeit (Wecker, Schlafenszeit) nach der Einstellung des Telefons: „07:30“ oder „7:30 AM“. */
    public static String uhr(Context c, int h, int m) {
        if (android.text.format.DateFormat.is24HourFormat(c)) return String.format(java.util.Locale.ROOT, "%02d:%02d", h, m);
        java.util.Calendar k = java.util.Calendar.getInstance(); k.set(java.util.Calendar.HOUR_OF_DAY, h); k.set(java.util.Calendar.MINUTE, m);
        return new java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(k.getTime());
    }

    /** Uhrzeit im Muster nach der Einstellung des Telefons: „HH:mm“ wird bei 12 Stunden zu „h:mm a“. */
    public static String stunden(Context c, String muster) {
        return android.text.format.DateFormat.is24HourFormat(c) ? muster : muster.replace("HH:mm", "h:mm a");
    }

    public static String uhrzeit(Context c) {
        return new java.text.SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(c) ? "H:mm" : "h:mm", java.util.Locale.getDefault()).format(new java.util.Date());
    }

    /** Schonend laden haelt bei 80 % an: dann sind 80 % das neue 100 %, darueber bleibt die Anzeige bei 100 %.
     *  Nur solange der Ladedienst laeuft (er traegt Androids Startzaehler ein), sonst der echte Stand. */
    public static int akkuAnzeige(Context c, int echt) { return schonend(c) ? Math.min(100, (echt * 100 + 40) / 80) : echt; }

    /** Schonend laden ist gewaehlt und der Ladedienst laeuft. */
    public static boolean schonend(Context c) {
        try {
            android.content.ContentResolver r = c.getContentResolver();
            int start = android.provider.Settings.Global.getInt(r, "boot_count", 0);
            return start != 0 && android.provider.Settings.Global.getInt(r, "mp02_laden", 0) == 1
                && android.provider.Settings.Global.getInt(r, "mp02_laden_dienst", 0) == start;
        } catch (Exception e) { return false; }
    }

    private static long akkuSeit; private static String akkuText = "";
    public static String akku(Context c) {
        long jetzt = android.os.SystemClock.uptimeMillis();
        if (akkuText.isEmpty() || jetzt - akkuSeit > 30000) {
            try {
                android.content.Intent i = c.getApplicationContext().registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
                int l = i.getIntExtra("level", -1), m = i.getIntExtra("scale", 100);
                if (l >= 0 && m > 0) akkuText = akkuAnzeige(c, l * 100 / m) + " %";
            } catch (Exception ignored) { }
            akkuSeit = jetzt;
        }
        return akkuText;
    }

    /** Fusszeile der anderen Telefone (sie haben bei uns keine Statusleiste): links und rechts je ein kleiner Text am unteren Rand.
     *  Zeichnet sich zur vollen Minute neu, solange die Ansicht sichtbar ist. */
    public static void fuss(Canvas c, View v, Paint p, float k, String links, String rechts) {
        // Uhrzeit und Akku stehen bei Punkt nur auf dem Ruhebildschirm und im Statusmenue: keine staendige Fusszeile
        if (links != null && rechts != null && links.equals(uhrzeit(v.getContext())) && rechts.equals(akku(v.getContext()))) return;
        p.setTextSize(15 * k); p.setColor(DIM);
        float y = v.getHeight() - 4 * k, w = v.getWidth();
        float rw = rechts == null ? 0 : p.measureText(rechts);
        if (links != null) c.drawText(fit(p, links, w - 2 * FOCUS_X - rw - 12 * k), FOCUS_X, y, p);
        if (rechts != null) c.drawText(rechts, w - FOCUS_X - rw, y, p);
        v.postInvalidateDelayed(60050 - System.currentTimeMillis() % 60000);
    }

    public static void farben(Context c) {
        int f = 0;
        try { f = android.provider.Settings.Global.getInt(c.getContentResolver(), FARBE, 0); } catch (Exception ignored) { }
        BG = f == 1 ? 0xff000000 : 0xff000e00;
        int a = 0;
        try { a = android.provider.Settings.Global.getInt(c.getContentResolver(), AKZENT_KEY, 0); } catch (Exception ignored) { }
        AKZENT = AKZENTE[a < 0 || a >= AKZENTE.length ? 0 : a];
        try { mitPunkten = android.provider.Settings.Global.getInt(c.getContentResolver(), GESTALTUNG, 0) == 1; } catch (Exception ignored) { }
    }
    public static final int HEAD = 84, FOCUS_H = 56, FOCUS_T = 40, FOCUS_X = 5, ROW_H = 32, ROW_T = 24, ROW_X = 30;
    // Schrift: Auf dem MP02 ist die Systemschrift Noto Sans (so hat Punkt sie gewaehlt). Sie kommt ueberall aus der App
    // (common/assets, gleiche Buchstaben und Masse): fuer andere Telefone und fuer die Emojis, die Punkts Schrift fehlen.
    // Ohne Anfangswert: Der statische Block oben hat die Schrift schon gesetzt, ein Anfangswert hier wuerde sie ueberschreiben.
    public static Typeface FONT;
    private static boolean schriftDa;
    public static void schrift(Context c) {
        if (schriftDa || c == null) return;
        schriftDa = true;
        FONT = Typeface.DEFAULT;
        try { FONT = Typeface.createFromAsset(c.getAssets(), "noto_sans_display.ttf"); } catch (Exception ignored) { }
    }
    /** Fette Schrift: auf dem MP02 die echte des Systems, sonst aus FONT gerechnet. */
    public static Typeface fett() {
        boolean mp02 = android.os.Build.MODEL != null && android.os.Build.MODEL.toUpperCase(java.util.Locale.ROOT).contains("MP02");
        return Typeface.create(mp02 ? Typeface.DEFAULT : FONT, Typeface.BOLD);
    }

    /**
     * Ankerlinie der ausgewaehlten Zeile, in Punkten unter dem oberen Rand.
     * Auf dem MP02 (240 hoch) beginnt die ausgewaehlte Zeile bei 84; der Goldene Schnitt der Hoehe (240 x 0,382 = 92)
     * laeuft damit durch diese Zeile. Hoehere Bildschirme behalten genau das bei: Die Zeile wandert mit dem Goldenen
     * Schnitt nach unten und rastet auf das Zeilenraster (32) ein, damit ueber ihr immer ganze Zeilen stehen.
     * 427 hoch -> 148, 480 hoch -> 180. hoehe = Hoehe der Ansicht geteilt durch k.
     */
    public static int kopf(float hoehe) {
        if (hoehe <= 260) return HEAD;
        return HEAD + ROW_H * Math.max(0, Math.round((hoehe * 0.382f - FOCUS_H * 0.74f - HEAD) / ROW_H));   // Grundlinie der Auswahl auf dem Goldenen Schnitt
    }

    private Punkt() { }

    /**
     * Uebersetzter Text fuer die gemeinsamen Klassen (common hat keine eigenen Ressourcen): jede App fuehrt dieselben
     * Schluessel common_* in res/values/strings.xml und res/values-de/strings.xml. Gesucht wird im Ressourcenpaket der App (ueber die id von app_name,
     * damit es auch mit umbenanntem Paketnamen, z. B. Kalender test, stimmt); fehlt der Schluessel, gilt fallback.
     */
    public static String text(Context c, String name, String fallback, Object... args) {
        try {
            android.content.res.Resources r = c.getResources();
            int label = c.getApplicationInfo().labelRes;
            String pkg = label != 0 ? r.getResourcePackageName(label) : c.getPackageName();
            int id = r.getIdentifier(name, "string", pkg);
            if (id != 0) return args.length == 0 ? r.getString(id) : r.getString(id, args);
        } catch (Exception ignored) { }
        return args.length == 0 ? fallback : String.format(java.util.Locale.getDefault(), fallback, args);
    }

    /** Schriftgroessen-Faktor aus den Systemeinstellungen, gekappt damit das Layout haelt. */
    public static float scale(Context c) {
        return Math.max(0.85f, Math.min(1.25f, c.getResources().getConfiguration().fontScale));
    }

    /** Tastenhilfe zum Kennenlernen: im Helfer ein-/ausschaltbar, ab Werk aus. Gilt fuer alle eigenen Apps. */
    public static final String HINWEISE = "mp02_tastenhilfe";
    /** Einstellungen › Toene › „Rauschfilter bei Aufnahmen“ (Chat-Sprachnachrichten, Diktat), Standard an. */
    public static final String RAUSCHFILTER = "mp02_rauschfilter";
    /** Andere Telefone, Ruhebildschirm unter der Uhr: 0 = nur Uhr, 1 = mit Wecker (Standard), 2 = mit Wecker und Wetter.
     *  Benachrichtigungen (verpasste Anrufe, neue Nachrichten, Akku) stehen immer da, wie bei Punkt. */
    // 3 = mit Wecker und Weltuhr (Orte aus der eigenen Weltuhr; MP02: dort laeuft Punkts Uhr, der Startbildschirm zeigt die Zeile nicht)
    public static final String RUHE_HINWEISE = "mp02_ruhe_hinweise";
    public static int ruheHinweise(android.content.Context c) {
        return android.provider.Settings.Global.getInt(c.getContentResolver(), RUHE_HINWEISE, 1);
    }

    public static boolean rauschfilter(android.content.Context c) {
        return android.provider.Settings.Global.getInt(c.getContentResolver(), RAUSCHFILTER, 1) == 1;
    }

    public static boolean hinweiseAn(Context c) {
        return false;   // wie bei Punkt: keine Tastenhinweise auf dem Bildschirm
    }

    /** Hintergrund des Fensters auf die aktuelle Farbe setzen (nach farben(), z. B. in onResume). */
    public static void fenster(android.app.Activity a) {
        farben(a); anpassen(a);
        a.getWindow().getDecorView().setBackgroundColor(BG);
        a.getWindow().getDecorView().invalidate();
    }

    public static String fit(Paint p, String s, float w) {
        if (s == null) return "";
        if (p.measureText(s) <= w) return s;
        String e = MP02 ? ".." : "…";
        int n = p.breakText(s, true, Math.max(0, w - p.measureText(e)), null);
        return s.substring(0, n).trim() + e;
    }

    /** Teilt s in hoechstens zwei Zeilen der Breite b, am Wortende; die zweite enthaelt den ganzen Rest (evtl. zu breit). */
    public static String[] zweiZeilen(Paint p, String s, float b) {
        int nl = s.indexOf('\n');   // fester Umbruch: jede Haelfte ist eine Zeile fuer sich (evtl. zu breit)
        if (nl >= 0) return new String[]{s.substring(0, nl).trim(), s.substring(nl + 1).trim()};
        if (p.measureText(s) <= b) return new String[]{s};
        int n = Math.max(1, p.breakText(s, true, b, null));
        int sp = s.lastIndexOf(' ', n);
        if (sp > n / 3 && n < s.length()) n = sp; // am Wortende umbrechen
        return new String[]{s.substring(0, n).trim(), s.substring(n).trim()};
    }

    /** Eintrag: Text, optional eine zweite Zeile, die nur bei der ausgewaehlten Zeile erscheint. */
    public static final class Item {
        public final String text, sub;
        public final Object tag;
        // Wie in Punkts Anrufliste: Pfeil vor der Zeile (siehe pfeil()), rechts die Uhrzeit; ist die Zeile gewaehlt,
        // steht ueber ihr eine weisse Zeile (Pfeil, „Heute um 19:56“, Anzahl im Kreis).
        public String ueber, rechts;
        public int pfeil, kreis;
        /** Richtungspfeil eines Wegs vor der Zeile (siehe Zeichen.richtung): ungewaehlt vor dem Text, gewaehlt vor ueber. 0 = keiner. */
        public int richtung;
        /** Text der Zeile, solange sie nicht gewaehlt ist (sonst text): gewaehlt steht das Wesentliche gross, der Rest in ueber und sub. */
        public String ruhe;
        /** Auswahlkreis rechts, wie bei Punkt: 0 = keiner, 1 = leer, 2 = ausgewaehlt. */
        public int haken;
        /** Wiedergabe rechts in der Zeile (siehe Zeichen.wiedergabe): 0 = keine, 1 = laeuft, 2 = Pause. */
        public int wiedergabe;
        /** Eingabefeld: ist die Zeile gewaehlt, zeichnet die App dort ein Textfeld (Text bleibt leer). */
        public boolean feld;
        /** true: ungewaehlt steht „ueber text“ in einer Zeile (Punkts Einstellungen), gewaehlt ueber klein darueber. */
        public boolean zusammen;
        /** true: ungewaehlt steht nur ueber da (Punkts Statusmenue: Zustand), gewaehlt ueber klein und weiss, darunter gross text (die Handlung). */
        public boolean zustand;
        /** Zu zusammen: steht ungewaehlt allein da, wenn „ueber text“ nicht in die Zeile passt oder die Punktskala den Wert schon zeigt. */
        public String kurz;
        /** Vorschlag „Punktskala“: Stand rechts in der Zeile als Punkte (r 3, Abstand 9), nur in der Gestaltung mit Punkten; -1 = keine. */
        public int punkte = -1, punkteMax = 10;
        /** Farbpunkt direkt hinter dem Text (z. B. die Signalfarbe, die die Zeile nennt); 0 = keiner. */
        public int farbpunkt;
        /** Nicht waehlbar (z. B. der Hinweis einer leeren Liste unter der Trennlinie): hoch/runter springen darueber. */
        public boolean still;
        public Item(String text, String sub, Object tag) { this.text = text; this.sub = sub; this.tag = tag; }
        public Item(String text) { this(text, null, null); }
    }

    /** Liste im Stil des Punkt-Menues. Zeichnet nur bei Aenderungen. */
    public static class Liste extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final List<Item> items = new ArrayList<>();
        private int sel;
        private float shift; // Animation: 1 = kommt von unten, -1 = von oben, 0 = Ruhe
        private ValueAnimator anim;
        private final float k;
        // Zwei Arten Text fuer die kleine Zeile am unteren Rand:
        //  hint   = Tastenhinweis, nur mit eingeschalteter Tastenhilfe sichtbar (laufende Vorgaenge "…" immer)
        //  status = Meldung (Bestaetigung, Ergebnis, Fehler, Stand), immer sichtbar – mit status(String) setzen
        public String hint = "";
        private String meldung = "";
        private long meldungSeit;
        // Ruhiger Bildschirm: ein Hinweis steht nur kurz da und verschwindet dann. Nur laufende Vorgaenge ("…") bleiben.
        private String gezeigt;
        private long seit;
        public static final long HINWEIS_MS = 4000;
        private final Runnable weg = this::invalidate;
        private View andere; // eigene Ansicht einer App, die die Hinweiszeile selbst zeichnet
        private final Runnable wegAndere = () -> { if (andere != null) andere.invalidate(); };
        private final boolean tastenhilfe;

        /** Meldung, die immer erscheint (auch ohne Tastenhilfe), fuer 4 s; endet sie auf "…", bis sie ersetzt wird. */
        public void status(String s) {
            meldung = s == null ? "" : s;
            meldungSeit = android.os.SystemClock.uptimeMillis();
            removeCallbacks(weg);
            if (!meldung.isEmpty()) postDelayed(weg, HINWEIS_MS + 20);
            invalidate();
        }
        public String status() { return meldung; }

        // Die Meldung, die gerade den Bildschirm zudeckt (Liste und die Ansicht, die sie zeichnet)
        private static java.lang.ref.WeakReference<Liste> deckt;
        private static java.lang.ref.WeakReference<View> decktAuf;
        /** Steht in a gerade eine Meldung allein auf dem Bildschirm? Dann verschwindet sie, und der Tastendruck ist verbraucht. */
        static boolean meldungWeg(android.app.Activity a) {
            Liste l = deckt == null ? null : deckt.get(); View v = decktAuf == null ? null : decktAuf.get();
            deckt = null; decktAuf = null;
            if (l == null || v == null || l.getContext() != a || !v.isShown() || l.meldung.isEmpty() || l.meldung.endsWith("…")
                || android.os.SystemClock.uptimeMillis() - l.meldungSeit >= HINWEIS_MS) return false;
            l.status(""); v.invalidate();
            return true;
        }

        // Letzter Druck, der zu einem anderen Bildschirm fuehren kann. Aendert sich eine Liste ohne ihn, ist sie nur aufgefrischt.
        private static long druckSeit; private static boolean druckZurueck;
        private static final long WECHSEL_MS = 600;
        /** Eine Auswahl ist getroffen und fuehrt eine Seite zurueck: die Liste, die gleich kommt, schiebt sich von dort herein. */
        public static void zurueck() { gedrueckt(true); }
        static void gedrueckt(boolean zurueck) { druckSeit = android.os.SystemClock.uptimeMillis(); druckZurueck = zurueck; }

        // ---------- Die Liste liest ihre Tasten selbst ----------
        // Nach quorploops mp02-ui (RowList.Listener, RowList.ask, OkGuard in der Liste; https://git.brokenpipes.de/mp02/ui, GPLv3),
        // einem Umbau dieser Klasse. Hier in die bestehende Liste zurueckgeholt, damit nicht jede App hoch/runter, Mitteltaste,
        // Zurueck und die Rueckfrage von Hand verdrahtet. Apps ohne Hoerer arbeiten wie bisher.

        /** Was in der Liste geschieht. Nur gewaehlt() ist Pflicht. */
        public interface Hoerer {
            /** Mitteltaste auf einer Zeile (nicht waehrend einer Rueckfrage mit Antworten). */
            void gewaehlt(Liste l, Item it, int i);
            /** Zurueck, wenn keine Rueckfrage offen ist. true = verbraucht; false = die Activity entscheidet (meist: schliessen). */
            default boolean zurueck(Liste l) { return false; }
            /** Jede andere Taste (Ziffern, *, #, Anruftaste). true = verbraucht. */
            default boolean taste(Liste l, int code, KeyEvent e) { return false; }
        }

        private Hoerer hoerer;
        private Runnable beiJa, beiNein;
        private boolean antworten;
        private final Druck druck = new Druck();

        /** Mit einem Hoerer liest die Liste, solange sie den Fokus hat, hoch/runter, Mitteltaste und Zurueck selbst. */
        public void hoerer(Hoerer h) {
            hoerer = h;
            setFocusableInTouchMode(h != null);   // Telefone mit Touchscreen: sonst haette die Liste nach einer Beruehrung keinen Fokus und der Druck ginge verloren
            if (h != null && isShown()) requestFocus();
        }

        /**
         * Rueckfrage, die ihre Antwort selbst zustellt: Mitteltaste auf „Ja“ ruft ja, auf „Nein“ und Zurueck rufen nein.
         * „Nein“ steht vorn. Die Antworten zeigen in aller Regel die naechste Seite (set); tun sie es nicht, bleibt die Frage stehen.
         */
        public void rueckfrage(String frage, Runnable ja, Runnable nein) {
            fragen(frage, null, null);
            beiJa = ja; beiNein = nein; antworten = true;
        }

        /** Steht gerade eine Rueckfrage da? */
        public boolean fragt() { return frage != null; }

        /** Rueckfrage mit Antworten wie mit Zurueck beantworten (z. B. wenn die App in den Hintergrund geht). */
        public void verneinen() { if (frage != null && antworten) antwort(false); }

        private void antwort(boolean ja) {
            Runnable r = ja ? beiJa : beiNein;
            beiJa = null; beiNein = null; antworten = false;
            gedrueckt(true);   // die Seite, die jetzt kommt, liegt hinter der Frage
            if (r != null) r.run();
        }

        /**
         * Tastendruck fuer die Liste: hoch/runter bewegen, Mitteltaste waehlt oder antwortet, Zurueck verneint oder geht an den Hoerer.
         * Eine Mitteltaste, die schon vor dem Seitenwechsel gedrueckt war, und die Wiederholungen gehaltener Tasten gelten nicht.
         * true = verbraucht. Wird mit Hoerer von selbst gerufen; ohne Hoerer kann die Activity sie aus onKeyDown rufen.
         */
        public boolean taste(KeyEvent e) {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (druck.alt(e)) return true;
            int c = e.getKeyCode();
            boolean ok = c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_NUMPAD_ENTER;
            boolean zur = c == KeyEvent.KEYCODE_BACK;
            if ((ok || zur) && e.getRepeatCount() > 0) return true;
            if (c == KeyEvent.KEYCODE_DPAD_UP) { move(-1); return true; }
            if (c == KeyEvent.KEYCODE_DPAD_DOWN) { move(1); return true; }
            if (frage != null && antworten) {
                if (ok) { antwort(sel == 1); return true; }
                if (zur) { antwort(false); return true; }
                return c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_POUND;   // Ziffern, * und # gehoeren nicht zur Frage
            }
            if (hoerer == null) return false;
            if (ok) { Item it = current(); if (it != null) hoerer.gewaehlt(this, it, sel); return true; }
            if (zur) return hoerer.zurueck(this);
            return hoerer.taste(this, c, e);
        }

        @Override public boolean onKeyDown(int code, KeyEvent e) {
            if (hoerer != null && taste(e)) return true;
            return super.onKeyDown(code, e);
        }

        public Liste(Context c) {
            super(c);
            k = scale(c);
            farben(c);
            tastenhilfe = hinweiseAn(c);
            setFocusable(true);
            setDefaultFocusHighlightEnabled(false);
            p.setTypeface(FONT);
        }

        /** Platz der Trennlinie: 15 darueber, 1 Linie, 7 darunter (item_layout_divider). */
        private static final int LINIE_H = 23;
        /** Wie bei Punkt: duenne Linie zwischen den Menuepunkten oben und dem Inhalt (Index des ersten Inhalts, -1 = keine).
         *  Nach set() setzen; set() loescht sie. */
        public int trenner = -1;
        /** Rueckfrage wie bei Punkt: grauer Grund, die Frage klein und weiss ueber der Auswahl („Alle loeschen?“ / Nein / Ja).
         *  Nach set() setzen; set() loescht sie. */
        public String frage;
        /** Titel eines Menues wie bei Punkt (dialog_layout): weiss, klein, direkt ueber der Auswahl, darueber nichts. */
        public String ueberschrift;
        /** Vorschlag „Leere Liste“: ohne Eintraege steht dieser Text grau und mittig da (bleibt, anders als eine Meldung). Bleibt ueber set(). */
        public String leer;
        /** Lage der ganzen Liste in Punkten nach unten verschoben (Punkts Empfaengerauswahl steht 9 tiefer). Nach set() setzen. */
        public float versatz;
        /** Oben steht eine Kopfzeile der App ueber der Liste: Zeilen ueber der Auswahl, die in diese Hoehe (in Punkten) ragten, bleiben weg,
         *  statt sich mit ihr zu ueberlagern. Nach set() setzen; set() loescht sie. */
        public float obenFrei;
        /** Grundfarbe: Punkts Listen und Menues gruenschwarz (BG), Einstellungen und Uhr-Seiten rein schwarz (SCHWARZ). Bleibt ueber set(). */
        public int grund = 0;   // 0 = aktueller BG (folgt den Farben), SCHWARZ = Schwarz nur auf dem MP02

        // Bildschirmwechsel wie bei Punkt (am MP02 aufgenommen): ein neuer Bildschirm schiebt sich von rechts herein,
        // zurueck kommt der vorige von links. Ob vor oder zurueck, ergibt sich aus dem Verlauf der gezeigten Listen.
        private final ArrayList<String> verlauf = new ArrayList<>();
        private static String zeichen(List<Item> l) { StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(3, l.size()); i++) b.append(l.get(i).text).append('|'); return b.toString(); }
        private void wechsel(List<Item> l) {
            String z = zeichen(l);
            if (!verlauf.isEmpty() && verlauf.get(verlauf.size() - 1).equals(z)) return;   // dieselbe Liste: nur aufgefrischt
            int i = verlauf.indexOf(z);
            boolean zurueck = i >= 0;
            if (getContext() instanceof Seite && !verlauf.isEmpty()) {
                // Neue Werte, Suchtreffer, Nachgeladenes: dieselbe Seite, sie bleibt ruhig stehen
                if (android.os.SystemClock.uptimeMillis() - druckSeit > WECHSEL_MS) { if (!zurueck) { verlauf.set(verlauf.size() - 1, z); return; } }
                else if (druckZurueck && !zurueck) { verlauf.remove(verlauf.size() - 1); i = verlauf.size(); verlauf.add(z); zurueck = true; }
            }
            if (zurueck) while (verlauf.size() > i + 1) verlauf.remove(verlauf.size() - 1); else verlauf.add(z);
            if (verlauf.size() == 1 || getWidth() == 0 || !isShown()) return;
            animate().cancel();
            setTranslationX((zurueck ? -0.5f : 1f) * getWidth()); setAlpha(0.2f);
            animate().translationX(0).alpha(1).setDuration(300).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }

        public void set(List<Item> list, int select) {
            wechsel(list);
            druck.wechsel();   // die Mitteltaste, die hierher gefuehrt hat, loest auf der neuen Seite nichts aus
            beiJa = null; beiNein = null; antworten = false;
            frage = null; ueberschrift = null; versatz = 0; obenFrei = 0;
            trenner = -1;
            items.clear();
            items.addAll(list);
            sel = Math.max(0, Math.min(select, items.size() - 1));
            if (!items.isEmpty() && items.get(sel).still) { int n = naechste(sel, 1); if (n == sel) n = naechste(sel, -1); sel = n; }
            invalidate();
        }

        /** Dieselbe Liste mit neuen Werten: kein Bildschirmwechsel, Auswahl und Lage bleiben (Formulare). */
        public void auffrischen(List<Item> list) { auffrischen(list, sel); }

        /** Ebenso, die Auswahl steht danach auf select (sie wandert mit ihrem Eintrag, oder eine Suche beginnt oben). */
        public void auffrischen(List<Item> list, int select) {
            items.clear();
            items.addAll(list);
            sel = Math.max(0, Math.min(select, items.size() - 1));
            if (!verlauf.isEmpty()) verlauf.set(verlauf.size() - 1, zeichen(list));
            invalidate();
        }

        /** Naechster waehlbare Eintrag ab i in Richtung d (i selbst, wenn es keinen gibt). */
        private int naechste(int i, int d) {
            for (int j = i + d; j >= 0 && j < items.size(); j += d) if (!items.get(j).still) return j;
            return i;
        }

        /** Menue oder Rueckfrage mit Titel: laeuft wie bei Punkt im Kreis; was vor der Auswahl liegt, steht hinten an. */
        private boolean imKreis() { return (frage != null || ueberschrift != null) && items.size() > 1; }

        /** Rueckfrage wie bei Punkt: grauer Grund, frage klein darueber, „nein“ zuerst und gross, „ja“ darunter. Auswahl 1 = ja. */
        public void fragen(String frage, String nein, String ja) {
            List<Item> l = new ArrayList<>();
            l.add(new Item(nein != null ? nein : t("Nein", "No"))); l.add(new Item(ja != null ? ja : t("Ja", "Yes")));
            set(l, 0);
            this.frage = frage;
        }

        public int selected() { return sel; }
        public Item current() { return sel < items.size() ? items.get(sel) : null; }
        public int size() { return items.size(); }

        /** Auswahl um d verschieben; true, wenn sich etwas geaendert hat. */
        public boolean move(int d) {
            if (items.isEmpty()) return false;
            int n = sel;
            for (int s = 0; s < Math.abs(d); s++) n = naechste(n, d > 0 ? 1 : -1);
            if (n == sel && imKreis()) n = naechste(d > 0 ? -1 : items.size(), d > 0 ? 1 : -1);   // Menue: am Ende wieder von vorn
            if (n == sel) { hinweisZeigen(); return false; } // am Ende der Liste: Tastenhinweis noch einmal zeigen
            sel = n;
            laufNeu();
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(d > 0 ? 1f : -1f, 0f);
            anim.setDuration(300);
            anim.setInterpolator(new PathInterpolator(0f, 0f, 0.2f, 1f)); // wie LinearOutSlowIn im Original
            anim.addUpdateListener(a -> { shift = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
            return true;
        }

        /** true, solange der Tastenhinweis sichtbar sein soll (neu, laeuft noch, oder jemand hat ihn gerade gesetzt). */
        public boolean zeigeHinweis(View v, String h) {
            if (h == null || h.isEmpty()) { gezeigt = null; return false; }
            // Tastenhilfe aus (Voreinstellung): Tastenhinweise bleiben weg, nur laufende Vorgaenge ("…") erscheinen
            if (!tastenhilfe && !h.endsWith("…")) return false;
            long jetzt = android.os.SystemClock.uptimeMillis();
            if (!h.equals(gezeigt)) { gezeigt = h; seit = jetzt; v.removeCallbacks(weg); v.postDelayed(weg, HINWEIS_MS + 20); if (v != this) v.postDelayed(v::invalidate, HINWEIS_MS + 20); }
            return h.endsWith("…") || jetzt - seit < HINWEIS_MS;
        }

        /** Text fuer die Hinweiszeile jetzt: zuerst eine frische Meldung, sonst der Tastenhinweis; null = keine Zeile. */
        public String zeile(View v) {
            if (!meldung.isEmpty()) {
                long jetzt = android.os.SystemClock.uptimeMillis();
                if (meldung.endsWith("…")) return meldung;
                if (jetzt - meldungSeit < HINWEIS_MS) {
                    deckt = new java.lang.ref.WeakReference<>(this); decktAuf = new java.lang.ref.WeakReference<>(v);
                    if (v != this) { andere = v; v.removeCallbacks(wegAndere); v.postDelayed(wegAndere, HINWEIS_MS + 20 - (jetzt - meldungSeit)); }
                    return meldung;
                }
            }
            // Wie bei Punkt: keine Tastenhinweise am unteren Rand. Nur ein laufender Vorgang („…“) zeigt den pulsierenden Punkt.
            return hint != null && hint.endsWith("…") ? hint : null;
        }

        /** Hinweis erneut kurz einblenden (z. B. bei Tastendruck, der nichts bewirkt). */
        public void hinweisZeigen() { if (tastenhilfe) { gezeigt = null; invalidate(); } }

        // ---------- Unterzeile der ausgewaehlten Zeile: bis zu zwei Zeilen, der Rest laeuft langsam durch ----------
        private String laufText; // Text, fuer den das Lauflicht gerade gilt
        private float laufX;
        private int laufRunden;
        private long laufSeit;
        private static final float LAUF_PX_S = Lauftext.PX_S, LAUF_LUECKE = Lauftext.LUECKE;
        private static final long LAUF_PAUSE = Lauftext.PAUSE, LAUF_TAKT = Lauftext.TAKT;
        private final Runnable lauf = this::invalidate;

        private void laufNeu() { laufText = null; laufX = 0; laufRunden = 0; titelLauf.neu(); removeCallbacks(lauf); }

        private final Lauftext titelLauf = new Lauftext();
        private void titel(Canvas c, String s, float x, float y, float b) { titelLauf.zeichne(c, p, s, x, y, b, k, wach(), this, lauf); }

        /** Punkt mit Radius r in einer eigenen Farbe, 8 hinter dem Textende x. */
        private void farbpunkt(Canvas c, float x, float mitte, float r, int farbe) {
            int alt = p.getColor(); p.setColor(farbe); c.drawCircle(x + 8 * k + r, mitte, r, p); p.setColor(alt);
        }

        /** Bildschirm an und Liste sichtbar? Sonst steht das Lauflicht (spart Akku). */
        private boolean wach() {
            if (getWindowVisibility() != VISIBLE || !isShown()) return false;
            try { return ((android.os.PowerManager) getContext().getSystemService(Context.POWER_SERVICE)).isInteractive(); }
            catch (Exception e) { return false; }
        }

        private static String[] zeilen(Paint p, String s, float b) { return zweiZeilen(p, s, b); }

        private int subZeilen(float w) {
            Item cur = current();
            if (cur == null || cur.sub == null || cur.sub.isEmpty()) return 0;
            Paint q = new Paint(p);
            q.setTextSize(ROW_T * k);
            return zeilen(q, cur.sub, w - ROW_X - 6).length;
        }

        private void kopfzeile(Canvas c, Item it, float w, float y) {
            p.setTextSize(ROW_T * k); p.setColor(FG);
            float x = FOCUS_X + 3 * k;
            if (it.pfeil != 0) { pfeil(c, p, x, y, 12 * k, k, it.pfeil); x += 22 * k; }
            if (it.richtung != 0) { Zeichen.richtung(c, p, x, y, 16 * k, k, it.richtung); x += 25 * k; }
            String t = fit(p, it.ueber, w - x - 52 * k);
            c.drawText(t, x, y, p); x += p.measureText(t) + 8 * k;
            if (it.kreis > 0) Zeichen.kreis(c, p, x, y, it.kreis, k);
        }

        private void unterzeile(Canvas c, String sub, float w, float y) {
            p.setTextSize(ROW_T * k); p.setColor(DIM);   // wie bei Punkt: die zweite Zeile ist eine gewoehnliche Zeile, keine Kleinschrift
            float b = w - ROW_X - 6;
            String[] z = zeilen(p, sub, b);
            c.drawText(z[0], ROW_X, y + 40 * k, p);
            if (z.length < 2) return;
            float y2 = y + 72 * k, tw = p.measureText(z[1]);
            if (tw <= b) { c.drawText(z[1], ROW_X, y2, p); return; }
            // zu lang auch fuer zwei Zeilen: zweite Zeile laeuft langsam nach links, zweimal, dann Ruhe am Anfang
            if (!sub.equals(laufText)) { laufText = sub; laufX = 0; laufRunden = 0; laufSeit = android.os.SystemClock.uptimeMillis() + LAUF_PAUSE; }
            long jetzt = android.os.SystemClock.uptimeMillis();
            boolean laeuft = laufRunden < 2 && wach();
            if (laeuft && jetzt > laufSeit) {
                laufX += LAUF_PX_S * k * Math.min(200, jetzt - laufSeit) / 1000f;
                laufSeit = jetzt;
                if (laufX >= tw + LAUF_LUECKE * k) { laufX = 0; laufRunden++; laufSeit = jetzt + LAUF_PAUSE; }
            }
            c.save();
            c.clipRect(ROW_X, y2 - 24 * k, ROW_X + b, y2 + 8 * k);
            c.drawText(z[1], ROW_X - laufX, y2, p);
            if (laufX > 0) c.drawText(z[1], ROW_X - laufX + tw + LAUF_LUECKE * k, y2, p);
            c.restore();
            removeCallbacks(lauf);
            if (laufRunden < 2 && laeuft) postDelayed(lauf, jetzt < laufSeit ? laufSeit - jetzt : LAUF_TAKT);
        }

        @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) invalidate(); else removeCallbacks(lauf); }
        @Override protected void onDetachedFromWindow() { removeCallbacks(lauf); super.onDetachedFromWindow(); }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(frage != null ? 0xff343434 : grund == SCHWARZ ? schwarz() : grund == 0 ? BG : grund);
            float w = getWidth();
            float top = (kopf(getHeight() / k) + versatz) * k + shift * ROW_H * k;
            String zeile = zeile(this);
            if (zeile != null && !zeile.endsWith("…")) {
                // Wie bei Punkt: eine Meldung steht kurz allein und mittig auf dem Bildschirm, nicht als Kleinschrift am Rand
                mittig(c, p, w, getHeight(), k, zeile, FG);
                return;
            }
            if (items.isEmpty() && leer != null && zeile == null) {
                mittig(c, p, w, getHeight(), k, leer, DIM);
                return;
            }
            boolean hasHint = zeile != null;
            boolean hoch = false;   // keine Fusszeile: Punkts Bildschirme sind unten leer
            c.save();
            // Mit Hinweiszeile enden die Listenzeilen sauber darueber (keine Ueberlappung am unteren Rand)
            if (hasHint || hoch) c.clipRect(0, 0, w, getHeight() - 22 * k);
            Item gew = current();
            float hochUeber = gew != null && gew.ueber != null ? ROW_H * k : 0;   // Platz fuer die Zeile ueber der Auswahl
            boolean linie = trenner > 0 && trenner <= items.size();
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                float y;
                if (i == sel) {
                    y = top + FOCUS_H * k * 0.74f;
                    p.setTextSize(FOCUS_T * k); p.setColor(FG);
                    if (it.haken != 0) haken(c, p, w, y - 14 * k, it.haken, k);
                    if (it.wiedergabe != 0) Zeichen.wiedergabe(c, p, w - 13 * k - Zeichen.wiedergabeBreite(ROW_T * k), y - 6 * k, ROW_T * k, it.wiedergabe == 1);
                    float tb = w - FOCUS_X - 6 - (it.haken != 0 || it.wiedergabe != 0 ? 36 * k : 0) - (it.farbpunkt != 0 ? 20 * k : 0);
                    if (!it.feld) titel(c, it.text, FOCUS_X, y, tb);
                    if (it.farbpunkt != 0) farbpunkt(c, FOCUS_X + Math.min(p.measureText(it.text), tb), y - FOCUS_T * k * 0.33f, 6 * k, it.farbpunkt);
                    if (it.sub != null && !it.sub.isEmpty()) unterzeile(c, it.sub, w, y);
                    if (it.ueber != null) kopfzeile(c, it, w, y - 47 * k);
                    String kz = frage != null ? frage : ueberschrift;
                    if (kz != null) { p.setTextSize(ROW_T * k); p.setColor(FG); c.drawText(fit(p, kz, w - 2 * FOCUS_X - 3 * k), FOCUS_X + 3 * k, y - 47 * k, p); }
                    continue;
                }
                float subExtra = subZeilen(w) * ROW_H * k;
                int j = i < sel && imKreis() ? i + items.size() : i;   // ueber der Auswahl steht nur der Titel: Vorherige hinten anstellen
                if (j < sel) y = top - hochUeber - (sel - i) * ROW_H * k + ROW_H * k * 0.72f;
                else y = top + FOCUS_H * k + subExtra + (j - sel - 1) * ROW_H * k + ROW_H * k * 0.78f;
                if (linie && i < trenner && sel >= trenner) y -= LINIE_H * k;   // die Linie hat wie bei Punkt eigenen Platz
                if (linie && i >= trenner && sel < trenner) y += LINIE_H * k;
                if (y < -ROW_H || y > getHeight() + ROW_H) continue;
                if (hasHint && y + 7 * k > getHeight() - 22 * k) continue;   // wie bei Punkt: Zeilen laufen am unteren Rand angeschnitten aus
                p.setTextSize(ROW_T * k); p.setColor(DIM);
                if (obenFrei > 0 && j < sel && y - ROW_T * k * 0.8f < obenFrei * k) continue; // nichts unter die Kopfzeile der App
                if (!MP02 && j < sel && y - ROW_T * k * 0.8f < 0) continue; // keine oben angeschnittene Zeile direkt unter dem Statusbalken
                if (!MP02 && j > sel && y + ROW_T * k * 0.25f > getHeight()) continue; // und keine unten angeschnittene (Unterlaengen)
                float x0 = ROW_X, platz = w - ROW_X - 6;
                if (it.pfeil != 0) { pfeil(c, p, ROW_X, y, 12 * k, k, it.pfeil); x0 += 20 * k; platz -= 20 * k; }
                if (it.richtung != 0) { Zeichen.richtung(c, p, ROW_X, y, 16 * k, k, it.richtung); x0 += 25 * k; platz -= 25 * k; }
                if (it.rechts != null) { float rw = p.measureText(it.rechts); c.drawText(it.rechts, w - 6 * k - rw, y, p); platz -= rw + 12 * k; }
                boolean skala = it.punkte >= 0 && mitPunkten;   // sonst steht der Wert als Text da
                if (skala) {
                    float pb = Zeichen.punkteBreite(it.punkteMax, 3 * k, 9 * k);
                    Zeichen.punkte(c, p, w - 6 * k - pb, y - ROW_T * k * 0.3f, it.punkte, it.punkteMax, 3 * k, 9 * k); platz -= pb + 12 * k;
                }
                if (it.haken != 0) { haken(c, p, w, y - 8 * k, it.haken, k); platz -= 36 * k; }
                if (it.wiedergabe != 0) { Zeichen.wiedergabe(c, p, w - 13 * k - Zeichen.wiedergabeBreite(ROW_T * k), y, ROW_T * k, it.wiedergabe == 1); platz -= 36 * k; }
                if (it.farbpunkt != 0) platz -= 17 * k;
                String t = it.ruhe != null ? it.ruhe : it.zustand && it.ueber != null ? it.ueber : it.zusammen && it.ueber != null ? it.ueber + " " + it.text : it.text;
                if (it.zusammen && it.kurz != null && (skala || p.measureText(t) > platz)) t = it.kurz;   // lieber ohne Wert als mit abgeschnittenem
                t = fit(p, t, platz);
                c.drawText(t, x0, y, p);
                if (it.farbpunkt != 0) farbpunkt(c, x0 + p.measureText(t), y - ROW_T * k * 0.33f, 4.5f * k, it.farbpunkt);
            }
            if (linie) {
                int t = trenner - 1; // Linie unter diesem Eintrag
                float subExtra = subZeilen(w) * ROW_H * k, unten;
                if (t == sel) unten = top + FOCUS_H * k + subExtra;
                else if (t < sel) unten = top - hochUeber - LINIE_H * k - (sel - t - 1) * ROW_H * k;
                else unten = top + FOCUS_H * k + subExtra + (t - sel) * ROW_H * k;
                unten += (t == sel ? 10 : 13) * k;
                p.setColor(0xff989898);   // Farbe und Platz am MP02 gemessen (Weltuhr) und am Original im Simulator (Weckerliste)
                c.drawRect(ROW_X, unten, w - ROW_X, unten + Math.max(1, k), p);
            }
            c.restore();
            if (hasHint && zeile.endsWith("…")) {
                // Laufender Vorgang: kein Erklaertext, nur der pulsierende Punkt (wie beim Start des Telefons)
                pulsUnten(c, p, this, k);
            } else if (hasHint) {
                p.setTextSize(14 * k); p.setColor(DIM);
                float hw = p.measureText(zeile);
                c.drawText(fit(p, zeile, w - 10), hoch ? FOCUS_X : Math.max(5, (w - hw) / 2), getHeight() - 5 * k, p);
            } else if (hoch) fuss(c, this, p, k, uhrzeit(getContext()), akku(getContext()));
        }
    }

    /** Auswahlkreis rechts in der Zeile (siehe Zeichen.haken). */
    static void haken(Canvas c, Paint p, float w, float mitte, int art, float k) { Zeichen.haken(c, p, w, mitte, art, k); }

    /** Schwarz wie Punkts Uhr-Eingaben und Stoppuhr (am MP02 gemessen). */
    public static final int SCHWARZ = 0xff000000;
    /** Schwarz nur auf dem MP02 (dort randlos); andere Telefone behalten den Grund des Fensters, sonst stuende ein schwarzes Feld im Rahmen. */
    public static int schwarz() { return MP02 ? SCHWARZ : BG; }

    /**
     * Laufende Zeit wie Punkts Stoppuhr und Timer (am MP02 gemessen): schwarzer Grund, Zeit 77 gross, waagrecht mittig,
     * Grundlinie 138; darunter grau eine gewoehnliche Zeile (24, ab 30, Grundlinie 176), z. B. „Zuruecksetzen“ oder „Aufnahme“.
     * Mit punkt = true steht links vor der Zeile der Zustandspunkt in der Signalfarbe (laeuft, nimmt auf).
     * Andere Telefone: auf die Ankerlinie gerueckt (tiefer()).
     */
    public static void zeit(Canvas c, View v, Paint p, float k, String zeit, String unten, boolean punkt) {
        c.drawColor(schwarz());
        float d = tiefer(v, k), g = 77 * k, w = v.getWidth();
        p.setTextSize(g);
        while (p.measureText(zeit) > w - 2 * FOCUS_X * k && g > 30 * k) { g -= 2 * k; p.setTextSize(g); }
        p.setColor(FG);
        c.drawText(zeit, (w - p.measureText(zeit)) / 2, 138 * k + d, p);
        if (unten != null && !unten.isEmpty()) {
            // wie die Beschriftung unter Punkts Timer („Std. Min. Sek.“): mittig unter der Zeit, Grundlinie 176
            p.setTextSize(ROW_T * k); p.setColor(DIM);
            String u = fit(p, unten, w - 2 * ROW_X * k);
            float uw = p.measureText(u), ux = (w - uw) / 2;
            c.drawText(u, ux, 176 * k + d, p);
            if (punkt) zustand(c, p, ux - 15 * k, 176 * k + d, ROW_T * k, k);
        }
    }

    /** Der pulsierende Punkt: Zeichen fuer „arbeitet“ (siehe Zeichen.puls). Aufrufer zeichnet alle 50 ms neu. */
    public static void puls(Canvas c, Paint p, float x, float y, float k) { Zeichen.puls(c, p, x, y, k); }

    /** Laufender Vorgang in einer eigenen Ansicht: der Puls unten in der Mitte, wie in Punkt.Liste; zeichnet v alle 50 ms neu. */
    public static void pulsUnten(Canvas c, Paint p, View v, float k) {
        puls(c, p, v.getWidth() / 2f, v.getHeight() - 11 * k, k);
        v.postInvalidateDelayed(50);
    }

    /**
     * Text allein und mittig auf dem Bildschirm, hoechstens zwei Zeilen (24): mit FG die Meldung, mit DIM die leere Liste.
     * Fuer eigene Ansichten; Punkt.Liste zeichnet so status() und leer. Den Grund malt der Aufrufer.
     */
    public static void mittig(Canvas c, Paint p, float w, float h, float k, String s, int farbe) {
        p.setTextSize(ROW_T * k); p.setColor(farbe);
        String[] z = zweiZeilen(p, s, w - 2 * ROW_X);
        float y0 = h / 2f - (z.length - 1) * ROW_H * k / 2f + ROW_T * k * 0.35f;
        for (int i = 0; i < z.length; i++) { String t = fit(p, z[i], w - 2 * FOCUS_X); c.drawText(t, (w - p.measureText(t)) / 2, y0 + i * ROW_H * k, p); }
    }

    /** Kurze Meldung im Punkt-Look (statt Androids grauer Blase): wie Punkts Meldung allein und mittig, 24 weiss, ganzer Bildschirm. */
    public static void toast(Context c, CharSequence text) {
        // Im eigenen Bildschirm die eine Meldung aller Apps: gleiche Dauer, der naechste Druck nimmt sie weg. Verlaesst die
        // App den Bildschirm, traegt Seite sie als Fenster weiter (toastFenster).
        if (c instanceof Seite && ((Seite) c).meldetSelbst()) { Meldung.zeige((Seite) c, text, true); return; }
        toastFenster(c, text);
    }

    /** Die Meldung als eigenes Fenster ueber allem: fuer Dienste und fuer Bildschirme, die gerade gehen. */
    public static void toastFenster(Context c, CharSequence text) {
        try {
            float k = scale(c);
            android.widget.TextView v = new android.widget.TextView(c);
            v.setText(text); v.setTextColor(FG); v.setBackgroundColor(BG); v.setTypeface(FONT);
            v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ROW_T * k);
            v.setPadding((int) (ROW_X * k), 0, (int) (ROW_X * k), 0);
            v.setGravity(android.view.Gravity.CENTER);
            fenster(c, v, android.widget.Toast.LENGTH_LONG);   // 3,5 s, nah an den vier Sekunden der Meldung im Bildschirm
        } catch (Exception ignored) { }
    }

    /** Punkts Bestaetigung mit dem Haken als eigenes Fenster: „Gespeichert“, wenn der Bildschirm danach gleich geht. */
    public static void hakenFenster(Context c, CharSequence text) {
        try {
            Bestaetigung b = new Bestaetigung(c);
            b.zeige(text.toString());
            fenster(c, b, android.widget.Toast.LENGTH_SHORT);   // 2 s wie die Bestaetigung
        } catch (Exception ignored) { }
    }

    private static void fenster(Context c, View v, int dauer) {
        android.widget.Toast t = new android.widget.Toast(c.getApplicationContext());
        t.setView(v); t.setDuration(dauer);
        t.setGravity(android.view.Gravity.FILL, 0, 0);
        try {   // sonst bleibt oben ein Streifen in Hoehe der Statusleiste frei, in dem die Seite darunter durchscheint
            ((android.view.WindowManager.LayoutParams) android.widget.Toast.class.getMethod("getWindowParams").invoke(t)).flags |= android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN;
        } catch (Exception ignored) { }
        t.show();
    }
}
