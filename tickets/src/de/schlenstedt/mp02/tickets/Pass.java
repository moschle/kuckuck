package de.schlenstedt.mp02.tickets;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/** Ein Wallet-Ticket (.pkpass): liest pass.json und nimmt Strichcode, Titel und Gueltigkeit heraus. */
final class Pass {
    File file;
    String title = "", sub = "", message = "", format = "", encoding = "iso-8859-1";
    long expires;
    // Nur bei Tickets aus einem PDF (eigenes Feld „kuckuck“ in pass.json): Strecke, Reisetag und letzter Tag (yyyy-MM-dd), Abfahrt
    boolean ausPdf;
    String von = "", nach = "", tag = "", bis = "", zeit = "";
    /** Zuege der Reise: zug, von, ab, gleisAb, nach, an, gleisAn, wagen, platz, tag (siehe Reise.Zug). */
    JSONArray zuege = new JSONArray();
    // Abgleich beim Anbieter (Wallet-Webdienst), falls das Ticket ihn nennt
    String web = "", token = "", typ = "", serie = "";

    static Pass read(File f) {
        try (ZipInputStream z = new ZipInputStream(new FileInputStream(f))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (!"pass.json".equals(e.getName())) continue;
                Pass p = new Pass();
                p.file = f;
                p.parse(new JSONObject(new String(readAll(z), "UTF-8")));
                return p;
            }
        } catch (Exception ignored) { }
        return null;
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        return out.toByteArray();
    }

    void parse(JSONObject o) throws Exception {
        JSONObject bc = null;
        JSONArray bcs = o.optJSONArray("barcodes");
        if (bcs != null && bcs.length() > 0) bc = bcs.getJSONObject(0);
        if (bc == null) bc = o.optJSONObject("barcode");
        if (bc != null) {
            message = bc.optString("message");
            format = bc.optString("format");
            encoding = bc.optString("messageEncoding", "iso-8859-1");
        }
        JSONObject k = o.optJSONObject("kuckuck");
        if (k != null) { ausPdf = true; von = k.optString("von"); nach = k.optString("nach"); tag = k.optString("tag"); bis = k.optString("bis", tag); zeit = k.optString("zeit"); if (k.optJSONArray("zuege") != null) zuege = k.optJSONArray("zuege"); }
        web = o.optString("webServiceURL", ""); token = o.optString("authenticationToken", "");
        typ = o.optString("passTypeIdentifier", ""); serie = o.optString("serialNumber", "");
        title = o.optString("description", o.optString("organizationName", "Ticket"));
        // Kurzinfo aus den Feldern: zuerst Hauptfelder, dann Nebenfelder
        StringBuilder sb = new StringBuilder();
        for (String group : new String[]{"boardingPass", "eventTicket", "generic", "storeCard", "coupon"}) {
            JSONObject g = o.optJSONObject(group);
            if (g == null) continue;
            for (String part : new String[]{"primaryFields", "secondaryFields"}) {
                JSONArray fs = g.optJSONArray(part);
                if (fs == null) continue;
                for (int i = 0; i < fs.length() && sb.length() < 60; i++) {
                    String v = fs.getJSONObject(i).optString("value");
                    if (v.isEmpty()) continue;
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(v);
                }
            }
        }
        String exp = o.optString("expirationDate", o.optString("relevantDate", ""));
        if (exp.length() >= 19) {
            try { expires = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).parse(exp.substring(0, 19)).getTime(); } catch (Exception ignored) { }
        }
        sub = sb.toString();
    }

    /** Zweite Zeile: Felder des Tickets, dazu „bis 1.2.2027“ (Text und Datumsform aus den Ressourcen). */
    String sub(android.content.Context c) {
        if (expires <= 0) return sub;
        String bis = c.getString(R.string.valid_until, new SimpleDateFormat(c.getString(R.string.date_pattern), Locale.getDefault()).format(new Date(expires)));
        return sub.isEmpty() ? bis : sub + " · " + bis;
    }

    boolean bahnCard() { return title.toLowerCase(Locale.ROOT).contains("bahncard"); }
    /** Karte, an deren Ablauf erinnert wird: BahnCard oder Deutschlandticket. */
    boolean karte() { return tag.isEmpty() && expires > 0 && (bahnCard() || deutschlandticket()); }
    boolean deutschlandticket() { return title.matches("(?i).*deutschland-?\\s?ticket.*"); }

    boolean expired() { return expires > 0 && expires < System.currentTimeMillis(); }

    /** Reise (samt Rueckfahrt) laenger als 14 Tage her: steht unter „Ältere Tickets“. Geloescht wird nichts; eine BahnCard hat keinen Reisetag. */
    boolean alt() {
        try { return !tag.isEmpty() && java.time.LocalDate.parse(bis).plusDays(14).isBefore(java.time.LocalDate.now()); } catch (java.time.DateTimeException e) { return false; }
    }

    /** Code aus einem PDF ablegen: als BahnCard, als Reise oder, wenn nichts erkannt wurde, unter dem Dateinamen. */
    static boolean ausPdf(File ziel, String datei, String format, String message, Reise r) {
        try {
            JSONObject k = new JSONObject(), o = new JSONObject().put("kuckuck", k);
            String[] bc = Uic.karte(message);
            String titel = datei;
            if (bc != null) {
                titel = bc[0];
                if (!bc[1].isEmpty()) o.put("expirationDate", bc[1]);
            } else {
                if (!r.von.isEmpty()) { titel = r.von + " – " + r.nach; k.put("von", r.von).put("nach", r.nach); }
                JSONArray zs = new JSONArray();
                for (Reise.Zug z : r.zuege) zs.put(new JSONObject().put("zug", z.zug).put("von", z.von).put("ab", z.ab).put("gleisAb", z.gleisAb)
                    .put("nach", z.nach).put("an", z.an).put("gleisAn", z.gleisAn).put("wagen", z.wagen).put("platz", z.platz).put("tag", z.tag));
                k.put("zuege", zs);
                if (r.tag != null) k.put("tag", r.tag.toString()).put("bis", r.bis.toString()).put("zeit", r.zeit);
            }
            return schreiben(ziel, titel, format, message, o);
        } catch (org.json.JSONException e) { return false; }
    }

    /** Aus einem Bild (Bildschirmfoto des Tickets) gelesener Code als einfaches Ticket ablegen. */
    static boolean schreiben(File ziel, String titel, String format, String message) {
        try {
            JSONObject o = new JSONObject();
            String[] k = Uic.karte(message);
            if (k != null && !k[1].isEmpty()) o.put("expirationDate", k[1]);
            return schreiben(ziel, k != null ? k[0] : titel, format, message, o);
        } catch (org.json.JSONException e) { return false; }
    }

    /** Strichcode-Arten: die vier von Apple Wallet, dazu die ueblichen auf Kundenkarten (eigene Namen nach demselben Muster). */
    static com.google.zxing.BarcodeFormat art(String format) {
        switch (format) {
            case "PKBarcodeFormatAztec": return com.google.zxing.BarcodeFormat.AZTEC;
            case "PKBarcodeFormatPDF417": return com.google.zxing.BarcodeFormat.PDF_417;
            case "PKBarcodeFormatCode128": return com.google.zxing.BarcodeFormat.CODE_128;
            case "PKBarcodeFormatEAN13": return com.google.zxing.BarcodeFormat.EAN_13;
            case "PKBarcodeFormatEAN8": return com.google.zxing.BarcodeFormat.EAN_8;
            case "PKBarcodeFormatCode39": return com.google.zxing.BarcodeFormat.CODE_39;
            case "PKBarcodeFormatITF": return com.google.zxing.BarcodeFormat.ITF;
            default: return com.google.zxing.BarcodeFormat.QR_CODE;
        }
    }

    private static boolean schreiben(File ziel, String titel, String format, String message, JSONObject o) {
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(ziel))) {
            o.put("formatVersion", 1).put("description", titel).put("organizationName", titel)
                .put("barcodes", new JSONArray().put(new JSONObject().put("format", format).put("message", message).put("messageEncoding", "iso-8859-1")));
            z.putNextEntry(new ZipEntry("pass.json"));
            z.write(o.toString().getBytes("UTF-8"));
            z.closeEntry();
            return true;
        } catch (Exception e) { return false; }
    }

    /** Neuere Fassung vom Anbieter holen (Wallet-Webdienst). true, wenn die Datei ersetzt wurde. */
    boolean abgleichen() {
        if (web.isEmpty() || token.isEmpty() || typ.isEmpty() || serie.isEmpty() || !web.startsWith("https://")) return false;
        java.net.HttpURLConnection h = null;
        try {
            String u = web + (web.endsWith("/") ? "" : "/") + "v1/passes/" + java.net.URLEncoder.encode(typ, "UTF-8") + "/" + java.net.URLEncoder.encode(serie, "UTF-8");
            h = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
            h.setConnectTimeout(8000); h.setReadTimeout(15000);
            h.setRequestProperty("Authorization", "ApplePass " + token);
            h.setIfModifiedSince(file.lastModified());
            if (h.getResponseCode() != 200) return false;
            byte[] b;
            try (InputStream in = h.getInputStream()) { b = readAll(in); }
            if (b.length < 100 || b.length > 4_000_000) return false;
            File tmp = new File(file.getParentFile(), file.getName() + ".neu");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) { out.write(b); }
            Pass neu = read(tmp);
            if (neu == null || neu.message.isEmpty()) { tmp.delete(); return false; }
            return tmp.renameTo(file);
        } catch (Exception e) { return false; }
        finally { if (h != null) h.disconnect(); }
    }
}
