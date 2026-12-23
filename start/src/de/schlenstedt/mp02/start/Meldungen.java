package de.schlenstedt.mp02.start;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Liest die Benachrichtigungen der Apps, die der Startbildschirm zeigen darf (Einstellungen der Startseite).
 * Android bindet den Dienst dauerhaft, sobald der Zugriff erteilt ist; er arbeitet nur, wenn eine Benachrichtigung
 * kommt oder geht, und laeuft im Prozess des Startbildschirms. Er merkt sich nichts: der Startbildschirm fragt
 * beim Zaehlen die aktuellen Benachrichtigungen ab.
 * Den Zugriff erteilt die Einrichtung (release/gemeinsam.sh, meldungen_erlauben); auf dem MP02 gilt er nach dem
 * naechsten Neustart.
 */
public class Meldungen extends NotificationListenerService {
    static volatile Meldungen dienst;
    /** Vom Startbildschirm gesetzt, solange er sichtbar ist; laeuft auf dem Hauptfaden. */
    static volatile Runnable beobachter;
    private static final Handler HAUPT = new Handler(Looper.getMainLooper());

    @Override public void onListenerConnected() { dienst = this; melde(); }
    @Override public void onListenerDisconnected() { if (dienst == this) dienst = null; melde(); }
    @Override public void onNotificationPosted(StatusBarNotification s) { melde(); }
    @Override public void onNotificationRemoved(StatusBarNotification s) { melde(); }
    @Override public void onDestroy() { if (dienst == this) dienst = null; super.onDestroy(); }

    static void melde() {
        Runnable r = beobachter;
        if (r != null) HAUPT.post(r);
    }

    /** Alle aktiven Benachrichtigungen, ungefiltert (leer ohne Zugriff). */
    static List<StatusBarNotification> alle() {
        Meldungen d = dienst;
        if (d == null) return Collections.emptyList();
        try {
            StatusBarNotification[] a = d.getActiveNotifications();
            List<StatusBarNotification> l = new ArrayList<>();
            if (a != null) Collections.addAll(l, a);
            return l;
        } catch (Exception e) { return Collections.emptyList(); }
    }

    /** Was der Startbildschirm zeigt: erlaubte Apps, nichts Laufendes, keine Medienwiedergabe (auch pausiert), keine Gruppen-Zusammenfassung, nichts Leeres; neueste zuerst. */
    static List<StatusBarNotification> aktuell(Context c) {
        List<StatusBarNotification> l = new ArrayList<>();
        for (StatusBarNotification s : alle()) {
            Notification n = s.getNotification();
            if (n == null) continue;
            if (netzFehlt(s)) { l.add(s); continue; }
            if (!Wahl.meldet(c, s.getPackageName()) && !ungesendet(s)) continue;
            if ((n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE | Notification.FLAG_GROUP_SUMMARY)) != 0) continue;
            if (Notification.CATEGORY_TRANSPORT.equals(n.category) || (n.extras != null && n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION))) continue;
            if (titel(s).isEmpty()) continue;
            l.add(s);
        }
        Collections.sort(l, (a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
        return l;
    }

    /** Neue SMS zaehlt der Startbildschirm selbst; nur „Nachricht nicht gesendet“ (Sms.FEHLER) kennt er allein aus der Mitteilung. */
    static boolean ungesendet(StatusBarNotification s) { return Start.NACHRICHTEN.equals(s.getPackageName()) && s.getId() == 2; }

    /**
     * „Ausgewaehltes Netz nicht verfuegbar“ (NotificationMgr, Nummer 6): Bei von Hand gewaehltem Netz piept die Telefon-App
     * bei jedem Abriss. Sie gilt als laufend und von einer System-App, darum fehlte sie hier, und man hoerte nur den Ton.
     */
    static boolean netzFehlt(StatusBarNotification s) { return "com.android.phone".equals(s.getPackageName()) && s.getId() == 6 && !titel(s).isEmpty(); }

    static String feld(StatusBarNotification s, String k) {
        Bundle x = s.getNotification().extras;
        CharSequence t = x == null ? null : x.getCharSequence(k);
        return t == null ? "" : t.toString().trim();
    }

    /** Ueberschrift; ohne Ueberschrift der Text, sonst die Laufschrift. */
    static String titel(StatusBarNotification s) {
        String t = feld(s, Notification.EXTRA_TITLE);
        if (t.isEmpty()) t = feld(s, Notification.EXTRA_TEXT);
        if (t.isEmpty() && s.getNotification().tickerText != null) t = s.getNotification().tickerText.toString().trim();
        return t;
    }

    /** Text unter der Ueberschrift (null, wenn er schon die Ueberschrift ist). */
    static String text(StatusBarNotification s) {
        if (feld(s, Notification.EXTRA_TITLE).isEmpty()) return null;
        String t = feld(s, Notification.EXTRA_TEXT);
        return t.isEmpty() ? null : t;
    }

    static StatusBarNotification finde(String key) {
        for (StatusBarNotification s : alle()) if (s.getKey().equals(key)) return s;
        return null;
    }

    /** Wie ein Druck auf die Benachrichtigung: ihre eigene Absicht, sonst die App; selbstloeschende verschwinden. */
    static boolean oeffne(Context c, String key) {
        StatusBarNotification s = finde(key);
        if (s == null) return false;
        Notification n = s.getNotification();
        boolean ok = false;
        if (n.contentIntent != null) {
            try { n.contentIntent.send(); ok = true; } catch (PendingIntent.CanceledException ignored) { }
        }
        if (!ok) {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(s.getPackageName());
            if (i != null) try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); ok = true; } catch (Exception ignored) { }
        }
        Meldungen d = dienst;
        if (ok && d != null && (n.flags & Notification.FLAG_AUTO_CANCEL) != 0) {
            try { d.cancelNotification(key); } catch (Exception ignored) { }
        }
        return ok;
    }

    /** Hat der Nutzer den Zugriff erteilt? */
    static boolean zugriff(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (s == null) return false;
        ComponentName ich = new ComponentName(c, Meldungen.class);
        for (String e : s.split(":")) {
            ComponentName n = ComponentName.unflattenFromString(e);
            if (ich.equals(n)) return true;
        }
        return false;
    }
}
