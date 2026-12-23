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
        + "|fehlgeschlagen|abgelehnt|abgebrochen|failed|declined", Pattern.CASE_INSENSITIVE);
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

    static String erstes(String m, String t) { Matcher x = Pattern.compile(m, Pattern.CASE_INSENSITIVE).matcher(t); return x.find() ? x.group(1) : null; }

    /** „RB33“, „ICE 1556 › ICE 526“ aus der Karte einer Verbindung; null, wenn keine zu erkennen sind. */
    static String zuege(String t) {
        java.util.LinkedHashSet<String> l = new java.util.LinkedHashSet<>();
        for (String s : t.split(" · ")) if (s.matches("(ICE?|EC|ECE|EN|NJ|RJX?|TGV|FLX|IRE|RE|RB|S|MEX|FEX|ALX|HLB|VIA|STB|EB|BRB|ERB|NBE|U|STR|Tram|Bus) ?\\d{1,5}( \\(.*\\))?")) l.add(s);
        return l.isEmpty() ? null : String.join(" › ", l);
    }
    /** „Dauer 5 Stunden 49 Minuten“ → {5, 49}; null, wenn nichts dasteht. */
    static int[] dauer(String t) {
        String d = erstes("(?:Dauer|Duration) ((?:\\d+ \\p{L}+[ ,]*){1,4})", t);
        if (d == null) return null;
        String h = erstes("(\\d+) (?:Stunde|hour)", d), m = erstes("(\\d+) (?:Minute|minute)", d);
        if (h == null && m == null) return null;
        return new int[]{h == null ? 0 : Integer.parseInt(h), m == null ? 0 : Integer.parseInt(m)};
    }

    // ---------------------------------------------------------------- Fahrten

    static final class Fahrt { String von, nach, tag, zeiten; }
    static final Pattern STRECKE = Pattern.compile("(?:^| · )(?:Von|From) (.+?) (?:nach|to) (.+?)(?= · |$)");
    static final Pattern DATUM = Pattern.compile("(\\p{L}{2})\\p{L}*\\.?,? (\\d{1,2})\\. (\\p{L}{3})\\p{L}*\\.? \\d{4}(?:, (\\d{1,2}:\\d{2}) ?[-–] ?(\\d{1,2}:\\d{2}))?");
    static final String MONATE = "jan feb mär apr mai jun jul aug sep okt nov dez";
    static Fahrt fahrt(String t) {
        Matcher s = STRECKE.matcher(t), d = DATUM.matcher(t);
        if (!s.find() || !d.find()) return null;
        int m = MONATE.indexOf(d.group(3).toLowerCase(java.util.Locale.GERMAN));
        if (m < 0) return null;
        Fahrt f = new Fahrt(); f.von = s.group(1); f.nach = s.group(2);
        f.tag = d.group(1) + " " + Integer.parseInt(d.group(2)) + "." + (m / 4 + 1) + ".";
        f.zeiten = d.group(4) == null ? null : d.group(4) + " – " + d.group(5);
        return f;
    }

    // ---------------------------------------------------------------- Angebote

    /** Zeitkarten und Abos gehoeren nicht zu dieser einen Fahrt; vorn und mit 66,80 € waeren sie schnell versehentlich gekauft. */
    static boolean zeitkarte(String name) {
        return Pattern.compile("deutschland-?\\s?ticket|\\babo\\b|bahncard|monat|wochenkarte|zeitkarte|season|monthly", Pattern.CASE_INSENSITIVE).matcher(name).find();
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
            if (zug == null && (k.contains("freie zugwahl") || k.contains("keine zugbindung"))) zug = "Freie Zugwahl";
            else if (zug == null && k.contains("zugbindung")) zug = "Zugbindung";
            if (storno == null && (k.contains("storn") || k.contains("reisetag kosten")))
                storno = k.contains("nicht storn") || k.contains("ausgeschlossen") ? "Kein Storno" : k.contains("kostenlos") || k.contains("kostenfrei") ? "Storno vorher frei" : k.contains("gebühr") || k.contains("€") ? "Storno kostet" : null;
        }
        return zug == null ? storno : storno == null ? zug : zug + "\n" + storno;
    }
    private Seiten() { }
}
