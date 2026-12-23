package de.schlenstedt.mp02.tickets;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Liest aus dem Feld U_FLEX eines Bahn-Codes (UIC „Flexible Content Barcode“, Fassung 3, ASN.1 in ungepolsterter PER-Kodierung),
 * was fuer Karten noetig ist: Name und Gueltigkeit einer BahnCard oder des Deutschlandtickets. So steckt es in den Codes der
 * App DB Navigator. Alles andere, auch gewoehnliche Fahrkarten, ergibt null. Ohne Android-Klassen (testbar).
 */
final class Fcb {
    private final byte[] b;
    private int i; // Stelle in Bits
    private Fcb(byte[] b) { this.b = b; }

    /** {Name, gueltig bis als yyyy-MM-ddTHH:mm:ss oder ""} oder null. d = entpackter Inhalt des Codes. */
    static String[] karte(byte[] d) {
        String s = new String(d, StandardCharsets.ISO_8859_1);
        int p = s.indexOf("U_FLEX03");
        if (p < 0 || p + 12 >= d.length) return null;
        byte[] f = java.util.Arrays.copyOfRange(d, p + 12, d.length);
        try { return new Fcb(f).lesen(f); } catch (RuntimeException e) { return null; } // anderer Aufbau: keine Karte
    }

    private String[] lesen(byte[] f) {
        erweitert();
        boolean[] teile = wahl(4); // Reisende, Dokumente, Kontrolle, Erweiterung
        // Aussteller
        erweitert();
        boolean[] w = wahl(13);
        if (w[0]) zahl(1, 32000);
        if (w[1]) ia5();
        if (w[2]) zahl(1, 32000);
        if (w[3]) ia5();
        int jahr = zahl(2016, 2269), tag = zahl(1, 366);
        zahl(0, 1439);
        if (w[4]) utf8();
        bits(3);
        if (w[5]) i += 21;
        if (w[6]) zahl(1, 3);
        if (w[7]) ia5();
        if (w[8]) { ia5(); ganz(); }
        if (w[9]) ganz();
        if (w[10]) ia5();
        if (w[11]) ganz();
        if (w[12]) return null;
        if (teile[0]) { // Reisende
            erweitert();
            boolean[] r = wahl(3);
            if (r[0]) for (int n = laenge(); n > 0; n--) reisender();
            if (r[1]) i += 14;
            if (r[2]) utf8();
        }
        if (!teile[1] || laenge() < 1) return null;
        erweitert();
        if (bits(1) == 1) return null;
        erweitert();
        int art = bits(4);
        if (art == 5) return kundenkarte();
        if (art == 2) return offen(f, LocalDate.ofYearDay(jahr, tag));
        return null;
    }

    private String[] kundenkarte() {
        erweitert();
        boolean[] w = wahl(13);
        if (w[0]) reisender();
        if (w[1]) ia5();
        if (w[2]) ganz();
        int jahr = zahl(2016, 2269);
        if (w[3]) zahl(0, 500);
        int plus = w[4] ? zahl(0, 250) : 0, tag = w[5] ? zahl(0, 500) : -1;
        if (w[6]) klasse();
        if (w[7]) zahl(1, 1000);
        String name = w[8] ? utf8() : "";
        if (!name.contains("BahnCard")) return null;
        return new String[]{name.trim(), tag < 1 ? "" : LocalDate.of(jahr + plus, 1, 1).plusDays(tag - 1) + "T23:59:59"};
    }

    /** Fahrkarte ohne feste Strecke; hier zaehlt nur das Deutschlandticket. */
    private String[] offen(byte[] f, LocalDate ausgestellt) {
        if (!enthaelt(f, "Deutschland-?\\s?[Tt]icket")) return null;
        erweitert();
        // 0–7 Kennungen, 8 Tabelle, 9–17 Bahnhoefe, Gebiet und Rueckweg, 18–23 Gueltigkeit, dann 16 weitere
        boolean[] w = wahl(40);
        if (w[0]) ganz();
        if (w[1]) ia5();
        if (w[2]) zahl(1, 32000);
        if (w[3]) ia5();
        if (w[4]) zahl(0, 65535);
        if (w[5]) ia5();
        if (w[6]) ganz();
        if (w[7]) ganz();
        bits(1);
        if (w[8]) bits(3);
        for (int k = 9; k <= 17; k++) if (w[k]) return null; // Strecke oder Gebiet: keine Karte
        int von = w[18] ? zahl(-367, 700) : 0;
        if (w[19]) zahl(0, 1439);
        if (w[20]) zahl(-60, 60);
        int bis = w[21] ? zahl(-1, 500) : 0, zeit = w[22] ? zahl(0, 1439) : 1439;
        return new String[]{"Deutschlandticket", String.format(java.util.Locale.ROOT, "%sT%02d:%02d:00", ausgestellt.plusDays(von).plusDays(bis), zeit / 60, zeit % 60)};
    }

    private void reisender() {
        erweitert();
        boolean[] w = wahl(18);
        for (int k = 0; k < 3; k++) if (w[k]) utf8();
        for (int k = 3; k < 6; k++) if (w[k]) ia5();
        if (w[6]) { erweitert(); bits(2); }
        if (w[7]) ia5();
        if (w[8]) ganz();
        if (w[9]) zahl(1901, 2155);
        if (w[10]) zahl(1, 12);
        if (w[11]) zahl(1, 31);
        bits(1);
        if (w[12]) { erweitert(); bits(3); }
        if (w[13]) bits(1);
        for (int k = 14; k < 17; k++) if (w[k]) zahl(1, 999);
        if (w[17]) for (int n = laenge(); n > 0; n--) {
            boolean[] s = wahl(4);
            if (s[0]) ganz();
            if (s[1]) ia5();
            if (s[2]) ganz();
            if (s[3]) ia5();
        }
    }

    private void klasse() { erweitert(); bits(4); }

    /** Text steht im Code nicht auf ganzen Bytes: alle acht Verschiebungen ansehen. */
    private static boolean enthaelt(byte[] f, String muster) {
        Pattern p = Pattern.compile(muster);
        for (int v = 0; v < 8; v++) {
            byte[] r = new byte[f.length - 1];
            for (int k = 0; k < r.length; k++) r[k] = (byte) (((f[k] & 255) << 8 | f[k + 1] & 255) >> (8 - v));
            Matcher m = p.matcher(new String(r, StandardCharsets.ISO_8859_1));
            if (m.find()) return true;
        }
        return false;
    }

    // ---------- Kodierung ----------
    private int bits(int n) {
        int r = 0;
        for (; n > 0; n--, i++) r = r << 1 | (b[i >> 3] >> (7 - (i & 7)) & 1); // hinter dem Ende: Ausnahme, siehe karte()
        return r;
    }
    private boolean[] wahl(int n) { boolean[] r = new boolean[n]; for (int k = 0; k < n; k++) r[k] = bits(1) == 1; return r; }
    private void erweitert() { if (bits(1) == 1) throw new IllegalStateException(); }
    private int zahl(int von, int bis) { return von + bits(32 - Integer.numberOfLeadingZeros(bis - von)); }
    private int laenge() { int n = bits(8); return n < 128 ? n : (n & 63) << 8 | bits(8); }
    private void ganz() { int n = laenge(); i += 8 * n; }
    private void ia5() { int n = laenge(); i += 7 * n; } // erst die Laenge lesen, dann weiterruecken
    private String utf8() {
        byte[] r = new byte[laenge()];
        for (int k = 0; k < r.length; k++) r[k] = (byte) bits(8);
        return new String(r, StandardCharsets.UTF_8);
    }
}
