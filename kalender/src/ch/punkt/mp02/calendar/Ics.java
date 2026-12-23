package ch.punkt.mp02.calendar;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/** Schlanker iCalendar-Leser: VEVENT mit Zeitzonen, Ganztagsterminen und einfachen Wiederholungen. */
final class Ics {
    private Ics() {}

    static void parse(String data, String calName, long from, long to, List<Ev> out) {
        String[] lines = data.replace("\r\n ", "").replace("\r\n\t", "").replace("\n ", "").replace("\n\t", "").replace("\r", "").split("\n");
        boolean in = false;
        List<String> ev = new ArrayList<>();
        // Ausnahmen einer Serie (verschoben oder abgesagt, RECURRENCE-ID): an ihrem urspruenglichen Tag entfaellt die Serie
        java.util.Map<String, Set<Long>> ausnahmen = new java.util.HashMap<>();
        String id = ""; long statt = 0; boolean alarm = false;
        for (String l : lines) {
            if (l.equals("BEGIN:VALARM")) alarm = true;
            else if (l.equals("END:VALARM")) alarm = false;
            else if (alarm) continue;                       // auch ein Alarm hat eine UID
            else if (l.equals("BEGIN:VEVENT")) { id = ""; statt = 0; }
            else if (l.startsWith("UID") && l.indexOf(':') > 0) id = l.substring(l.indexOf(':') + 1);
            else if (l.startsWith("RECURRENCE-ID")) statt = time(l);
            else if (l.equals("END:VEVENT") && statt != 0) {
                Set<Long> s = ausnahmen.get(id);
                if (s == null) ausnahmen.put(id, s = new HashSet<>());
                s.add(statt);
            }
        }
        for (String l : lines) {
            if (l.equals("BEGIN:VEVENT")) { in = true; ev.clear(); continue; }
            if (l.equals("END:VEVENT")) { in = false; event(ev, calName, from, to, ausnahmen, out); continue; }
            if (in) ev.add(l);
        }
    }

    private static void event(List<String> props, String cal, long from, long to, java.util.Map<String, Set<Long>> ausnahmen, List<Ev> out) {
        String summary = "", location = "", note = "", dtStart = null, dtEnd = null, duration = null, rrule = null, uid = "", status = "";
        java.util.TreeSet<Integer> rems = new java.util.TreeSet<>(); // Erinnerungen: Minuten vor Beginn (alle relativen VALARM), negativ = danach
        Set<Long> exdates = new HashSet<>();
        boolean alarm = false; // innerhalb von VALARM: dessen UID, SUMMARY, DURATION … gehoeren nicht zum Termin
        for (String p : props) {
            if (p.equals("BEGIN:VALARM")) { alarm = true; continue; }
            if (p.equals("END:VALARM")) { alarm = false; continue; }
            int c = p.indexOf(':');
            if (c < 0) continue;
            String key = p.substring(0, c), val = p.substring(c + 1);
            String name = key.contains(";") ? key.substring(0, key.indexOf(';')) : key;
            if (alarm != name.equals("TRIGGER")) continue; // im Alarm zaehlt nur TRIGGER, ausserhalb alles andere
            switch (name) {
                case "SUMMARY": summary = unesc(val); break;
                case "LOCATION": location = unesc(val); break;
                case "DESCRIPTION": note = Ev.notiz(absaetze(val)); break;
                case "DTSTART": dtStart = p; break;
                case "DTEND": dtEnd = p; break;
                case "DURATION": duration = val; break;
                case "RRULE": rrule = val; break;
                case "UID": uid = val; break;
                case "STATUS": status = val; break;
                case "TRIGGER":
                    // relative Ausloeser, z. B. -PT15M, -P1D, PT0S (zum Beginn), PT9H (ganztaegig: am Tag um 9)
                    if (val.matches("[+-]?P.*") && !key.contains("RELATED=END")) rems.add((int) (-dur(val) / 60000L));
                    break;
                case "EXDATE":
                    for (String v : val.split(",")) exdates.add(time(key + ":" + v));
                    break;
                default: break;
            }
        }
        if (dtStart == null || "CANCELLED".equals(status)) return;
        String sv = dtStart.substring(dtStart.lastIndexOf(':') + 1).trim();
        boolean allDay = sv.length() == 8;
        long s = time(dtStart);
        long len;
        if (dtEnd != null) len = time(dtEnd) - s;
        else if (duration != null) len = dur(duration);
        else len = allDay ? 86400000L : 0;
        if (len < 0) len = 0;
        if (rrule != null && ausnahmen.containsKey(uid)) exdates.addAll(ausnahmen.get(uid));
        int before = out.size(), i0 = 0;
        int[] alle = new int[rems.size()];
        for (int m : rems) alle[i0++] = m;
        int rem = rems.ceiling(0) == null ? -1 : rems.ceiling(0);
        if (rrule == null) add(out, s, len, allDay, summary, location, cal, uid, from, to);
        else expand(rrule, s, len, allDay, summary, location, cal, uid, exdates, from, to, out);
        for (int i = before; i < out.size(); i++) { out.get(i).rem = rem; out.get(i).rems = alle; out.get(i).note = note; }
    }

    private static void add(List<Ev> out, long s, long len, boolean allDay, String t, String l, String cal, String uid, long from, long to) {
        if (s + Math.max(len, 1) <= from || s >= to) return;
        Ev e = new Ev();
        e.start = s; e.end = s + len; e.allDay = allDay; e.title = t; e.location = l; e.cal = cal; e.uid = uid;
        out.add(e);
    }

    /** Wiederholungen: FREQ DAILY/WEEKLY/MONTHLY/YEARLY, INTERVAL, COUNT, UNTIL, BYDAY (woechentlich). */
    private static void expand(String rule, long s, long len, boolean allDay, String t, String l, String cal, String uid,
                               Set<Long> ex, long from, long to, List<Ev> out) {
        String freq = "DAILY"; int interval = 1, count = -1; long until = Long.MAX_VALUE; String byDay = null;
        for (String part : rule.split(";")) {
            String[] kv = part.split("=", 2);
            if (kv.length < 2) continue;
            try {
                switch (kv[0]) {
                    case "FREQ": freq = kv[1]; break;
                    case "INTERVAL": interval = Math.max(1, Integer.parseInt(kv[1])); break;
                    case "COUNT": count = Integer.parseInt(kv[1]); break;
                    case "UNTIL": until = time("X:" + kv[1]) + (kv[1].length() == 8 ? 86399999L : 0); break;
                    case "BYDAY": byDay = kv[1]; break;
                    default: break;
                }
            } catch (NumberFormatException ignored) { }
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(s);
        int made = 0, guard = 0;
        int[] days = null;
        if ("WEEKLY".equals(freq) && byDay != null) {
            String[] d = byDay.split(",");
            days = new int[d.length];
            for (int i = 0; i < d.length; i++) days[i] = dow(d[i].replaceAll("[^A-Z]", ""));
        }
        while (guard++ < 40000) { // taeglich seit vielen Jahren: 3000 Schritte endeten nach gut 8 Jahren, vor heute
            if (days == null) {
                long t0 = c.getTimeInMillis();
                if (t0 > until || t0 >= to || (count >= 0 && made >= count)) return;
                if (!ex.contains(t0)) add(out, t0, len, allDay, t, l, cal, uid, from, to);
                made++;
                step(c, freq, interval);
            } else {
                Calendar w = (Calendar) c.clone();
                int back = (w.get(Calendar.DAY_OF_WEEK) + 5) % 7; // Tage seit Montag
                w.add(Calendar.DAY_OF_MONTH, -back);
                for (int i = 0; i < 7; i++) {
                    long t0 = w.getTimeInMillis();
                    int dw = w.get(Calendar.DAY_OF_WEEK);
                    boolean hit = false;
                    for (int d : days) if (d == dw) { hit = true; break; }
                    if (hit && t0 >= s) {
                        if (t0 > until || t0 >= to || (count >= 0 && made >= count)) return;
                        if (!ex.contains(t0)) add(out, t0, len, allDay, t, l, cal, uid, from, to);
                        made++;
                    }
                    w.add(Calendar.DAY_OF_MONTH, 1);
                }
                c.add(Calendar.DAY_OF_MONTH, 7 * interval);
            }
        }
    }

    private static void step(Calendar c, String f, int n) {
        switch (f) {
            case "WEEKLY": c.add(Calendar.DAY_OF_MONTH, 7 * n); break;
            case "MONTHLY": c.add(Calendar.MONTH, n); break;
            case "YEARLY": c.add(Calendar.YEAR, n); break;
            default: c.add(Calendar.DAY_OF_MONTH, n); break;
        }
    }

    private static int dow(String d) {
        switch (d) {
            case "MO": return Calendar.MONDAY; case "TU": return Calendar.TUESDAY; case "WE": return Calendar.WEDNESDAY;
            case "TH": return Calendar.THURSDAY; case "FR": return Calendar.FRIDAY; case "SA": return Calendar.SATURDAY;
            default: return Calendar.SUNDAY;
        }
    }

    /** "DTSTART;TZID=Europe/Berlin:20261212T100000" -> Millisekunden. Ganztage: lokale Mitternacht. */
    static long time(String line) {
        int c = line.lastIndexOf(':');
        String key = line.substring(0, c), v = line.substring(c + 1).trim();
        TimeZone tz = TimeZone.getDefault();
        int i = key.indexOf("TZID=");
        if (i >= 0) {
            String id = key.substring(i + 5);
            int e = id.indexOf(';');
            if (e >= 0) id = id.substring(0, e);
            id = id.replace("\"", "");
            tz = TimeZone.getTimeZone(id);
            // unbekannte Namen (z. B. von Outlook) macht Java still zu GMT: dann lieber die Zone des Telefons
            if (tz.getRawOffset() == 0 && !tz.useDaylightTime() && !id.equals("GMT") && !id.equals("UTC") && !id.startsWith("Etc/")
                    && !java.util.Arrays.asList(TimeZone.getAvailableIDs()).contains(id)) tz = TimeZone.getDefault();
        }
        if (v.endsWith("Z")) { tz = TimeZone.getTimeZone("UTC"); v = v.substring(0, v.length() - 1); }
        try {
            Calendar cal = Calendar.getInstance(v.length() == 8 ? TimeZone.getDefault() : tz);
            cal.clear();
            int y = Integer.parseInt(v.substring(0, 4)), mo = Integer.parseInt(v.substring(4, 6)) - 1, d = Integer.parseInt(v.substring(6, 8));
            if (v.length() == 8) cal.set(y, mo, d);
            else cal.set(y, mo, d, Integer.parseInt(v.substring(9, 11)), Integer.parseInt(v.substring(11, 13)),
                    v.length() >= 15 ? Integer.parseInt(v.substring(13, 15)) : 0);
            return cal.getTimeInMillis();
        } catch (Exception e) {
            return 0;
        }
    }

    static long dur(String d) {
        long ms = 0, n = 0;
        for (char ch : d.toCharArray()) {
            if (Character.isDigit(ch)) { n = n * 10 + (ch - '0'); continue; }
            switch (ch) {
                case 'W': ms += n * 604800000L; break; case 'D': ms += n * 86400000L; break;
                case 'H': ms += n * 3600000L; break; case 'M': ms += n * 60000L; break; case 'S': ms += n * 1000L; break;
                default: break;
            }
            n = 0;
        }
        return d.startsWith("-") ? -ms : ms;
    }

    /** Wie unesc, behaelt aber Zeilenumbrueche. */
    private static String absaetze(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 == s.length()) { b.append(c); continue; }
            c = s.charAt(++i);
            b.append(c == 'n' || c == 'N' ? '\n' : c);
        }
        return b.toString();
    }

    private static String unesc(String s) {
        return s.replace("\\n", " ").replace("\\N", " ").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\");
    }
}
