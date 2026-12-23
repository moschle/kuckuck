package de.schlenstedt.mp02.ui;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/**
 * „Nicht stoeren“ schalten, fuer Ruhemodus (Helfer) und Schlafenszeit (Wecker).
 * Android vergibt das Recht dazu auf Telefonen mit wenig Speicher (ro.config.low_ram, so das MP02) nicht: „cmd notification
 * allow_dnd“ bleibt dort ohne Wirkung, und was man von Hand in enabled_notification_policy_access_packages eintraegt,
 * ueberschreibt das System beim naechsten Speichern mit seinem eigenen Stand. Ein Dienst mit Benachrichtigungszugriff darf
 * es dagegen immer. Den hat der Startbildschirm; fehlt das eigene Recht, schaltet er im Auftrag (NichtStoeren, nur fuer
 * Apps mit derselben Signatur).
 */
public final class Stille {
    private Stille() { }

    static final String START = "de.schlenstedt.mp02.start", EMPFAENGER = START + ".NichtStoeren";

    static NotificationManager nm(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }

    /** Laesst sich „Nicht stoeren“ schalten, selbst oder ueber den Startbildschirm? */
    public static boolean darf(Context c) { return nm(c).isNotificationPolicyAccessGranted() || startDarf(c); }

    private static boolean startDarf(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (s != null) for (String e : s.split(":")) if (e.startsWith(START + "/")) return true;
        return false;
    }

    /** Der Filter, der gerade gilt (zum Merken vor dem Umschalten). */
    public static int jetzt(Context c) { return nm(c).getCurrentInterruptionFilter(); }

    /** filter: NotificationManager.INTERRUPTION_FILTER_…; bei PRIORITY kommen Favoriten und Wiederholer durch. */
    public static void setze(Context c, int filter) {
        if (nm(c).isNotificationPolicyAccessGranted()) { anwenden(c, filter); return; }
        if (!startDarf(c)) return;
        c.sendBroadcast(new Intent().setComponent(new ComponentName(START, EMPFAENGER))
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtra("filter", filter), null);
    }

    /** Nur mit eigenem Recht: hier und im Startbildschirm. */
    public static void anwenden(Context c, int filter) {
        NotificationManager nm = nm(c);
        if (filter < NotificationManager.INTERRUPTION_FILTER_ALL || filter > NotificationManager.INTERRUPTION_FILTER_ALARMS || !nm.isNotificationPolicyAccessGranted()) return;
        try {
            if (filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                int kat = NotificationManager.Policy.PRIORITY_CATEGORY_CALLS | NotificationManager.Policy.PRIORITY_CATEGORY_MESSAGES
                    | NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS;   // Wecker gehen unter Android 8 im Vorrang-Modus immer durch
                int stern = NotificationManager.Policy.PRIORITY_SENDERS_STARRED;
                nm.setNotificationPolicy(new NotificationManager.Policy(kat, stern, stern));
            }
            nm.setInterruptionFilter(filter);
        } catch (Exception e) { android.util.Log.w("Stille", e); }
    }
}
