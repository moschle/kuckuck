package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Kontakte fuer alle Apps (Chat, Kalender, Karte …): Namen zu Nummern, Nummern zu Namen, Adressen, Geburtstage.
 * Ohne Recht READ_CONTACTS oder bei Fehlern liefert jede Methode still das Naheliegende (Eingabe, null, leere Liste).
 */
public final class Kontakte {
    private Kontakte() { }

    public static boolean darf(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    /** Settings.Global: 0 = Eintraege, die nur auf der SIM stehen (oft Dienste des Anbieters), nicht in der Liste zeigen; die Suche findet sie. */
    public static final String SIM_ZEIGEN = "mp02_sim_kontakte";

    /** Kontakt-IDs, die in Listen verborgen bleiben (leer, solange SIM_ZEIGEN nicht 0 ist). */
    public static Set<Long> verborgen(Context c) {
        Set<Long> sim = new HashSet<>(), andere = new HashSet<>();
        if (!darf(c) || android.provider.Settings.Global.getInt(c.getContentResolver(), SIM_ZEIGEN, 1) != 0) return sim;
        try (Cursor k = c.getContentResolver().query(ContactsContract.RawContacts.CONTENT_URI,
                new String[]{ContactsContract.RawContacts.CONTACT_ID, ContactsContract.RawContacts.ACCOUNT_TYPE},
                ContactsContract.RawContacts.DELETED + "=0", null, null)) {
            while (k != null && k.moveToNext()) ("com.android.sim".equals(k.getString(1)) ? sim : andere).add(k.getLong(0));
        } catch (Exception ignored) { }
        sim.removeAll(andere);
        return sim;
    }

    /** Sieht der Text wie eine Rufnummer aus? (+49 170 …, 0341/…, mindestens 5 Ziffern) */
    public static boolean istNummer(String s) {
        if (s == null) return false;
        String t = s.trim();
        return t.matches("[+0-9 ()/.\\-]{5,}") && t.replaceAll("[^0-9]", "").length() >= 5;
    }

    /** Name des Kontakts zu einer Nummer; ist s keine Nummer oder unbekannt, kommt s zurueck. */
    public static String name(Context c, String s) {
        if (!istNummer(s) || !darf(c)) return s;
        Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(s.trim()));
        try (Cursor k = c.getContentResolver().query(u, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (k != null && k.moveToFirst() && k.getString(0) != null) return k.getString(0);
        } catch (Exception ignored) { }
        return s;
    }

    /** Erste Rufnummer zu einem Namen (genau gleich geschrieben, Gross-/Kleinschreibung egal); ist s selbst eine Nummer, s. */
    public static String nummer(Context c, String s) {
        if (s == null) return null;
        if (istNummer(s)) return s.trim();
        if (!darf(c)) return null;
        try (Cursor k = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " = ? COLLATE NOCASE", new String[]{s.trim()},
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")) {
            if (k != null && k.moveToFirst()) return k.getString(0);
        } catch (Exception ignored) { }
        return null;
    }

    /** Alle Kontakte mit Postanschrift: je {Name, Anschrift in einer Zeile}, nach Name sortiert. */
    public static List<String[]> adressen(Context c) {
        List<String[]> l = new ArrayList<>();
        if (!darf(c)) return l;
        try (Cursor k = c.getContentResolver().query(ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.StructuredPostal.DISPLAY_NAME,
                             ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS},
                null, null, ContactsContract.CommonDataKinds.StructuredPostal.DISPLAY_NAME + " COLLATE NOCASE")) {
            while (k != null && k.moveToNext()) {
                String a = k.getString(1);
                if (a == null || a.trim().isEmpty()) continue;
                l.add(new String[]{k.getString(0), a.replaceAll("\\s*\\n\\s*", ", ").trim()});
            }
        } catch (Exception ignored) { }
        return l;
    }

    /** Geburtstag: Name, Monat (0–11), Tag, Jahr (0 = unbekannt). */
    public static final class Geburtstag {
        public final String name; public final int monat, tag, jahr;
        Geburtstag(String n, int m, int t, int j) { name = n; monat = m; tag = t; jahr = j; }
        /** Naechstes Datum ab heute (00:00, lokale Zeit) in Millisekunden. */
        public long naechster(long jetzt) {
            Calendar h = Calendar.getInstance(); h.setTimeInMillis(jetzt);
            h.set(Calendar.HOUR_OF_DAY, 0); h.set(Calendar.MINUTE, 0); h.set(Calendar.SECOND, 0); h.set(Calendar.MILLISECOND, 0);
            Calendar g = (Calendar) h.clone(); g.set(Calendar.MONTH, monat); g.set(Calendar.DAY_OF_MONTH, Math.min(tag, 28 + (monat == 1 ? 1 : 3)));
            if (g.before(h)) g.add(Calendar.YEAR, 1);
            return g.getTimeInMillis();
        }
        /** Alter am naechsten Geburtstag, oder -1. */
        public int alter(long jetzt) {
            if (jahr <= 0) return -1;
            Calendar g = Calendar.getInstance(); g.setTimeInMillis(naechster(jetzt));
            return g.get(Calendar.YEAR) - jahr;
        }
    }

    /** Geburtstage aus den Kontakten (Formate „1980-05-17“ und „--05-17“). */
    public static List<Geburtstag> geburtstage(Context c) {
        List<Geburtstag> l = new ArrayList<>();
        if (!darf(c)) return l;
        try (Cursor k = c.getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                new String[]{ContactsContract.Data.DISPLAY_NAME, ContactsContract.CommonDataKinds.Event.START_DATE},
                ContactsContract.Data.MIMETYPE + " = ? AND " + ContactsContract.CommonDataKinds.Event.TYPE + " = ?",
                new String[]{ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE,
                             String.valueOf(ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY)}, null)) {
            while (k != null && k.moveToNext()) {
                String d = k.getString(1);
                if (d == null) continue;
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{4}|-)-?(\\d{2})-(\\d{2})").matcher(d.trim());
                if (!m.find()) continue;
                int j = m.group(1).equals("-") ? 0 : Integer.parseInt(m.group(1));
                l.add(new Geburtstag(k.getString(0), Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3)), j));
            }
        } catch (Exception ignored) { }
        return l;
    }
}
