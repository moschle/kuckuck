package de.schlenstedt.mp02.bahn;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Was aus den Texten des DB Navigators wird: reine Rechnung ohne Android, damit sie sich am Rechner pruefen laesst. */
final class Seiten {
    // ---------------------------------------------------------------- Kauf

    /** Stand nach dem Ja zu „kaufen“. Gekauft ist nur, was die Bahn mit einer Auftragsnummer bestaetigt. */
    static final int OFFEN = 0, GEKAUFT = 1, NICHT = 2, UNKLAR = 3;
    static final Pattern NUMMER = Pattern.compile("(?:Auftragsnummer|Auftrags-Nr\\.?|Buchungsnummer|Auftrag|[Oo]rder number|[Bb]ooking number|[Bb]ooking code)[\\s:·#]{0,5}(?=[A-Z0-9]*\\d)([A-Z0-9]{6,14})\\b");
    static final Pattern FEHLER = Pattern.compile("(nicht|not|konnte|could)\\b.{0,60}(abgeschlossen|gebucht|gekauft|durchgeführt|erfolgreich|verarbeitet|completed|booked|processed|successful)"
        + "|unsuccessful|fehlgeschlagen|abgelehnt|abgebrochen|failed|declined", Pattern.CASE_INSENSITIVE);
    /** Die Bestaetigungsseite der Bahn nennt keine Auftragsnummer, nur „Ihre Buchung war erfolgreich“. */
    static final Pattern ERFOLG = Pattern.compile("(Buchung|booking|order|purchase)\\b.{0,20}\\b(war|ist|was|is) (erfolgreich|successful|complete)|^Booking successful| · Booking successful", Pattern.CASE_INSENSITIVE);
    static boolean bestaetigt(String seite) { return ERFOLG.matcher(seite).find() && !FEHLER.matcher(seite).find(); }
    /** So bestaetigt die Bahn eine Stornierung (Wortlaut noch weit gefasst). */
    static final Pattern STORNIERT = Pattern.compile("(erfolgreich|successfully) (storniert|cancell?ed)|(wurde|wurden|ist|sind|was|has been) (storniert|cancell?ed)|(Stornierung|cancellation)\\b.{0,20}(erfolgreich|successful)", Pattern.CASE_INSENSITIVE);
    /** „bis einschliesslich 11.01.2027 kostenfrei“ → „11.1.2027“ */
    static String stornofrist(String t) {
        Matcher x = Pattern.compile("(?:bis einschließlich|up to and including|until) (\\d{1,2})\\.(\\d{1,2})\\.(\\d{4}) (?:kostenfrei|kostenlos|free)").matcher(t);
        return x.find() ? Integer.parseInt(x.group(1)) + "." + Integer.parseInt(x.group(2)) + "." + x.group(3) : null;
    }
    /** Der letzte Knopf vor dem Kauf. Nur er loest die Rueckmeldung aus, alles davor fuehrt bloss weiter. */
    static final Pattern KAUFKNOPF = Pattern.compile("^((jetzt |zahlungspflichtig |kostenpflichtig |verbindlich )+(kaufen|buchen|bestellen|bezahlen)|kaufen|bezahlen|buy now|pay now|book now|confirm and pay)\\b", Pattern.CASE_INSENSITIVE);
    /** Fuehrt nur zur Seite mit der Zahlung, dort steht erst der Kaufknopf. */
    static final Pattern ZUR_ZAHLUNG = Pattern.compile("^((weiter )?zur zahlung|(continue|proceed) to payment)$", Pattern.CASE_INSENSITIVE);

    /** seite = aller Text, davor = wieder auf Angebots- oder Pruefseite, knopf = der Kaufknopf steht noch da, ms = seit dem Ja. */
    static int urteil(String seite, boolean davor, boolean knopf, long ms) {
        if (!knopf && !davor && NUMMER.matcher(seite).find()) return GEKAUFT;
        if (ms > 1500 && FEHLER.matcher(seite).find()) return NICHT;
        if (davor && ms > 4000) return NICHT;
        if (knopf && ms > 20000) return UNKLAR;
        return OFFEN;
    }

    // ---------------------------------------------------------------- Verbindungen

    static final String AB = "(?:geplante Abfahrt|[Pp]lanned departure)", AN = "(?:geplante Ankunft|[Pp]lanned arrival)";
    /** Planmaessige Abfahrt und Ankunft einer Zeile des DB Navigators, sonst null. */
    static String ab(String t) { return erstes(AB + " (\\d{1,2}:\\d{2})", t); }
    static String an(String t) { return erstes(AN + " (\\d{1,2}:\\d{2})", t); }
    static String umstiege(String t) { String u = erstes("(\\d+|\\bein|\\bone) (?:Umstieg|transfer)", t); return u == null || u.matches("\\d+") ? u : "1"; }

    static String erstes(String m, String t) { Matcher x = Pattern.compile(m, Pattern.CASE_INSENSITIVE).matcher(t); return x.find() ? x.group(1) : null; }

    /** Mit BahnCard nennt die Bahn zwei Preise, der durchgestrichene steht vorn: es gilt der neue. */
    static String preis(String t) { return erstes("(?:Neuer Preis|New price) (\\d[\\d.]*,\\d{2}\\s?€|€\\s?\\d[\\d,]*\\.\\d{2}|\\d[\\d.,]*[.,]\\d{2}\\s?(?:€|Euro))", t == null ? "" : t.replaceAll("€ Euro", "€")); }
    /** „DE12 •••• •••• 34 56 · Name“ → „Lastschrift ··3456“, sonst das erste Stueck („PayPal“). */
    static String zahlart(String t) {
        String e = t.split(" · ")[0];
        if (!e.matches("[A-Z]{2}\\d{2} .*")) return e;
        String z = e.substring(4).replaceAll("\\D", "");
        return "Lastschrift" + (z.length() < 4 ? "" : " ··" + z.substring(z.length() - 4));
    }
    /** „RB33“, „ICE 1556 › ICE 526“ aus der Karte einer Verbindung; null, wenn keine zu erkennen sind. */
    static String zuege(String t) {
        java.util.LinkedHashSet<String> l = new java.util.LinkedHashSet<>();
        for (String s : t.split(" · ")) if (s.matches("(ICE?|EC|ECE|EN|NJ|RJX?|TGV|FLX|IRE|RE|RB|S|MEX|FEX|ALX|HLB|VIA|STB|EB|BRB|ERB|NBE|U|STR|Tram|Bus) ?\\d{1,5}( \\(.*\\))?")) l.add(s);
        return l.isEmpty() ? null : String.join(" › ", l);
    }
    /** „Dauer 5 Stunden 49 Minuten“ → {5, 49}; null, wenn nichts dasteht. */
    static int[] dauer(String t) {
        String z = "(\\d+|eine?|one|an?)", d = erstes("(?:Dauer|Duration) ((?:" + z + " \\p{L}+[ ,]*){1,4})", t);
        if (d == null) return null;
        String h = erstes(z + " (?:Stunde|hour)", d), m = erstes(z + " (?:Minute|minute)", d);
        if (h != null && !h.matches("\\d+")) h = "1"; if (m != null && !m.matches("\\d+")) m = "1";
        if (h == null && m == null) return null;
        return new int[]{h == null ? 0 : Integer.parseInt(h), m == null ? 0 : Integer.parseInt(m)};
    }

    // ---------------------------------------------------------------- Fahrten

    static final class Fahrt { String von, nach, tag, zeiten; String schluessel() { return von + "|" + nach + "|" + tag + "|" + zeiten; } }
    static final Pattern STRECKE = Pattern.compile("(?:^| · )(?:(?:Von|von) (.+?) nach|[Ff]rom (.+?) to) (.+?)(?= · |$)");
    /** „Mittwoch, 27. Januar 2027, 16:23 - 22:12“, englisch „Wednesday, 27. January 2027“ oder „Wednesday, January 27, 2027“. */
    static final Pattern DATUM = Pattern.compile("(\\p{L}{2})(\\p{L}*)\\.?,? (?:(\\d{1,2})\\.? (\\p{L}{3})\\p{L}*\\.?|(\\p{L}{3})\\p{L}* (\\d{1,2})),? \\d{4}(?:, (\\d{1,2}:\\d{2}) ?[-–] ?(\\d{1,2}:\\d{2}))?");
    static final String MONATE = "jan feb mär apr mai jun jul aug sep okt nov dez", MONTHS = "jan feb mar apr may jun jul aug sep oct nov dec";
    static Fahrt fahrt(String t) {
        Matcher s = STRECKE.matcher(t), d = DATUM.matcher(t);
        if (!s.find() || !d.find()) return null;
        String monat = (d.group(4) != null ? d.group(4) : d.group(5)).toLowerCase(java.util.Locale.GERMAN), zahl = d.group(3) != null ? d.group(3) : d.group(6);
        int m = Math.max(MONATE.indexOf(monat), MONTHS.indexOf(monat));
        if (m < 0) return null;
        String tag = d.group(1) + (d.group(2).matches("[neduit]|\\p{L}*day") ? d.group(2).substring(0, 1) : "");   // Mi, aber Wed
        Fahrt f = new Fahrt(); f.von = s.group(1) != null ? s.group(1) : s.group(2); f.nach = s.group(3);
        f.tag = tag + " " + Integer.parseInt(zahl) + "." + (m / 4 + 1) + ".";
        f.zeiten = d.group(7) == null ? null : d.group(7) + " – " + d.group(8);
        return f;
    }

    static final class Abschnitt { String von, ab, gleis, zug, hin, nach, an; }
    static final Pattern TEIL = Pattern.compile("(?:^| · )([^·]+?) (?:(" + AB + ")|" + AN + ") (\\d{1,2}:\\d{2})(?:[^·]*? (?:Gleis|Gl\\.|Platform|Pl\\.) ([^ ·,]+))?|(?:^| · )(?:mit|with) ([^·,]+?)(?: (?:nach|to) ([^·]+?))?, (?:\\d|eine?r? |one |an? )");
    /** Die Zuege einer Fahrt aus dem Text des Reiseplans; leer, wenn er nicht zu erkennen ist. */
    static java.util.List<Abschnitt> plan(String t) {
        java.util.List<Abschnitt> l = new java.util.ArrayList<>(); Abschnitt a = null;
        Matcher m = TEIL.matcher(t);
        for (int i = 0; m.find(i); i = m.end()) {
            if (m.group(5) != null) { if (a != null) { a.zug = m.group(5).split(" / ")[0]; a.hin = m.group(6); } }
            else if (m.group(2) != null) { a = new Abschnitt(); a.von = m.group(1); a.ab = m.group(3); a.gleis = m.group(4); }
            else if (a != null) { a.nach = m.group(1); a.an = m.group(3); if (a.hin == null) a.hin = a.nach;   // solange die Bahn den Fahrplan anpasst, fehlt die Richtung
                if (a.zug != null) l.add(a); a = null; }
        }
        return l;
    }

    // ---------------------------------------------------------------- Angebote

    /** Zeitkarten und Abos gehoeren nicht zu dieser einen Fahrt; vorn und mit 66,80 € waeren sie schnell versehentlich gekauft. */
    static boolean zeitkarte(String name) {
        return Pattern.compile("deutschland-?\\s?ticket|\\babo\\b|bahncard|monat|subscription|weekly|wochenkarte|zeitkarte|season|monthly", Pattern.CASE_INSENSITIVE).matcher(name).find();
    }
    static long cent(String preis) {
        if (preis == null) return Long.MAX_VALUE;
        String z = preis.replaceAll("\\D", "");
        return z.isEmpty() ? Long.MAX_VALUE : Long.parseLong(z);
    }
    /** Hoechstens zwei kurze Bedingungen: Zugbindung und Storno. Was nicht erkannt wird, bleibt weg; der volle Text steht vor dem Kauf. */
    static String kurz(java.util.List<String> regeln) {
        String zug = null, storno = null;
        if (regeln != null) for (String r : regeln) {
            String k = r.toLowerCase(java.util.Locale.ROOT);
            if (zug == null) zug = k.contains("free choice of train") || k.contains("not train-specific") ? "Any train" : k.contains("train-specific") ? "This train only" : null;
            if (storno == null && k.contains("cancel")) storno = k.contains("non-cancel") || k.contains("not cancel") || k.contains("no cancel") || k.contains("excluded") ? "No cancellation" : k.contains("free") ? "Free cancellation" : k.contains("fee") || k.contains("€") ? "Cancellation fee" : null;
            if (zug == null && (k.contains("freie zugwahl") || k.contains("keine zugbindung"))) zug = "Freie Zugwahl";
            else if (zug == null && k.contains("zugbindung")) zug = "Zugbindung";
            if (storno == null && (k.contains("storn") || k.contains("reisetag kosten")))
                storno = k.contains("nicht storn") || k.contains("ausgeschlossen") ? "Kein Storno" : k.contains("kostenlos") || k.contains("kostenfrei") ? "Storno vorher frei" : k.contains("gebühr") || k.contains("€") ? "Storno kostet" : null;
        }
        return zug == null ? storno : storno == null ? zug : zug + "\n" + storno;
    }
    private Seiten() { }

    static final Pattern ZEITRAUM = Pattern.compile("^(Von|From|Bis|Until|To): ?(\\d{2})\\.(\\d{2})\\.(\\d{4})(?:, ?(\\d{2}):(\\d{2}))?");
    /** Gilt die Karte auf dieser Seite jetzt? -1 = abgelaufen, 1 = noch nicht, 0 = ja oder die Seite nennt keinen Zeitraum. */
    static int gueltig(java.util.List<String> texte, java.time.LocalDateTime jetzt) {
        int e = 0;
        for (String x : texte) {
            Matcher m = ZEITRAUM.matcher(x); if (!m.find()) continue;
            boolean von = m.group(1).matches("Von|From");
            java.time.LocalDateTime d;
            try {
                java.time.LocalDate tag = java.time.LocalDate.of(Integer.parseInt(m.group(4)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)));
                d = m.group(5) != null ? tag.atTime(Integer.parseInt(m.group(5)), Integer.parseInt(m.group(6))) : von ? tag.atStartOfDay() : tag.plusDays(1).atStartOfDay();
            } catch (java.time.DateTimeException f) { continue; }
            if (von && jetzt.isBefore(d)) e = 1;
            if (!von && !jetzt.isBefore(d)) return -1;
        }
        return e;
    }
}
