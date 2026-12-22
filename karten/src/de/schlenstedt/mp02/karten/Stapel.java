package de.schlenstedt.mp02.karten;

import java.util.ArrayList;
import java.util.List;

/**
 * Ein Anki-Stapel und seine Lage im Baum. Anki kennt nur volle Namen („Sprachen::Italienisch“); hier wird daraus,
 * was auf welcher Seite steht. Archivstapel werden nur nicht angezeigt, in der Sammlung aendert sich nichts;
 * liegt ein Archiv unter einem Oberstapel, zaehlt und lernt Anki seine Karten dort weiter mit.
 */
final class Stapel {
    static final String TRENNER = "::";
    final long id;
    final String name;      // voller Name aus Anki
    final int neu, faellig; // bei Oberstapeln zaehlt Anki die Unterstapel mit
    long eltern;            // 0 = oberste Ebene
    String kurz;            // Name ohne den des Oberstapels
    boolean ober;           // hat sichtbare Unterstapel

    Stapel(long id, String name, int neu, int faellig) { this.id = id; this.name = name; this.neu = neu; this.faellig = faellig; kurz = name; }

    int summe() { return neu + faellig; }

    /** Archiv: ein Stapel namens „Archiv“ oder „Archive“ (gleich auf welcher Ebene) mit allem darunter. */
    static boolean archiv(String name) {
        for (String teil : name.split(TRENNER)) {
            String t = teil.trim();
            if (t.equalsIgnoreCase("Archiv") || t.equalsIgnoreCase("Archive")) return true;
        }
        return false;
    }

    /** Ohne Archiv und leeren Standardstapel, jeder mit seinem naechsten vorhandenen Oberstapel; Reihenfolge wie in Anki. */
    static List<Stapel> ordnen(List<Stapel> alle) {
        List<Stapel> l = new ArrayList<>();
        for (Stapel s : alle) if (!archiv(s.name)) l.add(s);
        for (Stapel s : l) {
            Stapel e = null;
            for (Stapel o : l) if (s.name.startsWith(o.name + TRENNER) && (e == null || o.name.length() > e.name.length())) e = o;
            if (e != null) { s.eltern = e.id; e.ober = true; }
            s.kurz = (e == null ? s.name : s.name.substring(e.name.length() + TRENNER.length())).replace(TRENNER, " › ");
        }
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == 1 && !l.get(i).ober && l.get(i).summe() == 0) l.remove(i); // Ankis Standardstapel
        return l;
    }

    static Stapel mit(List<Stapel> l, long id) { for (Stapel s : l) if (s.id == id) return s; return null; }

    static List<Stapel> unter(List<Stapel> l, long eltern) {
        List<Stapel> u = new ArrayList<>();
        for (Stapel s : l) if (s.eltern == eltern) u.add(s);
        return u;
    }
}
