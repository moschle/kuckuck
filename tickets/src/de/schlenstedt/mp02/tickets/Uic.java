package de.schlenstedt.mp02.tickets;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Inflater;

/**
 * Erkennt am Code selbst, ob er eine BahnCard oder das Deutschlandticket ist. Bahn-Codes (UIC 918.3) beginnen mit „#UT“, danach folgen
 * Unterschrift und gepackte Felder; bei der BahnCard aus dem PDF steht dort lesbar „BAHNCARD“, der Name und „Gültig bis“.
 * Auf den Text im PDF ist kein Verlass: „BahnCard 25“ steht auch auf jeder Fahrkarte mit Rabatt.
 */
final class Uic {
    private Uic() { }

    /** {Name, Gueltig-bis als yyyy-MM-ddTHH:mm:ss oder ""} einer BahnCard oder des Deutschlandtickets, sonst null. */
    static String[] karte(String code) {
        if (code == null || !code.startsWith("#UT")) return null;
        byte[] b = code.getBytes(StandardCharsets.ISO_8859_1);
        int kopf = code.startsWith("02", 3) ? 14 + 64 : 14 + 50; // Laenge der Unterschrift je nach Fassung
        byte[] d = entpacken(b, kopf + 4);
        if (d == null) return null;
        String[] neu = Fcb.karte(d); // Codes aus der App DB Navigator
        if (neu != null) return neu;
        String s = new String(d, StandardCharsets.UTF_8);
        if (!s.contains("U_TLAY") || !s.contains("BAHNCARD")) return null;
        Matcher n = Pattern.compile("(?:[A-Z][a-z]+ )?BahnCard (?:Business )?\\d{2,3}").matcher(s);
        Matcher g = Pattern.compile("bis (\\d{2})\\.(\\d{2})\\.(\\d{4})").matcher(s);
        return new String[]{n.find() ? n.group() : "BahnCard", g.find() ? g.group(3) + "-" + g.group(2) + "-" + g.group(1) + "T23:59:59" : ""};
    }

    /** zlib ab Stelle ab; bei kaputten Daten das, was bis dahin lesbar war, sonst null. */
    static byte[] entpacken(byte[] b, int ab) {
        if (ab >= b.length) return null;
        Inflater inf = new Inflater();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            inf.setInput(b, ab, b.length - ab);
            byte[] p = new byte[16384];
            while (!inf.finished() && out.size() < 20_000_000) {
                int n = inf.inflate(p);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                out.write(p, 0, n);
            }
        } catch (java.util.zip.DataFormatException ignored) {
        } finally { inf.end(); }
        return out.size() > 0 ? out.toByteArray() : null;
    }
}
