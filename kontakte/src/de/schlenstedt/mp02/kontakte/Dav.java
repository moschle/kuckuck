package de.schlenstedt.mp02.kontakte;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * CardDAV, so viel wie der Kontakte-Abgleich braucht: Adressbuch finden, Stand lesen, Karten holen, eine Karte schreiben
 * oder loeschen. Schreiben und Loeschen gehen nur mit dem ETag der zuletzt gelesenen Fassung (sonst 412 vom Server).
 * Reines Java, damit es sich am Rechner pruefen laesst.
 */
final class Dav {
    /** Antwort des Servers, die kein Erfolg ist. */
    static final class Fehler extends Exception {
        final int code;
        Fehler(int code) { super("HTTP " + code); this.code = code; }
    }

    private static final String D = "DAV:", C = "urn:ietf:params:xml:ns:carddav", CS = "http://calendarserver.org/ns/";
    private final String basis, anmeldung;

    Dav(String basis, String nutzer, String wort) {
        this.basis = basis.replaceAll("/+$", "");
        this.anmeldung = "Basic " + Base64.getEncoder().encodeToString((nutzer + ":" + wort).getBytes(StandardCharsets.UTF_8));
    }

    // ---------- Lesen ----------

    /** Adresse des Adressbuchs; null, wenn die Anmeldung keins hat. */
    String buch() throws Exception {
        String wer = innen(xml("PROPFIND", basis + "/", "0", "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:current-user-principal/></d:prop></d:propfind>"), D, "current-user-principal");
        if (wer == null) return null;
        String konto = ganz(basis + "/", wer);
        String heim = innen(xml("PROPFIND", konto, "0", "<d:propfind xmlns:d=\"DAV:\" xmlns:c=\"" + C + "\"><d:prop><c:addressbook-home-set/></d:prop></d:propfind>"), C, "addressbook-home-set");
        if (heim == null) return null;
        heim = ganz(konto, heim);
        for (Element r : antworten(xml("PROPFIND", heim, "1", "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:resourcetype/></d:prop></d:propfind>")))
            if (r.getElementsByTagNameNS(C, "addressbook").getLength() > 0) return ganz(heim, text(r, D, "href"));
        return null;
    }

    /** Aendert sich mit jeder Aenderung im Adressbuch; "" wenn der Server so etwas nicht kennt. */
    String stand(String buch) throws Exception {
        String s = text(xml("PROPFIND", buch, "0", "<d:propfind xmlns:d=\"DAV:\" xmlns:s=\"" + CS + "\"><d:prop><s:getctag/></d:prop></d:propfind>"), CS, "getctag");
        return s == null ? "" : s;
    }

    /** Alle Karten: Pfad -> ETag. Eine unvollstaendige Antwort wirft (XML bricht ab), statt Karten zu verschweigen. */
    Map<String, String> liste(String buch) throws Exception {
        Map<String, String> m = new LinkedHashMap<>();
        Element x = xml("PROPFIND", buch, "1", "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:getetag/><d:resourcetype/></d:prop></d:propfind>");
        List<Element> alle = antworten(x);
        if (alle.isEmpty()) throw new Exception("leere Antwort"); // mindestens das Adressbuch selbst muss dabei sein
        for (Element r : alle) {
            String e = text(r, D, "getetag"), h = text(r, D, "href");
            if (e == null || e.isEmpty() || h == null || h.endsWith("/") || r.getElementsByTagNameNS(D, "collection").getLength() > 0) continue;
            m.put(pfad(h), e);
        }
        return m;
    }

    /** Karten holen: Pfad -> {ETag, vCard}. Was es nicht mehr gibt, fehlt im Ergebnis. */
    Map<String, String[]> hole(String buch, List<String> pfade) throws Exception {
        StringBuilder b = new StringBuilder("<c:addressbook-multiget xmlns:d=\"DAV:\" xmlns:c=\"" + C + "\"><d:prop><d:getetag/><c:address-data/></d:prop>");
        for (String p : pfade) b.append("<d:href>").append(p.replace("&", "&amp;").replace("<", "&lt;")).append("</d:href>");
        Map<String, String[]> m = new LinkedHashMap<>();
        for (Element r : antworten(xml("REPORT", buch, "1", b.append("</c:addressbook-multiget>").toString()))) {
            String e = text(r, D, "getetag"), v = text(r, C, "address-data"), h = text(r, D, "href");
            if (e != null && v != null && h != null && v.contains("BEGIN:VCARD")) m.put(pfad(h), new String[]{e, v});
        }
        return m;
    }

    // ---------- Schreiben ----------

    /** Karte schreiben; etag = zuletzt gelesene Fassung, null = nur anlegen, wenn es sie noch nicht gibt. */
    void schreibe(String buch, String pfad, String vcard, String etag) throws Exception {
        anfrage("PUT", ganz(buch, pfad), null, "text/vcard; charset=utf-8", vcard, etag == null ? "" : etag);
    }

    void loesche(String buch, String pfad, String etag) throws Exception {
        if (etag == null || etag.isEmpty()) throw new Exception("ohne ETag wird nicht geloescht");
        anfrage("DELETE", ganz(buch, pfad), null, null, null, etag);
    }

    // ---------- HTTP ----------

    /** Zugangsdaten gehen nur ueber https und nur an den eigenen Server (bei iCloud: alle *.icloud.com). Ausnahme: das Geraet selbst (Test). */
    boolean erlaubt(String url) {
        try {
            URL u = new URL(url), b = new URL(basis);
            String h = u.getHost().toLowerCase(Locale.ROOT), z = b.getHost().toLowerCase(Locale.ROOT);
            if (hier(z)) return hier(h);
            return "https".equals(u.getProtocol()) && (h.equals(z) || (icloud(z) && icloud(h)));
        } catch (Exception e) { return false; }
    }
    private static boolean hier(String h) { return h.equals("127.0.0.1") || h.equals("localhost"); }
    private static boolean icloud(String h) { return h.equals("icloud.com") || h.endsWith(".icloud.com"); }

    private static String ganz(String basis, String ziel) throws Exception { return new URL(new URL(basis), ziel).toString(); }

    /** Pfad ohne Rechnername: iCloud nennt ihn mal mit, mal ohne. */
    static String pfad(String href) throws Exception {
        String h = href.trim();
        return h.startsWith("http") ? new URL(h).getPath() : h;
    }

    private Element xml(String art, String url, String tiefe, String inhalt) throws Exception {
        byte[] b = anfrage(art, url, tiefe, "application/xml; charset=utf-8", "<?xml version=\"1.0\" encoding=\"utf-8\"?>" + inhalt, null);
        // Keine DOCTYPE, also auch keine fremden Entitaeten. Androids Fabrik kennt „disallow-doctype-decl“ nicht und wirft dabei, darum hier selbst;
        // ein Nullbyte hiesse UTF-16, darin faende die Suche nichts.
        String roh = new String(b, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (roh.indexOf('\0') >= 0 || roh.toUpperCase(java.util.Locale.ROOT).contains("<!DOCTYPE")) throw new java.io.IOException("DOCTYPE");
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        // nosemgrep: java.lang.security.audit.xxe.documentbuilderfactory-disallow-doctype-decl-missing.documentbuilderfactory-disallow-doctype-decl-missing
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(b)).getDocumentElement();
    }

    /** nur = null: kein Vorbehalt; "": If-None-Match: *; sonst If-Match. */
    private byte[] anfrage(String art, String url, String tiefe, String typ, String inhalt, String nur) throws Exception {
        for (int sprung = 0; sprung < 4; sprung++) {
            if (!erlaubt(url)) throw new Exception("Weiterleitung abgelehnt");
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            try {
                art(h, art);
                h.setInstanceFollowRedirects(false);
                h.setConnectTimeout(15000);
                h.setReadTimeout(60000);
                h.setRequestProperty("Authorization", anmeldung);
                h.setRequestProperty("User-Agent", "kuckuck-Kontakte/1.0");
                if (tiefe != null) h.setRequestProperty("Depth", tiefe);
                if (nur != null) h.setRequestProperty(nur.isEmpty() ? "If-None-Match" : "If-Match", nur.isEmpty() ? "*" : nur);
                if (inhalt != null) {
                    byte[] b = inhalt.getBytes(StandardCharsets.UTF_8);
                    h.setDoOutput(true);
                    h.setRequestProperty("Content-Type", typ);
                    h.setFixedLengthStreamingMode(b.length);
                    try (OutputStream o = h.getOutputStream()) { o.write(b); }
                }
                int code = h.getResponseCode();
                if (code >= 300 && code < 400 && h.getHeaderField("Location") != null) { url = ganz(url, h.getHeaderField("Location")); continue; }
                if (code == 401) throw new SecurityException();
                if (code < 200 || code >= 300) throw new Fehler(code);
                if (tiefe != null && code != 207) throw new Fehler(code);
                ByteArrayOutputStream aus = new ByteArrayOutputStream();
                try (InputStream in = h.getInputStream()) {
                    byte[] p = new byte[16384];
                    for (int n; (n = in.read(p)) > 0; ) aus.write(p, 0, n);
                }
                return aus.toByteArray();
            } finally { h.disconnect(); }
        }
        throw new Exception("zu viele Weiterleitungen");
    }

    /** HttpURLConnection kennt PROPFIND und REPORT nicht; Methode direkt setzen (wie im Kalender). */
    private static void art(HttpURLConnection h, String m) throws Exception {
        try { h.setRequestMethod(m); }
        catch (java.net.ProtocolException e) {
            Field f = HttpURLConnection.class.getDeclaredField("method");
            f.setAccessible(true);
            f.set(h, m);
            try { // eingebettete Verbindung (HTTPS) ebenfalls
                Field d = h.getClass().getDeclaredField("delegate");
                d.setAccessible(true);
                Object i = d.get(h);
                if (i instanceof HttpURLConnection) f.set(i, m);
            } catch (NoSuchFieldException ignored) { }
        }
    }

    // ---------- XML ----------

    private static List<Element> antworten(Element x) {
        List<Element> l = new ArrayList<>();
        NodeList n = x.getElementsByTagNameNS(D, "response");
        for (int i = 0; i < n.getLength(); i++) l.add((Element) n.item(i));
        return l;
    }

    private static String text(Element x, String raum, String name) {
        NodeList n = x.getElementsByTagNameNS(raum, name);
        if (n.getLength() == 0) return null;
        String t = n.item(0).getTextContent();
        return name.equals("address-data") ? t : t.trim();
    }

    /** Erstes href innerhalb des genannten Elements. */
    private static String innen(Element x, String raum, String name) {
        Node n = x.getElementsByTagNameNS(raum, name).item(0);
        return n == null ? null : text((Element) n, D, "href");
    }
}
