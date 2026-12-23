package ch.punkt.mp02.calendar;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Schreibt iCalendar-Text: neue Termine und Aenderungen an vorhandenen. Beim Aendern wird nur ersetzt, was sich
 * wirklich geaendert hat; alles andere (Notiz, Anhaenge, Eigenschaften anderer Programme) bleibt Zeile fuer Zeile stehen.
 */
final class IcsText {
    /** Was die Datei auf dem Server ist: nur EINZELN darf hier geaendert oder geloescht werden. */
    static final int EINZELN = 0, SERIE = 1, GAESTE = 2, FREMD = 3;

    private IcsText() {}

    /** Zeilen ohne Umbruch (Fortsetzungszeilen angehaengt), ohne Leerzeilen. */
    static List<String> zeilen(String ics) {
        List<String> out = new ArrayList<>();
        for (String z : ics.split("\r\n|\n|\r")) {
            if (z.isEmpty()) continue;
            if ((z.charAt(0) == ' ' || z.charAt(0) == '\t') && !out.isEmpty()) out.set(out.size() - 1, out.get(out.size() - 1) + z.substring(1));
            else out.add(z);
        }
        return out;
    }

    /** Name der Eigenschaft in Grossbuchstaben, ohne Parameter und Wert. */
    private static String name(String z) {
        int i = 0;
        while (i < z.length() && z.charAt(i) != ':' && z.charAt(i) != ';') i++;
        return z.substring(0, i).toUpperCase(Locale.ROOT);
    }

    private static boolean ist(String z, String ganz) { return z.trim().equalsIgnoreCase(ganz); }

    static int art(String ics) {
        int termine = 0, tiefe = 0;
        boolean serie = false, gaeste = false;
        for (String z : zeilen(ics)) {
            if (ist(z, "BEGIN:VEVENT")) { termine++; tiefe = 1; continue; }
            if (ist(z, "END:VEVENT")) { tiefe = 0; continue; }
            if (tiefe == 0) continue;
            String n = name(z);
            if (n.equals("BEGIN")) { tiefe++; continue; }
            if (n.equals("END")) { tiefe--; continue; }
            if (tiefe > 1) continue; // im Alarm: ATTENDEE ist dort nur der Empfaenger einer Mail
            if (n.equals("RRULE") || n.equals("RDATE") || n.equals("RECURRENCE-ID")) serie = true;
            else if (n.equals("ATTENDEE")) gaeste = true;
        }
        return termine == 0 ? FREMD : serie || termine > 1 ? SERIE : gaeste ? GAESTE : EINZELN;
    }

    // ---------------------------------------------------------------- Neu und Aendern
    static String neu(Ev e, String uid, TimeZone zone, long jetzt) {
        List<String> o = new ArrayList<>();
        o.add("BEGIN:VCALENDAR"); o.add("VERSION:2.0"); o.add("PRODID:-//kuckuck//Kalender//DE"); o.add("CALSCALE:GREGORIAN");
        if (!e.allDay && benannt(zone)) o.addAll(vtimezone(zone, e.start, e.end));
        o.add("BEGIN:VEVENT");
        o.add("UID:" + uid);
        o.add("DTSTAMP:" + utc(jetzt)); o.add("CREATED:" + utc(jetzt)); o.add("LAST-MODIFIED:" + utc(jetzt));
        o.add("SEQUENCE:0");
        o.add(zeitpunkt("DTSTART", e.start, e.allDay, zone));
        o.add(zeitpunkt("DTEND", e.end, e.allDay, zone));
        o.add("SUMMARY:" + esc(e.title));
        if (!e.location.isEmpty()) o.add("LOCATION:" + esc(e.location));
        if (e.erinnerung() != Ev.KEINE) o.addAll(alarm(e.erinnerung()));
        o.add("END:VEVENT"); o.add("END:VCALENDAR");
        return text(o);
    }

    /** alt = Datei vom Server (ein einzelner Termin, siehe art), da = derselbe Termin gelesen, e = gewuenschter Stand. */
    static String aendern(String alt, Ev da, Ev e, TimeZone zone, long jetzt) {
        boolean titel = !e.title.equals(da.title), ort = !e.location.equals(da.location);
        boolean zeit = e.start != da.start || e.end != da.end || e.allDay != da.allDay;
        boolean erin = e.erinnerung() != da.erinnerung();
        List<String> z = zeilen(alt), o = new ArrayList<>();
        String dtStart = null, dtEnd = null;
        long folge = 0;
        int tiefe = 0;
        for (String l : z) {
            if (ist(l, "BEGIN:VEVENT")) tiefe = 1;
            else if (tiefe > 0 && name(l).equals("BEGIN")) tiefe++;
            else if (tiefe > 0 && name(l).equals("END")) tiefe--;
            else if (tiefe == 1 && name(l).equals("DTSTART")) dtStart = l;
            else if (tiefe == 1 && name(l).equals("DTEND")) dtEnd = l;
            else if (tiefe == 1 && name(l).equals("SEQUENCE")) try { folge = Long.parseLong(l.substring(l.indexOf(':') + 1).trim()); } catch (NumberFormatException x) { folge = 0; }
        }
        boolean zoneNeu = false;
        String nStart = null, nEnd = null;
        if (zeit) {
            nStart = ersetzt("DTSTART", dtStart, e.start, e.allDay, zone);
            nEnd = ersetzt("DTEND", dtEnd != null ? dtEnd : dtStart, e.end, e.allDay, zone);
            zoneNeu = !e.allDay && benannt(zone);
        }
        boolean hatZone = false;
        for (String l : z) if (name(l).equals("TZID") && l.substring(l.indexOf(':') + 1).trim().equals(zone.getID())) hatZone = true;
        boolean gesetzt = false;
        tiefe = 0;
        for (int i = 0; i < z.size(); i++) {
            String l = z.get(i), n = name(l);
            if (ist(l, "BEGIN:VEVENT")) {
                if (zoneNeu && !hatZone && (braucht(nStart, zone) || braucht(nEnd, zone))) o.addAll(vtimezone(zone, e.start, e.end));
                tiefe = 1; o.add(l); continue;
            }
            // Neue Werte vor den ersten Alarm: im Termin stehen erst die Eigenschaften, dann die Alarme
            if (tiefe == 1 && !gesetzt && (n.equals("BEGIN") || n.equals("END"))) {
                gesetzt = true;
                if (titel) o.add("SUMMARY:" + esc(e.title));
                if (ort && !e.location.isEmpty()) o.add("LOCATION:" + esc(e.location));
                if (zeit) { o.add(nStart); o.add(nEnd); }
                o.add("SEQUENCE:" + (folge + 1));
                o.add("DTSTAMP:" + utc(jetzt)); o.add("LAST-MODIFIED:" + utc(jetzt));
            }
            if (tiefe == 1 && ist(l, "END:VEVENT")) {
                if (erin && e.erinnerung() != Ev.KEINE) o.addAll(alarm(e.erinnerung()));
                tiefe = 0; o.add(l); continue;
            }
            if (tiefe == 1 && ist(l, "BEGIN:VALARM")) {
                int ende = i;
                while (ende < z.size() - 1 && !ist(z.get(ende), "END:VALARM")) ende++;
                List<String> block = z.subList(i, ende + 1);
                int m = minuten(block);   // geaendert wird nur die gezeigte Erinnerung; „keine“ nimmt alle weg
                boolean raus = erin && m != Ev.KEINE && (e.erinnerung() == Ev.KEINE || m == da.erinnerung());
                if (!raus) o.addAll(block);
                i = ende; continue;
            }
            if (tiefe > 0 && n.equals("BEGIN")) tiefe++;
            else if (tiefe > 1 && n.equals("END")) tiefe--;
            else if (tiefe == 1) {
                if (n.equals("SEQUENCE") || n.equals("DTSTAMP") || n.equals("LAST-MODIFIED")) continue;
                if (titel && n.equals("SUMMARY")) continue;
                // Apples Kartenort gehoert zum alten Ort: sonst zeigt das iPhone weiter die alte Adresse
                if (ort && (n.equals("LOCATION") || n.equals("X-APPLE-STRUCTURED-LOCATION") || n.equals("GEO"))) continue;
                if (zeit && (n.equals("DTSTART") || n.equals("DTEND") || n.equals("DURATION"))) continue;
            }
            o.add(l);
        }
        return text(o);
    }

    /** Minuten vor Beginn eines Alarms; KEINE bei festem Zeitpunkt oder Bezug aufs Ende. */
    private static int minuten(List<String> alarm) {
        for (String l : alarm) if (name(l).equals("TRIGGER")) {
            String wert = l.substring(l.indexOf(':') + 1).trim(), kopf = l.substring(0, l.indexOf(':')).toUpperCase(Locale.ROOT);
            if (wert.matches("[+-]?P.*") && !kopf.contains("RELATED=END")) return (int) (-Ics.dur(wert) / 60000L);
        }
        return Ev.KEINE;
    }

    private static List<String> alarm(int min) {
        int b = Math.abs(min);
        String d = b == 0 ? "PT0S" : (min > 0 ? "-" : "") + (b % 1440 == 0 ? "P" + b / 1440 + "D" : b % 60 == 0 ? "PT" + b / 60 + "H" : "PT" + b + "M");
        List<String> o = new ArrayList<>();
        o.add("BEGIN:VALARM"); o.add("ACTION:DISPLAY"); o.add("DESCRIPTION:Reminder"); o.add("TRIGGER:" + d); o.add("END:VALARM");
        return o;
    }

    // ---------------------------------------------------------------- Zeiten
    /** Zone mit richtigem Namen („Europe/Berlin“); alles andere (GMT+01:00) wird als UTC geschrieben. */
    private static boolean benannt(TimeZone z) { return z.getID().indexOf('/') > 0 && !z.getID().startsWith("Etc/"); }

    private static boolean braucht(String zeile, TimeZone z) { return zeile.contains(";TZID=" + z.getID() + ":"); }

    static String utc(long t) { return form("yyyyMMdd'T'HHmmss'Z'", t, TimeZone.getTimeZone("UTC")); }

    private static String form(String muster, long t, TimeZone z) {
        SimpleDateFormat f = new SimpleDateFormat(muster, Locale.ROOT);
        f.setTimeZone(z);
        return f.format(new Date(t));
    }

    private static String zeitpunkt(String name, long t, boolean ganztags, TimeZone zone) {
        if (ganztags) return name + ";VALUE=DATE:" + form("yyyyMMdd", t, TimeZone.getDefault()); // Tage rechnet die App in Ortszeit
        if (!benannt(zone)) return name + ":" + utc(t);
        return name + ";TZID=" + zone.getID() + ":" + form("yyyyMMdd'T'HHmmss", t, zone);
    }

    /** Neue Zeit in der Schreibweise der alten Zeile: deren Zeitzone, UTC oder ohne Zone. */
    private static String ersetzt(String name, String alt, long t, boolean ganztags, TimeZone zone) {
        if (ganztags || alt == null) return zeitpunkt(name, t, ganztags, zone);
        String kopf = alt.substring(0, alt.indexOf(':')), wert = alt.substring(alt.lastIndexOf(':') + 1).trim();
        if (wert.length() == 8) return zeitpunkt(name, t, false, zone);
        if (wert.endsWith("Z")) return name + ":" + utc(t);
        int i = kopf.toUpperCase(Locale.ROOT).indexOf("TZID=");
        if (i < 0) return name + ":" + form("yyyyMMdd'T'HHmmss", t, TimeZone.getDefault());
        String id = kopf.substring(i + 5);
        if (id.indexOf(';') >= 0) id = id.substring(0, id.indexOf(';'));
        id = id.replace("\"", "");
        if (java.util.Arrays.asList(TimeZone.getAvailableIDs()).contains(id)) return name + ";TZID=" + id + ":" + form("yyyyMMdd'T'HHmmss", t, TimeZone.getTimeZone(id));
        return zeitpunkt(name, t, false, zone); // Name, den nur das andere Programm kennt (Outlook)
    }

    /** Zeitzone mit den Umstellungen, die fuer diesen Termin zaehlen: die geltende davor und alle bis ein Jahr danach. */
    static List<String> vtimezone(TimeZone zone, long von, long bis) {
        ZoneId id = ZoneId.of(zone.getID());
        ZoneRules r = id.getRules();
        List<String> o = new ArrayList<>();
        o.add("BEGIN:VTIMEZONE"); o.add("TZID:" + zone.getID());
        ZoneOffsetTransition u = r.previousTransition(Instant.ofEpochMilli(von + 1));
        if (u == null) {
            ZoneOffset v = r.getOffset(Instant.ofEpochMilli(von));
            abschnitt(o, false, LocalDateTime.of(1970, 1, 1, 0, 0), v, v);
            u = r.nextTransition(Instant.ofEpochMilli(von));
        }
        for (Instant ende = Instant.ofEpochMilli(bis + 366L * 86400000L); u != null && u.getInstant().isBefore(ende); u = r.nextTransition(u.getInstant()))
            abschnitt(o, r.isDaylightSavings(u.getInstant()), u.getDateTimeBefore(), u.getOffsetBefore(), u.getOffsetAfter());
        o.add("END:VTIMEZONE");
        return o;
    }

    private static void abschnitt(List<String> o, boolean sommer, LocalDateTime ab, ZoneOffset vorher, ZoneOffset nachher) {
        String art = sommer ? "DAYLIGHT" : "STANDARD";
        o.add("BEGIN:" + art);
        o.add("DTSTART:" + ab.format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT)));
        o.add("TZOFFSETFROM:" + versatz(vorher)); o.add("TZOFFSETTO:" + versatz(nachher));
        o.add("END:" + art);
    }

    private static String versatz(ZoneOffset z) {
        int s = z.getTotalSeconds(), b = Math.abs(s);
        return String.format(Locale.ROOT, "%s%02d%02d", s < 0 ? "-" : "+", b / 3600, b / 60 % 60);
    }

    // ---------------------------------------------------------------- Text
    static String esc(String s) {
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n");
    }

    /** Zeilen mit CRLF, laengere nach hoechstens 75 Bytes umbrochen (nie mitten in einem Zeichen). */
    static String text(List<String> zeilen) {
        StringBuilder b = new StringBuilder();
        for (String z : zeilen) {
            int n = 0;
            for (int i = 0; i < z.length(); ) {
                int c = z.codePointAt(i);
                String s = new String(Character.toChars(c));
                int l = s.getBytes(StandardCharsets.UTF_8).length;
                if (n + l > 75) { b.append("\r\n "); n = 1; }
                b.append(s); n += l; i += s.length();
            }
            b.append("\r\n");
        }
        return b.toString();
    }
}
