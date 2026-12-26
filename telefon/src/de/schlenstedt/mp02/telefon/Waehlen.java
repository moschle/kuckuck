package de.schlenstedt.mp02.telefon;

import android.content.Intent;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.Toast;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.Arrays;
import java.util.List;

/**
 * Waehlfeld wie bei Punkt: oben die Nummer gross, darunter der passende Kontakt, darunter die Auswahl
 * (Anrufen, Nachricht senden, Nummer speichern). Ab = in die Auswahl, Auf = zurueck zur Nummer.
 * Ziffern, * und #; 0 halten = +, * halten = Pause (,), # halten = Warten (;), 2–9 halten bei leerem Feld = Kurzwahl.
 * Zurueck = letzte Ziffer loeschen (halten = alles), leer = schliessen. Anruftaste oder Punkt auf der Nummer = anrufen;
 * Anruftaste bei leerem Feld holt die zuletzt gewaehlte Nummer.
 */
public class Waehlen extends de.schlenstedt.mp02.ui.Seite {
    // Feste Schluessel der Auswahl; angezeigt wird die Uebersetzung (tafel.namen)
    static final String ANRUFEN = "Anrufen", SMS = "Nachricht senden", SPEICHERN = "Nummer speichern",
        NEU = "Neuer Kontakt", VORHANDEN = "Zu Kontakt hinzufügen", LAND = "Ländervorwahl", WECKER = "Wecker stellen", TIMER = "Timer stellen";
    // wie Punkts Waehlfeld (Bogen 03_waehlen): Anrufen, Nachricht, Speichern, Laendervorwahl, Wecker stellen
    static final List<String> AUSWAHL = Arrays.asList(ANRUFEN, SMS, SPEICHERN, LAND), SICHERN = Arrays.asList(NEU, VORHANDEN);
    Tafel tafel;
    final StringBuilder nr = new StringBuilder();
    boolean sichern;
    int mitgebracht;                // Taste, mit der die Anrufliste das Waehlfeld geoeffnet hat
    int marke = -1;                 // Schreibmarke (-1 = am Ende)
    List<String> laender;           // Laenderliste offen: Eintraege "L:<Kennzahl>"
    final StringBuilder suche = new StringBuilder();

    int pos() { return marke < 0 || marke > nr.length() ? nr.length() : marke; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        ueberSperre();
        getWindow().getDecorView().setBackgroundColor(Punkt.BG);
        tafel = new Tafel(this);
        tafel.leer = getString(R.string.enter_number);
        tafel.namen.put(ANRUFEN, getString(R.string.call));
        tafel.namen.put(SMS, getString(R.string.send_message));
        tafel.namen.put(SPEICHERN, getString(R.string.save));
        tafel.namen.put(LAND, getString(R.string.add_country_code));
        tafel.namen.put(WECKER, getString(R.string.set_alarm));
        tafel.namen.put(TIMER, getString(R.string.set_timer));
        tafel.namen.put(NEU, getString(R.string.new_contact));
        tafel.namen.put(VORHANDEN, getString(R.string.add_to_contact));
        setContentView(tafel);
        erlaubnis(checkSelfPermission(android.Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED, MainActivity.RECHTE);
        absicht(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); ueberSperre(); absicht(i); }

    /** „Anruf hinzufügen“ auch bei gesperrtem Telefon, aber nur solange telefoniert wird. */
    void ueberSperre() { setShowWhenLocked(!Dienst.anrufe.isEmpty()); }

    @Override protected void onStop() { super.onStop(); ueberSperre(); }

    @Override protected void onResume() { super.onResume(); ueberSperre(); Punkt.fenster(this); tafel.klein = MainActivity.name(this, nr.toString()); tafel.invalidate(); }

    void absicht(Intent i) {
        nr.setLength(0); marke = -1; laender = null;
        sichern = false;
        if (i != null && i.getData() != null && "tel".equals(i.getData().getScheme()) && i.getData().getSchemeSpecificPart() != null)
            nr.append(i.getData().getSchemeSpecificPart().replaceAll("[^0-9+*#,;]", ""));
        int taste = i == null ? 0 : i.getIntExtra("taste", 0);
        mitgebracht = taste;
        if (taste != 0) zeichen(taste);
        neu();
    }

    /** Nummer geaendert: Kontakt suchen, Fokus zurueck auf die Nummer. */
    void neu() {
        tafel.gross = nr.toString();
        tafel.marke = pos();
        tafel.klein = MainActivity.name(this, tafel.gross);
        List<String> a = AUSWAHL;
        String n = nr.toString();
        if (!sichern && (weckzeit(n) != null || timerSek(n) > 0)) {   // wie Punkt: 3–4 Ziffern Wecker und Timer, 5–6 Ziffern nur Timer
            a = new java.util.ArrayList<>(AUSWAHL);
            if (weckzeit(n) != null) a.add(WECKER);
            if (timerSek(n) > 0) a.add(TIMER);
        }
        tafel.punkte(sichern ? SICHERN : a, sichern ? 0 : -1);
    }

    /** Ziffern als Timerdauer (mmss bzw. hhmmss); 0, wenn es keine ist. */
    static int timerSek(String s) {
        if (!s.matches("[0-9]{3,6}")) return 0;
        int sek = Integer.parseInt(s.substring(s.length() - 2)), min = Integer.parseInt(s.substring(Math.max(0, s.length() - 4), s.length() - 2));
        int std = s.length() > 4 ? Integer.parseInt(s.substring(0, s.length() - 4)) : 0;
        if (sek > 59 || min > 59 || std > 23) return 0;
        return std * 3600 + min * 60 + sek;
    }

    // ---------- Laenderliste wie Punkt: SIM-Land oben, Ziffern suchen nach der Kennzahl ----------
    static final String[] LAENDER = {"DE", "49", "AT", "43", "CH", "41", "NL", "31", "BE", "32", "LU", "352", "FR", "33", "IT", "39", "ES", "34", "PT", "351",
        "PL", "48", "CZ", "420", "DK", "45", "SE", "46", "NO", "47", "FI", "358", "GB", "44", "IE", "353", "GR", "30", "TR", "90", "HU", "36", "HR", "385",
        "SI", "386", "SK", "421", "RO", "40", "BG", "359", "UA", "380", "US", "1", "CA", "1", "AU", "61", "JP", "81", "CN", "86", "IN", "91", "BR", "55", "MX", "52"};

    void laenderZeigen() {
        String iso = "";
        try { iso = ((android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE)).getSimCountryIso(); } catch (Exception ignored) { }
        laender = new java.util.ArrayList<>();
        String q = suche.toString();
        for (int i = 0; i < LAENDER.length; i += 2) {
            if (!LAENDER[i + 1].startsWith(q)) continue;
            String k = "L:" + LAENDER[i + 1] + ":" + LAENDER[i];
            tafel.namen.put(k, new java.util.Locale("", LAENDER[i]).getDisplayCountry() + " +" + LAENDER[i + 1]);
            if (LAENDER[i].equalsIgnoreCase(iso == null ? "" : iso)) laender.add(0, k); else laender.add(k);
        }
        tafel.gross = q.isEmpty() ? "" : "+" + q;
        tafel.marke = -1;
        tafel.punkte(laender, laender.isEmpty() ? -1 : 0);
    }

    void suche(char z) { if (z >= '0' && z <= '9') { suche.append(z); laenderZeigen(); } }

    /** Kennzahl setzen: fuehrende 0 (bzw. 00+Kennzahl) ersetzen; Italien behaelt die 0. */
    void landSetzen(String kz) {
        String cc = kz.substring(0, kz.indexOf(':')), s = nr.toString();
        if (s.startsWith("+")) return;   // hat schon eine Kennzahl
        if (s.startsWith("00")) { nr.setLength(0); nr.append('+').append(s.substring(2)); marke = -1; return; }   // 0049170… traegt sie schon
        if (s.startsWith("0") && !cc.equals("39")) s = s.substring(1);
        nr.setLength(0); nr.append('+').append(cc).append(s); marke = -1;
    }

    /** Ziffern als Uhrzeit wie bei Punkt („345“ = 3:45, „0630“ = 6:30); null, wenn es keine ist. */
    static int[] weckzeit(String s) {
        if (!s.matches("[0-9]{3,4}")) return null;
        int h = Integer.parseInt(s.substring(0, s.length() - 2)), m = Integer.parseInt(s.substring(s.length() - 2));
        return h < 24 && m < 60 ? new int[]{h, m} : null;
    }

    /** Laendervorwahl: fuehrende 0 durch +Landeskennzahl der SIM ersetzen (sonst nur „+“ davor). */
    void land() {
        String s = nr.toString();
        if (s.startsWith("+") || s.startsWith("00")) return;
        String iso = "";
        try { iso = ((android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE)).getSimCountryIso(); } catch (Exception ignored) { }
        String[] t = {"de", "49", "at", "43", "ch", "41", "nl", "31", "be", "32", "lu", "352", "fr", "33", "it", "39", "es", "34", "pl", "48", "dk", "45", "se", "46", "no", "47", "gb", "44", "ie", "353", "us", "1", "ca", "1"};
        String cc = "";
        for (int i = 0; i < t.length; i += 2) if (t[i].equalsIgnoreCase(iso == null ? "" : iso)) cc = t[i + 1];
        nr.setLength(0);
        nr.append('+').append(cc).append(!cc.isEmpty() && !cc.equals("39") && s.startsWith("0") ? s.substring(1) : s);   // Italien behaelt die 0
    }

    static char zeichen(int c, KeyEvent e) {
        if (c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) return (char) ('0' + c - KeyEvent.KEYCODE_0);
        if (c == KeyEvent.KEYCODE_STAR) return '*';
        if (c == KeyEvent.KEYCODE_POUND) return '#';
        return 0;
    }

    boolean zeichen(int c) {
        char z = zeichen(c, null);
        if (z == 0) return false;
        nr.append(z);
        return true;
    }

    void anrufen() {
        if (nr.length() == 0) return;
        MainActivity.waehlen(this, nr.toString());
        finish();
    }

    @Override protected boolean zurueckGehalten() { return laender == null && !sichern && nr.length() > 0; }   // gehalten: alles loeschen

    /** Beim Tippen wirkt der Druck zugleich, der eine Meldung wegnimmt: keine Ziffer geht verloren. */
    @Override protected boolean meldungSchluckt(KeyEvent e, CharSequence m) { return false; }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        char z = zeichen(c, e);
        if (e.getRepeatCount() == 0) mitgebracht = 0;
        else if (z != 0 && c == mitgebracht) { mitgebracht = 0; onKeyLongPress(c, e); return true; }   // schon in der Anrufliste gedrueckt und gehalten
        if (z != 0) {
            if (e.getRepeatCount() == 0) { e.startTracking(); sichern = false; if (laender != null) { suche(z); return true; } nr.insert(pos(), z); marke = pos() + 1; neu(); }
            return true;
        }
        switch (c) {
            case KeyEvent.KEYCODE_BACK:
                if (laender != null) { laender = null; neu(); return true; }
                if (sichern) { sichern = false; neu(); return true; }
                if (e.getRepeatCount() > 0) { if (nr.length() > 0) { nr.setLength(0); marke = 0; neu(); } return true; }
                if (nr.length() == 0) { finish(); return true; }
                { int p = pos(); if (p > 0) { nr.deleteCharAt(p - 1); marke = p - 1; } else marke = nr.length(); }   // ganz vorn: Marke zurueck ans Ende
                neu();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:   // wie Punkt: in der Nummer bewegt runter die Schreibmarke, am Ende geht es in die Auswahl
                if (laender == null && !sichern && tafel.sel < 0 && pos() < nr.length()) { marke = pos() + 1; neu(); return true; }
                if (nr.length() > 0 || sichern || laender != null) tafel.bewege(1, !sichern && laender == null); return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (laender == null && !sichern && tafel.sel < 0 && pos() > 0) { marke = pos() - 1; neu(); return true; }
                tafel.bewege(-1, !sichern && laender == null); return true;
            case KeyEvent.KEYCODE_F1: if (nr.length() > 0) MainActivity.sms(this, nr.toString()); return true;   // wie Punkt: F1 = Nachricht
            case KeyEvent.KEYCODE_F3: if (nr.length() > 0) { sichern = true; neu(); } return true;              // F3 = Nummer speichern
            case KeyEvent.KEYCODE_CALL:
                if (nr.length() > 0) anrufen();
                else { // wie im Original: letzte gewaehlte Nummer ins Feld holen
                    try { String l = CallLog.Calls.getLastOutgoingCall(this); if (l != null) { nr.append(l); neu(); } } catch (Exception ignored) { }
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                String g = tafel.gewaehlt();
                if (laender != null) { if (g != null) { landSetzen(g.substring(2)); laender = null; neu(); } return true; }
                if (g == null && nr.length() > 0 && !tafel.punkte.isEmpty()) { tafel.bewege(1, !sichern); return true; }   // wie Punkt: OK fuehrt in die Auswahl auf „Anrufen“
                if (g == null || ANRUFEN.equals(g)) anrufen();
                else if (SMS.equals(g)) MainActivity.sms(this, nr.toString());
                else if (SPEICHERN.equals(g)) { sichern = true; neu(); }
                else if (LAND.equals(g)) { suche.setLength(0); laenderZeigen(); }
                else if (TIMER.equals(g)) {
                    int sek = timerSek(nr.toString());
                    try { startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_TIMER).putExtra(android.provider.AlarmClock.EXTRA_LENGTH, sek)); finish(); } catch (Exception ignored) { }
                }
                else if (WECKER.equals(g)) {
                    int[] w = weckzeit(nr.toString());
                    try { startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_ALARM).putExtra(android.provider.AlarmClock.EXTRA_HOUR, w[0]).putExtra(android.provider.AlarmClock.EXTRA_MINUTES, w[1])); finish(); }   // wie Punkt: der Wecker fragt danach nach der Wiederholung
                    catch (Exception ignored) { }
                }
                else if (NEU.equals(g) || VORHANDEN.equals(g)) { MainActivity.sichern(this, nr.toString(), NEU.equals(g)); sichern = false; neu(); }
                return true;
            }
        }
        return super.onKeyDown(c, e);
    }

    @Override public boolean onKeyLongPress(int c, KeyEvent e) {
        char z = zeichen(c, e);
        if (z == 0 || nr.length() == 0) return super.onKeyLongPress(c, e);
        if (laender != null) return true;   // offene Laenderliste: Ziffern suchen nur, die Nummer bleibt
        int p = pos() - 1;                  // gehaltene Taste ersetzt ihr eigenes Zeichen, auch mitten in der Nummer
        if (p < 0 || nr.charAt(p) != z) return true;
        if (z == '0') nr.setCharAt(p, '+');
        else if (z == '*') nr.setCharAt(p, ',');
        else if (z == '#') nr.setCharAt(p, ';');
        else if (z >= '2' && nr.length() == 1) { nr.setLength(0); marke = 0; kurzwahl(z - '0'); neu(); return true; }
        neu();
        return true;
    }

    void kurzwahl(int d) {
        String n = null;
        try { n = Settings.Global.getString(getContentResolver(), "mp02_kurz" + d); } catch (Exception ignored) { }
        if (n == null || n.isEmpty()) n = getSharedPreferences("kurzwahl", MODE_PRIVATE).getString("" + d, null);
        if (n == null || n.isEmpty()) { Punkt.toast(this, getString(R.string.no_speed_dial, d)); return; }
        nr.append(n);
        anrufen();
    }
}
