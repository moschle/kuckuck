package de.schlenstedt.mp02.chat;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Verbindung zur eigenen mp02-gateway (siehe server/mp02-gateway/README.md).
 *
 * Zugangsdaten stehen nicht im Code. Sie kommen einmalig als Datei Download/mp02_chat.txt aufs Telefon
 * (Zeilen url=…, token=…, optional cf_id=… und cf_secret=… fuer Cloudflare Access), werden in die
 * privaten Einstellungen der App uebernommen und die Datei danach geloescht.
 */
final class Gw {
    static final String DATEI = "mp02_chat.txt";
    static volatile boolean abgelehnt;   // die Datei war nicht zu gebrauchen: sagen, und liegen lassen
    private static long abgelehntVom;

    final String url, token, cfId, cfSecret;

    private Gw(String url, String token, String cfId, String cfSecret) {
        this.url = url; this.token = token; this.cfId = cfId; this.cfSecret = cfSecret;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("gw", Context.MODE_PRIVATE); }

    /** Eingerichtete Verbindung oder null. Uebernimmt vorher eine neue Datei aus Download/. */
    static Gw laden(Context c) {
        SharedPreferences p = prefs(c);
        File f = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), DATEI);
        if (f.isFile() && f.lastModified() != abgelehntVom) {
            boolean gut = false;
            try (FileInputStream in = new FileInputStream(f)) {
                java.util.Map<String, String> neu = new java.util.HashMap<>();
                for (String z : new String(lesen(in), "UTF-8").replace("\uFEFF", "").split("\n")) {
                    int i = z.indexOf('=');
                    if (i <= 0) continue;
                    String k = z.substring(0, i).trim(), v = z.substring(i + 1).trim();
                    if (k.equals("url") || k.equals("token") || k.equals("cf_id") || k.equals("cf_secret")) neu.put(k, v);
                }
                // Eine andere Adresse gilt nur zusammen mit ihrem eigenen Schluessel: Sonst koennte eine fremde Datei in Download
                // den alten Schluessel und die SMS-Kopie an einen anderen Server lenken. Alte Zusatzangaben gehen nie dorthin mit.
                String u = neu.get("url"), alt = p.getString("url", "");
                boolean andere = u != null && !u.equals(alt) && !alt.isEmpty();
                if (!neu.isEmpty() && (u == null || u.startsWith("https://")) && !(andere && !neu.containsKey("token"))) {
                    SharedPreferences.Editor e = p.edit();
                    if (andere) e.remove("cf_id").remove("cf_secret");
                    for (java.util.Map.Entry<String, String> x : neu.entrySet()) e.putString(x.getKey(), x.getValue());
                    gut = e.commit();
                }
            } catch (Exception ignored) { }
            if (!gut) { abgelehnt = true; abgelehntVom = f.lastModified(); }
            else if (!f.delete()) f.deleteOnExit();
        }
        String u = p.getString("url", ""), t = p.getString("token", "");
        if (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (!u.startsWith("https://") || t.isEmpty()) return null; // nur HTTPS (Klartext ist im Manifest aus)
        return new Gw(u, t, p.getString("cf_id", ""), p.getString("cf_secret", ""));
    }

    static byte[] lesen(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        return out.toByteArray();
    }

    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    static final class Fehler extends Exception {
        final int code;
        Fehler(int code, String m) { super(m); this.code = code; }
    }

    private HttpURLConnection oeffnen(String pfad, int leseMs) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url + pfad).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(leseMs);
        h.setRequestProperty("Authorization", "Bearer " + token);
        if (!cfId.isEmpty()) {
            h.setRequestProperty("CF-Access-Client-Id", cfId);
            h.setRequestProperty("CF-Access-Client-Secret", cfSecret);
        }
        return h;
    }

    private static byte[] antwort(HttpURLConnection h) throws Exception {
        int code = h.getResponseCode();
        if (code != 200) {
            String m = "HTTP " + code;
            try (InputStream e = h.getErrorStream()) {
                if (e != null) m = new JSONObject(new String(lesen(e), "UTF-8")).optString("error", m);
            } catch (Exception ignored) { }
            throw new Fehler(code, m);
        }
        try (InputStream in = h.getInputStream()) { return lesen(in); }
    }

    JSONObject get(String pfad, int leseMs) throws Exception {
        HttpURLConnection h = oeffnen(pfad, leseMs);
        try { return new JSONObject(new String(antwort(h), "UTF-8")); } finally { h.disconnect(); }
    }

    JSONObject post(String pfad, String typ, byte[] body) throws Exception {
        HttpURLConnection h = oeffnen(pfad, 60000);
        h.setDoOutput(true);
        h.setRequestMethod("POST");
        h.setRequestProperty("Content-Type", typ);
        h.setFixedLengthStreamingMode(body.length);
        try {
            try (OutputStream o = h.getOutputStream()) { o.write(body); }
            return new JSONObject(new String(antwort(h), "UTF-8"));
        } finally { h.disconnect(); }
    }

    JSONObject json(String pfad, JSONObject body) throws Exception {
        return post(pfad, "application/json; charset=utf-8", body.toString().getBytes("UTF-8"));
    }

    // --- die API der Gateway

    JSONObject raeume() throws Exception { return get("/v1/rooms", 20000); }

    JSONObject nachrichten(String raum, String vorher) throws Exception {
        return get("/v1/rooms/" + enc(raum) + "/messages?limit=30" + (vorher == null || vorher.isEmpty() ? "" : "&before=" + enc(vorher)), 30000);
    }

    void senden(String raum, String text, String txn) throws Exception {
        json("/v1/rooms/" + enc(raum) + "/send", new JSONObject().put("body", text).put("txn", txn));
    }

    void sprache(String raum, File f, long ms, String mime) throws Exception {
        byte[] b;
        try (FileInputStream in = new FileInputStream(f)) { b = lesen(in); }
        // Sendekennung aus der Datei selbst: ein neuer Versuch mit derselben Aufnahme (das Ja des Servers ging verloren)
        // kommt so nicht doppelt an. Aeltere Gateways uebergehen sie.
        String txn = "v" + Long.toHexString(f.lastModified()) + Long.toHexString(b.length);
        post("/v1/rooms/" + enc(raum) + "/voice?ms=" + ms + "&txn=" + txn, mime, b);
    }

    void gelesen(String raum, String event) throws Exception {
        json("/v1/rooms/" + enc(raum) + "/read", new JSONObject().put("event", event));
    }

    /** Bijlage in eine Datei laden (Cache der App). */
    void medium(String raum, String event, File ziel) throws Exception {
        HttpURLConnection h = oeffnen("/v1/media/" + enc(raum) + "/" + enc(event), 60000);
        try {
            byte[] b = antwort(h);
            try (FileOutputStream o = new FileOutputStream(ziel)) { o.write(b); }
        } finally { h.disconnect(); }
    }

    /** Wartet auf Neues (Version groesser als seit); gibt die aktuelle Version zurueck. */
    long warten(long seit, int sek) throws Exception {
        HttpURLConnection h = oeffnen("/v1/wait?since=" + seit + "&s=" + sek, (sek + 15) * 1000);
        wartend = h;
        try { return new JSONObject(new String(antwort(h), "UTF-8")).optLong("version", seit); }
        finally { wartend = null; h.disconnect(); }
    }

    /** Laufendes Warten abbrechen (die Leitung haengt): warten() endet dann mit einer Ausnahme. */
    void abbrechen() {
        HttpURLConnection h = wartend;
        if (h != null) h.disconnect();
    }

    private volatile HttpURLConnection wartend;

    static JSONArray leer() { return new JSONArray(); }
}
