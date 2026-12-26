package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Fortschritt;
import de.schlenstedt.mp02.ui.GrosseZahl;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Einstellungen im Stil des Punkt-Menues. Punkt schaltet die markierte Zeile um oder oeffnet eine Auswahl.
 * Hauptseite wie Punkts Einstellungen; eigene Seiten: Anzeige, Toene (mit Ruhemodus und Wecker), Apps,
 * Sprache und Eingabe, Anrufe. Zurueck fuehrt eine Seite hoch. Gespeichert wird sofort.
 * Bauteile aus common/: Wertzeilen (Item.zusammen), Punktskala (Item.punkte und Fortschritt), grosse Zahl (Uhrzeit),
 * Menuetitel und Auswahlkreis in Auswahllisten, Rueckfrage (Liste.fragen), Farbpunkte (Item.farbpunkt).
 */
public class Einstellungen extends de.schlenstedt.mp02.ui.Seite {
    static final String RUHE_FAV = "ruhe_nur_favoriten", OHR = "ohr", LADEN = "ladehinweis", HELL_AUTO = "hell_auto", LAUT_PFEILE = "laut_pfeile";

    static SharedPreferences p(Context c) { return c.getSharedPreferences("einst", Context.MODE_PRIVATE); }
    static boolean get(Context c, String k) { return p(c).getBoolean(k, !k.equals(RUHE_FAV) && !k.equals(HELL_AUTO) && !k.equals(Annehmen.HEBEN) && !k.equals(LAUT_PFEILE)); }

    static final int HAUPT = 0, ANZEIGE = 1, TOENE = 2, WECKER = 3, EINGABE = 4, TELEFON = 5, APPS = 6, AUSWAHL = 7, FRAGE = 8;

    Punkt.Liste liste;
    int seite = HAUPT;
    /** Weg zurueck: je Ebene die Seite und die gewaehlte Zeile. */
    final ArrayDeque<int[]> weg = new ArrayDeque<>();
    // Auswahlliste: Titel weiss darueber, Werte untereinander, der geltende hat den gefuellten Kreis; Punkt uebernimmt, Zurueck verwirft
    String wahlKey, wahlName; String[] wahlWerte; int wahlJetzt;
    // Bildschirme statt Liste: Stufe (Helligkeit, Waerme) als Punktskala oder wie Punkt als grosse Zahl, und Uhrzeit (Hell ab, Dunkel ab)
    Fortschritt skala; GrosseZahl stufe; String skalaKey; int skalaWert;
    GrosseZahl uhr; String uhrKey, uhrName; int uhrMin;
    List<String[]> apps;   // Name, Paket

    /**
     * Wertzeile wie in Punkts Einstellungen (Item.zusammen): ungewaehlt „Name Wert“ in einer Zeile, gewaehlt
     * steht der Name klein ueber dem Wert. Passt beides nicht in eine Zeile, steht ungewaehlt nur der Name. Was im Wert nach „ · “ folgt, erscheint nur gewaehlt als zweite Zeile.
     */
    static Punkt.Item wert(String name, String wert, Object tag) {
        int i = wert.indexOf(" · ");
        Punkt.Item it = new Punkt.Item(i < 0 ? wert : wert.substring(0, i), i < 0 ? null : wert.substring(i + 3), tag);
        it.ueber = name;
        it.zusammen = true;
        it.kurz = name;
        return it;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        liste.grund = Punkt.SCHWARZ;   // Punkts Einstellungen: rein schwarz (am MP02 gemessen)
        setContentView(liste);
        if (b != null && b.containsKey("seite")) {   // z. B. nach dem Wechsel der Sprache: dieselbe Seite, dieselbe Zeile
            seite = b.getInt("seite");
            int[] w = b.getIntArray("weg");
            for (int i = 0; w != null && i + 1 < w.length; i += 2) weg.addLast(new int[]{w[i], w[i + 1]});
            fill(b.getInt("zeile"));
        }
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        List<int[]> w = new ArrayList<>(weg);   // oben zuerst
        int s = seite, z = liste.selected();
        if ((s == AUSWAHL || s == FRAGE) && !w.isEmpty()) { s = w.get(0)[0]; z = w.get(0)[1]; w.remove(0); }   // offene Auswahl: die Seite darunter
        int[] f = new int[w.size() * 2];
        for (int i = 0; i < w.size(); i++) { f[2 * i] = w.get(i)[0]; f[2 * i + 1] = w.get(i)[1]; }
        b.putInt("seite", s); b.putInt("zeile", z); b.putIntArray("weg", f);
    }

    int gezeigt = -1;   // Seite, die gerade steht: ein neuer Wert frischt sie auf, statt sie hereinzuschieben

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        if (skalaKey == null && uhrKey == null) fill(liste.selected());
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(kabel, f);
    }

    /** „Jetzt voll laden“ gibt es nur am Kabel: beim An- und Abstecken neu aufbauen (kurz warten, bis der Ladedienst nachgezogen hat). */
    private final Runnable kabelNeu = () -> { if (seite == ANZEIGE && skalaKey == null && uhrKey == null) fill(liste.selected()); };
    private final android.content.BroadcastReceiver kabel = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) { liste.removeCallbacks(kabelNeu); liste.postDelayed(kabelNeu, 800); }
    };

    /** Verlassen mitten in einer Vorschau (Start-Taste, Bildschirm aus): nicht uebernommene Farben und Waerme zuruecknehmen. */
    @Override protected void onPause() {
        super.onPause();
        unregisterReceiver(kabel); liste.removeCallbacks(kabelNeu);
        if (seite == AUSWAHL && "farbe".equals(wahlKey)) { Farbe.vorschau(this, wahlJetzt); zurueck(); }
        if ("waerme".equals(skalaKey)) skalaEnde();
    }

    String an(boolean b) { return getString(b ? R.string.on : R.string.off); }

    void fill(int sel) {
        if (seite == FRAGE) { gezeigt = seite; liste.fragen(getString(R.string.backup_sms_question), getString(R.string.no), getString(R.string.yes)); return; }
        List<Punkt.Item> it = new ArrayList<>();
        if (seite == HAUPT) {
            // Aufbau wie Punkts Einstellungen; eigene Seiten dazwischen, Punkts Seiten oeffnen direkt
            it.add(new Punkt.Item(getString(R.string.og_network), null, "og:Settings$NetworkDashboardActivity"));
            it.add(new Punkt.Item(getString(R.string.og_datetime), null, "og:Settings$DatetimeDashboardActivity"));
            it.add(new Punkt.Item(getString(R.string.display), null, "s:" + ANZEIGE));
            it.add(new Punkt.Item(getString(R.string.sounds), null, "s:" + TOENE));
            it.add(new Punkt.Item(getString(R.string.og_apps), null, "s:" + APPS));
            it.add(new Punkt.Item(getString(R.string.language_input), null, "s:" + EINGABE));
            it.add(new Punkt.Item(getString(R.string.calls), null, "s:" + TELEFON));
            it.add(new Punkt.Item(getString(R.string.og_voicemail), null, "og:MpVoicemailSettingsActivity"));
            it.add(new Punkt.Item(getString(R.string.og_security), null, "og:Settings$SecurityDashboardActivity"));
            it.add(new Punkt.Item(getString(R.string.og_developer), null, "og:Settings$DevelopmentSettingsActivity"));
            it.add(new Punkt.Item(getString(R.string.og_about), null, "og:Settings$AboutDashboardActivity"));
            it.add(new Punkt.Item(getString(R.string.og_reset), null, "og:Settings$MpResetDashboardActivity"));
        } else if (seite == ANZEIGE) {
            boolean auto = get(this, HELL_AUTO);
            int wm = Warm.modus(this);
            Punkt.Item h = wert(getString(R.string.brightness), getString(R.string.brightness_of_10, hell()), "hell");
            h.punkte = hell(); h.punkteMax = Hell.STUFE.length;
            it.add(h);
            it.add(wert(getString(R.string.brightness_by_time), an(auto), HELL_AUTO));
            it.add(wert(getString(R.string.warm_light), getResources().getStringArray(R.array.warm_modi)[wm], Warm.MODUS));
            if (wm != 0) {
                Punkt.Item w = wert(getString(R.string.warmth), getString(R.string.brightness_of_10, Warm.stufe(this)), "waerme");
                w.punkte = Warm.stufe(this); w.punkteMax = Warm.MAX;
                it.add(w);
            }
            if (auto || wm == 2) {   // Tag und Nacht gelten fuer beides
                it.add(wert(getString(R.string.day_night), getResources().getStringArray(R.array.day_night_modes)[Hell.modus(this)], Hell.MODUS));
                if (Hell.modus(this) == 1) {
                    it.add(wert(getString(R.string.bright_from), Hell.uhr(this, Hell.tagAb(this)), Hell.TAG_AB));
                    it.add(wert(getString(R.string.dim_from), Hell.uhr(this, Hell.nachtAb(this)), Hell.NACHT_AB));
                }
            }
            it.add(wert(getString(R.string.screen_off_after), getString(R.string.seconds, zeit() / 1000), "zeit"));
            it.add(wert(getString(R.string.colors), getResources().getStringArray(R.array.farbe_namen)[Farbe.modus(this)], "farbe"));
            it.add(wert(getString(R.string.design), getResources().getStringArray(R.array.design_names)[Punkt.mitPunkten() ? 1 : 0], Punkt.GESTALTUNG));
            Punkt.Item farbig = wert(getString(R.string.signal_color), getResources().getStringArray(R.array.akzent_namen)[akzent()], "akzent");
            farbig.farbpunkt = Punkt.AKZENTE[akzent()];
            it.add(farbig);
            if (Laden.da(this)) {
                it.add(wert(getString(R.string.charging), getResources().getStringArray(R.array.charging_modes)[Laden.schonend(this) ? 0 : 1], Laden.SCHONEND));
                if (Laden.schonend(this) && Laden.amKabel(this))
                    it.add(wert(getString(R.string.charge_full_now), an(Laden.glob(this, Laden.EINMAL) == 1), Laden.EINMAL));
            } else it.add(wert(getString(R.string.charge_hint), an(get(this, LADEN)), LADEN));
            it.add(wert(getString(R.string.battery_log), an(AkkuBuch.an(this)), AkkuBuch.AN));
            it.add(wert(getString(R.string.radio_log), an(FunkBuch.an(this)), FunkBuch.AN));
            if (!Punkt.MP02) it.add(wert(getString(R.string.idle_screen), getResources().getStringArray(R.array.idle_modes)[Math.max(0, Math.min(3, Punkt.ruheHinweise(this)))], Punkt.RUHE_HINWEISE));
        } else if (seite == TOENE) {   // wie in allen Seiten: erst Punkts Eintraege, darunter unsere
            it.add(new Punkt.Item(getString(R.string.og_sounds), null, "og:Settings$SoundSettingsActivity"));
            it.add(wert(getString(R.string.quiet_mode), Ruhe.on(this) ? getString(R.string.on) : getString(R.string.off), "ruhe"));
            it.add(new Punkt.Item(getString(R.string.alarms), null, "s:" + WECKER));
            it.add(wert(getString(R.string.silent_in_status_menu), getString(sys("vibrate_when_ringing", 0) == 1 ? R.string.with_vibration : R.string.fully_silent), "lautlos"));
            it.add(wert(getString(R.string.menu_sounds), sys("sound_effects_enabled", 1) == 1 ? getString(R.string.on) : getString(R.string.off), "menuton"));
            if (!Punkt.MP02) // Apps duerfen den Wert nicht aendern, und Punkts Tonseite hat keinen Schalter dafuer
                it.add(wert(getString(R.string.lock_sounds), an(sys("lockscreen_sounds_enabled", 1) == 1), "sperrton"));
            it.add(wert(getString(R.string.noise_filter), Punkt.rauschfilter(this) ? getString(R.string.on) : getString(R.string.off), Punkt.RAUSCHFILTER));
            if (chatDa())
                it.add(wert(getString(R.string.chat_instant), glob(LEITUNG, 1) == 1 ? getString(R.string.chat_instant_on) : getString(R.string.chat_instant_off), LEITUNG));
        } else if (seite == WECKER) {
            it.add(new Punkt.Item(getString(R.string.gentle_wake), null, "wecker_einst"));
            it.add(new Punkt.Item(getString(R.string.bedtime), null, "wecker_schlaf"));
            android.app.AlarmManager.AlarmClockInfo next = ((android.app.AlarmManager) getSystemService(ALARM_SERVICE)).getNextAlarmClock();
            boolean punktUhr = next != null && next.getShowIntent() != null && "com.android.deskclock".equals(next.getShowIntent().getCreatorPackage());
            if (punktUhr && next.getTriggerTime() - System.currentTimeMillis() < 24 * 3600000L)
                it.add(wert(getString(R.string.skip_next_alarm), new java.text.SimpleDateFormat(Punkt.stunden(this, "EEEE, HH:mm"), java.util.Locale.getDefault()).format(new java.util.Date(next.getTriggerTime())), "wecker"));
        } else if (seite == EINGABE) {
            it.add(new Punkt.Item(getString(Punkt.MP02 ? R.string.og_preferences : R.string.og_phone_settings), null, "og:Settings$PreferencesDashboardActivity"));
            it.add(wert(getString(R.string.language), getResources().getStringArray(R.array.sprachen)[Sprache.aktuell()], "sprache"));
            it.add(new Punkt.Item(getString(R.string.backup_sms), null, "sms"));
            if (chatDa()) it.add(wert(getString(R.string.sms_server), getString(glob(SMS_SERVER, 0) == 1 ? R.string.on : R.string.off), SMS_SERVER));
            if (chatDa()) it.add(wert(getString(R.string.report_home), zuhause().isEmpty() ? getString(R.string.off) : zuhause(), ZUHAUSE));
        } else if (seite == TELEFON) {
            it.add(new Punkt.Item(getString(Punkt.MP02 ? R.string.og_calls : R.string.og_phone_settings), null, "og:Settings$CallsDashboardActivity"));
            it.add(wert(getString(R.string.ring_in_quiet_mode), getString(get(this, RUHE_FAV) ? R.string.only_favorites_repeaters : R.string.all_calls_sms), RUHE_FAV));
            it.add(wert(getString(R.string.lift_to_answer), get(this, Annehmen.HEBEN) ? getString(R.string.on) : getString(R.string.off), Annehmen.HEBEN));
            it.add(wert(getString(R.string.updown_in_call), getString(get(this, LAUT_PFEILE) ? R.string.volume : R.string.like_punkt), LAUT_PFEILE));
            it.add(wert(getString(R.string.screen_at_ear), get(this, OHR) ? getString(R.string.on) : getString(R.string.off), OHR));
        } else if (seite == APPS) {
            if (apps == null) apps = appsLaden();
            for (String[] a : apps) {
                boolean gleich = false;   // gleicher Name zweimal (Punkts App und die eigene): Paket als zweite Zeile
                for (String[] b : apps) if (b != a && b[0].equals(a[0])) gleich = true;
                it.add(new Punkt.Item(a[0], gleich ? a[1] : null, "app:" + a[1]));
            }
            it.add(new Punkt.Item(getString(R.string.all_apps), null, "alleapps"));
        } else if (seite == AUSWAHL) {
            for (int i = 0; i < wahlWerte.length; i++) {
                Punkt.Item w = new Punkt.Item(wahlWerte[i], null, "w" + i);
                w.haken = i == wahlJetzt ? 2 : 1;   // gefuellter Kreis = geltender Wert, Ring = die anderen
                if ("akzent".equals(wahlKey)) w.farbpunkt = Punkt.AKZENTE[i];
                it.add(w);
            }
        }
        // Farbauswahl zeigt die Farben, die sie waehlt (Punkt-Gruen sonst nicht zu sehen); sonst schwarz wie bei Punkt
        liste.grund = seite == AUSWAHL && "farbe".equals(wahlKey) ? 0 : Punkt.SCHWARZ;
        sel = Math.max(0, Math.min(sel, it.size() - 1));
        if (seite == gezeigt) liste.auffrischen(it, sel); else liste.set(it, sel);
        gezeigt = seite;
        if (seite == AUSWAHL) liste.ueberschrift = wahlName;   // Menuetitel ueber der Auswahl
        liste.invalidate();
    }

    /** Apps mit Eintrag im Menue, nach Namen. */
    List<String[]> appsLaden() {
        List<String[]> r = new ArrayList<>();
        try {
            for (ResolveInfo ri : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                String pkg = ri.activityInfo.packageName;
                boolean doppelt = false;
                for (String[] a : r) if (a[1].equals(pkg)) doppelt = true;
                if (!doppelt) r.add(new String[]{String.valueOf(ri.loadLabel(getPackageManager())), pkg});
            }
        } catch (Exception ignored) { }
        final java.text.Collator col = java.text.Collator.getInstance();
        Collections.sort(r, (a, b) -> col.compare(a[0], b[0]));
        return r;
    }

    // ---------- Navigation ----------

    void oeffne(int neu) { weg.push(new int[]{seite, liste.selected()}); seite = neu; if (neu == APPS) apps = null; fill(0); }

    void zurueck() {
        if (weg.isEmpty()) { finish(); return; }
        int[] z = weg.pop();
        seite = z[0];
        fill(z[1]);
    }

    // ---------- Helligkeit, Waerme, Uhrzeit ----------

    int hell() { return Hell.stufe(this); }

    /** Von Hand gewaehlte Stufe gilt bei „Nach Tageszeit“ als Tagesstufe. */
    void hell(int d) {
        int s = Math.max(1, Math.min(Hell.STUFE.length, hell() + d));
        Hell.setze(this, s);
        if (!get(this, HELL_AUTO) || Hell.istTag(this)) Hell.tagStufe(this, s);
        if (hell() != s) liste.status(getString(R.string.no_brightness_permission));
    }

    /** Stufe als ganzer Bildschirm (DESIGN.md, Regeln 6 und 7): hoch/rechts heller (waermer), runter/links dunkler, wirkt sofort. */
    void skalaZeigen(String key) {
        skalaKey = key;
        skalaWert = key.equals("hell") ? hell() : Warm.stufe(this);
        if (skala == null) { skala = new Fortschritt(this); stufe = new GrosseZahl(this); }
        setContentView(Punkt.mitPunkten() ? skala : stufe);
        if (key.equals("waerme")) Warm.vorschau(this, skalaWert);
        skalaNeu();
    }

    void skalaNeu() {
        String name = getString(skalaKey.equals("hell") ? R.string.brightness : R.string.warmth);
        skala.zeige(name, skalaWert, 10, getString(R.string.brightness_of_10, skalaWert), false);
        stufe.zeige(String.valueOf(skalaWert), name, false);
    }

    void skalaSchritt(int d) {
        int n = Math.max(1, Math.min(10, skalaWert + d));
        if (n == skalaWert) return;
        skalaWert = n;
        if (skalaKey.equals("hell")) hell(n - hell());
        else { Warm.stufe(this, n); Warm.vorschau(this, n); }
        skalaNeu();
    }

    void skalaEnde() {
        if ("waerme".equals(skalaKey)) Warm.auto(this);   // „abends und nachts“: tags wieder aus
        skalaKey = null;
        setContentView(liste);
        fill(liste.selected());
    }

    /** Uhrzeit als grosse Zahl: hoch/rechts 15 Minuten spaeter, runter/links frueher; Punkt uebernimmt, Zurueck verwirft. */
    void uhrZeigen(String key, String name) {
        uhrKey = key; uhrName = name;
        uhrMin = key.equals(Hell.TAG_AB) ? Hell.tagAb(this) : Hell.nachtAb(this);
        if (uhr == null) uhr = new GrosseZahl(this);
        setContentView(uhr);
        uhr.zeige(Hell.uhr(this, uhrMin), uhrName, false);
    }

    void uhrEnde(boolean speichern) {
        if (speichern) { p(this).edit().putInt(uhrKey, uhrMin).apply(); Hell.auto(this); Warm.auto(this); }
        uhrKey = null;
        setContentView(liste);
        fill(liste.selected());
    }

    // ---------- Systemwerte ----------

    /** Bildschirmzeit direkt setzen (Punkts eigene Einstellung zeigt bei manchen Werten falsch „Nie“). Kurz spart Akku. */
    static final int[] ZEIT = {15000, 30000, 60000, 120000};

    int zeit() { return sys(Settings.System.SCREEN_OFF_TIMEOUT, 30000); }

    static final String SMS_SERVER = "mp02_sms_server"; // Nachrichten: SMS auf dem eigenen Server ablegen (Sicherung.SCHALTER)
    static final String LEITUNG = "mp02_chat_leitung"; // Chat: offene Leitung (Leitung.SCHALTER)

    static final String ZUHAUSE = "mp02_zuhause"; // Chat: Name des WLANs zu Hause, leer = nicht melden (Zuhause.SCHALTER)

    String zuhause() { String s = Settings.Global.getString(getContentResolver(), ZUHAUSE); return s == null ? "" : s; }

    /** Einschalten macht das WLAN, mit dem das Telefon gerade verbunden ist, zum Zuhause. */
    void zuhauseUmschalten() {
        String neu = zuhause().isEmpty() ? de.schlenstedt.mp02.ui.WlanName.jetzt(this) : "";
        if (neu == null) { liste.status(getString(R.string.report_home_connect)); return; }
        try { Settings.Global.putString(getContentResolver(), ZUHAUSE, neu); }
        catch (Exception e) { liste.status(getString(R.string.no_permission)); return; }
        try { sendBroadcast(new Intent().setClassName("de.schlenstedt.mp02.chat", "de.schlenstedt.mp02.chat.Zuhause$Wach")); } catch (Exception ignored) { }
        fill(liste.selected());
    }

    boolean chatDa() {
        try { getPackageManager().getPackageInfo("de.schlenstedt.mp02.chat", 0); return true; } catch (Exception e) { return false; }
    }

    int glob(String k, int def) { return Settings.Global.getInt(getContentResolver(), k, def); }

    void putGlob(String k, int v) {
        try { Settings.Global.putInt(getContentResolver(), k, v); } catch (Exception ex) { liste.status(getString(R.string.no_permission)); }
    }

    int sys(String k, int def) { return Settings.System.getInt(getContentResolver(), k, def); }

    void putSys(String k, int v) {
        try { Settings.System.putInt(getContentResolver(), k, v); } catch (Exception ex) { liste.status(getString(R.string.no_permission)); }
    }

    int akzent() {
        int a = 0;
        try { a = Settings.Global.getInt(getContentResolver(), Punkt.AKZENT_KEY, 0); } catch (Exception ignored) { }
        return a < 0 || a >= Punkt.AKZENTE.length ? 0 : a;
    }

    /** Andere Telefone: Was auf dem MP02 Punkts Einstellungen oeffnet, fuehrt hier auf die eigenen Seiten (Geraet)
     *  oder, wo eine App nichts schalten darf, auf die passende Seite des Telefons. */
    void fremd(String punktSeite) {
        String s = punktSeite.contains("Network") ? "netz" : punktSeite.contains("Datetime") ? "zeit" : punktSeite.contains("Sound") ? "ton" : punktSeite.contains("About") ? "info" : null;
        try {
            if (s != null) { startActivity(new Intent(this, Geraet.class).putExtra("seite", s)); return; }
            String a = punktSeite.contains("Security") ? Settings.ACTION_SECURITY_SETTINGS
                : punktSeite.contains("Development") ? Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                : Settings.ACTION_SETTINGS;
            startActivity(new Intent(a));
        } catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { } }
    }

    // ---------- Tasten ----------

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        boolean hoch = c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean runter = c == KeyEvent.KEYCODE_DPAD_DOWN || c == KeyEvent.KEYCODE_DPAD_LEFT;
        boolean ok = c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER;
        if (skalaKey != null) {
            if (hoch || runter) { skalaSchritt(hoch ? 1 : -1); return true; }
            if (ok || c == KeyEvent.KEYCODE_BACK) { skalaEnde(); return true; }
            return super.onKeyDown(c, e);
        }
        if (uhrKey != null) {
            if (hoch || runter) { uhrMin = ((uhrMin + (hoch ? 15 : -15)) % 1440 + 1440) % 1440; uhr.zeige(Hell.uhr(this, uhrMin), uhrName, false); return true; }
            if (ok || c == KeyEvent.KEYCODE_BACK) { uhrEnde(ok); return true; }
            return super.onKeyDown(c, e);
        }
        Punkt.Item cur = liste.current();
        if ((c == KeyEvent.KEYCODE_DPAD_LEFT || c == KeyEvent.KEYCODE_DPAD_RIGHT) && cur != null && "hell".equals(cur.tag)) {
            hell(c == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            fill(liste.selected());
            return true;
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                if (liste.move(c == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1) && seite == AUSWAHL && "farbe".equals(wahlKey)) farbeZeigen(liste.selected());
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                // Rueckfrage: Eintraege ohne Tag, Auswahl 1 = Ja
                if (seite == FRAGE) { boolean ja = liste.selected() == 1; zurueck(); if (ja) smsSichern(); return true; }
                Punkt.Item it = liste.current();
                if (it == null || !(it.tag instanceof String)) return true;
                tippe((String) it.tag, it);
                return true;
            }
            case KeyEvent.KEYCODE_BACK:
                if (seite == AUSWAHL && "farbe".equals(wahlKey)) farbeZeigen(wahlJetzt);   // Vorschau verwerfen
                zurueck();
                return true;
            default: return super.onKeyDown(c, e);
        }
    }

    void tippe(String k, Punkt.Item it) {
        if (seite == AUSWAHL && k.startsWith("w")) { int i = Integer.parseInt(k.substring(1)); zurueck(); waehle(i); fill(liste.selected()); return; }
        if (k.startsWith("s:")) { oeffne(Integer.parseInt(k.substring(2))); return; }
        if (wahl(k, it)) return;
        if (k.equals("hell") || k.equals("waerme")) { skalaZeigen(k); return; }
        if (k.equals(Hell.TAG_AB) || k.equals(Hell.NACHT_AB)) { uhrZeigen(k, it.ueber); return; }
        if (k.equals("sperrton") && !Punkt.MP02) { try { startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS)); } catch (Exception ex) { liste.status(getString(R.string.common_no_access)); } return; }
        if (k.equals("sperrton")) k = "og:Settings$SoundSettingsActivity";
        if (k.startsWith("og:") && !Punkt.MP02) { fremd(k.substring(3)); return; }   // andere Telefone: eigene Seiten im Punkt-Stil
        if (k.startsWith("og:")) {   // fehlt Punkts Seite (geaendertes System), dann unsere
            try { startActivity(new Intent().setClassName("com.android.settings", "com.android.settings." + k.substring(3))); } catch (Exception ignored) { fremd(k.substring(3)); }
            return;
        }
        if (k.startsWith("app:")) {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + k.substring(4)))); }
            catch (Exception ex) { liste.status(getString(R.string.common_no_access)); }
            return;
        }
        if (k.equals("alleapps")) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)); }
            catch (Exception ex) { try { startActivity(new Intent(Settings.ACTION_APPLICATION_SETTINGS)); } catch (Exception ignored) { } }
            return;
        }
        if (k.equals("sms")) { weg.push(new int[]{seite, liste.selected()}); seite = FRAGE; fill(0); return; }
        if (k.equals("wecker")) {
            // Punkt-Uhr: naechsten Wecker einmal ueberspringen; Wiederholung bleibt bestehen
            try {
                startActivity(new Intent(android.provider.AlarmClock.ACTION_DISMISS_ALARM)
                    .putExtra(android.provider.AlarmClock.EXTRA_ALARM_SEARCH_MODE, android.provider.AlarmClock.ALARM_SEARCH_MODE_NEXT)
                    .setPackage("com.android.deskclock"));
                Ruhe.buzz(this, new long[]{0, 60, 90, 60});
            } catch (Exception ex) { liste.status(getString(R.string.clock_unreachable)); }
            liste.postDelayed(() -> fill(liste.selected()), 800);
            return;
        }
        if (k.equals("wecker_einst") || k.equals("wecker_schlaf")) {
            // „Sanft wecken“ (Vorwecken) und Schlafenszeit wohnen im Wecker: dorthin springen
            try {
                startActivity(new Intent().setComponent(new android.content.ComponentName("de.schlenstedt.mp02.wecker", "de.schlenstedt.mp02.wecker.MainActivity"))
                    .putExtra("seite", k.equals("wecker_einst") ? "einstellungen" : "schlafenszeit").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ex) { liste.status(getString(R.string.alarms_not_installed)); }
            return;
        }
        if (k.equals(ZUHAUSE)) { zuhauseUmschalten(); return; }
        if (k.equals(Laden.EINMAL)) { laden(k, Laden.glob(this, k) == 1 ? 0 : 1); fill(liste.selected()); return; }
        if (k.equals("lautlos")) putSys("vibrate_when_ringing", sys("vibrate_when_ringing", 0) == 1 ? 0 : 1);
        else if (k.equals("menuton")) putSys("sound_effects_enabled", sys("sound_effects_enabled", 1) == 1 ? 0 : 1);
        else if (k.equals(AkkuBuch.AN)) putGlob(k, AkkuBuch.an(this) ? 0 : 1);
        else if (k.equals(FunkBuch.AN)) putGlob(k, FunkBuch.an(this) ? 0 : 1);
        else if (k.equals(Punkt.RAUSCHFILTER)) putGlob(k, Punkt.rauschfilter(this) ? 0 : 1);
        else if (k.equals(Punkt.RUHE_HINWEISE)) putGlob(k, (Punkt.ruheHinweise(this) + 1) % 4);
        else if (k.equals(SMS_SERVER)) {
            putGlob(k, glob(k, 0) == 1 ? 0 : 1);
            try { sendBroadcast(new Intent().setClassName("de.schlenstedt.mp02.nachrichten", "de.schlenstedt.mp02.nachrichten.Sicherung$Wach")); } catch (Exception ignored) { }
        }
        else if (k.equals(LEITUNG)) {
            putGlob(k, glob(k, 1) == 1 ? 0 : 1);
            try { sendBroadcast(new Intent().setClassName("de.schlenstedt.mp02.chat", "de.schlenstedt.mp02.chat.Leitung$Wach")); } catch (Exception ignored) { } // sofort an-/abschalten
        }
        else if (k.equals("ruhe")) Ruhe.toggle(this);
        else {
            p(this).edit().putBoolean(k, !get(this, k)).apply();
            if (k.equals(RUHE_FAV) && Ruhe.on(this)) Ruhe.filter(this, true); // sofort wirksam
            if (k.equals(HELL_AUTO) && get(this, HELL_AUTO)) { if (Hell.istTag(this)) Hell.tagStufe(this, hell()); Hell.auto(this); }
        }
        fill(liste.selected());
    }

    void laden(String k, long v) {
        try { Laden.waehle(this, k, v); } catch (Exception ex) { liste.status(getString(R.string.no_permission)); }
    }

    void smsSichern() {
        liste.status(getString(R.string.saving));
        new Thread(() -> {
            int n = SmsSichern.run(this);
            runOnUiThread(() -> liste.status(n < 0 ? getString(R.string.backup_failed) : getString(R.string.sms_saved, n)));
        }).start();
    }

    // ---------- Auswahllisten ----------

    /** Mehrstufige Werte oeffnen eine Auswahlliste statt reihum zu schalten. */
    boolean wahl(String k, Punkt.Item cur) {
        String[] w; int jetzt;
        switch (k) {
            case "sprache": w = getResources().getStringArray(R.array.sprachen); jetzt = Sprache.aktuell(); break;
            case "farbe": w = getResources().getStringArray(R.array.farbe_namen); jetzt = Farbe.modus(this); break;
            case "akzent": w = getResources().getStringArray(R.array.akzent_namen); jetzt = akzent(); break;
            case Punkt.GESTALTUNG: w = getResources().getStringArray(R.array.design_names); jetzt = Punkt.mitPunkten() ? 1 : 0; break;
            case "zeit": w = new String[ZEIT.length]; jetzt = 0;
                for (int i = 0; i < w.length; i++) { w[i] = getString(R.string.seconds, ZEIT[i] / 1000); if (ZEIT[i] <= zeit()) jetzt = i; } break;
            case Warm.MODUS: w = getResources().getStringArray(R.array.warm_modi); jetzt = Warm.modus(this); break;
            case Laden.SCHONEND: w = getResources().getStringArray(R.array.charging_modes); jetzt = Laden.schonend(this) ? 0 : 1; break;
            case Hell.MODUS: w = getResources().getStringArray(R.array.day_night_modes); jetzt = Hell.modus(this); break;
            default: return false;
        }
        wahlName = cur != null ? cur.ueber : null;
        wahlKey = k; wahlWerte = w; wahlJetzt = jetzt;
        weg.push(new int[]{seite, liste.selected()});
        seite = AUSWAHL;
        fill(Math.max(0, Math.min(jetzt, w.length - 1)));
        return true;
    }

    /** Farben gleich beim Durchgehen der Auswahl zeigen (ohne Hintergrundbild; das kommt beim Uebernehmen). */
    void farbeZeigen(int m) {
        if (Farbe.vorschau(this, m)) { Punkt.fenster(this); liste.invalidate(); }
    }

    void waehle(int i) {
        String k = wahlKey;
        wahlKey = null;
        if (k.equals("sprache")) { if (!Sprache.setze(i)) liste.status(getString(R.string.no_permission)); }
        else if (k.equals("farbe")) { if (Farbe.setze(this, i)) Punkt.fenster(this); else liste.status(getString(R.string.no_permission)); }
        else if (k.equals("akzent")) {
            try { Settings.Global.putInt(getContentResolver(), Punkt.AKZENT_KEY, i); Punkt.farben(this); }
            catch (SecurityException se) { liste.status(getString(R.string.no_permission)); }
        }
        else if (k.equals(Punkt.GESTALTUNG)) { putGlob(k, i); Punkt.farben(this); }
        else if (k.equals(Laden.SCHONEND)) laden(k, i == 0 ? 1 : 0);
        else if (k.equals("zeit")) putSys(Settings.System.SCREEN_OFF_TIMEOUT, ZEIT[i]);
        else if (k.equals(Hell.MODUS)) { p(this).edit().putInt(k, i).apply(); Hell.auto(this); Warm.auto(this); }
        else { p(this).edit().putInt(k, i).apply(); Warm.auto(this); }
    }
}
