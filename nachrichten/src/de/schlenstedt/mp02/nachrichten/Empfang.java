package de.schlenstedt.mp02.nachrichten;

import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** SMS_DELIVER: als Standard-App muss diese App die Nachricht selbst speichern und melden. */
public class Empfang extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        final SmsMessage[] m = Telephony.Sms.Intents.getMessagesFromIntent(i);
        if (m == null || m.length == 0 || m[0] == null) return;
        final PendingResult pr = goAsync();
        final Context a = c.getApplicationContext();
        final int sub = i.getIntExtra("subscription", -1);
        new Thread(() -> {
            try {
                StringBuilder b = new StringBuilder();
                for (SmsMessage x : m) if (x != null && x.getMessageBody() != null) b.append(x.getMessageBody());
                String von = m[0].getDisplayOriginatingAddress();
                if (von == null) von = "";
                long faden = Telephony.Threads.getOrCreateThreadId(a, von);
                boolean sieht = Sms.offen == faden || (Sms.offen >= 0 && Sms.dienst(von) && von.equalsIgnoreCase(Sms.offenNr));
                ContentValues v = new ContentValues();
                v.put(Telephony.Sms.ADDRESS, von);
                v.put(Telephony.Sms.BODY, b.toString());
                v.put(Telephony.Sms.DATE, System.currentTimeMillis());
                v.put(Telephony.Sms.DATE_SENT, m[0].getTimestampMillis());
                v.put(Telephony.Sms.READ, sieht ? 1 : 0);
                v.put(Telephony.Sms.SEEN, sieht ? 1 : 0);
                v.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX);
                v.put(Telephony.Sms.THREAD_ID, faden);
                v.put(Telephony.Sms.PROTOCOL, m[0].getProtocolIdentifier());
                if (m[0].getServiceCenterAddress() != null) v.put(Telephony.Sms.SERVICE_CENTER, m[0].getServiceCenterAddress());
                if (sub >= 0) v.put(Telephony.Sms.SUBSCRIPTION_ID, sub);
                a.getContentResolver().insert(Telephony.Sms.Inbox.CONTENT_URI, v);
                Sms.vergessen();   // der Prozess kann lange leben; der Kontakt heisst inzwischen vielleicht anders
                if (!sieht) Sms.melden(a, faden, Sms.name(a, von), b.toString());
            } catch (Exception ignored) {
            } finally { Sicherung.planen(a); pr.finish(); }
        }).start();
    }
}
