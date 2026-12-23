package de.schlenstedt.mp02.tickets;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import de.schlenstedt.mp02.ui.Netz;
import java.io.File;
import java.io.FileOutputStream;
import java.net.URLEncoder;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Holt Tickets (PDF oder Bild) vom eigenen Server. Der sucht sie bei jeder Anfrage in den Mails (server/api.php, postfach);
 * das Telefon selbst hat keinen Zugang zum Postfach. Ohne Schluessel (siehe Netz) tut diese Klasse nichts.
 */
final class Abholen {
    private Abholen() { }
    static final int NETZ = -1, POSTFACH = -2; // POSTFACH: Server erreichbar, aber er kommt nicht an die Mails
    private static final int JOB = 1;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("abholen", Context.MODE_PRIVATE); }
    static boolean da(Context c) { return !Netz.token(c).isEmpty(); }

    /** Buchungsnummer der Bahn: die eigene vom Server (z. B. Statusservice), sonst die allgemeine. */
    static String nummer(Context c) {
        String n = sp(c).getString("nummer", "");
        return n.isEmpty() ? "030 2970" : n;
    }

    /** Ergebnis: Zahl der neuen Tickets, NETZ oder POSTFACH. Nie im Hauptfaden rufen. */
    static synchronized int holen(Context c) {
        if (!da(c)) return 0;
        SharedPreferences sp = sp(c);
        // Name und Pruefsumme gemerkt: ein am Telefon entferntes Ticket kommt nicht wieder, ein geaendertes PDF schon
        Set<String> geholt = new HashSet<>(sp.getStringSet("geholt", new HashSet<String>()));
        Set<String> aktuell = new HashSet<>();
        File tmp = new File(c.getCacheDir(), "ticket.tmp");
        // Einmal nach dem Update: schon geholten Tickets Zuege und Plaetze nachtragen; Bilder konnte die alte Fassung nicht lesen
        boolean nachtragen = !sp.getBoolean("zuege", false);
        int neu = 0;
        boolean fehler = false;
        try {
            JSONObject antwort = new JSONObject(Netz.call(c, "a=ticket_liste"));
            String post = antwort.optString("postfach");
            if (antwort.has("bahn_nummer")) sp.edit().putString("nummer", antwort.optString("bahn_nummer")).commit();
            JSONArray a = antwort.getJSONArray("tickets");
            for (int i = 0; i < a.length(); i++) {
                String name = a.getJSONObject(i).getString("name"), k = name + "|" + a.getJSONObject(i).getString("summe");
                aktuell.add(k);
                boolean pdfDatei = name.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf"), bekannt = geholt.contains(k);
                if (bekannt && !nachtragen) continue;
                // Ein Ticket, das sich nicht laden oder lesen laesst, haelt die uebrigen nicht auf und gilt nicht als geholt:
                // Es wird beim naechsten Abruf wieder versucht, hoechstens viermal (sonst kaeme ein kaputtes PDF ewig wieder).
                int ergebnis = 0;
                try {
                    byte[] inhalt = Netz.laden(c, "a=ticket_holen&name=" + URLEncoder.encode(name, "UTF-8"));
                    try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(inhalt); }
                    ergebnis = pdfDatei ? PdfImport.lesen(c, tmp, PdfImport.titel(name), true, bekannt) : PdfImport.bild(c, tmp, PdfImport.titel(name));
                } catch (Exception | OutOfMemoryError e) { fehler = true; }
                neu += Math.max(0, ergebnis);
                String v = "versuch_" + Integer.toHexString(k.hashCode());
                if (ergebnis == 0 && !bekannt) {
                    int n = sp.getInt(v, 0) + 1;
                    sp.edit().putInt(v, n).commit();
                    if (n < 4) continue;
                }
                if (sp.contains(v)) sp.edit().remove(v).commit();
                geholt.add(k);
                sp.edit().putStringSet("geholt", new HashSet<>(geholt)).commit();
            }
            geholt.retainAll(aktuell); // was der Server nicht mehr hat, muss nicht gemerkt bleiben
            sp.edit().putStringSet("geholt", geholt).putBoolean("zuege", true).putLong("abruf", System.currentTimeMillis()).commit();
            if (neu == 0 && !post.equals("ok") && !post.equals("laeuft schon")) return POSTFACH;
            if (neu == 0 && fehler) return NETZ;
        } catch (Exception | OutOfMemoryError e) { return neu > 0 ? neu : NETZ; }
        finally { tmp.delete(); }
        return neu;
    }

    /** Viermal am Tag, damit das Ticket schon da ist, wenn im Zug das Netz fehlt. */
    static void planen(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (!da(c) || js.getPendingJob(JOB) != null) return;
        js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Dienst.class))
            .setPeriodic(6 * 3600000L).setPersisted(true).setRequiresBatteryNotLow(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }

    public static class Dienst extends JobService {
        @Override public boolean onStartJob(final JobParameters p) {
            if (android.os.SystemClock.elapsedRealtime() < 15 * 60000L) return false; // nicht in die Lastspitze nach dem Start
            new Thread(() -> { holen(this); jobFinished(p, false); }).start();
            return true;
        }
        @Override public boolean onStopJob(JobParameters p) { return false; }
    }
}
