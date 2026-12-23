package de.schlenstedt.mp02.telefon;

import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.view.Display;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Lautstaerke;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Gespraech wie bei Punkt (SimInCallActivity): Zustand („Eingehender Anruf“, „Anruf...“, „Im Gespräch“) mit Dauer, darunter
 * gross der Name; er ist beim Oeffnen gewaehlt, OK tut dort nichts. Runter fuehrt in die Liste der Handlungen, hoch auf dem
 * Namen zeigt die Lautstaerke. Anruftaste = annehmen, im Gespraech halten/fortsetzen bzw. wechseln, lang = Lautsprecher;
 * Auflegen = ablehnen/auflegen, Zurueck = eine Ebene zurueck (beim Klingeln: still), Ziffern = Tastentoene direkt (stehen hinter der Nummer), * halten = stumm.
 * Rueckfragen, Vorlagen und „Später erinnern“ liegen als Blatt darueber. Nach dem Ende stehen kurz der Grund und „Erneut anrufen“.
 * Bildschirm am Ohr: macht der Helfer ueber den Bewegungssensor (das MP02 hat keinen Annaeherungssensor).
 */
public class Anruf extends de.schlenstedt.mp02.ui.Seite {
    // Feste Schluessel der Auswahl; angezeigt wird die Uebersetzung (tafel.namen, in onCreate gefuellt)
    static final String ANNEHMEN = "Annehmen", ABLEHNEN = "Ablehnen", STILL = "Klingeln aus", AUFLEGEN = "Auflegen",
        LAUT_AN = "Lautsprecher anschalten", LAUT_AUS = "Lautsprecher ausschalten", STUMM = "Stumm",
        STUMM_AUS = "Stummschaltung aufheben", HALTEN = "Halten", WEITER = "Fortsetzen", WECHSELN = "Wechseln",
        LAUTER = "Lauter", LEISER = "Leiser", HINZU = "Anruf hinzufügen",
        LAUTSTAERKE = "Lautstärke", BLUETOOTH = "Bluetooth", NACHRICHT = "Nachricht senden", SPAETER = "Später erinnern", SPERREN = "Nummer blockieren", NOCHMAL = "Erneut anrufen";
    static final int ZU = 0, HALTFRAGE = 1, SPERRFRAGE = 2, VORLAGEN = 3, ERINNERN = 4, TONFRAGE = 5;
    /** Blatt ueber dem Gespraech: Rueckfrage oder Auswahl; welches, sagt blattArt. */
    Punkt.Liste blatt;
    int blattArt = ZU;
    List<String> vorlagen = new ArrayList<>();
    long endeSeit;   // seit wann „Anruf beendet“ dasteht (0 = Gespraech laeuft)
    Tafel tafel;
    AudioManager audio;
    String toene = "", meldung = "", zuletzt = "";
    final Map<String, String> namen = new HashMap<>();
    boolean lang, vorn;
    /** Nach „Lautstaerke“: hoch/runter stellen die Lautstaerke (Punkts Zahl), OK oder Zurueck beendet das. */
    boolean wahl;
    /** Anruftaste beim Klingeln gehalten: annehmen und, sobald das Gespraech steht, auf Lautsprecher. */
    boolean lautSoll;
    final Runnable neu = () -> { if (tafel != null) zeigen(); };
    final Runnable horcher = () -> runOnUiThread(neu);
    final Runnable schluss = this::finishAndRemoveTask;
    final Runnable takt = () -> { if (tafel != null) zeigen(); };
    final Runnable lautWeg = () -> { wahl = false; if (tafel != null) { tafel.laut = -1; tafel.invalidate(); } };
    final Runnable weg = () -> { meldung = ""; if (tafel != null) zeigen(); };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setBackgroundColor(Punkt.BG);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        tafel = new Tafel(this);
        tafel.grossOben = false;
        String[] k = {ANNEHMEN, ABLEHNEN, STILL, AUFLEGEN, LAUT_AN, LAUT_AUS, STUMM, STUMM_AUS, HALTEN, WEITER, WECHSELN, LAUTER, LEISER, HINZU,
            LAUTSTAERKE, NACHRICHT, SPAETER, SPERREN, BLUETOOTH, NOCHMAL};
        int[] t = {R.string.answer, R.string.decline, R.string.silent, R.string.hang_up, R.string.speaker_on_action, R.string.speaker_off_action,
            R.string.mute, R.string.unmute, R.string.hold, R.string.resume, R.string.swap, R.string.louder, R.string.quieter, R.string.add_call,
            R.string.volume, R.string.send_message, R.string.remind_later, R.string.block_number, R.string.bluetooth, R.string.call_again};
        for (int i = 0; i < k.length; i++) tafel.namen.put(k[i], getString(t[i]));
        blatt = new Punkt.Liste(this);
        blatt.setVisibility(android.view.View.GONE);
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        f.addView(tafel); f.addView(blatt);
        setContentView(f);
        Dienst.horcher = horcher;
    }

    @Override protected void onStart() { super.onStart(); vorn = true; Punkt.fenster(this); zeigen(); }

    /** Neuer Anruf, waehrend der Bildschirm noch vom vorigen offen ist: Auswahl und Tastentoene von vorn. */
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); zu(); wahl = false; lautSoll = false; toene = ""; zeigen(); }
    @Override protected void onStop() { vorn = false; tafel.removeCallbacks(takt); super.onStop(); }

    @Override protected void onDestroy() {
        // nur den eigenen abmelden: bei einem neuen Anruf gleich nach dem Ende ist der neue Bildschirm schon angemeldet
        if (Dienst.horcher == horcher) Dienst.horcher = null;
        tafel.removeCallbacks(takt);
        tafel.removeCallbacks(schluss);
        tafel.removeCallbacks(weg);
        tafel = null;
        super.onDestroy();
    }

    /** Der wichtigste Anruf: zuerst der klingelnde, dann der laufende/waehlende, dann der gehaltene. */
    static Call haupt() {
        Call h = null;
        int rang = 9;
        for (Call c : Dienst.anrufe) {
            int s = c.getState();
            if (s == Call.STATE_DISCONNECTED) continue;
            int r = s == Call.STATE_RINGING ? 0 : (s == Call.STATE_ACTIVE || s == Call.STATE_DIALING || s == Call.STATE_CONNECTING) ? 1 : s == Call.STATE_HOLDING ? 2 : 3;
            if (r < rang) { rang = r; h = c; }
        }
        return h;
    }

    static Call mit(int state) {
        for (Call c : Dienst.anrufe) if (c.getState() == state) return c;
        return null;
    }

    static String nummer(Call c) {
        Uri u = c.getDetails().getHandle();
        return u == null ? "" : u.getSchemeSpecificPart();
    }

    String wer(Call c) {
        String n = nummer(c);
        if (n.isEmpty()) return getString(R.string.unknown);
        if (!namen.containsKey(n)) {
            String x = MainActivity.name(this, n);
            if (x == null) x = c.getDetails().getCallerDisplayName();
            namen.put(n, x == null || x.isEmpty() ? n : x);
        }
        return namen.get(n);
    }

    String zustand(int s) {
        switch (s) {
            case Call.STATE_RINGING: return getString(R.string.incoming_call);
            case Call.STATE_DIALING: case Call.STATE_CONNECTING: case Call.STATE_NEW: case Call.STATE_SELECT_PHONE_ACCOUNT: return getString(R.string.calling);
            case Call.STATE_ACTIVE: return getString(R.string.in_call);
            case Call.STATE_HOLDING: return getString(R.string.on_hold);
            default: return getString(R.string.ended);
        }
    }

    /** Auswahl, Zustand und Dauer neu aufbauen; die Dauer tickt nur, solange der Bildschirm an ist. */
    void zeigen() {
        tafel.removeCallbacks(schluss);
        tafel.removeCallbacks(takt);
        Call h = haupt();
        List<String> p = new ArrayList<>();
        if (h == null) {
            ende();
            return;
        }
        endeSeit = 0;
        int s = h.getState();
        if (lautSoll && s == Call.STATE_ACTIVE) {
            lautSoll = false;
            if (Dienst.ich != null && !Dienst.lautsprecher()) Dienst.ich.setAudioRoute(CallAudioState.ROUTE_SPEAKER);
        }
        if (s == Call.STATE_RINGING) {
            // Wie Punkt (sim_incoming_options); annehmen mit der Anruftaste, ablehnen mit Auflegen. Klopft einer an, steht „Ablehnen“ oben
            if (Dienst.anrufe.size() > 1) p.add(ABLEHNEN);
            p.add(STILL); if (!nummer(h).isEmpty()) p.add(NACHRICHT); p.add(SPAETER); if (!nummer(h).isEmpty()) p.add(SPERREN);
        } else {
            // Wie Punkt (sim_incall_options): Halten bzw. Wechseln, Lautstaerke, Lautsprecher, Stumm; dazu Anruf hinzufuegen
            if (mit(Call.STATE_ACTIVE) != null && mit(Call.STATE_HOLDING) != null) p.add(WECHSELN);
            else if (s == Call.STATE_HOLDING) p.add(WEITER);
            else if (s == Call.STATE_ACTIVE) p.add(HALTEN);
            boolean waehlt = s == Call.STATE_DIALING || s == Call.STATE_CONNECTING;
            if (waehlt) p.add(Dienst.lautsprecher() ? LAUT_AUS : LAUT_AN);   // Punkts Foto: „Anruf…“ zeigt zuerst „Lautsprecher an“
            p.add(LAUTSTAERKE);
            if (!waehlt) p.add(Dienst.lautsprecher() ? LAUT_AUS : LAUT_AN);
            p.add(Dienst.stumm() ? STUMM_AUS : STUMM);
            if (Dienst.bluetooth()) p.add(BLUETOOTH);   // wie Punkt: nur mit verbundenem Geraet
            p.add(HINZU);
        }
        // Auswahl bleibt stehen; nur wenn sich der Zustand aendert (z. B. Klingeln -> Gespraech), wieder oben
        String schluessel = s + "/" + Dienst.anrufe.size();
        String alt = tafel.gewaehlt();
        int sel = p.indexOf(alt);
        if (alt != null && (alt.equals(LAUT_AN) || alt.equals(LAUT_AUS))) sel = Math.max(p.indexOf(LAUT_AN), p.indexOf(LAUT_AUS));
        if (alt != null && (alt.equals(STUMM) || alt.equals(STUMM_AUS))) sel = Math.max(p.indexOf(STUMM), p.indexOf(STUMM_AUS));
        if (!schluessel.equals(zuletzt)) { sel = -1; if (blattArt != TONFRAGE || s == Call.STATE_RINGING) zu(); }   // neuer Zustand: wieder auf dem Namen
        zuletzt = schluessel;
        tafel.punkte(p, sel);
        tafel.zustand = zustand(s);
        tafel.zweit = null;
        tafel.pfeil = s == Call.STATE_RINGING ? 1 : s == Call.STATE_DIALING || s == Call.STATE_CONNECTING ? 2 : 0;
        for (Call x : Dienst.anrufe) if (x != h) { tafel.zweit = zustand(x.getState()) + ": " + wer(x); break; }
        tafel.toene = !toene.isEmpty() && s == Call.STATE_ACTIVE;
        tafel.links = tafel.toene ? nummer(h) + toene : wer(h);   // wie Punkt: die Toene stehen hinter der Nummer
        long seit = h.getDetails().getConnectTimeMillis();
        tafel.rechts = s == Call.STATE_ACTIVE && seit > 0 ? MainActivity.dauer(Math.max(0, (System.currentTimeMillis() - seit) / 1000)) : null;
        tafel.meldung = meldung;
        tafel.invalidate();
        if (Dienst.wartet != null && blattArt == ZU && s != Call.STATE_RINGING) frage(TONFRAGE, getString(R.string.send_tones, Dienst.warteToene), true);
        Display d = tafel.getDisplay();
        if (tafel.rechts != null && vorn && (d == null || d.getState() == Display.STATE_ON))
            tafel.postDelayed(takt, 1000 - (System.currentTimeMillis() - seit) % 1000 + 5);
    }

    boolean fremdesEnde;

    /** Nach dem Ende wie Punkt: der Grund, darunter „Erneut anrufen“; wie lange, haengt vom Grund ab (DialerCallList). */
    void ende() {
        boolean blattWar = blattArt != ZU;   // wer gerade „Nein/Ja“ oder eine Vorlage waehlt, soll nicht bei „Erneut anrufen“ landen
        zu();
        wahl = false; lautSoll = false; toene = ""; tafel.laut = -1; tafel.toene = false;
        tafel.rechts = null; tafel.zweit = null; tafel.pfeil = 0; tafel.meldung = "";
        Call l = Dienst.letzter;
        android.telecom.DisconnectCause u = l == null ? null : l.getDetails().getDisconnectCause();
        int g = u == null ? android.telecom.DisconnectCause.LOCAL : u.getCode();
        tafel.zustand = getString(g == android.telecom.DisconnectCause.BUSY ? R.string.number_busy : g == android.telecom.DisconnectCause.OTHER ? R.string.no_answer
            : g == android.telecom.DisconnectCause.ERROR ? R.string.call_failed : R.string.call_ended);
        if (l != null) tafel.links = wer(l);
        List<String> p = new ArrayList<>();
        if (l != null && !nummer(l).isEmpty() && !blattWar) p.add(NOCHMAL);
        fremdesEnde = g != android.telecom.DisconnectCause.LOCAL;
        if (endeSeit == 0) { endeSeit = android.os.SystemClock.uptimeMillis(); tafel.punkte(p, -1); zuletzt = ""; }
        tafel.invalidate();
        long dauer = tafel.sel >= 0 ? 10000 : g == android.telecom.DisconnectCause.REMOTE || g == android.telecom.DisconnectCause.ERROR ? 2000
            : g == android.telecom.DisconnectCause.BUSY || g == android.telecom.DisconnectCause.OTHER ? 5000 : 600;
        tafel.postDelayed(schluss, Math.max(0, endeSeit + dauer - android.os.SystemClock.uptimeMillis()));
    }

    // ---------- Blatt: Rueckfragen und Auswahl ----------

    void zu() { blattArt = ZU; if (blatt != null) blatt.setVisibility(android.view.View.GONE); }

    /** Rueckfrage auf grauem Grund; jaZuerst wie bei Punkt fuers Halten, beim Blockieren steht „Nein“ vorn. */
    void frage(int art, String f, boolean jaZuerst) {
        List<Punkt.Item> l = new ArrayList<>();
        Punkt.Item ja = new Punkt.Item(getString(R.string.yes), null, "ja"), nein = new Punkt.Item(getString(R.string.no), null, "nein");
        l.add(jaZuerst ? ja : nein); l.add(jaZuerst ? nein : ja);
        blatt.set(l, 0);
        blatt.frage = f;
        blattArt = art;
        blatt.setVisibility(android.view.View.VISIBLE);
    }

    void auswahl(int art, List<Punkt.Item> l, String titel) {
        blatt.set(l, 0);
        blatt.ueberschrift = titel;
        blattArt = art;
        blatt.setVisibility(android.view.View.VISIBLE);
    }

    /** Ablehnen mit Nachricht wie bei Punkt: „Neue Nachricht“, dann die Vorlagen der Nachrichten-App. */
    void vorlagenZeigen() {
        vorlagen.clear();
        try (android.database.Cursor c = getContentResolver().query(Uri.parse("content://de.schlenstedt.mp02.nachrichten.vorlagen"), null, null, null, null)) {
            while (c != null && c.moveToNext()) vorlagen.add(c.getString(0));
        } catch (Exception ignored) { }
        List<Punkt.Item> l = new ArrayList<>();
        l.add(new Punkt.Item(getString(R.string.new_message), null, -1));
        for (int i = 0; i < vorlagen.size(); i++) l.add(new Punkt.Item(vorlagen.get(i), null, i));
        auswahl(VORLAGEN, l, getString(R.string.send_message));
    }

    void erinnernZeigen() {
        List<Punkt.Item> l = new ArrayList<>();
        l.add(new Punkt.Item(getString(R.string.in_10_minutes), null, 10));
        l.add(new Punkt.Item(getString(R.string.in_30_minutes), null, 30));
        l.add(new Punkt.Item(getString(R.string.in_1_hour), null, 60));
        auswahl(ERINNERN, l, getString(R.string.remind_later));
    }

    /** OK im Blatt. */
    void blattOk(Call h) {
        Punkt.Item it = blatt.current();
        Object t = it == null ? null : it.tag;
        int art = blattArt;
        zu();
        boolean ja = "ja".equals(t);
        if (art == TONFRAGE) { Call w = Dienst.wartet; Dienst.wartet = null; if (w != null) w.postDialContinue(ja); }
        else if (art == HALTFRAGE) { if (ja && h.getState() == Call.STATE_ACTIVE) h.hold(); }
        else if (art == SPERRFRAGE) { if (ja) sperren(h); }
        else if (art == ERINNERN && t instanceof Integer) erinnern(h, (Integer) t);
        else if (art == VORLAGEN && t instanceof Integer) {
            int i = (Integer) t;
            if (i >= 0) { h.reject(true, vorlagen.get(i)); return; }
            String n = nummer(h); h.reject(false, null);
            try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + n)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
        }
    }

    void sperren(Call h) {
        String n = nummer(h); h.reject(false, null);
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, n);
            getContentResolver().insert(android.provider.BlockedNumberContract.BlockedNumbers.CONTENT_URI, v);
        } catch (Exception ignored) { }
    }

    /** Ablehnen und mit einem Wecker an den Rueckruf erinnern („Rufe Anna an“). */
    void erinnern(Call h, int minuten) {
        String w = wer(h); h.reject(false, null);
        java.util.Calendar z = java.util.Calendar.getInstance(); z.add(java.util.Calendar.MINUTE, minuten);
        try {
            startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                .putExtra(android.provider.AlarmClock.EXTRA_HOUR, z.get(java.util.Calendar.HOUR_OF_DAY))
                .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, z.get(java.util.Calendar.MINUTE))
                .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, getString(R.string.call_reminder, w))
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { }
    }

    void melde(String m) { meldung = m; tafel.removeCallbacks(weg); tafel.postDelayed(weg, 2500); zeigen(); }

    void lautstaerke(int richtung) {
        // Wie Punkt (SimInCallActivity): eigener Bildschirm mit der Zahl, verschwindet 2 s nach der letzten Taste
        wahl = true;
        tafel.laut = Lautstaerke.stelle(audio, Lautstaerke.gespraech(audio), richtung);
        tafel.invalidate();
        tafel.removeCallbacks(lautWeg);
        tafel.postDelayed(lautWeg, 2000);
    }

    void lautsprecher() {
        if (Dienst.ich == null) return;
        boolean an = !Dienst.lautsprecher();
        Dienst.ich.setAudioRoute(an ? CallAudioState.ROUTE_SPEAKER : Dienst.bluetooth() ? CallAudioState.ROUTE_BLUETOOTH : CallAudioState.ROUTE_WIRED_OR_EARPIECE);
        melde(getString(an ? R.string.speaker_on : R.string.speaker_off));
    }

    void stumm() {
        if (Dienst.ich == null) return;
        boolean an = !Dienst.stumm();
        Dienst.ich.setMuted(an);
        melde(getString(an ? R.string.mute : R.string.mic_on));
    }

    void ausfuehren(Call h, String was) {
        if (was == null) return;
        switch (was) {
            case ANNEHMEN: h.answer(VideoProfile.STATE_AUDIO_ONLY); break;
            case ABLEHNEN: h.reject(false, null); break;
            case STILL:
                try { ((TelecomManager) getSystemService(TELECOM_SERVICE)).silenceRinger(); melde(getString(R.string.silence_ringer)); } catch (Exception ignored) { }
                break;
            case LAUT_AN: case LAUT_AUS: lautsprecher(); break;
            case STUMM: case STUMM_AUS: stumm(); break;
            case HALTEN: frage(HALTFRAGE, getString(R.string.hold_question), true); break;
            case WEITER: case WECHSELN: { Call g = mit(Call.STATE_HOLDING); if (g != null) g.unhold(); break; }
            case LAUTER: lautstaerke(AudioManager.ADJUST_RAISE); break;
            case LEISER: lautstaerke(AudioManager.ADJUST_LOWER); break;
            case BLUETOOTH:
                if (Dienst.ich != null) Dienst.ich.setAudioRoute(Dienst.ueberBluetooth() ? CallAudioState.ROUTE_WIRED_OR_EARPIECE : CallAudioState.ROUTE_BLUETOOTH);
                break;
            case LAUTSTAERKE: lautstaerke(0); break;
            case NACHRICHT: vorlagenZeigen(); break;
            case SPAETER: erinnernZeigen(); break;
            case SPERREN: frage(SPERRFRAGE, getString(R.string.block_question), false); break;
            case HINZU: startActivity(new Intent(this, Waehlen.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
            case AUFLEGEN: h.disconnect(); break;
            default: break;
        }
    }

    static char ton(int c) {
        if (c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) return (char) ('0' + c - KeyEvent.KEYCODE_0);
        if (c == KeyEvent.KEYCODE_POUND) return '#';
        if (c == KeyEvent.KEYCODE_STAR) return '*';
        return 0;
    }

    @Override protected boolean okGehalten() { return true; }   // Anruftaste lang: Lautsprecher

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        Call h = haupt();
        if (c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN) {   // Tasten am Kopfhoerer; beim Klingeln macht Android damit still
            if (h == null || h.getState() == Call.STATE_RINGING) return super.onKeyDown(c, e);
            lautstaerke(c == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1);
            return true;
        }
        if (h == null) {   // „Anruf beendet“: runter auf „Erneut anrufen“
            if (e.getRepeatCount() > 0) return true;
            if (c == KeyEvent.KEYCODE_ENDCALL) {   // Auflegen fuehrt immer zum Startbildschirm
                try { startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
                finishAndRemoveTask();
            } else if (c == KeyEvent.KEYCODE_BACK) finishAndRemoveTask();
            else if (fremdesEnde && android.os.SystemClock.uptimeMillis() - endeSeit < 700) return true;   // galt noch dem Anruf, der eben von selbst endete
            else if (c == KeyEvent.KEYCODE_DPAD_DOWN || c == KeyEvent.KEYCODE_DPAD_UP) {
                if (tafel.bewege(c == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1, true)) { endeSeit = android.os.SystemClock.uptimeMillis(); zeigen(); }
            } else if ((c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) && NOCHMAL.equals(tafel.gewaehlt())) {
                try { startActivity(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", nummer(Dienst.letzter), null))); } catch (Exception ignored) { }
                finishAndRemoveTask();
            }
            return true;
        }
        if (e.getRepeatCount() > 0) return true;
        if (blattArt != ZU && c != KeyEvent.KEYCODE_CALL && c != KeyEvent.KEYCODE_ENDCALL) {
            if (c == KeyEvent.KEYCODE_DPAD_UP) blatt.move(-1);
            else if (c == KeyEvent.KEYCODE_DPAD_DOWN) blatt.move(1);
            else if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) blattOk(h);
            else if (c == KeyEvent.KEYCODE_BACK) { if (blattArt == TONFRAGE && Dienst.wartet != null) { Dienst.wartet.postDialContinue(false); Dienst.wartet = null; } zu(); }
            return true;
        }
        boolean klingelt = h.getState() == Call.STATE_RINGING;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: {
                boolean hoch = c == KeyEvent.KEYCODE_DPAD_UP;
                // Wie Punkt: die Handlungen sind eine gewoehnliche Liste, der Name ist ihre erste Zeile. Hoch auf dem Namen oder
                // „Lautstärke“ zeigt die Lautstaerke, dann stellen hoch/runter sie
                if (wahl && !klingelt) lautstaerke(hoch ? 1 : -1);
                else if (!tafel.bewege(hoch ? -1 : 1, true) && hoch && !klingelt) lautstaerke(0);
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (wahl) lautWeg.run(); else ausfuehren(h, tafel.gewaehlt());
                return true;
            case KeyEvent.KEYCODE_CALL: case KeyEvent.KEYCODE_STAR: lang = false; e.startTracking(); return true;
            case KeyEvent.KEYCODE_BACK:
                // Zurueck fasst den Anruf nie an, wie bei Punkt: beenden und ablehnen kann nur Auflegen. Klingelt es, macht Zurueck still;
                // im Gespraech geht es eine Ebene zurueck, das Gespraech laeuft weiter (vom Start fuehren Zurueck und Annehmen wieder her).
                // Bei gesperrtem Bildschirm liegt nichts darunter, was man bedienen koennte: hier bleiben
                if (wahl) lautWeg.run();
                else if (klingelt) ausfuehren(h, STILL);
                else if (!((android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked()) moveTaskToBack(true);
                return true;
            case KeyEvent.KEYCODE_ENDCALL:
                if (klingelt) h.reject(false, null); else h.disconnect();
                return true;
            default: break;
        }
        char t = ton(c);
        if (t != 0 && h.getState() == Call.STATE_ACTIVE) {
            h.playDtmfTone(t);
            toene = (toene + t).length() > 28 ? (toene + t).substring(1) : toene + t;
            zeigen();
        }
        return true;
    }

    @Override public boolean onKeyLongPress(int c, KeyEvent e) {
        if (c == KeyEvent.KEYCODE_CALL) {
            lang = true;
            Call h = haupt();
            if (h != null && h.getState() == Call.STATE_RINGING) { lautSoll = true; h.answer(VideoProfile.STATE_AUDIO_ONLY); melde(getString(R.string.speaker_on)); } // lang beim Klingeln = laut annehmen
            else if (h != null) lautsprecher();
            return true;
        }
        if (c == KeyEvent.KEYCODE_STAR) { lang = true; stumm(); return true; }
        return super.onKeyLongPress(c, e);
    }

    @Override public boolean onKeyUp(int c, KeyEvent e) {
        Call h = haupt();
        if (c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN)
            return h != null && h.getState() != Call.STATE_RINGING || super.onKeyUp(c, e);
        if ((c == KeyEvent.KEYCODE_CALL || c == KeyEvent.KEYCODE_STAR) && e.isTracking()) {
            if (!lang && !e.isCanceled() && h != null) {
                if (c == KeyEvent.KEYCODE_CALL) {   // annehmen; im Gespraech wie Punkt halten/fortsetzen bzw. zwischen zweien wechseln
                    Call g = mit(Call.STATE_HOLDING);
                    if (h.getState() == Call.STATE_RINGING) h.answer(VideoProfile.STATE_AUDIO_ONLY);
                    else if (g != null && (g == h || h.getState() == Call.STATE_ACTIVE)) g.unhold();   // nicht, waehrend der zweite noch gewaehlt wird
                    else if (h.getState() == Call.STATE_ACTIVE) h.hold();
                }
                if (c == KeyEvent.KEYCODE_STAR && h.getState() == Call.STATE_ACTIVE) { h.playDtmfTone('*'); h.stopDtmfTone(); toene += '*'; zeigen(); }
            }
            lang = false;
            return true;
        }
        if (ton(c) != 0) { if (h != null && h.getState() == Call.STATE_ACTIVE) h.stopDtmfTone(); return true; }
        return true;
    }
}
