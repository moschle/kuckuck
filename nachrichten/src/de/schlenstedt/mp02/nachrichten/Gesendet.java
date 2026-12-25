package de.schlenstedt.mp02.nachrichten;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;

/** Rueckmeldung des Funkteils: Nachricht als gesendet oder fehlgeschlagen vermerken. */
public class Gesendet extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        final int typ = getResultCode() == Activity.RESULT_OK ? Telephony.Sms.MESSAGE_TYPE_SENT : Telephony.Sms.MESSAGE_TYPE_FAILED;
        final PendingResult pr = goAsync();
        final Context a = c.getApplicationContext();
        new Thread(() -> { try { Sms.typ(a, i.getData(), typ); if (typ == Telephony.Sms.MESSAGE_TYPE_FAILED) Sms.nichtGesendet(a, i.getData()); } finally { pr.finish(); } }).start();
    }
}
