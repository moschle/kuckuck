package de.schlenstedt.mp02.tickets;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sehr kleiner PDF-Textleser: gerade genug, um aus einer Fahrkarte Strecke, Datum und Uhrzeit zu lesen.
 * Kann FlateDecode, Objekt-Streams, Schriften mit ToUnicode-Tabelle und Form-XObjects; alles andere wird uebersprungen.
 * Uebertragen aus FOX Gleis Light (MIT, siehe res/raw/lizenz_fox_gleis_light.txt). Ohne Android-Klassen (testbar).
 */
final class PdfText {
    private PdfText() { }

    /** Text der ersten Seiten, zeilenweise wie gedruckt (grosse Luecken = Tabulator); "" wenn nichts lesbar ist. */
    static String lesen(byte[] pdf, int seiten) {
        try { return new Dok(pdf).text(seiten); } catch (Exception | StackOverflowError e) { return ""; }
    }

    /** Eingebettetes Bild: Helligkeit 0–255 je Punkt. */
    static final class Bild { final int w, h; final byte[] hell; Bild(int w, int h, byte[] hell) { this.w = w; this.h = h; this.hell = hell; } }

    /** Ungefaehr quadratische Bilder im PDF, unveraendert wie eingebettet: Die Bahn legt den Aztec-Code so ab. */
    static List<Bild> bilder(byte[] pdf) {
        try { return new Dok(pdf).bilder(); } catch (Exception | StackOverflowError | OutOfMemoryError e) { return new ArrayList<>(); }
    }

    // ---------- Werte: Double, Boolean, null, Map, List und diese ----------
    private static final class Ref { final int nr; Ref(int n) { nr = n; } @Override public int hashCode() { return nr; } @Override public boolean equals(Object o) { return o instanceof Ref && ((Ref) o).nr == nr; } }
    private static final class Name { final String s; Name(String s) { this.s = s; } }
    private static final class Str { final byte[] b; Str(byte[] b) { this.b = b; } }
    private static final class Op { final String s; Op(String s) { this.s = s; } }
    private static final class Obj { final Object wert; final byte[] strom; Obj(Object w, byte[] s) { wert = w; strom = s; } }
    private static final Object ENDE = new Object();

    private static String name(Object o) { return o instanceof Name ? ((Name) o).s : null; }
    private static Map<?, ?> map(Object o) { return o instanceof Map ? (Map<?, ?>) o : null; }
    private static double zahl(Object o) { return o instanceof Double ? (Double) o : 0; }
    private static Object an(List<Object> l, int i) { return i < l.size() ? l.get(i) : null; }

    private static final class Leser {
        final byte[] b; int p;
        Leser(byte[] b, int p) { this.b = b; this.p = p; }
        int ch(int i) { return i >= 0 && i < b.length ? b[i] & 255 : -1; }
        static boolean leer(int c) { return c == 0 || c == 9 || c == 10 || c == 12 || c == 13 || c == 32; }
        static boolean grenze(int c) { return c >= 0 && "()<>[]{}/%".indexOf(c) >= 0; }

        void leerWeg() {
            while (p < b.length) {
                int c = ch(p);
                if (leer(c)) p++;
                else if (c == '%') { while (p < b.length && ch(p) != 10 && ch(p) != 13) p++; }
                else break;
            }
        }

        boolean folgt(String w) {
            leerWeg();
            for (int i = 0; i < w.length(); i++) if (ch(p + i) != w.charAt(i)) return false;
            return true;
        }

        Object next() {
            leerWeg();
            int c = ch(p);
            if (c < 0) return ENDE;
            if (c == '<' && ch(p + 1) == '<') { p += 2; return dict(); }
            if (c == '<') { p++; return hex(); }
            if (c == '(') { p++; return text(); }
            if (c == '[') { p++; return feld(); }
            if (c == '/') { p++; return new Name(wort()); }
            if (grenze(c)) { p++; return new Op(String.valueOf((char) c)); }
            String t = wort();
            Double n = null;
            if (t.matches("[+-]?(\\d+\\.?\\d*|\\.\\d+)")) n = Double.valueOf(t);
            if (n != null) {
                int merk = p;
                if (t.matches("\\d{1,9}")) { // "12 0 R" = Verweis
                    leerWeg();
                    if (wort().matches("\\d+")) {
                        leerWeg();
                        int d = ch(p + 1);
                        if (ch(p) == 'R' && (d < 0 || leer(d) || grenze(d))) { p++; return new Ref(Integer.parseInt(t)); }
                    }
                }
                p = merk;
                return n;
            }
            switch (t) {
                case "true": return Boolean.TRUE;
                case "false": return Boolean.FALSE;
                case "null": return null;
                default: return new Op(t);
            }
        }

        private String wort() {
            int s = p;
            while (p < b.length && !leer(ch(p)) && !grenze(ch(p))) p++;
            String r = new String(b, s, p - s, StandardCharsets.ISO_8859_1);
            if (r.indexOf('#') < 0) return r;
            StringBuilder o = new StringBuilder();
            for (int i = 0; i < r.length(); i++) {
                if (r.charAt(i) == '#' && i + 2 < r.length() && Character.digit(r.charAt(i + 1), 16) >= 0 && Character.digit(r.charAt(i + 2), 16) >= 0) {
                    o.append((char) Integer.parseInt(r.substring(i + 1, i + 3), 16)); i += 2;
                } else o.append(r.charAt(i));
            }
            return o.toString();
        }

        private Map<String, Object> dict() {
            Map<String, Object> m = new HashMap<>();
            while (true) {
                leerWeg();
                if (p >= b.length) return m;
                if (ch(p) == '>' && ch(p + 1) == '>') { p += 2; return m; }
                Object k = next();
                if (k == ENDE) return m;
                if (k instanceof Name) m.put(((Name) k).s, next());
            }
        }

        private List<Object> feld() {
            List<Object> l = new ArrayList<>();
            while (true) {
                leerWeg();
                if (p >= b.length) return l;
                if (ch(p) == ']') { p++; return l; }
                l.add(next());
            }
        }

        private Str hex() {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            int hi = -1;
            while (p < b.length) {
                int c = ch(p++);
                if (c == '>') break;
                int d = Character.digit(c, 16);
                if (d < 0) continue;
                if (hi < 0) hi = d; else { o.write(hi * 16 + d); hi = -1; }
            }
            if (hi >= 0) o.write(hi * 16);
            return new Str(o.toByteArray());
        }

        private Str text() {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            int tiefe = 1;
            while (p < b.length) {
                int c = ch(p++);
                if (c == '(') tiefe++;
                else if (c == ')') { if (--tiefe == 0) break; }
                else if (c == '\\') {
                    int e = ch(p++);
                    if (e >= '0' && e <= '7') {
                        int v = e - '0';
                        for (int i = 0; i < 2 && ch(p) >= '0' && ch(p) <= '7'; i++) v = v * 8 + ch(p++) - '0';
                        o.write(v & 255);
                    } else if (e == 13) { if (ch(p) == 10) p++; }
                    else if (e != 10 && e >= 0) { int i = "nrtbf".indexOf(e); o.write(i >= 0 ? "\n\r\t\b\f".charAt(i) : e); }
                    continue;
                }
                o.write(c);
            }
            return new Str(o.toByteArray());
        }
    }

    // ---------- Dokument ----------
    private static final class Dok {
        final Map<Integer, Obj> objekte = new HashMap<>();
        final Map<Object, Schrift> schriften = new HashMap<>();

        Dok(byte[] b) {
            String s = new String(b, StandardCharsets.ISO_8859_1);
            Matcher m = Pattern.compile("(\\d{1,9})\\s+\\d+\\s+obj\\b").matcher(s);
            int ab = 0;
            while (ab <= s.length() && m.find(ab)) {
                Leser l = new Leser(b, m.end());
                Object w = null;
                try { w = l.next(); } catch (RuntimeException ignored) { }
                byte[] strom = null;
                int ende = l.p;
                if (l.folgt("stream")) {
                    int st = l.p + 6;
                    if (l.ch(st) == '\r') st++;
                    if (l.ch(st) == '\n') st++;
                    Object lo = map(w) == null ? null : map(w).get("Length");
                    int len = lo instanceof Double ? ((Double) lo).intValue() : -1, bis = -1;
                    if (len >= 0 && len <= b.length - st) {
                        int j = st + len;
                        while (Leser.leer(l.ch(j))) j++;
                        if (s.startsWith("endstream", j)) bis = st + len;
                    }
                    if (bis < 0) { bis = s.indexOf("endstream", st); if (bis < 0) bis = b.length; }
                    strom = Arrays.copyOfRange(b, Math.min(st, bis), bis);
                    ende = bis;
                }
                objekte.put(Integer.parseInt(m.group(1)), new Obj(w, strom));
                ab = Math.max(ende, m.end());
            }
            for (Obj o : new ArrayList<>(objekte.values())) { // Objekt-Streams (PDF 1.5+)
                Map<?, ?> d = map(o.wert);
                if (d == null || !"ObjStm".equals(name(d.get("Type")))) continue;
                byte[] daten = entpackt(o);
                if (daten == null) continue;
                Leser kopf = new Leser(daten, 0);
                int first = (int) zahl(d.get("First"));
                for (int i = (int) zahl(d.get("N")); i > 0; i--) {
                    Object nr = kopf.next(), wo = kopf.next();
                    if (!(nr instanceof Double) || !(wo instanceof Double)) break;
                    int k = ((Double) nr).intValue();
                    if (objekte.containsKey(k)) continue;
                    try { objekte.put(k, new Obj(new Leser(daten, first + ((Double) wo).intValue()).next(), null)); } catch (RuntimeException ignored) { }
                }
            }
        }

        Object wert(Object v) {
            for (int i = 0; v instanceof Ref && i < 10; i++) { Obj o = objekte.get(((Ref) v).nr); v = o == null ? null : o.wert; }
            return v;
        }

        Obj obj(Object v) { return v instanceof Ref ? objekte.get(((Ref) v).nr) : null; }

        byte[] entpackt(Obj o) {
            Map<?, ?> d = o == null ? null : map(o.wert);
            if (d == null || o.strom == null) return null;
            Object f = wert(d.get("Filter"));
            List<?> fs = f == null ? Collections.emptyList() : f instanceof List ? (List<?>) f : Collections.singletonList(f);
            byte[] b = o.strom;
            for (Object x : fs) {
                String n = name(wert(x));
                if (!"FlateDecode".equals(n) && !"Fl".equals(n)) return null; // Bilder brauchen wir nicht
                b = Uic.entpacken(b, 0);
                if (b == null) return null;
            }
            return b;
        }

        List<Bild> bilder() {
            List<Bild> l = new ArrayList<>();
            for (Integer nr : new java.util.TreeSet<>(objekte.keySet())) {
                Obj o = objekte.get(nr);
                Map<?, ?> d = map(o.wert);
                if (d == null || !"Image".equals(name(wert(d.get("Subtype"))))) continue;
                int w = (int) zahl(wert(d.get("Width"))), h = (int) zahl(wert(d.get("Height"))), bit = (int) zahl(wert(d.get("BitsPerComponent")));
                if (bit == 0) bit = 1; // ImageMask darf die Angabe weglassen
                if (w < 15 || h < 15 || w > 1500 || h > 1500 || Math.abs(w - h) * 5 > w || bit != 1 && bit != 8) continue;
                byte[] b = entpackt(o);
                if (b == null) continue;
                Object p = wert(d.get("DecodeParms"));
                if (p instanceof List) p = ((List<?>) p).isEmpty() ? null : wert(((List<?>) p).get(((List<?>) p).size() - 1));
                int vor = map(p) == null ? 1 : (int) zahl(wert(map(p).get("Predictor"))), farben = Math.max(1, map(p) == null ? 0 : (int) zahl(wert(map(p).get("Colors"))));
                if (vor == 2) continue;
                if (vor < 10) farben = bit == 8 && b.length >= 3 * w * h ? 3 : 1;
                int zeile = (w * farben * bit + 7) / 8;
                if (vor >= 10) b = ungefiltert(b, zeile, h, Math.max(1, farben * bit / 8));
                if (b.length < zeile * h) continue;
                byte[] hell = new byte[w * h];
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                    hell[y * w + x] = bit == 8 ? b[y * zeile + x * farben] : (byte) ((b[y * zeile + (x * farben >> 3)] >> (7 - (x * farben & 7)) & 1) * 255);
                l.add(new Bild(w, h, hell));
            }
            return l;
        }

        /** PNG-Zeilenfilter (Predictor 10–15) zuruecknehmen. */
        private static byte[] ungefiltert(byte[] b, int zeile, int h, int abstand) {
            byte[] r = new byte[zeile * h];
            for (int y = 0; y < h && (y + 1) * (zeile + 1) <= b.length; y++) {
                int art = b[y * (zeile + 1)];
                for (int i = 0; i < zeile; i++) {
                    int links = i >= abstand ? r[y * zeile + i - abstand] & 255 : 0, oben = y > 0 ? r[(y - 1) * zeile + i] & 255 : 0;
                    int ecke = i >= abstand && y > 0 ? r[(y - 1) * zeile + i - abstand] & 255 : 0, plus = 0;
                    if (art == 1) plus = links;
                    else if (art == 2) plus = oben;
                    else if (art == 3) plus = (links + oben) / 2;
                    else if (art == 4) {
                        int p = links + oben - ecke, a = Math.abs(p - links), c = Math.abs(p - oben), e = Math.abs(p - ecke);
                        plus = a <= c && a <= e ? links : c <= e ? oben : ecke;
                    }
                    r[y * zeile + i] = (byte) (b[y * (zeile + 1) + 1 + i] + plus);
                }
            }
            return r;
        }

        private void seiten(Map<?, ?> n, int tiefe, List<Map<?, ?>> l) {
            if (n == null || tiefe > 20) return;
            if ("Page".equals(name(n.get("Type")))) { l.add(n); return; }
            Object k = wert(n.get("Kids"));
            if (k instanceof List) for (Object x : (List<?>) k) seiten(map(wert(x)), tiefe + 1, l);
        }

        String text(int max) {
            List<Map<?, ?>> l = new ArrayList<>();
            for (Obj o : objekte.values()) { Map<?, ?> d = map(o.wert); if (d != null && "Pages".equals(name(d.get("Type"))) && d.get("Parent") == null) seiten(d, 0, l); }
            if (l.isEmpty()) for (Obj o : objekte.values()) { Map<?, ?> d = map(o.wert); if (d != null && "Page".equals(name(d.get("Type")))) l.add(d); }
            StringBuilder sb = new StringBuilder();
            for (Map<?, ?> s : l.subList(0, Math.min(max, l.size()))) {
                ByteArrayOutputStream inhalt = new ByteArrayOutputStream();
                Object c = s.get("Contents"), cw = wert(c);
                for (Object r : cw instanceof List ? (List<?>) cw : Collections.singletonList(c)) {
                    byte[] b = entpackt(obj(r));
                    if (b != null) { inhalt.write(b, 0, b.length); inhalt.write(10); }
                }
                Map<?, ?> res = null, n = s;
                for (int i = 0; n != null && res == null && i < 20; i++) { res = map(wert(n.get("Resources"))); n = map(wert(n.get("Parent"))); }
                Schreiber w = new Schreiber(this, sb);
                w.lauf(inhalt.toByteArray(), res, 0);
                w.zeilen();
                sb.append("\n\n");
            }
            return sb.toString().replaceAll("[ \\u00A0]+", " ").replaceAll(" *\\t[ \\t]*", "\t")
                .replaceAll("[ \\t]*\\n[ \\t]*", "\n").replaceAll("\\n{3,}", "\n\n").trim();
        }

        Schrift schrift(Map<?, ?> res, String n) {
            Map<?, ?> fs = res == null ? null : map(wert(res.get("Font")));
            Object roh = fs == null ? null : fs.get(n);
            if (!(roh instanceof Ref)) return neueSchrift(map(roh));
            Schrift f = schriften.get(roh);
            if (f == null) schriften.put(roh, f = neueSchrift(map(wert(roh))));
            return f;
        }

        private Schrift neueSchrift(Map<?, ?> d) {
            if (d == null) return new Schrift(1, null);
            int bytes = "Type0".equals(name(d.get("Subtype"))) ? 2 : 1;
            byte[] cm = entpackt(obj(d.get("ToUnicode")));
            if (cm == null) return new Schrift(bytes, null);
            String t = new String(cm, StandardCharsets.ISO_8859_1);
            Matcher m = Pattern.compile("begincodespacerange\\s*<([0-9A-Fa-f]+)>").matcher(t);
            if (m.find()) bytes = Math.max(1, m.group(1).length() / 2);
            return new Schrift(bytes, tabelle(t));
        }

        private static String utf16(String hex) {
            byte[] b = new byte[hex.length() / 2];
            for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
            return new String(b, StandardCharsets.UTF_16BE);
        }

        private static Map<Integer, String> tabelle(String t) {
            Map<Integer, String> r = new HashMap<>();
            Matcher bl = Pattern.compile("beginbfchar(.*?)endbfchar", Pattern.DOTALL).matcher(t);
            while (bl.find()) {
                Matcher m = Pattern.compile("<([0-9A-Fa-f]{1,7})>\\s*<([0-9A-Fa-f]*)>").matcher(bl.group(1));
                while (m.find()) r.put(Integer.parseInt(m.group(1), 16), utf16(m.group(2)));
            }
            bl = Pattern.compile("beginbfrange(.*?)endbfrange", Pattern.DOTALL).matcher(t);
            while (bl.find()) {
                Matcher m = Pattern.compile("<([0-9A-Fa-f]{1,7})>\\s*<([0-9A-Fa-f]{1,7})>\\s*(<[0-9A-Fa-f]*>|\\[[^\\]]*\\])").matcher(bl.group(1));
                while (m.find()) {
                    int lo = Integer.parseInt(m.group(1), 16), hi = Integer.parseInt(m.group(2), 16);
                    if (hi - lo > 65535) continue;
                    String z = m.group(3);
                    if (z.startsWith("[")) {
                        Matcher h = Pattern.compile("<([0-9A-Fa-f]*)>").matcher(z);
                        for (int i = lo; i <= hi && h.find(); i++) r.put(i, utf16(h.group(1)));
                    } else if (z.length() >= 6) {
                        String basis = utf16(z.substring(1, z.length() - 1));
                        String vorn = basis.substring(0, basis.length() - 1);
                        char letzt = basis.charAt(basis.length() - 1);
                        for (int i = lo; i <= hi; i++) r.put(i, vorn + (char) (letzt + i - lo));
                    }
                }
            }
            return r;
        }
    }

    private static final class Schrift {
        static final Charset CP1252 = Charset.isSupported("windows-1252") ? Charset.forName("windows-1252") : StandardCharsets.ISO_8859_1;
        final int bytes; final Map<Integer, String> uni;
        Schrift(int b, Map<Integer, String> u) { bytes = b; uni = u; }
        String text(byte[] s) {
            StringBuilder o = new StringBuilder();
            for (int i = 0; i < s.length; i++) {
                if (bytes == 2 && i + 1 < s.length) {
                    String z = uni == null ? null : uni.get((s[i] & 255) << 8 | s[i + 1] & 255);
                    if (z != null) o.append(z);
                    i++;
                } else {
                    String z = uni == null ? null : uni.get(s[i] & 255);
                    o.append(z != null ? z : new String(s, i, 1, CP1252));
                }
            }
            return o.toString();
        }
    }

    // ---------- Inhalt einer Seite: Textstuecke mit Lage sammeln, dann zu Zeilen ordnen ----------
    private static final class Stueck {
        final double x, y, g; final StringBuilder t = new StringBuilder();
        Stueck(double x, double y, double g) { this.x = x; this.y = y; this.g = g; }
        double ende() { return x + t.length() * g * 0.5; }
    }

    private static final class Schreiber {
        static final double[] EINS = {1, 0, 0, 1, 0, 0};
        final Dok dok; final StringBuilder out;
        final List<Stueck> stuecke = new ArrayList<>();
        final ArrayList<double[]> stapel = new ArrayList<>();
        Stueck jetzt;
        double[] ctm = EINS, tm = EINS, tlm = EINS;
        double groesse = 10, abstand;
        Schreiber(Dok d, StringBuilder o) { dok = d; out = o; }

        static double[] mal(double[] a, double[] b) {
            return new double[]{a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3], a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3],
                a[4] * b[0] + a[5] * b[2] + b[4], a[4] * b[1] + a[5] * b[3] + b[5]};
        }

        static double[] matrix(List<Object> o) {
            if (o.size() < 6) return null;
            double[] m = new double[6];
            for (int i = 0; i < 6; i++) m[i] = zahl(o.get(o.size() - 6 + i));
            return m;
        }

        void lauf(byte[] inhalt, Map<?, ?> res, int tiefe) {
            if (tiefe > 4) return;
            Leser l = new Leser(inhalt, 0);
            List<Object> o = new ArrayList<>();
            Schrift f = new Schrift(1, null);
            while (true) {
                Object t = l.next();
                if (t == ENDE) return;
                if (!(t instanceof Op)) { o.add(t); continue; }
                double[] m;
                switch (((Op) t).s) {
                    case "q": stapel.add(ctm); break;
                    case "Q": if (!stapel.isEmpty()) ctm = stapel.remove(stapel.size() - 1); break;
                    case "cm": m = matrix(o); if (m != null) ctm = mal(m, ctm); break;
                    case "BT": tm = tlm = EINS; jetzt = null; break;
                    case "Tf": if (name(an(o, 0)) != null) f = dok.schrift(res, name(o.get(0))); if (zahl(an(o, 1)) != 0) groesse = zahl(o.get(1)); break;
                    case "TL": abstand = zahl(an(o, 0)); break;
                    case "Td": weiter(zahl(an(o, 0)), zahl(an(o, 1))); break;
                    case "TD": abstand = -zahl(an(o, 1)); weiter(zahl(an(o, 0)), zahl(an(o, 1))); break;
                    case "Tm": m = matrix(o); if (m != null) { tm = tlm = m; jetzt = null; } break;
                    case "T*": weiter(0, -abstand); break;
                    case "Tj": zeigen(f, an(o, 0)); break;
                    case "'": weiter(0, -abstand); zeigen(f, an(o, 0)); break;
                    case "\"": weiter(0, -abstand); zeigen(f, an(o, 2)); break;
                    case "TJ":
                        if (an(o, 0) instanceof List) for (Object x : (List<?>) o.get(0)) {
                            if (x instanceof Str) zeigen(f, x);
                            else if (zahl(x) < -200 && jetzt != null && jetzt.t.length() > 0 && jetzt.t.charAt(jetzt.t.length() - 1) != ' ') jetzt.t.append(' ');
                        }
                        break;
                    case "Do": form(res, name(an(o, 0)), tiefe); break;
                    case "ID": bildWeg(l); break;
                    default: break;
                }
                o.clear();
            }
        }

        private void form(Map<?, ?> res, String n, int tiefe) {
            Map<?, ?> xs = res == null || n == null ? null : map(dok.wert(res.get("XObject")));
            Obj x = xs == null ? null : dok.obj(xs.get(n));
            Map<?, ?> d = x == null ? null : map(x.wert);
            if (d == null || !"Form".equals(name(d.get("Subtype")))) return;
            byte[] b = dok.entpackt(x);
            if (b == null) return;
            Map<?, ?> eigene = map(dok.wert(d.get("Resources")));
            double[] merk = ctm;
            Object mx = dok.wert(d.get("Matrix"));
            if (mx instanceof List) { double[] m = matrix(new ArrayList<Object>((List<?>) mx)); if (m != null) ctm = mal(m, ctm); }
            jetzt = null;
            lauf(b, eigene != null ? eigene : res, tiefe + 1);
            ctm = merk;
            jetzt = null;
        }

        private void weiter(double x, double y) { tm = tlm = mal(new double[]{1, 0, 0, 1, x, y}, tlm); jetzt = null; }

        private void zeigen(Schrift f, Object v) {
            if (!(v instanceof Str)) return;
            String s = f.text(((Str) v).b);
            if (s.isEmpty()) return;
            if (jetzt == null) {
                double[] m = mal(tm, ctm);
                double k = Math.sqrt(m[2] * m[2] + m[3] * m[3]);
                stuecke.add(jetzt = new Stueck(m[4], m[5], groesse * (k > 0 ? k : 1)));
            }
            jetzt.t.append(s);
        }

        void zeilen() {
            List<Stueck> l = new ArrayList<>();
            for (Stueck s : stuecke) if (!s.t.toString().trim().isEmpty()) l.add(s);
            Collections.sort(l, (a, b) -> Double.compare(b.y, a.y));
            for (int i = 0; i < l.size(); ) {
                List<Stueck> z = new ArrayList<>();
                double y = l.get(i).y;
                while (i < l.size() && Math.abs(y - l.get(i).y) <= Math.max(2, l.get(i).g * 0.4)) z.add(l.get(i++));
                Collections.sort(z, (a, b) -> Double.compare(a.x, b.x));
                StringBuilder sb = new StringBuilder();
                Stueck vor = null;
                for (Stueck s : z) {
                    if (vor != null) {
                        double luecke = s.x - vor.ende();
                        if (luecke > s.g * 1.2) sb.append('\t');
                        else if (luecke > s.g * 0.1 && sb.charAt(sb.length() - 1) != ' ' && s.t.charAt(0) != ' ') sb.append(' ');
                    }
                    sb.append(s.t);
                    vor = s;
                }
                out.append(sb.toString().trim()).append('\n');
            }
            stuecke.clear();
        }

        private static void bildWeg(Leser l) {
            for (int i = l.p + 1; i + 2 < l.b.length; i++)
                if (l.b[i] == 'E' && l.b[i + 1] == 'I' && Leser.leer(l.ch(i - 1)) && Leser.leer(l.ch(i + 2))) { l.p = i + 2; return; }
            l.p = l.b.length;
        }
    }
}
