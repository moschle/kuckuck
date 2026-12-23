package de.schlenstedt.mp02.kontakte;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Eine vCard, die beim Aendern alles Unbekannte behaelt: Jede Zeile bleibt Zeichen fuer Zeichen, wie der Server sie
 * geliefert hat (Fotos, Notizen, Apples X-Felder …); ersetzt, ergaenzt oder entfernt wird nur, was wirklich anders ist.
 */
final class Karte {
    static final class Zeile {
        String roh;                 // samt Umbruechen, wie gelesen
        String gruppe, name, zusatz, wert; // „item1“, „TEL“, „;type=CELL“, Wert ohne Umbrueche (noch maskiert)
    }
    static final class Nummer { String nr, marke; int art; }  // art = Androids Phone.TYPE_…, marke nur bei art 0

    final List<Zeile> zeilen = new ArrayList<>();
    private String ende = "\r\n";

    Karte(String t) {
        if (!t.contains("\r\n")) ende = "\n";
        int i = 0, n = t.length();
        while (i < n) {
            int j = i;
            StringBuilder w = new StringBuilder();
            while (true) { // eine logische Zeile: Fortsetzungen beginnen mit Leerzeichen oder Tab
                int k = t.indexOf('\n', j);
                int bis = k < 0 ? n : k, inhalt = bis > j && t.charAt(bis - 1) == '\r' ? bis - 1 : bis;
                w.append(t, j, inhalt);
                j = k < 0 ? n : k + 1;
                if (j < n && (t.charAt(j) == ' ' || t.charAt(j) == '\t')) j++; else break;
            }
            zeilen.add(zeile(t.substring(i, j), w.toString()));
            i = j;
        }
    }

    private static Zeile zeile(String roh, String s) {
        Zeile z = new Zeile();
        z.roh = roh; z.gruppe = ""; z.zusatz = ""; z.wert = "";
        boolean zitat = false;
        int d = -1, p = -1;
        for (int i = 0; i < s.length() && d < 0; i++) {
            char c = s.charAt(i);
            if (c == '"') zitat = !zitat;
            else if (!zitat && c == ':') d = i;
            else if (!zitat && c == ';' && p < 0) p = i;
        }
        if (d < 0) { z.name = ""; return z; }
        String kopf = s.substring(0, p < 0 ? d : p);
        int g = kopf.indexOf('.');
        if (g > 0) z.gruppe = kopf.substring(0, g);
        z.name = kopf.substring(g + 1).toUpperCase(Locale.ROOT);
        if (p >= 0) z.zusatz = s.substring(p, d);
        z.wert = s.substring(d + 1);
        return z;
    }

    @Override public String toString() {
        StringBuilder b = new StringBuilder();
        for (Zeile z : zeilen) b.append(z.roh);
        return b.toString();
    }

    // ---------- Lesen ----------

    static String klar(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) { c = s.charAt(++i); b.append(c == 'n' || c == 'N' ? '\n' : c); }
            else b.append(c);
        }
        return b.toString();
    }

    static String maske(String s) {
        return s.replace("\\", "\\\\").replace("\r", "").replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;");
    }

    /** An nicht maskierten Strichpunkten trennen und entmaskieren, auf mindestens n Teile auffuellen. */
    static String[] teile(String s, int n) {
        List<String> l = new ArrayList<>();
        int a = 0;
        for (int i = 0; i <= s.length(); i++) {
            if (i < s.length() && s.charAt(i) == '\\') { i++; continue; }
            if (i >= s.length() || s.charAt(i) == ';') { l.add(klar(s.substring(a, Math.min(i, s.length()))).trim()); a = i + 1; }
        }
        while (l.size() < n) l.add("");
        return l.toArray(new String[0]);
    }

    private Zeile erste(String name) { for (Zeile z : zeilen) if (z.name.equals(name)) return z; return null; }
    private String wert(String name) { Zeile z = erste(name); return z == null ? "" : klar(z.wert).trim(); }

    String uid() { return wert("UID"); }
    /** Gruppen („Familie“) stehen bei iCloud als eigene Karten im Adressbuch. */
    boolean gruppe() { return wert("X-ADDRESSBOOKSERVER-KIND").equalsIgnoreCase("group") || wert("KIND").equalsIgnoreCase("group"); }
    boolean firma() { return wert("X-ABSHOWAS").equalsIgnoreCase("COMPANY"); }
    /** Nachname, Vorname, Zweitname, Praefix, Suffix. */
    String[] n() { Zeile z = erste("N"); return teile(z == null ? "" : z.wert, 5); }
    String[] org() { Zeile z = erste("ORG"); return teile(z == null ? "" : z.wert, 1); }

    /** Angezeigter Name. */
    String name() {
        String f = wert("FN");
        if (!f.isEmpty()) return f;
        String[] n = n();
        String s = (n[3] + " " + n[1] + " " + n[2] + " " + n[0] + " " + n[4]).trim().replaceAll("\\s+", " ");
        return s.isEmpty() ? org()[0] : s;
    }
    /** Alles, was den Namen ausmacht; zum Erkennen, ob er sich in iCloud geaendert hat. */
    String namenszeilen() { Zeile n = erste("N"), f = erste("FN"); return (n == null ? "" : n.wert) + "\n" + (f == null ? "" : f.wert) + "\n" + (firma() ? org()[0] : ""); }

    private String marke(Zeile z) {
        if (z.gruppe.isEmpty()) return "";
        for (Zeile y : zeilen) if (y.name.equals("X-ABLABEL") && y.gruppe.equals(z.gruppe)) return klar(y.wert).replace("_$!<", "").replace(">!$_", "").trim();
        return "";
    }

    private static String nr(Zeile z) { String s = klar(z.wert).trim(); return s.regionMatches(true, 0, "tel:", 0, 4) ? s.substring(4) : s; }

    List<Nummer> nummern() {
        List<Nummer> l = new ArrayList<>();
        for (Zeile z : zeilen) {
            if (!z.name.equals("TEL")) continue;
            Nummer x = new Nummer();
            x.nr = nr(z);
            boolean da = x.nr.isEmpty();
            for (Nummer y : l) if (y.nr.equals(x.nr)) da = true;
            if (da) continue;
            String t = z.zusatz.toUpperCase(Locale.ROOT);
            x.marke = marke(z);
            boolean fax = t.contains("FAX"), beruf = t.contains("WORK");
            x.art = fax ? (beruf ? 4 : 5) : t.contains("CELL") || t.contains("IPHONE") ? 2 : beruf ? 3 : t.contains("HOME") ? 1 : t.contains("MAIN") ? 12
                : t.contains("PAGER") ? 6 : x.marke.isEmpty() ? 7 : 0;
            l.add(x);
        }
        return l;
    }

    List<String> mails() {
        List<String> l = new ArrayList<>();
        for (Zeile z : zeilen) if (z.name.equals("EMAIL")) { String s = klar(z.wert).trim(); if (!s.isEmpty() && !l.contains(s)) l.add(s); }
        return l;
    }

    /** Anschriften: Postfach, Zusatz, Strasse, Ort, Region, PLZ, Land, dazu „WORK“ oder „HOME“. */
    List<String[]> adressen() {
        List<String[]> l = new ArrayList<>();
        for (Zeile z : zeilen) if (z.name.equals("ADR")) {
            String[] t = teile(z.wert, 7), a = new String[8];
            System.arraycopy(t, 0, a, 0, 7);
            a[7] = z.zusatz.toUpperCase(Locale.ROOT).contains("WORK") ? "WORK" : "HOME";
            if (!String.join("", t).isEmpty()) l.add(a);
        }
        return l;
    }

    /** „1980-05-17“, ohne Jahr „--05-17“ (Apple schreibt dafuer 1604), "" wenn keiner da ist. */
    String geburtstag() {
        String s = wert("BDAY");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{4}|--)-?(\\d{2})-?(\\d{2})").matcher(s);
        if (!m.find()) return "";
        return (m.group(1).equals("--") || m.group(1).equals("1604") ? "-" : m.group(1)) + "-" + m.group(2) + "-" + m.group(3);
    }

    /** Auf dem Telefon zu gebrauchen: ein Name und mindestens eine Nummer. */
    boolean brauchbar() { return !gruppe() && !nummern().isEmpty() && java.util.regex.Pattern.compile("[\\p{L}\\p{N}]").matcher(name()).find(); }

    // ---------- Aendern ----------

    /** Faltet nach hoechstens 75 Bytes, ohne ein Zeichen zu zerteilen. */
    private String falten(String s) {
        StringBuilder b = new StringBuilder();
        int voll = 0;
        for (int i = 0; i < s.length(); ) {
            int c = s.codePointAt(i), l = new String(Character.toChars(c)).getBytes(StandardCharsets.UTF_8).length;
            if (voll + l > 75) { b.append(ende).append(' '); voll = 1; }
            b.appendCodePoint(c);
            voll += l; i += Character.charCount(c);
        }
        return b.append(ende).toString();
    }

    private void setze(Zeile z, String wert) {
        String kopf = (z.gruppe.isEmpty() ? "" : z.gruppe + ".") + z.name + z.zusatz;
        z.wert = wert;
        z.roh = falten(kopf + ":" + wert);
    }

    private void dazu(String kopf, String wert) {
        int i = zeilen.size();
        for (int k = 0; k < zeilen.size(); k++) if (zeilen.get(k).name.equals("END")) { i = k; break; }
        zeilen.add(i, zeile(falten(kopf + ":" + wert), kopf + ":" + wert));
    }

    private void setzeOderDazu(String name, String wert) { Zeile z = erste(name); if (z == null) dazu(name, wert); else setze(z, wert); }

    /** t = Nachname, Vorname, Zweitname, Praefix, Suffix. Bei Firmen aendert sich der Firmenname, die Abteilung bleibt. */
    void name(String anzeige, String[] t) {
        if (firma() && String.join("", n()).isEmpty()) {
            Zeile o = erste("ORG");
            String[] alt = org();
            StringBuilder b = new StringBuilder(maske(anzeige));
            for (int i = 1; i < alt.length; i++) b.append(';').append(maske(alt[i]));
            if (o == null) dazu("ORG", b.toString()); else setze(o, b.toString());
        } else {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 5; i++) b.append(i > 0 ? ";" : "").append(maske(t[i] == null ? "" : t[i]));
            setzeOderDazu("N", b.toString());
        }
        setzeOderDazu("FN", maske(anzeige));
    }

    private void weg(String art, String wert) {
        for (int i = zeilen.size() - 1; i >= 0; i--) {
            Zeile z = zeilen.get(i);
            if (!z.name.equals(art) || !(art.equals("TEL") ? nr(z) : klar(z.wert).trim()).equals(wert)) continue;
            zeilen.remove(i);
            if (z.gruppe.isEmpty()) continue;
            boolean leer = true; // die Beschriftung geht mit, wenn nichts anderes mehr zu ihrer Gruppe gehoert
            for (Zeile y : zeilen) if (y.gruppe.equals(z.gruppe) && !y.name.equals("X-ABLABEL")) leer = false;
            if (!leer) continue;
            for (int k = zeilen.size() - 1; k >= 0; k--) if (zeilen.get(k).gruppe.equals(z.gruppe)) { zeilen.remove(k); if (k < i) i--; }
        }
    }

    void nummerWeg(String nr) { weg("TEL", nr); }
    void mailWeg(String m) { weg("EMAIL", m); }
    void nummerDazu(String nr) { for (Nummer x : nummern()) if (x.nr.equals(nr)) return; dazu("TEL;type=CELL;type=VOICE", maske(nr)); }
    void mailDazu(String m) { if (!mails().contains(m)) dazu("EMAIL;type=INTERNET;type=HOME", maske(m)); }

    // ---------- Zusammenlegen ----------

    /** Davon darf eine Karte mehrere haben; alles andere gibt es nur einmal. */
    private static final java.util.Set<String> MEHRFACH = new java.util.HashSet<>(java.util.Arrays.asList("TEL", "EMAIL", "ADR", "URL", "IMPP", "X-SOCIALPROFILE", "X-ABDATE", "X-ABRELATEDNAMES"));
    /** Gehoert zur Karte selbst, nicht zur Person. */
    private static final java.util.Set<String> EIGEN = new java.util.HashSet<>(java.util.Arrays.asList("", "BEGIN", "END", "VERSION", "PRODID", "UID", "REV", "N", "FN", "X-ABSHOWAS", "X-ABLABEL", "X-ABADR"));

    /** Letzte 9 Ziffern: dieselbe Nummer mit und ohne Landesvorwahl. */
    static String ziffern(String nr) { String z = nr.replaceAll("[^0-9]", ""); return z.length() > 9 ? z.substring(z.length() - 9) : z.isEmpty() ? nr : z; }

    private static String kern(Zeile z) {
        switch (z.name) {
            case "TEL": return ziffern(nr(z));
            case "EMAIL": return klar(z.wert).trim().toLowerCase(Locale.ROOT);
            case "ADR": return String.join("\n", teile(z.wert, 7)).toLowerCase(Locale.ROOT);
            default: return klar(z.wert).trim();
        }
    }

    /**
     * Alles aus x, was hier fehlt, dazunehmen. Name und einzelne Angaben (Foto, Geburtstag …) bleiben von dieser Karte; ein anderer
     * Geburtstag, eine andere Firma und die andere Notiz kommen in die Notiz. Zweimal angewandt aendert sich nichts mehr.
     */
    void dazuAus(Karte x) {
        java.util.Map<String, String> gruppen = new java.util.HashMap<>();
        StringBuilder notiz = new StringBuilder(wert("NOTE"));
        boolean foto = erste("PHOTO") != null;
        for (Zeile z : x.zeilen) {
            if (EIGEN.contains(z.name) || z.name.startsWith("X-ADDRESSBOOKSERVER") || kern(z).isEmpty()) continue;
            if (z.name.equals("NOTE")) { merken(notiz, kern(z)); continue; }
            if (foto && (z.name.equals("PHOTO") || z.name.startsWith("X-IMAGE") || z.name.startsWith("X-WALLPAPER") || z.name.startsWith("X-SHARED-PHOTO"))) continue;
            boolean da = false, art = false;
            for (Zeile y : zeilen) if (y.name.equals(z.name)) { art = true; if (kern(y).equals(kern(z))) da = true; }
            if (da) continue;
            if (art && !MEHRFACH.contains(z.name)) {
                if (z.name.equals("BDAY")) { if (!x.geburtstag().equals(geburtstag())) merken(notiz, x.geburtstag()); }
                else if (z.name.equals("ORG") || z.name.equals("TITLE") || z.name.equals("NICKNAME")) merken(notiz, String.join(" ", teile(z.wert, 1)).trim());
                continue;
            }
            String g = "";
            if (!z.gruppe.isEmpty()) {
                g = gruppen.get(z.gruppe);
                if (g == null) {
                    int n = 1;
                    while (belegt("item" + n)) n++;
                    gruppen.put(z.gruppe, g = "item" + n);
                    for (Zeile y : x.zeilen) if (y.gruppe.equals(z.gruppe) && (y.name.equals("X-ABLABEL") || y.name.equals("X-ABADR"))) dazu(g + "." + (y.name.equals("X-ABLABEL") ? "X-ABLabel" : "X-ABADR") + y.zusatz, y.wert);
                }
                g += ".";
            }
            dazu(g + z.name + z.zusatz.replaceAll("(?i);type=pref(?=;|$)", ""), z.wert);
        }
        String neu = notiz.toString();
        if (!neu.equals(wert("NOTE"))) setzeOderDazu("NOTE", maske(neu));
    }
    private boolean belegt(String g) { for (Zeile z : zeilen) if (z.gruppe.equalsIgnoreCase(g)) return true; return false; }
    private static void merken(StringBuilder b, String s) { if (!s.isEmpty() && b.indexOf(s) < 0) b.append(b.length() > 0 ? "\n" : "").append(s); }

    /** In einer Gruppe ein Mitglied durch ein anderes ersetzen. */
    void mitglied(String alt, String neu) {
        boolean da = false;
        for (Zeile z : zeilen) if (z.name.equals("X-ADDRESSBOOKSERVER-MEMBER") && z.wert.equalsIgnoreCase("urn:uuid:" + neu)) da = true;
        for (int i = zeilen.size() - 1; i >= 0; i--) {
            Zeile z = zeilen.get(i);
            if (!z.name.equals("X-ADDRESSBOOKSERVER-MEMBER") || !z.wert.equalsIgnoreCase("urn:uuid:" + alt)) continue;
            if (da) zeilen.remove(i); else { setze(z, "urn:uuid:" + neu); da = true; }
        }
    }

    static Karte neu(String uid, String anzeige, String[] t) {
        Karte k = new Karte("BEGIN:VCARD\r\nVERSION:3.0\r\nPRODID:-//kuckuck//Kontakte//DE\r\nUID:" + uid + "\r\nEND:VCARD\r\n");
        k.name(anzeige, t);
        return k;
    }
}
