package de.schlenstedt.mp02.hoeren;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Kapitel in einer MP4-Datei (.m4b, .m4a). Android liest sie nicht, deshalb hier von Hand. Zwei Schreibweisen:
 * eine Textspur, auf die die Tonspur verweist (tref/chap, Apple und die meisten Programme), oder eine Liste in udta/chpl (Nero).
 * Die Textspur geht vor, denn chpl fasst nur 255 Kapitel. Gelesen werden nur die Tabellen, nie der Ton.
 */
final class Kapitel {
    static final Kapitel[] KEINE = {};
    private static final int HOECHSTENS = 5000;

    final long ms;
    final String name;
    Kapitel(long ms, String name) { this.ms = ms; this.name = name; }

    /** Kommt die Datei ueberhaupt in Frage? */
    static boolean moeglich(String datei) {
        String l = datei.toLowerCase(Locale.ROOT);
        return !l.startsWith("http") && (l.endsWith(".m4b") || l.endsWith(".m4a"));
    }

    /** Kapitel der Datei, aufsteigend; leer, wenn keine (oder nur eines) darinstehen. Nicht im UI-Faden aufrufen. */
    static Kapitel[] lesen(String datei) {
        if (!moeglich(datei)) return KEINE;
        try (RandomAccessFile f = new RandomAccessFile(datei, "r")) {
            long[] moov = finde(f, 0, f.length(), "moov");
            if (moov == null) return KEINE;
            List<Kapitel> r = textspur(f, moov);
            if (r.size() < 2) r = nero(f, moov);
            if (r.size() < 2) return KEINE;
            r.sort((a, b) -> Long.compare(a.ms, b.ms));
            return r.toArray(KEINE);
        } catch (Exception | OutOfMemoryError e) { return KEINE; } // beschaedigt: dann eben ohne Kapitel
    }

    /** Welches Kapitel laeuft bei ms? -1 = vor dem ersten. Kurz vor dem Anfang zaehlt schon dazu: Spruenge landen am naechsten Tonblock davor. */
    static int bei(Kapitel[] k, long ms) {
        int i = -1;
        while (i + 1 < k.length && k[i + 1].ms <= ms + 300) i++;
        return i;
    }

    // ---------- Textspur ----------

    private static List<Kapitel> textspur(RandomAccessFile f, long[] moov) throws IOException {
        List<long[]> spuren = alle(f, moov, "trak");
        List<Long> ziele = new ArrayList<>();
        for (long[] t : spuren) {
            long[] chap = pfad(f, t, "tref", "chap");
            if (chap == null) continue;
            f.seek(chap[0]);
            for (long p = chap[0]; p + 4 <= chap[1] && ziele.size() < 8; p += 4) ziele.add((long) f.readInt());
        }
        // Verweist die Tonspur auf mehrere (Text und Bilder), ist es die mit Text
        for (long z : ziele) for (long[] t : spuren) {
            if (nummer(f, t) != z || !text(f, t)) continue;
            List<Kapitel> r = proben(f, t);
            if (!r.isEmpty()) return r;
        }
        return new ArrayList<>();
    }

    private static long nummer(RandomAccessFile f, long[] trak) throws IOException {
        long[] b = finde(f, trak[0], trak[1], "tkhd");
        if (b == null) return -1;
        f.seek(b[0]);
        int v = f.read();
        f.seek(b[0] + (v == 1 ? 20 : 12));
        return f.readInt();
    }

    private static boolean text(RandomAccessFile f, long[] trak) throws IOException {
        long[] b = pfad(f, trak, "mdia", "hdlr");
        if (b == null) return false;
        f.seek(b[0] + 8);
        String a = art(f.readInt());
        return "text".equals(a) || "sbtl".equals(a);
    }

    private static List<Kapitel> proben(RandomAccessFile f, long[] trak) throws IOException {
        List<Kapitel> r = new ArrayList<>();
        long[] mdhd = pfad(f, trak, "mdia", "mdhd"), stbl = pfad(f, trak, "mdia", "minf", "stbl");
        if (mdhd == null || stbl == null) return r;
        f.seek(mdhd[0]);
        int v = f.read();
        f.seek(mdhd[0] + (v == 1 ? 20 : 12));
        long takt = f.readInt() & 0xffffffffL;
        long[] stts = finde(f, stbl[0], stbl[1], "stts"), stsz = finde(f, stbl[0], stbl[1], "stsz"), stsc = finde(f, stbl[0], stbl[1], "stsc");
        long[] stco = finde(f, stbl[0], stbl[1], "stco"), co64 = finde(f, stbl[0], stbl[1], "co64");
        if (takt == 0 || stts == null || stsz == null || stsc == null || (stco == null && co64 == null)) return r;

        f.seek(stsz[0] + 4);
        int gleich = f.readInt(), n = Math.min(f.readInt(), HOECHSTENS);
        if (n <= 0) return r;
        int[] gross = new int[n];
        for (int i = 0; i < n; i++) gross[i] = gleich != 0 ? gleich : f.readInt();

        long[] beginn = new long[n];
        f.seek(stts[0] + 4);
        long zeit = 0;
        for (int e = f.readInt(), i = 0; e > 0 && i < n; e--) {
            int zahl = f.readInt();
            long dauer = f.readInt() & 0xffffffffL;
            for (int j = 0; j < zahl && i < n; j++) { beginn[i++] = zeit; zeit += dauer; }
        }

        f.seek(stsc[0] + 4);
        int gruppen = Math.min(f.readInt(), HOECHSTENS);
        if (gruppen <= 0) return r;
        int[] ab = new int[gruppen], je = new int[gruppen];
        for (int i = 0; i < gruppen; i++) { ab[i] = f.readInt(); je[i] = f.readInt(); f.readInt(); }

        long[] orte = stco != null ? stco : co64;
        f.seek(orte[0] + 4);
        int stuecke = f.readInt();
        for (int s = 1, g = 0, i = 0; s <= stuecke && i < n; s++) {
            while (g + 1 < gruppen && ab[g + 1] <= s) g++;
            f.seek(orte[0] + 8 + (s - 1) * (stco != null ? 4L : 8L));
            long ort = stco != null ? f.readInt() & 0xffffffffL : f.readLong();
            for (int j = 0; j < je[g] && i < n; j++, i++) {
                r.add(new Kapitel(beginn[i] * 1000 / takt, gross[i] < 2 ? "" : wort(f, ort)));
                ort += gross[i];
            }
        }
        return r;
    }

    /** Eine Probe der Textspur: Laenge (2 Byte), dann Text in UTF-8 oder, mit Kennung am Anfang, UTF-16. */
    private static String wort(RandomAccessFile f, long ort) throws IOException {
        f.seek(ort);
        byte[] b = new byte[Math.min(f.readUnsignedShort(), 1000)];
        f.readFully(b);
        boolean breit = b.length >= 2 && ((b[0] == (byte) 0xfe && b[1] == (byte) 0xff) || (b[0] == (byte) 0xff && b[1] == (byte) 0xfe));
        return new String(b, breit ? "UTF-16" : "UTF-8").trim();
    }

    // ---------- Nero ----------

    private static List<Kapitel> nero(RandomAccessFile f, long[] moov) throws IOException {
        List<Kapitel> r = new ArrayList<>();
        long[] b = pfad(f, moov, "udta", "chpl");
        if (b == null) return r;
        f.seek(b[0]);
        int v = f.read();
        f.seek(b[0] + (v == 1 ? 8 : 4));
        for (int n = f.read(); n > 0 && f.getFilePointer() + 9 <= b[1]; n--) {
            long zeit = f.readLong() / 10000; // in Schritten von 100 ns
            byte[] s = new byte[f.read()];
            f.readFully(s);
            r.add(new Kapitel(zeit, new String(s, "UTF-8").trim()));
        }
        return r;
    }

    // ---------- AAC-Kopf ----------

    static final int KERN = 2; // dependsOnCoreCoder im zweiten Byte

    /** Stelle des Bytes, in dem dependsOnCoreCoder gesetzt ist, obwohl die Angabe dazu fehlt (siehe Quelle); -1 = alles in Ordnung. */
    static long falschesBit(RandomAccessFile f) throws IOException {
        long[] moov = finde(f, 0, f.length(), "moov");
        if (moov == null) return -1;
        for (long[] t : alle(f, moov, "trak")) {
            long[] b = pfad(f, t, "mdia", "minf", "stbl", "stsd");
            long[] ton = b == null ? null : finde(f, b[0] + 8, b[1], "mp4a");
            if (ton == null) continue;
            f.seek(ton[0] + 8);
            if (f.readUnsignedShort() != 0) continue; // andere Fassung von QuickTime, dort steht esds woanders
            long[] e = finde(f, ton[0] + 28, ton[1], "esds");
            if (e == null) continue;
            byte[] d = new byte[(int) Math.min(e[1] - e[0], 200)];
            f.seek(e[0]);
            f.readFully(d);
            int[] p = {4, 0}; // Stelle (hinter Fassung und Schaltern) und Laenge
            if (kennung(d, p) != 3) continue;
            int schalter = d[p[0] + 2];
            p[0] += 3;
            if ((schalter & 0x80) != 0) p[0] += 2;
            if ((schalter & 0x40) != 0) p[0] += 1 + (d[p[0]] & 255);
            if ((schalter & 0x20) != 0) p[0] += 2;
            if (kennung(d, p) != 4) continue;
            p[0] += 13;
            int n = kennung(d, p) == 5 ? p[1] : 0, i = p[0];
            // Zwei Byte: 5 Bit Art (2 = AAC LC), 4 Bit Abtastrate (15 = steht einzeln da), 4 Bit Kanaele, dann 3 Schalter
            if (n == 2 && (d[i] & 255) >> 3 == 2 && ((d[i] & 7) << 1 | (d[i + 1] & 128) >> 7) != 15 && (d[i + 1] & KERN) != 0) return e[0] + i + 1;
        }
        return -1;
    }

    /** Liest Kennung und Laenge (1 bis 4 Byte) an p[0]; danach steht p[0] am Inhalt, p[1] ist seine Laenge. */
    private static int kennung(byte[] d, int[] p) {
        int art = d[p[0]++], n = 0, b;
        do { b = d[p[0]++]; n = n << 7 | b & 127; } while ((b & 128) != 0);
        p[1] = n;
        return art;
    }

    // ---------- Kaesten ----------

    private static String art(int i) { return "" + (char) (i >>> 24) + (char) (i >> 16 & 255) + (char) (i >> 8 & 255) + (char) (i & 255); }

    private static long[] pfad(RandomAccessFile f, long[] in, String... namen) throws IOException {
        for (String n : namen) { if (in == null) return null; in = finde(f, in[0], in[1], n); }
        return in;
    }

    private static long[] finde(RandomAccessFile f, long von, long bis, String name) throws IOException {
        List<long[]> r = suche(f, von, bis, name, true);
        return r.isEmpty() ? null : r.get(0);
    }

    private static List<long[]> alle(RandomAccessFile f, long[] in, String name) throws IOException { return suche(f, in[0], in[1], name, false); }

    /** Inhalt (Anfang, Ende) der Kaesten dieses Namens; die anderen werden uebersprungen, nicht gelesen. */
    private static List<long[]> suche(RandomAccessFile f, long von, long bis, String name, boolean erster) throws IOException {
        List<long[]> r = new ArrayList<>();
        for (long p = von; p + 8 <= bis; ) {
            f.seek(p);
            long gross = f.readInt() & 0xffffffffL, kopf = 8;
            String a = art(f.readInt());
            if (gross == 1) { gross = f.readLong(); kopf = 16; } else if (gross == 0) gross = bis - p;
            if (gross < kopf || gross > bis - p) break;
            if (a.equals(name)) { r.add(new long[]{p + kopf, p + gross}); if (erster) break; }
            p += gross;
        }
        return r;
    }
}
