package de.schlenstedt.mp02.kontakte;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.AggregationExceptions;
import android.provider.ContactsContract.CommonDataKinds.Email;
import android.provider.ContactsContract.CommonDataKinds.Event;
import android.provider.ContactsContract.CommonDataKinds.Organization;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.RawContacts;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Kontakte laufend mit iCloud abgleichen (CardDAV), mit der Anmeldung aus dem Kalender.
 *
 * Die Kontakte liegen in Androids Kontaktspeicher unter einem eigenen Konto. Dort merkt sich jeder Eintrag auch seinen
 * Stand: SYNC1 = Pfad in iCloud, SYNC2 = ETag, SYNC3 = Werte beim letzten Abgleich (Grundlage fuer den Vergleich), SYNC4 = Konflikt.
 * Android selbst vermerkt Aenderungen (DIRTY) und Loeschungen (DELETED). Fehlt ein Eintrag einfach nur, wird er neu geholt;
 * geloescht wird in iCloud nur, was am Telefon ausdruecklich geloescht wurde.
 *
 * Regeln:
 *  - iCloud -> Telefon laeuft immer. Telefon -> iCloud nur mit SCHREIBEN (ab Werk aus); bis dahin warten Aenderungen am Telefon.
 *  - Vor dem ersten Schreiben werden beide Seiten vollstaendig gesichert, vor jeder Aenderung die alte Karte.
 *  - Geschrieben wird nur mit passendem ETag und nur, was sich geaendert hat (s. Karte).
 *  - Mehr als GRENZE Loeschungen auf einmal bleiben stehen, bis sie bestaetigt sind, in beide Richtungen.
 *  - Name auf beiden Seiten verschieden geaendert: nichts anfassen, sondern fragen.
 *  - Am Telefon zusammengefuehrte Kontakte werden mit SCHREIBEN auch in iCloud eine Karte (s. zusammenlegen).
 *  - Eintraege ohne Namen oder ohne Nummer bleiben in iCloud und kommen nicht aufs Telefon.
 */
final class Abgleich {
    static final String TYP = "de.schlenstedt.mp02.icloud", KONTO = "iCloud";
    static final int GRENZE = 3, JOB = 51, JOB_SOFORT = 52;
    private static final Object SCHLOSS = new Object();
    static volatile boolean laeuft;

    static final class Stopp extends Exception { Stopp(String s) { super(s); } }

    /** Eintrag am Telefon samt Abgleichstand. */
    private static final class Eintrag {
        long id; int fassung; String uid, pfad, etag, basis, konflikt; boolean geaendert, geloescht;
    }

    private final Context c;
    private final ContentResolver r;
    private final SharedPreferences p;
    private Dav dav;
    private String buch;

    private Abgleich(Context c) { this.c = c.getApplicationContext(); r = c.getContentResolver(); p = prefs(c); }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("icloud", Context.MODE_PRIVATE); }

    // ---------- Schalter ----------

    static Account konto(Context c) {
        Account[] a = AccountManager.get(c).getAccountsByType(TYP);
        return a.length == 0 ? null : a[0];
    }
    static boolean an(Context c) { return konto(c) != null; }
    static boolean schreiben(Context c) { return prefs(c).getBoolean("schreiben", false); }

    /** Anmeldung aus dem Kalender {Nutzer, Passwort, Adresse}; null, wenn dort keine ist. Wird hier nie gespeichert. */
    static String[] zugang(Context c) {
        try (Cursor k = c.getContentResolver().query(Uri.parse("content://de.schlenstedt.mp02.kalender.anmeldung"), null, null, null, null)) {
            if (k == null || !k.moveToFirst() || k.getString(0).isEmpty()) return null;
            return new String[]{k.getString(0), k.getString(1), k.getString(2)};
        } catch (Exception e) { return null; } // Kalender fehlt oder ist aelter
    }

    static boolean einschalten(Context c) {
        if (an(c)) return true;
        prefs(c).edit().clear().commit();
        if (!AccountManager.get(c).addAccountExplicitly(new Account(KONTO, TYP), null, null)) return false;
        ContentValues v = new ContentValues();
        v.put(ContactsContract.Settings.ACCOUNT_NAME, KONTO);
        v.put(ContactsContract.Settings.ACCOUNT_TYPE, TYP);
        v.put(ContactsContract.Settings.UNGROUPED_VISIBLE, 1);
        try { c.getContentResolver().insert(alsAbgleich(ContactsContract.Settings.CONTENT_URI), v); } catch (Exception ignored) { }
        planen(c);
        return true;
    }

    /**
     * Konto entfernen: Android nimmt die Kontakte vom Telefon, in iCloud aendert sich nichts. Was iCloud noch nicht kennt
     * (neu angelegt oder geaendert, aber nie gesendet), bleibt als Kontakt nur auf dem Telefon. Misslingt das, bleibt der Abgleich an.
     */
    static void ausschalten(Context c) throws Exception {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        js.cancel(JOB); js.cancel(JOB_SOFORT);
        synchronized (SCHLOSS) {
            Account a = konto(c);
            if (a != null) try { new Abgleich(c).ungesendetesBehalten(); } catch (Exception e) { planen(c); throw e; }
            if (a != null) AccountManager.get(c).removeAccountExplicitly(a);
            prefs(c).edit().clear().commit();
        }
    }

    private void ungesendetesBehalten() throws Exception {
        ArrayList<ContentProviderOperation> o = new ArrayList<>();
        for (Eintrag e : eintraege()) {
            if (e.geloescht) continue;
            JSONObject w = werte(e.id);
            if (w == null || (e.pfad != null && (!e.geaendert || (e.basis != null && gleich(new JSONObject(e.basis), w))))) continue;
            if (w.optString("name").isEmpty() && liste(w, "tel").isEmpty() && liste(w, "mail").isEmpty()) continue;
            int nr = o.size();
            o.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI).withValue(RawContacts.ACCOUNT_TYPE, null).withValue(RawContacts.ACCOUNT_NAME, null).build());
            List<ContentValues> z = new ArrayList<>();
            if (!w.optString("name").isEmpty()) z.add(zeile(StructuredName.CONTENT_ITEM_TYPE, StructuredName.DISPLAY_NAME, w.optString("name")));
            for (String x : liste(w, "tel")) z.add(zeile(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER, x, Phone.TYPE, Phone.TYPE_MOBILE));
            for (String x : liste(w, "mail")) z.add(zeile(Email.CONTENT_ITEM_TYPE, Email.ADDRESS, x, Email.TYPE, Email.TYPE_OTHER));
            for (ContentValues v : z) o.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValues(v).withValueBackReference(Data.RAW_CONTACT_ID, nr).build());
        }
        if (!o.isEmpty()) r.applyBatch(ContactsContract.AUTHORITY, o);
    }

    // ---------- Auftraege ----------

    /** Zweimal am Tag, um 0 und um 12 Uhr (sobald danach Netz da ist); jeder Lauf plant den naechsten. */
    static void planen(Context c) {
        java.util.Calendar k = java.util.Calendar.getInstance();
        int h = k.get(java.util.Calendar.HOUR_OF_DAY);
        k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
        if (h < 12) k.set(java.util.Calendar.HOUR_OF_DAY, 12); else { k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.add(java.util.Calendar.DAY_OF_MONTH, 1); }
        planen(c, Math.max(60000, k.getTimeInMillis() - System.currentTimeMillis()));
    }
    private static void planen(Context c, long warten) {
        ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).schedule(new JobInfo.Builder(JOB, new ComponentName(c, Auftrag.class))
            .setMinimumLatency(warten).setPersisted(true).setRequiresBatteryNotLow(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }
    /** Falls kein Lauf geplant ist oder noch der alte Takt (alle 4 Stunden) gilt. */
    static void nachplanen(Context c) {
        if (!an(c) || laeuft) return;
        JobInfo j = ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).getPendingJob(JOB);
        if (j == null || j.isPeriodic()) planen(c);
    }

    /** Nach einer Aenderung in der App: bald abgleichen, sobald Netz da ist. */
    static void bald(Context c) {
        if (!an(c) || !schreiben(c)) return;
        ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).schedule(new JobInfo.Builder(JOB_SOFORT, new ComponentName(c, Auftrag.class))
            .setMinimumLatency(5000).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }

    public static class Auftrag extends JobService {
        @Override public boolean onStartJob(final JobParameters j) {
            if (!an(this)) return false;
            final boolean takt = j.getJobId() == JOB;
            if (takt && android.os.SystemClock.elapsedRealtime() < 15 * 60000L) { planen(this, 15 * 60000L); return false; } // nicht in die Last nach dem Start
            new Thread(() -> { lauf(this); jobFinished(j, false); if (takt && an(this)) planen(this); }).start();
            return true;
        }
        @Override public boolean onStopJob(JobParameters j) { return false; }
    }

    // ---------- Ablauf ----------

    /** Einmal abgleichen. Gibt eine Fehlermeldung oder null zurueck. */
    static String lauf(Context c) { return lauf(c, false); }

    private static String lauf(Context c, boolean schreibenAn) {
        synchronized (SCHLOSS) {
            laeuft = true;
            String f;
            boolean abgelehnt = false;
            try {
                if (!an(c)) return null;
                Abgleich a = new Abgleich(c);
                f = a.anmelden();
                if (f == null) {
                    a.abgleichen();
                    if (schreibenAn) { a.sichern(); a.p.edit().putBoolean("schreiben", true).commit(); a.abgleichen(); }
                    a.p.edit().putLong("letzte", System.currentTimeMillis()).apply();
                }
            } catch (SecurityException e) { f = c.getString(R.string.sync_password); abgelehnt = true;
            } catch (java.net.UnknownHostException | java.net.ConnectException | java.net.SocketTimeoutException e) { f = c.getString(R.string.common_no_connection);
            } catch (Exception e) { f = c.getString(R.string.sync_failed, e instanceof Dav.Fehler || e instanceof Stopp ? e.getMessage() : e.getClass().getSimpleName());
            } finally { laeuft = false; }
            prefs(c).edit().putString("fehler", f).commit();
            // Ein abgelehntes Passwort (Apple widerruft App-Passwoerter bei jeder Passwortaenderung) heilt nicht von selbst
            // und fiele sonst erst auf, wenn Kontakte fehlen: am Startbildschirm melden, bis es wieder klappt.
            if (abgelehnt) de.schlenstedt.mp02.ui.Stoerung.melden(c, "iCloud: " + f, MainActivity.class);
            else if (f == null) de.schlenstedt.mp02.ui.Stoerung.weg(c);
            return f;
        }
    }

    /** Schreiben erlauben: erst beide Seiten vollstaendig sichern; misslingt das, bleibt es aus. */
    static String schreibenAn(Context c) { return lauf(c, true); }
    static void schreibenAus(Context c) { synchronized (SCHLOSS) { prefs(c).edit().putBoolean("schreiben", false).commit(); } }

    private String anmelden() throws Exception {
        if (System.currentTimeMillis() < 1_700_000_000_000L) return c.getString(R.string.sync_clock);
        if (c.checkSelfPermission(android.Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) return c.getString(R.string.change_not_allowed);
        String[] z = zugang(c);
        if (z == null) return c.getString(R.string.sync_no_login);
        dav = new Dav(z[2].isEmpty() ? "https://contacts.icloud.com" : z[2], z[0], z[1]);
        buch = dav.buch();
        return buch == null ? c.getString(R.string.sync_no_book) : null;
    }

    private void abgleichen() throws Exception {
        List<Eintrag> hier = eintraege();
        boolean offen = false;
        for (Eintrag e : hier) if (e.geaendert || e.geloescht || !e.konflikt.isEmpty()) offen = true;
        if (schreiben(c) && !gruppen(hier).isEmpty()) offen = true;
        String stand = dav.stand(buch);
        if (!offen && !stand.isEmpty() && stand.equals(p.getString("stand", "")) && !hier.isEmpty()) { zaehlen(0); return; }

        Map<String, String> dort = dav.liste(buch);
        Map<String, Eintrag> nachPfad = new HashMap<>();
        for (Eintrag e : hier) {
            // angelegt, aber die Antwort ging verloren: die Karte ist schon in iCloud, also verknuepfen statt doppelt anlegen
            if (e.pfad == null && e.uid != null) for (String d : dort.keySet()) if (d.endsWith("/" + e.uid + ".vcf")) { e.pfad = d; e.etag = ""; merke(e, null); break; }
            if (e.pfad != null) nachPfad.put(e.pfad, e);
        }

        // 1. In iCloud verschwunden
        List<Eintrag> fehlt = new ArrayList<>();
        for (Eintrag e : hier) if (e.pfad != null && !dort.containsKey(e.pfad)) {
            if (e.geloescht) entferne(e);                       // auf beiden Seiten geloescht
            else if (!e.geaendert) fehlt.add(e);
            else if ("telefon".equals(e.konflikt)) { e.pfad = null; e.etag = null; e.uid = null; e.basis = null; e.konflikt = ""; merke(e, null); } // behalten: neu anlegen
            else if ("icloud".equals(e.konflikt)) entferne(e);
            else merke(e, "weg");                               // hier geaendert, dort geloescht: fragen
        }
        int freiHier = p.getInt("frei_telefon", 0), freiDort = p.getInt("frei_icloud", 0);
        boolean sperre = fehlt.size() > Math.max(GRENZE, freiHier);
        if (!sperre) for (Eintrag e : fehlt) entferne(e);

        // 2. Neu oder geaendert in iCloud
        JSONObject ohne = new JSONObject(p.getString("ohne", "{}")), ohneNeu = new JSONObject(); // Karten, die nicht aufs Telefon kommen
        List<String> holen = new ArrayList<>();
        boolean erstes = !p.getBoolean("gesichert", false);       // erstes Mal (oder dabei abgebrochen): alles holen und als Sicherung ablegen
        for (Map.Entry<String, String> d : dort.entrySet()) {
            Eintrag e = nachPfad.get(d.getKey());
            if (!erstes && e == null && d.getValue().equals(ohne.optString(d.getKey()))) { ohneNeu.put(d.getKey(), d.getValue()); continue; }
            if (erstes || e == null || !d.getValue().equals(e.etag)) holen.add(d.getKey());
        }
        File sicherung = erstes ? datei("icloud", "vcf") : null;
        int geholt = 0;
        List<Object[]> leer = new ArrayList<>();                  // am Telefon vorhanden, in iCloud jetzt ohne Namen oder Nummer: Eintrag, Pfad, Etag
        for (int i = 0; i < holen.size(); i += 10) {
            Map<String, String[]> karten = dav.hole(buch, holen.subList(i, Math.min(holen.size(), i + 10)));
            ArrayList<ContentProviderOperation> neu = new ArrayList<>();
            for (Map.Entry<String, String[]> x : karten.entrySet()) {
                geholt++;
                String pfad = x.getKey(), etag = x.getValue()[0];
                if (erstes) anhaengen(sicherung, x.getValue()[1]);
                Karte k = new Karte(x.getValue()[1]);
                Eintrag e = nachPfad.get(pfad);
                if (e != null && e.geloescht) { entferne(e); e = null; }  // hier geloescht, dort inzwischen geaendert: die Aenderung bleibt
                if (e != null && e.geaendert) {                           // beide Seiten: Schritt 3
                    if (e.basis == null) { e.basis = basis(k); merke(e, null); }
                    continue;
                }
                if (!k.brauchbar()) { if (e != null) leer.add(new Object[]{e, pfad, etag}); else ohneNeu.put(pfad, etag); continue; }
                if (e == null) anlegen(neu, k, pfad, etag); else ersetze(e, k, etag);
            }
            if (!neu.isEmpty()) r.applyBatch(ContactsContract.AUTHORITY, neu);
        }
        // Karten ohne Namen oder Nummer verschwinden vom Telefon wie geloeschte: mehr als die Grenze (zusammen mit den
        // verschwundenen) bleiben stehen, bis sie bestaetigt sind. Eine falsch gelesene Antwort raeumt so nicht das Telefon leer.
        boolean sperreLeer = !leer.isEmpty() && fehlt.size() + leer.size() > Math.max(GRENZE, freiHier);
        if (!sperreLeer) for (Object[] x : leer) { entferne((Eintrag) x[0]); ohneNeu.put((String) x[1], (String) x[2]); }
        // erst wenn wirklich alles da ist, gilt die Sicherung und duerfen die einmal uebertragenen Kontakte weichen
        if (erstes) {
            if (geholt < holen.size()) throw new Stopp(geholt + "/" + holen.size());
            p.edit().putBoolean("gesichert", true).commit();
        }
        if (!p.getBoolean("uebernommen", false)) { uebernehmen(); p.edit().putBoolean("uebernommen", true).commit(); }

        // 3. Am Telefon geaendert, angelegt oder geloescht
        int wartet = 0, konflikte = 0, weg = 0;
        boolean darf = schreiben(c);
        List<Eintrag> loeschen = new ArrayList<>();
        for (Eintrag e : eintraege()) {
            if (e.geloescht) { if (e.pfad == null) entferne(e); else loeschen.add(e); continue; }
            if ("weg".equals(e.konflikt)) { konflikte++; continue; }
            if (!e.geaendert && e.konflikt.isEmpty()) continue;
            switch (hoch(e, darf)) { case 1: wartet++; break; case 2: konflikte++; break; default: break; }
        }
        if (!darf) wartet += loeschen.size();
        else if (loeschen.size() > Math.max(GRENZE, freiDort)) weg = loeschen.size();
        else for (Eintrag e : loeschen) if (!loesche(e, dort)) wartet++;
        if (darf) for (List<Eintrag> g : gruppen(eintraege())) if (!zusammenlegen(g, ohneNeu)) wartet++;

        p.edit().putString("stand", sperre || sperreLeer ? "" : stand).putString("ohne", ohneNeu.toString())
            .putInt("fehlt", (sperre ? fehlt.size() : 0) + (sperreLeer ? leer.size() : 0)).putInt("weg", weg).putInt("wartet", wartet).putInt("konflikte", konflikte)
            .remove("frei_telefon").remove("frei_icloud").commit();
        zaehlen(wartet);
    }

    private void zaehlen(int wartet) {
        try (Cursor k = r.query(RawContacts.CONTENT_URI, new String[]{RawContacts._ID}, RawContacts.ACCOUNT_TYPE + "=? AND " + RawContacts.DELETED + "=0", new String[]{TYP}, null)) {
            p.edit().putInt("anzahl", k == null ? 0 : k.getCount()).putInt("wartet", wartet).commit();
        }
    }

    // ---------- Telefon -> iCloud ----------

    /** Eine Aenderung vom Telefon. 0 = erledigt, 1 = wartet, 2 = Konflikt. */
    private int hoch(Eintrag e, boolean darf) throws Exception {
        JSONObject jetzt = werte(e.id);
        if (jetzt == null) return 0;
        if (e.pfad == null) return darf ? neuInIcloud(e, jetzt) : 1;
        JSONObject vorher = e.basis == null ? null : new JSONObject(e.basis);
        if (vorher != null && gleich(vorher, jetzt)) {           // z. B. nur Favorit: nichts zu senden
            Map<String, String[]> x = dav.hole(buch, Collections.singletonList(e.pfad));
            String[] s = x.get(e.pfad);
            if (s == null) return 1;
            Karte k = new Karte(s[1]);
            if (k.brauchbar()) ersetze(e, k, s[0]); else entferne(e);
            return 0;
        }
        String[] s = dav.hole(buch, Collections.singletonList(e.pfad)).get(e.pfad);
        if (s == null) return 1;                                  // eben verschwunden: naechster Lauf
        Karte k = new Karte(s[1]);
        if (vorher == null) vorher = new JSONObject(basis(k));

        boolean nameHier = !vorher.optString("name").equals(jetzt.optString("name")) && !jetzt.optString("name").isEmpty();
        boolean nameDort = !vorher.optString("zeilen").equals(k.namenszeilen());
        if (nameHier && nameDort && !k.name().equals(jetzt.optString("name")) && !"telefon".equals(e.konflikt) && !"icloud".equals(e.konflikt)) {
            merke(e, "name:" + k.name());
            return 2;
        }
        if ("icloud".equals(e.konflikt)) nameHier = false;
        if (!darf) { if (e.konflikt.startsWith("name:")) merke(e, ""); return 1; }

        if (nameHier && !k.name().equals(jetzt.optString("name"))) k.name(jetzt.optString("name"), namensteile(e.id));
        for (String x : fehlend(vorher, jetzt, "tel")) k.nummerWeg(x);
        for (String x : fehlend(jetzt, vorher, "tel")) k.nummerDazu(x);
        for (String x : fehlend(vorher, jetzt, "mail")) k.mailWeg(x);
        for (String x : fehlend(jetzt, vorher, "mail")) k.mailDazu(x);
        String neu = k.toString(), etag = s[0];
        if (!neu.equals(s[1])) {
            aufheben(e.pfad, s[1]);
            try { dav.schreibe(buch, e.pfad, neu, s[0]); }
            catch (Dav.Fehler f) { if (f.code == 412) return 1; throw f; } // gerade in iCloud geaendert: naechster Lauf vergleicht neu
        }
        return nachlesen(e);
    }

    private int neuInIcloud(Eintrag e, JSONObject jetzt) throws Exception {
        String name = jetzt.optString("name");
        if (name.isEmpty()) return 1;
        if (e.uid == null) { e.uid = UUID.randomUUID().toString().toUpperCase(Locale.ROOT); merke(e, null); } // vor dem Senden merken, siehe oben
        Karte k = Karte.neu(e.uid, name, namensteile(e.id));
        for (String x : liste(jetzt, "tel")) k.nummerDazu(x);
        for (String x : liste(jetzt, "mail")) k.mailDazu(x);
        String pfad = Dav.pfad(buch) + e.uid + ".vcf";
        try { dav.schreibe(buch, pfad, k.toString(), null); }
        catch (Dav.Fehler f) { if (f.code != 412) throw f; }       // gibt es schon: war unser eigener frueherer Versuch
        e.pfad = pfad; e.etag = ""; e.basis = basis(k);
        merke(e, null);
        return nachlesen(e);
    }

    /** Nach dem Schreiben die Fassung des Servers uebernehmen (iCloud schreibt Karten um und nennt den ETag nicht). */
    private int nachlesen(Eintrag e) throws Exception {
        String[] s = dav.hole(buch, Collections.singletonList(e.pfad)).get(e.pfad);
        if (s == null) return 1;
        ersetze(e, new Karte(s[1]), s[0]);
        return 0;
    }

    private boolean loesche(Eintrag e, Map<String, String> dort) throws Exception {
        if (!e.etag.equals(dort.get(e.pfad))) return false;
        String[] s = dav.hole(buch, Collections.singletonList(e.pfad)).get(e.pfad);
        if (s != null) {
            if (!s[0].equals(e.etag)) return false;
            aufheben(e.pfad, s[1]);
            try { dav.loesche(buch, e.pfad, e.etag); }
            catch (Dav.Fehler f) { if (f.code == 412) return false; if (f.code != 404) throw f; }
        }
        entferne(e);
        return true;
    }

    // ---------- Zusammengefuehrte Kontakte ----------

    /** iCloud-Eintraege, die am Telefon ausdruecklich zu einem Kontakt zusammengefuehrt sind (nicht, was Android von selbst zusammenfasst). Der namensgebende steht vorn. */
    private List<List<Eintrag>> gruppen(List<Eintrag> alle) {
        Map<Long, Eintrag> nachId = new HashMap<>();
        Map<Long, Set<Long>> zu = new HashMap<>();
        for (Eintrag e : alle) if (!e.geloescht) nachId.put(e.id, e);
        try (Cursor k = r.query(AggregationExceptions.CONTENT_URI, new String[]{AggregationExceptions.RAW_CONTACT_ID1, AggregationExceptions.RAW_CONTACT_ID2, AggregationExceptions.TYPE}, null, null, null)) {
            while (k != null && k.moveToNext()) {
                long a = k.getLong(0), b = k.getLong(1);
                if (k.getInt(2) != AggregationExceptions.TYPE_KEEP_TOGETHER || a == b || !nachId.containsKey(a) || !nachId.containsKey(b) || kontakt(a) != kontakt(b)) continue;
                zu.computeIfAbsent(a, x -> new HashSet<>()).add(b); zu.computeIfAbsent(b, x -> new HashSet<>()).add(a);
            }
        }
        List<List<Eintrag>> l = new ArrayList<>();
        Set<Long> fertig = new HashSet<>();
        for (Long start : zu.keySet()) {
            if (!fertig.add(start)) continue;
            List<Long> g = new ArrayList<>(Collections.singletonList(start));
            for (int i = 0; i < g.size(); i++) for (Long n : zu.get(g.get(i))) if (fertig.add(n)) g.add(n);
            Collections.sort(g);
            long vorn = 0;
            try (Cursor k = r.query(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, kontakt(start)), new String[]{ContactsContract.Contacts.NAME_RAW_CONTACT_ID}, null, null, null)) { if (k != null && k.moveToFirst()) vorn = k.getLong(0); }
            if (g.remove(vorn)) g.add(0, vorn);
            List<Eintrag> x = new ArrayList<>();
            for (Long n : g) x.add(nachId.get(n));
            l.add(x);
        }
        return l;
    }
    private long kontakt(long roh) {
        try (Cursor k = r.query(ContentUris.withAppendedId(RawContacts.CONTENT_URI, roh), new String[]{RawContacts.CONTACT_ID}, null, null, null)) { return k != null && k.moveToFirst() ? k.getLong(0) : -roh; }
    }

    /**
     * Aus mehreren Karten in iCloud eine machen: alles in die erste, zuruecklesen, und erst wenn dort jede Nummer und Mailadresse steht,
     * die uebrigen loeschen (alle vorher gesichert). Bricht es dazwischen ab, macht der naechste Lauf weiter. false = wartet.
     */
    private boolean zusammenlegen(List<Eintrag> g, JSONObject ohne) throws Exception {
        List<String> pfade = new ArrayList<>();
        for (Eintrag e : g) { if (e.pfad == null || e.uid == null || e.geaendert || !e.konflikt.isEmpty()) return false; pfade.add(e.pfad); }
        if (g.size() > 5) return false;                           // so viele Karten einer Person: eher ein Irrtum
        Map<String, String[]> s = dav.hole(buch, pfade);
        for (Eintrag e : g) if (s.get(e.pfad) == null || !s.get(e.pfad)[0].equals(e.etag)) return false; // eben geaendert: naechster Lauf
        Eintrag haupt = g.get(0);
        Karte k = new Karte(s.get(haupt.pfad)[1]);
        Set<String> tel = new HashSet<>(), mail = new HashSet<>();
        for (Eintrag e : g) {
            Karte x = new Karte(s.get(e.pfad)[1]);
            for (Karte.Nummer n : x.nummern()) tel.add(ziffern(n.nr));
            for (String m : x.mails()) mail.add(m.toLowerCase(Locale.ROOT));
            if (e != haupt) k.dazuAus(x);
        }
        for (Eintrag e : g) aufheben(e.pfad, s.get(e.pfad)[1]);
        if (!k.toString().equals(s.get(haupt.pfad)[1])) {
            try { dav.schreibe(buch, haupt.pfad, k.toString(), haupt.etag); }
            catch (Dav.Fehler f) { if (f.code == 412) return false; throw f; }
        }
        String[] neu = dav.hole(buch, Collections.singletonList(haupt.pfad)).get(haupt.pfad);
        if (neu == null) return false;
        k = new Karte(neu[1]);
        for (Karte.Nummer n : k.nummern()) tel.remove(ziffern(n.nr));
        for (String m : k.mails()) mail.remove(m.toLowerCase(Locale.ROOT));
        if (!tel.isEmpty() || !mail.isEmpty()) throw new Stopp(c.getString(R.string.sync_merge));

        // Gruppen („Familie“) nennen ihre Mitglieder: die neue Karte tritt an die Stelle der alten
        List<String> andere = new ArrayList<>();
        for (java.util.Iterator<String> i = ohne.keys(); i.hasNext(); ) andere.add(i.next());
        for (int i = 0; i < andere.size(); i += 10) for (Map.Entry<String, String[]> x : dav.hole(buch, andere.subList(i, Math.min(andere.size(), i + 10))).entrySet()) {
            Karte f = new Karte(x.getValue()[1]);
            if (!f.gruppe()) continue;
            for (Eintrag e : g) if (e != haupt) f.mitglied(new Karte(s.get(e.pfad)[1]).uid(), k.uid());
            if (f.toString().equals(x.getValue()[1])) continue;
            aufheben(x.getKey(), x.getValue()[1]);
            try { dav.schreibe(buch, x.getKey(), f.toString(), x.getValue()[0]); }
            catch (Dav.Fehler y) { if (y.code == 412) return false; throw y; }
            ohne.put(x.getKey(), "");                             // naechster Lauf liest sie neu
        }

        boolean fav = false, alle = true;
        for (Eintrag e : g) try (Cursor q = r.query(ContentUris.withAppendedId(RawContacts.CONTENT_URI, e.id), new String[]{RawContacts.STARRED}, null, null, null)) { if (q != null && q.moveToFirst() && q.getInt(0) != 0) fav = true; }
        ersetze(haupt, k, neu[0]);
        if (fav) { ContentValues v = new ContentValues(); v.put(RawContacts.STARRED, 1); r.update(ContentUris.withAppendedId(ROH, haupt.id), v, null, null); }
        for (Eintrag e : g) if (e != haupt) {
            try { dav.loesche(buch, e.pfad, e.etag); }
            catch (Dav.Fehler f) { if (f.code == 412) { alle = false; continue; } if (f.code != 404) throw f; }
            entferne(e);
        }
        return alle;
    }

    // ---------- Androids Kontaktspeicher ----------

    private static Uri alsAbgleich(Uri u) {
        return u.buildUpon().appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(RawContacts.ACCOUNT_NAME, KONTO).appendQueryParameter(RawContacts.ACCOUNT_TYPE, TYP).build();
    }
    private static final Uri ROH = alsAbgleich(RawContacts.CONTENT_URI), DATEN = alsAbgleich(Data.CONTENT_URI);

    private List<Eintrag> eintraege() throws Exception {
        List<Eintrag> l = new ArrayList<>();
        try (Cursor k = r.query(RawContacts.CONTENT_URI, new String[]{RawContacts._ID, RawContacts.VERSION, RawContacts.SOURCE_ID, RawContacts.SYNC1,
                RawContacts.SYNC2, RawContacts.SYNC3, RawContacts.SYNC4, RawContacts.DIRTY, RawContacts.DELETED}, RawContacts.ACCOUNT_TYPE + "=?", new String[]{TYP}, null)) {
            if (k == null) throw new Stopp("Kontaktspeicher");
            while (k.moveToNext()) {
                Eintrag e = new Eintrag();
                e.id = k.getLong(0); e.fassung = k.getInt(1); e.uid = k.getString(2); e.pfad = k.getString(3); e.etag = k.getString(4); e.basis = k.getString(5);
                e.konflikt = k.getString(6) == null ? "" : k.getString(6); e.geaendert = k.getInt(7) != 0; e.geloescht = k.getInt(8) != 0;
                l.add(e);
            }
        }
        return l;
    }

    /** Abgleichstand speichern, ohne die Kennzeichnung als geaendert zu loeschen; konflikt null = unveraendert. */
    private void merke(Eintrag e, String konflikt) {
        if (konflikt != null) e.konflikt = konflikt;
        ContentValues v = new ContentValues();
        v.put(RawContacts.SOURCE_ID, e.uid); v.put(RawContacts.SYNC1, e.pfad); v.put(RawContacts.SYNC2, e.etag); v.put(RawContacts.SYNC3, e.basis); v.put(RawContacts.SYNC4, e.konflikt);
        r.update(ContentUris.withAppendedId(ROH, e.id), v, null, null);
    }

    private void entferne(Eintrag e) { r.delete(ContentUris.withAppendedId(ROH, e.id), null, null); }

    private static String basis(Karte k) throws Exception {
        JSONArray t = new JSONArray();
        for (Karte.Nummer n : k.nummern()) t.put(n.nr);
        return new JSONObject().put("name", ohneNamenszeile(k) ? "" : k.name()).put("zeilen", k.namenszeilen()).put("tel", t).put("mail", new JSONArray(k.mails())).toString();
    }

    /** Firmen: kein Personenname, Android zeigt dann den Firmennamen. */
    private static boolean ohneNamenszeile(Karte k) { return k.firma() && String.join("", k.n()).isEmpty() && !k.org()[0].isEmpty(); }

    /** Was am Telefon steht: Name, Nummern, Mailadressen. null = Eintrag gibt es nicht mehr. */
    private JSONObject werte(long id) throws Exception {
        String name = "";
        JSONArray t = new JSONArray(), m = new JSONArray();
        try (Cursor k = r.query(Data.CONTENT_URI, new String[]{Data.MIMETYPE, Data.DATA1}, Data.RAW_CONTACT_ID + "=?", new String[]{"" + id}, Data._ID)) {
            if (k == null) return null;
            while (k.moveToNext()) {
                String a = k.getString(0), w = k.getString(1);
                if (w == null || w.trim().isEmpty()) continue;
                if (StructuredName.CONTENT_ITEM_TYPE.equals(a)) name = w.trim();
                else if (Phone.CONTENT_ITEM_TYPE.equals(a)) t.put(w.trim());
                else if (Email.CONTENT_ITEM_TYPE.equals(a)) m.put(w.trim());
            }
        }
        return new JSONObject().put("name", name).put("tel", t).put("mail", m);
    }

    private String[] namensteile(long id) {
        try (Cursor k = r.query(Data.CONTENT_URI, new String[]{StructuredName.FAMILY_NAME, StructuredName.GIVEN_NAME, StructuredName.MIDDLE_NAME, StructuredName.PREFIX, StructuredName.SUFFIX},
                Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?", new String[]{"" + id, StructuredName.CONTENT_ITEM_TYPE}, null)) {
            if (k == null || !k.moveToFirst()) return new String[5];
            return new String[]{k.getString(0), k.getString(1), k.getString(2), k.getString(3), k.getString(4)};
        }
    }

    private static List<String> liste(JSONObject o, String was) {
        List<String> l = new ArrayList<>();
        JSONArray a = o.optJSONArray(was);
        for (int i = 0; a != null && i < a.length(); i++) if (!l.contains(a.optString(i))) l.add(a.optString(i));
        return l;
    }
    /** Was in a steht, aber nicht in b. */
    private static List<String> fehlend(JSONObject a, JSONObject b, String was) { List<String> l = liste(a, was); l.removeAll(liste(b, was)); return l; }
    /** Zum Wiedererkennen: Schreibweise der Nummer und des Namens zaehlt nicht. */
    private static String ziffern(String nr) { return Karte.ziffern(nr); }
    private static String glatt(String s) { return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC).replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT); }
    private static boolean gleich(JSONObject vorher, JSONObject jetzt) {
        return vorher.optString("name").equals(jetzt.optString("name")) && new HashSet<>(liste(vorher, "tel")).equals(new HashSet<>(liste(jetzt, "tel")))
            && new HashSet<>(liste(vorher, "mail")).equals(new HashSet<>(liste(jetzt, "mail")));
    }

    private void anlegen(ArrayList<ContentProviderOperation> o, Karte k, String pfad, String etag) throws Exception {
        int nr = o.size();
        o.add(ContentProviderOperation.newInsert(ROH).withValue(RawContacts.ACCOUNT_NAME, KONTO).withValue(RawContacts.ACCOUNT_TYPE, TYP).withValue(RawContacts.SOURCE_ID, k.uid())
            .withValue(RawContacts.SYNC1, pfad).withValue(RawContacts.SYNC2, etag).withValue(RawContacts.SYNC3, basis(k)).withValue(RawContacts.SYNC4, "").withYieldAllowed(true).build());
        for (ContentValues v : zeilen(k)) o.add(ContentProviderOperation.newInsert(DATEN).withValues(v).withValueBackReference(Data.RAW_CONTACT_ID, nr).build());
    }

    /** Inhalt durch die Fassung aus iCloud ersetzen. Der Eintrag selbst bleibt, damit Favorit und Zusammenfuehrung bleiben. */
    private void ersetze(Eintrag e, Karte k, String etag) throws Exception {
        Set<String> vorn = new HashSet<>(); // bevorzugte Nummer, namensgebender Eintrag
        try (Cursor q = r.query(Data.CONTENT_URI, new String[]{Data.MIMETYPE, Data.DATA1}, Data.RAW_CONTACT_ID + "=? AND " + Data.IS_SUPER_PRIMARY + "<>0", new String[]{"" + e.id}, null)) {
            while (q != null && q.moveToNext()) vorn.add(q.getString(0) + (StructuredName.CONTENT_ITEM_TYPE.equals(q.getString(0)) ? "" : q.getString(1)));
        }
        ArrayList<ContentProviderOperation> o = new ArrayList<>();
        // wurde der Eintrag seit dem Lesen angefasst, bricht das hier ab und der naechste Lauf sieht die Aenderung
        o.add(ContentProviderOperation.newAssertQuery(ContentUris.withAppendedId(RawContacts.CONTENT_URI, e.id)).withValue(RawContacts.VERSION, e.fassung).withExpectedCount(1).build());
        o.add(ContentProviderOperation.newDelete(DATEN).withSelection(Data.RAW_CONTACT_ID + "=?", new String[]{"" + e.id}).build());
        for (ContentValues v : zeilen(k)) {
            String a = v.getAsString(Data.MIMETYPE);
            if (vorn.contains(a + (StructuredName.CONTENT_ITEM_TYPE.equals(a) ? "" : v.getAsString(Data.DATA1)))) { v.put(Data.IS_PRIMARY, 1); v.put(Data.IS_SUPER_PRIMARY, 1); }
            v.put(Data.RAW_CONTACT_ID, e.id);
            o.add(ContentProviderOperation.newInsert(DATEN).withValues(v).build());
        }
        o.add(ContentProviderOperation.newUpdate(ContentUris.withAppendedId(ROH, e.id)).withValue(RawContacts.SOURCE_ID, k.uid()).withValue(RawContacts.SYNC1, e.pfad)
            .withValue(RawContacts.SYNC2, etag).withValue(RawContacts.SYNC3, basis(k)).withValue(RawContacts.SYNC4, "").withValue(RawContacts.DIRTY, 0).build());
        try { r.applyBatch(ContactsContract.AUTHORITY, o); }
        catch (android.content.OperationApplicationException x) { p.edit().remove("stand").commit(); }
    }

    private static ContentValues zeile(String art, Object... w) {
        ContentValues v = new ContentValues();
        v.put(Data.MIMETYPE, art);
        for (int i = 0; i < w.length; i += 2) if (w[i + 1] instanceof Integer) v.put((String) w[i], (Integer) w[i + 1]); else v.put((String) w[i], (String) w[i + 1]);
        return v;
    }

    private static List<ContentValues> zeilen(Karte k) {
        List<ContentValues> l = new ArrayList<>();
        String[] n = k.n(), o = k.org();
        if (!ohneNamenszeile(k)) {
            ContentValues v = zeile(StructuredName.CONTENT_ITEM_TYPE, StructuredName.DISPLAY_NAME, k.name());
            // Namensteile nur, wenn sie den angezeigten Namen ergeben: sonst zeigt Android die Teile statt des Namens
            if (k.name().equals((n[3] + " " + n[1] + " " + n[2] + " " + n[0] + " " + n[4]).trim().replaceAll("\\s+", " "))) { v.put(StructuredName.FAMILY_NAME, n[0]); v.put(StructuredName.GIVEN_NAME, n[1]); v.put(StructuredName.MIDDLE_NAME, n[2]); v.put(StructuredName.PREFIX, n[3]); v.put(StructuredName.SUFFIX, n[4]); }
            l.add(v);
        }
        if (!o[0].isEmpty()) l.add(zeile(Organization.CONTENT_ITEM_TYPE, Organization.COMPANY, o[0], Organization.DEPARTMENT, o.length > 1 ? o[1] : "", Organization.TYPE, Organization.TYPE_WORK));
        for (Karte.Nummer x : k.nummern()) l.add(zeile(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER, x.nr, Phone.TYPE, x.art, Phone.LABEL, x.art == 0 ? x.marke : null));
        for (String m : k.mails()) l.add(zeile(Email.CONTENT_ITEM_TYPE, Email.ADDRESS, m, Email.TYPE, Email.TYPE_OTHER));
        for (String[] a : k.adressen()) l.add(zeile(StructuredPostal.CONTENT_ITEM_TYPE, StructuredPostal.POBOX, a[0], StructuredPostal.NEIGHBORHOOD, a[1], StructuredPostal.STREET, a[2],
            StructuredPostal.CITY, a[3], StructuredPostal.REGION, a[4], StructuredPostal.POSTCODE, a[5], StructuredPostal.COUNTRY, a[6],
            StructuredPostal.TYPE, "WORK".equals(a[7]) ? StructuredPostal.TYPE_WORK : StructuredPostal.TYPE_HOME));
        if (!k.geburtstag().isEmpty()) l.add(zeile(Event.CONTENT_ITEM_TYPE, Event.START_DATE, k.geburtstag(), Event.TYPE, Event.TYPE_BIRTHDAY));
        return l;
    }

    // ---------- Kontakte, die vorher schon am Telefon standen ----------

    /**
     * Einmalig nach dem ersten Holen: Kontakte, die nur auf dem Telefon stehen und genauso in iCloud, weichen dem iCloud-Eintrag.
     * Mit umziehen Favorit, Zusammenfuehrung und ein am Telefon geaenderter Name (er wartet dann als Aenderung).
     * Was in iCloud nicht vollstaendig vorkommt, bleibt unangetastet am Telefon. Vorher wird der Telefonstand gesichert.
     */
    private void uebernehmen() throws Exception {
        class Alt { long id, kontakt; boolean fav, vorn; String name = "", ursprung, nummer; JSONObject w; }
        List<Alt> alte = new ArrayList<>();
        try (Cursor k = r.query(RawContacts.CONTENT_URI, new String[]{RawContacts._ID, RawContacts.CONTACT_ID, RawContacts.STARRED, RawContacts.SOURCE_ID},
                RawContacts.ACCOUNT_TYPE + " IS NULL AND " + RawContacts.DELETED + "=0", null, null)) {
            while (k != null && k.moveToNext()) {
                Alt a = new Alt();
                a.id = k.getLong(0); a.kontakt = k.getLong(1); a.fav = k.getInt(2) != 0;
                String q = k.getString(3);
                a.ursprung = q != null && q.startsWith("mac:") && q.lastIndexOf('|') > 4 ? q.substring(4, q.lastIndexOf('|')).trim() : null; // Name beim Uebertragen
                a.nummer = a.ursprung != null ? q.substring(q.lastIndexOf('|') + 1) : null; // erste Nummer damals; beim Zusammenfuehren kann sie hier entfallen sein
                alte.add(a);
            }
        }
        if (alte.isEmpty()) return;
        telefonSichern();
        Map<String, List<Eintrag>> nachNummer = new HashMap<>();
        Map<Long, JSONObject> werte = new HashMap<>();
        for (Eintrag e : eintraege()) {
            if (e.geloescht || e.basis == null) continue;
            JSONObject b = new JSONObject(e.basis);
            if (b.optString("name").isEmpty()) b.put("name", b.optString("zeilen").substring(b.optString("zeilen").lastIndexOf('\n') + 1)); // Firma
            werte.put(e.id, b);
            for (String t : liste(b, "tel")) nachNummer.computeIfAbsent(ziffern(t), x -> new ArrayList<>()).add(e);
        }
        Map<Long, Set<Long>> gruppen = new HashMap<>();
        Map<Long, List<Eintrag>> ziel = new HashMap<>();
        for (Alt a : alte) {
            a.w = werte(a.id);
            a.name = a.w.optString("name");
            List<Eintrag> da = new ArrayList<>();
            List<String> tel = liste(a.w, "tel");
            String nr = a.nummer != null ? a.nummer : tel.isEmpty() ? "" : tel.get(0);
            for (Eintrag e : nr.isEmpty() ? Collections.<Eintrag>emptyList() : nachNummer.getOrDefault(ziffern(nr), Collections.emptyList())) {
                JSONObject b = werte.get(e.id);
                Set<String> dort = new HashSet<>();
                for (String t : liste(b, "tel")) dort.add(ziffern(t));
                boolean alleDa = true;
                for (String t : tel) if (!dort.contains(ziffern(t))) alleDa = false;
                if (glatt(b.optString("name")).equals(glatt(a.ursprung == null ? a.name : a.ursprung)) && alleDa && fehlend(a.w, b, "mail").isEmpty()) da.add(e);
            }
            if (da.isEmpty() || (a.ursprung == null && hatMehr(a.id))) continue; // selbst angelegt und mit Angaben, die hier niemand vergleicht
            try (Cursor k = r.query(Data.CONTENT_URI, new String[]{Data._ID}, Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=? AND " + Data.IS_SUPER_PRIMARY + "<>0",
                    new String[]{"" + a.id, StructuredName.CONTENT_ITEM_TYPE}, null)) { a.vorn = k != null && k.getCount() > 0; }
            ziel.put(a.id, da);
            for (Eintrag e : da) gruppen.computeIfAbsent(a.kontakt, x -> new HashSet<>()).add(e.id);
        }
        for (Alt a : alte) {
            List<Eintrag> da = ziel.get(a.id);
            if (da == null) continue;
            ArrayList<ContentProviderOperation> o = new ArrayList<>();
            for (Eintrag e : da) {
                if (a.fav) o.add(ContentProviderOperation.newUpdate(ContentUris.withAppendedId(ROH, e.id)).withValue(RawContacts.STARRED, 1).build());
                String[] name = {"" + e.id, StructuredName.CONTENT_ITEM_TYPE};
                String wo = Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?";
                if (a.ursprung != null && !a.ursprung.equals(a.name) && !a.name.isEmpty()) // am Telefon umbenannt: als Aenderung vormerken (ohne Kennung als Abgleich)
                    o.add(ContentProviderOperation.newUpdate(Data.CONTENT_URI).withSelection(wo, name).withValue(StructuredName.DISPLAY_NAME, a.name)
                        .withValue(StructuredName.GIVEN_NAME, null).withValue(StructuredName.FAMILY_NAME, null).withValue(StructuredName.MIDDLE_NAME, null).build());
                if (a.vorn) o.add(ContentProviderOperation.newUpdate(DATEN).withSelection(wo, name).withValue(Data.IS_PRIMARY, 1).withValue(Data.IS_SUPER_PRIMARY, 1).build());
            }
            o.add(ContentProviderOperation.newDelete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, a.id)).build());
            r.applyBatch(ContactsContract.AUTHORITY, o);
        }
        for (Set<Long> g : gruppen.values()) {
            Long[] i = g.toArray(new Long[0]);
            for (int a = 0; a < i.length; a++) for (int b = a + 1; b < i.length; b++) {
                ContentValues v = new ContentValues();
                v.put(AggregationExceptions.TYPE, AggregationExceptions.TYPE_KEEP_TOGETHER);
                v.put(AggregationExceptions.RAW_CONTACT_ID1, i[a]); v.put(AggregationExceptions.RAW_CONTACT_ID2, i[b]);
                r.update(AggregationExceptions.CONTENT_URI, v, null, null);
            }
        }
        p.edit().putInt("nur_hier", alte.size() - ziel.size()).commit();
    }

    /** Steht am Eintrag mehr als Name, Nummern und Mailadressen (Notiz, Anschrift, Foto, Geburtstag …)? */
    private boolean hatMehr(long id) {
        try (Cursor k = r.query(Data.CONTENT_URI, new String[]{Data._ID}, Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + " NOT IN (?,?,?,?)", new String[]{"" + id,
                StructuredName.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE}, null)) { return k == null || k.getCount() > 0; }
    }

    // ---------- Sicherungen (Android/data/…/files/sicherung, vom Rechner mit adb pull lesbar) ----------

    private File datei(String was, String endung) throws Exception {
        File o = c.getExternalFilesDir("sicherung");
        if (o == null) throw new Stopp(c.getString(R.string.sync_no_backup));
        return new File(o, was + "_" + new SimpleDateFormat("yyyy-MM-dd_HHmmss_SSS", Locale.ROOT).format(new Date()) + "." + endung);
    }

    private static void anhaengen(File f, String s) throws Exception {
        try (OutputStream o = new FileOutputStream(f, true)) { o.write(s.getBytes(StandardCharsets.UTF_8)); if (!s.endsWith("\n")) o.write('\n'); }
    }

    /** Alte Fassung einer Karte, bevor sie in iCloud geaendert oder geloescht wird. */
    private void aufheben(String pfad, String vcard) throws Exception {
        anhaengen(datei("vorher_" + pfad.substring(pfad.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9-]", "_"), "vcf"), vcard);
    }

    /** Beide Seiten vollstaendig; wirft, wenn auch nur eine Karte fehlt. */
    private void sichern() throws Exception {
        List<String> alle = new ArrayList<>(dav.liste(buch).keySet());
        File f = datei("icloud", "vcf");
        int n = 0;
        for (int i = 0; i < alle.size(); i += 10)
            for (String[] k : dav.hole(buch, alle.subList(i, Math.min(alle.size(), i + 10))).values()) { anhaengen(f, k[1]); n++; }
        if (n != alle.size()) throw new Stopp(c.getString(R.string.sync_no_backup));
        telefonSichern();
    }

    /** Alle Kontakte des Telefons mit allen Feldern (ausser Bildern) als JSON. */
    private void telefonSichern() throws Exception {
        JSONObject alles = new JSONObject();
        for (Object[] t : new Object[][]{{"roh", RawContacts.CONTENT_URI}, {"daten", Data.CONTENT_URI}, {"zusammen", AggregationExceptions.CONTENT_URI}}) {
            JSONArray a = new JSONArray();
            try (Cursor k = r.query((Uri) t[1], null, null, null, null)) {
                if (k == null) throw new Stopp(c.getString(R.string.sync_no_backup));
                while (k.moveToNext()) {
                    JSONObject o = new JSONObject();
                    for (int i = 0; i < k.getColumnCount(); i++) if (k.getType(i) != Cursor.FIELD_TYPE_BLOB && k.getType(i) != Cursor.FIELD_TYPE_NULL) o.put(k.getColumnName(i), k.getString(i));
                    a.put(o);
                }
            }
            alles.put((String) t[0], a);
        }
        anhaengen(datei("telefon", "json"), alles.toString());
    }

    // ---------- Fragen an den Menschen ----------

    /** Offene Konflikte: {Rohkontakt-ID, Name hier, Name in iCloud oder null (dort geloescht)}. */
    static List<String[]> konflikte(Context c) {
        List<String[]> l = new ArrayList<>();
        try (Cursor k = c.getContentResolver().query(RawContacts.CONTENT_URI, new String[]{RawContacts._ID, RawContacts.DISPLAY_NAME_PRIMARY, RawContacts.SYNC4},
                RawContacts.ACCOUNT_TYPE + "=? AND " + RawContacts.DELETED + "=0 AND (" + RawContacts.SYNC4 + "='weg' OR " + RawContacts.SYNC4 + " LIKE 'name:%')", new String[]{TYP}, null)) {
            while (k != null && k.moveToNext()) l.add(new String[]{k.getString(0), k.getString(1), "weg".equals(k.getString(2)) ? null : k.getString(2).substring(5)});
        } catch (Exception ignored) { }
        return l;
    }

    /** hier = true: die Fassung vom Telefon gilt, sonst die aus iCloud. Wirkt beim naechsten Lauf. */
    static void entscheide(Context c, String id, boolean hier) {
        synchronized (SCHLOSS) {
            ContentValues v = new ContentValues();
            v.put(RawContacts.SYNC4, hier ? "telefon" : "icloud");
            c.getContentResolver().update(ContentUris.withAppendedId(ROH, Long.parseLong(id)), v, null, null);
        }
    }

    /** Am Telefon Geloeschtes zurueckholen: Vermerk weg, der naechste Lauf holt die Karten neu. */
    static void wiederherstellen(Context c) {
        synchronized (SCHLOSS) {
            c.getContentResolver().delete(ROH, RawContacts.DELETED + "=1", null);
            prefs(c).edit().remove("stand").putInt("weg", 0).commit();
        }
    }
    static void freigeben(Context c, String was, int anzahl) { prefs(c).edit().putInt(was, anzahl).remove("stand").commit(); }
}
