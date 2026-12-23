package de.schlenstedt.mp02.telefon;

import android.content.Intent;
import android.os.Bundle;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;
import android.telecom.PhoneAccountHandle;
import java.util.ArrayList;
import java.util.List;

/** Vom System gebunden, solange ein Gespraech laeuft. Haelt die Anrufe und holt den Gespraechsbildschirm nach vorn. */
public class Dienst extends InCallService {
    static Dienst ich;
    static final List<Call> anrufe = new ArrayList<>();
    static Call letzter;   // der zuletzt beendete Anruf: Name, Grund und „Erneut anrufen“
    static Call wartet; static String warteToene;   // Nummer mit Wartezeichen: erst fragen, dann weitere Toene senden
    static Runnable horcher; // der Gespraechsbildschirm, solange er offen ist

    private final Call.Callback cb = new Call.Callback() {
        @Override public void onStateChanged(Call c, int state) {
            if (state == Call.STATE_SELECT_PHONE_ACCOUNT) konto(c);
            if (state == Call.STATE_DISCONNECTED) letzter = c;
            melden();
        }
        @Override public void onPostDialWait(Call c, String rest) { wartet = c; warteToene = rest; melden(); }
        @Override public void onDetailsChanged(Call c, Call.Details d) { melden(); }
    };

    static void melden() { if (horcher != null) horcher.run(); }

    @Override public void onCreate() { super.onCreate(); ich = this; }
    @Override public void onDestroy() { ich = null; anrufe.clear(); wartet = null; melden(); super.onDestroy(); }

    @Override public void onCallAdded(Call c) {
        anrufe.add(c);
        c.registerCallback(cb);
        if (c.getState() == Call.STATE_SELECT_PHONE_ACCOUNT) konto(c);
        startActivity(new Intent(this, Anruf.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        melden();
    }

    @Override public void onCallRemoved(Call c) {
        c.unregisterCallback(cb);
        anrufe.remove(c);
        letzter = c;
        if (wartet == c) wartet = null;
        melden();
    }

    @Override public void onCallAudioStateChanged(CallAudioState s) { melden(); }

    /** Telecom bittet um den Gespraechsbildschirm (z. B. TelecomManager.showInCallScreen vom Startbildschirm). */
    @Override public void onBringToForeground(boolean tasten) {
        if (!anrufe.isEmpty()) startActivity(new Intent(this, Anruf.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** Nur eine SIM: wenn Telecom fragt, einfach das erste Konto nehmen. */
    private static void konto(Call c) {
        Bundle x = c.getDetails().getIntentExtras();
        if (x == null) return;
        List<PhoneAccountHandle> l = x.getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS);
        if (l != null && !l.isEmpty()) c.phoneAccountSelected(l.get(0), false);
    }

    /** Ein Bluetooth-Geraet steht fuer das Gespraech bereit (dann zeigt Punkt „Bluetooth“ im Menue). */
    static boolean bluetooth() {
        CallAudioState s = ich == null ? null : ich.getCallAudioState();
        return s != null && (s.getSupportedRouteMask() & CallAudioState.ROUTE_BLUETOOTH) != 0;
    }
    static boolean ueberBluetooth() {
        CallAudioState s = ich == null ? null : ich.getCallAudioState();
        return s != null && s.getRoute() == CallAudioState.ROUTE_BLUETOOTH;
    }

    static boolean lautsprecher() {
        CallAudioState s = ich == null ? null : ich.getCallAudioState();
        return s != null && s.getRoute() == CallAudioState.ROUTE_SPEAKER;
    }

    static boolean stumm() {
        CallAudioState s = ich == null ? null : ich.getCallAudioState();
        return s != null && s.isMuted();
    }
}
