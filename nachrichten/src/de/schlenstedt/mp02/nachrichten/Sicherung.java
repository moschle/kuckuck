package de.schlenstedt.mp02.nachrichten;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.provider.Telephony;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * SMS auf dem eigenen Server ablegen (server/mp02-gateway, POST /v1/sms), damit man sie am Rechner nachlesen kann.
 * Nur wenn eingeschaltet: Einstellungen, „SMS auf den eigenen Server“ (Settings.Global mp02_sms_server, Vorgabe aus).
 * Adresse und Schluessel kommen aus „Chat“. Der Server nimmt nur an und ueberspringt Bekanntes; doppelt senden schadet nicht.
 * Texte mit Einmalcodes verlassen das Telefon nie, dort steht dann nur, dass eine kam.
 */
public class Sicherung extends JobService {
    static final String SCHALTER = "mp02_sms_server";
    static final int BEI_AENDERUNG = 71, REGELMAESSIG = 72, JETZT = 73, PAKET = 300;
    static final Object EINER = new Object();

    static boolean an(Context c) { return Settings.Global.getInt(c.getContentResolver(), SCHALTER, 0) == 1; }

    /** Auftraege anlegen oder, wenn ausgeschaltet, entfernen. Mehrfach aufrufen schadet nicht. */
    static void planen(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        try {
            if (!an(c)) { js.cancel(BEI_AENDERUNG); js.cancel(REGELMAESSIG); js.cancel(JETZT); return; }
            if (js.getPendingJob(BEI_AENDERUNG) == null) beiAenderung(c);
            if (js.getPendingJob(REGELMAESSIG) == null)   // auch nach einem Neustart; legt den anderen wieder an
                js.schedule(new JobInfo.Builder(REGELMAESSIG, new ComponentName(c, Sicherung.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(6 * 3600_000L).setPersisted(true).build());
        } catch (Exception ignored) { }
    }

    static void beiAenderung(Context c) {
        c.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(BEI_AENDERUNG, new ComponentName(c, Sicherung.class))
            .addTriggerContentUri(new JobInfo.TriggerContentUri(Telephony.Sms.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
            .setTriggerContentUpdateDelay(5000).setTriggerContentMaxDelay(60000)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }

    /** Der Schalter wurde umgelegt. */
    public static class Wach extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            planen(c);
            // Ausschalten vergisst den Stand: Wer danach wieder einschaltet (etwa nach einem neu aufgesetzten Server unter
            // derselben Adresse), laedt alles noch einmal hoch. Bekanntes ueberspringt der Server.
            if (!an(c)) { c.getSharedPreferences("sicherung", MODE_PRIVATE).edit().clear().commit(); stoerung(c, null); }
            // als Auftrag, nicht hier im Empfaenger: das erste Hochladen dauert laenger, als Android einem Empfaenger laesst
            if (an(c)) c.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(JETZT, new ComponentName(c, Sicherung.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        }
    }

    @Override public boolean onStartJob(final JobParameters p) {
        if (!an(this)) { planen(this); return false; }
        new Thread(() -> {
            boolean nochmal = false;
            try { abgleichen(this); }
            catch (Ablehnung e) { android.util.Log.w("Sicherung", "Server: " + e.getMessage()); stoerung(this, getString(R.string.backup_rejected, e.getMessage())); }   // Wiederholen hilft nicht, der naechste Lauf fragt wieder
            catch (Exception e) { nochmal = p.getJobId() != REGELMAESSIG; }
            if (!nochmal) try { if (p.getJobId() == BEI_AENDERUNG) beiAenderung(this); else planen(this); } catch (Exception ignored) { }
            jobFinished(p, nochmal);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }

    /**
     * Der Schalter steht auf an, aber es kommt nichts an (Server lehnt ab, „Chat“ nicht eingerichtet): als Benachrichtigung
     * sagen, sonst merkt es niemand. Einmal je Stoerung; null = es laeuft wieder, die Meldung verschwindet.
     */
    static void stoerung(Context c, String text) {
        try {
            SharedPreferences p = c.getSharedPreferences("sicherung_meldung", MODE_PRIVATE);
            if (String.valueOf(text).equals(p.getString("text", "null"))) return;
            p.edit().putString("text", String.valueOf(text)).commit();
            android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
            if (text == null) { nm.cancel("sicherung", 1); return; }
            nm.createNotificationChannel(new android.app.NotificationChannel("sicherung", c.getString(R.string.backup_title), android.app.NotificationManager.IMPORTANCE_DEFAULT));
            nm.notify("sicherung", 1, new android.app.Notification.Builder(c, "sicherung").setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(c.getString(R.string.backup_title)).setContentText(text).setAutoCancel(true).build());
        } catch (Exception ignored) { }
    }

    static final class Ablehnung extends Exception { Ablehnung(int code) { super("HTTP " + code); } }

    static final String[] SPALTEN = {Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.BODY};

    /** Neues hochladen. Merkt sich die letzte Kennung und Nachrichten, die noch nicht gesendet waren. */
    static void abgleichen(Context c) throws Exception {
        synchronized (EINER) {
            Bundle z = c.getContentResolver().call(Uri.parse("content://de.schlenstedt.mp02.chat.zugang"), "zugang", null, null);
            if (z == null) { stoerung(c, c.getString(R.string.backup_no_chat)); return; }   // „Chat“ ist nicht eingerichtet
            SharedPreferences p = c.getSharedPreferences("sicherung", MODE_PRIVATE);
            if (!z.getString("url", "").equals(p.getString("url", ""))) p.edit().clear().putString("url", z.getString("url", "")).commit();   // anderer Server: alles
            long letzte = p.getLong("letzte", 0);
            // Steht unter der letzten Kennung nicht mehr dieselbe Nachricht, wurde sie geloescht oder der Speicher ist ein anderer
            // (Telefon neu aufgesetzt, App-Daten zurueckgespielt): von vorn. Bekanntes ueberspringt der Server.
            if (letzte > 0) try (Cursor q = c.getContentResolver().query(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, "" + letzte), SPALTEN, null, null, null)) {
                if (q == null) throw new java.io.IOException("SMS nicht lesbar");
                if (!q.moveToFirst() || q.getLong(2) != p.getLong("letzte_zeit", -1)) letzte = 0;
            }
            Set<String> offen = new HashSet<>(p.getStringSet("offen", new HashSet<>()));
            if (letzte == 0) offen.clear();
            JSONObject namen = namen(c);
            boolean neueNamen = namen.toString().hashCode() != p.getInt("namen", 0), erste = true;

            JSONArray l = new JSONArray();
            for (String id : new HashSet<>(offen))
                try (Cursor q = c.getContentResolver().query(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id), SPALTEN, null, null, null)) {
                    if (q == null || !q.moveToFirst()) offen.remove(id);   // geloescht
                    else if (dazu(l, q)) offen.remove(id);
                }
            while (true) {
                int n = 0;
                long bis = letzte, zeit = -1;
                try (Cursor q = c.getContentResolver().query(Telephony.Sms.CONTENT_URI, SPALTEN, Telephony.Sms._ID + ">?",
                        new String[]{String.valueOf(letzte)}, Telephony.Sms._ID + " ASC LIMIT " + PAKET)) {
                    if (q == null) throw new java.io.IOException("SMS nicht lesbar");
                    while (q.moveToNext()) {
                        n++; bis = q.getLong(0); zeit = q.getLong(2);
                        if (!dazu(l, q) && q.getInt(3) != Telephony.Sms.MESSAGE_TYPE_DRAFT) offen.add(q.getString(0));
                    }
                }
                if (n == 0 && !erste && l.length() == 0) break;
                JSONObject o = new JSONObject().put("sms", l);
                if (erste && neueNamen) o.put("namen", namen);
                senden(z, o);   // beim ersten Mal auch ohne Neues: so weiss der Server, dass der Abgleich lebt
                letzte = bis;
                SharedPreferences.Editor e = p.edit();
                if (n > 0) e.putLong("letzte_zeit", zeit);
                e.putLong("letzte", letzte).putStringSet("offen", new HashSet<>(offen));
                if (erste && neueNamen) e.putInt("namen", namen.toString().hashCode());
                e.commit();
                erste = false;
                l = new JSONArray();
                if (n < PAKET) break;
            }
            stoerung(c, null);
        }
    }

    /** Fertige Nachricht anfuegen; false, solange sie noch nicht gesendet ist (oder ein Entwurf). */
    static boolean dazu(JSONArray l, Cursor q) throws Exception {
        int typ = q.getInt(3);
        if (typ != Telephony.Sms.MESSAGE_TYPE_INBOX && typ != Telephony.Sms.MESSAGE_TYPE_SENT) return false;
        String an = q.getString(1), text = q.getString(4);
        if (an == null || an.isEmpty() || q.getLong(2) <= 1) return true;   // nichts, was man ablegen koennte (Zeit 1: Hilfszeile von tools/sms)
        if (an.length() > 60) an = an.substring(0, 60);
        if (text == null) text = "";
        if (text.length() > 6000) text = text.substring(0, 6000);
        JSONObject m = new JSONObject().put("a", an).put("d", q.getLong(2)).put("t", typ);
        if (einmalcode(text)) m.put("b", "").put("c", true); else m.put("b", text);
        l.put(m);
        return true;
    }

    static final Pattern WORT = Pattern.compile("(?iu:code|einmal|passwort|kennwort|password|passphrase|verifi|authenti|freigabe|bestätigungsnummer|sicherheitsnummer|\\botp\\b|\\b2fa\\b)|TAN\\b|\\bTan\\b|\\bP(IN|in)\\b");
    static final Pattern ZEICHEN = Pattern.compile("(?<![0-9])[0-9]{3}[ -][0-9]{3}(?![0-9])|(?<![0-9])[0-9]{4,10}(?![0-9])|\\b(?=[A-Z-]*[0-9])[A-Z0-9-]{4,12}\\b");

    /** Steht ein Einmalcode, eine TAN oder PIN im Text? Lieber einmal zu oft. */
    static boolean einmalcode(String t) {
        String s = t.trim();
        return s.matches("[0-9]{3}[ -]?[0-9]{1,5}") || (WORT.matcher(s).find() && ZEICHEN.matcher(s).find());
    }

    /** Alle Absender mit ihrem Namen aus den Kontakten; leer = kein Kontakt (mehr). */
    static JSONObject namen(Context c) throws Exception {
        java.util.TreeSet<String> nr = new java.util.TreeSet<>();
        try (Cursor q = c.getContentResolver().query(Telephony.Sms.CONTENT_URI, new String[]{"DISTINCT " + Telephony.Sms.ADDRESS}, null, null, null)) {
            while (q != null && q.moveToNext()) if (q.getString(0) != null && !q.getString(0).isEmpty() && q.getString(0).length() <= 60) nr.add(q.getString(0));
        }
        Sms.vergessen();
        Sms.namenLaden(c, nr);
        JSONObject o = new JSONObject();
        for (String n : nr) { String name = Sms.name(c, n); o.put(n, name.equals(n) ? "" : name); }
        return o;
    }

    static void senden(Bundle z, JSONObject o) throws Exception {
        byte[] b = o.toString().getBytes("UTF-8");
        HttpURLConnection h = (HttpURLConnection) new URL(z.getString("url") + "/v1/sms").openConnection();
        try {
            h.setConnectTimeout(15000); h.setReadTimeout(60000);
            h.setInstanceFollowRedirects(false);
            h.setRequestMethod("POST"); h.setDoOutput(true);
            h.setRequestProperty("Authorization", "Bearer " + z.getString("token"));
            if (!z.getString("cf_id", "").isEmpty()) {
                h.setRequestProperty("CF-Access-Client-Id", z.getString("cf_id"));
                h.setRequestProperty("CF-Access-Client-Secret", z.getString("cf_secret"));
            }
            h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            h.setFixedLengthStreamingMode(b.length);
            try (OutputStream s = h.getOutputStream()) { s.write(b); }
            int code = h.getResponseCode();
            if (code >= 300 && code < 500) throw new Ablehnung(code);   // falscher Schluessel oder Server ohne diese Funktion
            if (code != 200) throw new java.io.IOException("HTTP " + code);
        } finally { h.disconnect(); }
    }
}
