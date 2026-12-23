package ch.punkt.mp02.calendar;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Xml;

import org.json.JSONArray;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Holt Termine per CalDAV direkt von iCloud und haelt einen Offline-Zwischenspeicher. */
final class Sync {
    static final String PREFS = "kalender";
    private static final long PAST = 62L * 86400000L, FUTURE = 400L * 86400000L;

    private Sync() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static boolean hasLogin(Context c) { return !prefs(c).getString("user", "").isEmpty(); }

    /** Termine vorhanden: aus Androids Kalenderspeicher (Agenda) oder ueber die eigene iCloud-Anmeldung. */
    static boolean bereit(Context c) { return Agenda.aktiv(c) || hasLogin(c); }

    // ---------- Zwischenspeicher ----------
    static List<Ev> load(Context c) {
        if (Agenda.aktiv(c)) {
            List<Ev> evs = Agenda.load(c);
            geburtstage(c, evs);
            teilen(evs);
            return evs;
        }
        List<Ev> out = roh(c);
        geburtstage(c, out);
        Collections.sort(out);
        return out;
    }

    /** Der Zwischenspeicher, wie er in der Datei steht (ohne Geburtstage). */
    private static List<Ev> roh(Context c) {
        List<Ev> out = new ArrayList<>();
        java.util.Set<String> frei = new java.util.HashSet<>();
        for (Agenda.Kal k : beschreibbar(c)) frei.add(k.url);
        try {
            File f = new File(c.getFilesDir(), "termine.json");
            if (f.exists()) {
                JSONArray a = new JSONArray(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
                for (int i = 0; i < a.length(); i++) out.add(Ev.fromJson(a.getJSONObject(i)));
            }
        } catch (Exception ignored) { }
        for (Ev e : out) e.schreibbar = !e.href.isEmpty() && frei.contains(e.kal);
        return out;
    }

    // ---------- Kalender und einzelne Termine (Schreiben) ----------
    private static final Object SPERRE = new Object();
    private static int stand;   // zaehlt eigene Aenderungen: ein Abgleich, der davor begann, darf sie nicht ueberschreiben

    /** Kalenderliste vom letzten Abgleich vorhanden? Ohne sie weiss die App nicht, wohin sie schreiben darf. */
    static boolean kenntKalender(Context c) { return prefs(c).contains("liste"); }

    /** Kalender, in die man eintragen darf; der zuletzt benutzte zuerst. */
    static List<Agenda.Kal> beschreibbar(Context c) {
        List<Agenda.Kal> out = new ArrayList<>();
        String zuletzt = prefs(c).getString("zuletzt", "");
        try {
            JSONArray a = new JSONArray(prefs(c).getString("liste", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONArray k = a.getJSONArray(i);
                if (k.getBoolean(2)) out.add(k.getString(0).equals(zuletzt) ? 0 : out.size(), new Agenda.Kal(k.getString(0), k.getString(1)));
            }
        } catch (Exception ignored) { }
        return out;
    }

    static Agenda.Kal kalender(Context c, Ev e) { return new Agenda.Kal(e.kal, e.cal); }

    /** Alle Vorkommnisse aus einer Datei des Servers, mit Adresse und Kalender. */
    static List<Ev> lesen(String ics, String url, Agenda.Kal kal, long von, long bis) {
        List<Ev> l = new ArrayList<>();
        Ics.parse(ics, kal.name, von, bis, l);
        int art = IcsText.art(ics);
        for (Ev e : l) { e.href = url; e.kal = kal.url; e.serie = art == IcsText.SERIE; e.gaeste = art == IcsText.GAESTE; }
        return l;
    }

    /** Einen Termin im Zwischenspeicher austauschen (leere Liste = entfernen), samt Erinnerungen. */
    static void ersetzen(Context c, String url, List<Ev> neu) throws Exception {
        synchronized (SPERRE) {
            stand++;
            List<Ev> alle = roh(c);
            for (java.util.Iterator<Ev> i = alle.iterator(); i.hasNext(); ) if (i.next().href.equals(url)) i.remove();
            alle.addAll(neu);
            Collections.sort(alle);
            save(c, alle);
        }
    }

    /** Beim naechsten Oeffnen auf jeden Fall abgleichen. */
    static void veraltet(Context c) { synchronized (SPERRE) { stand++; } prefs(c).edit().putLong("last", 0).apply(); }

    /** Geburtstage aus den Kontakten als ganztaegige Eintraege (Vorjahr bis naechstes Jahr), nur zum Anzeigen. */
    static void geburtstage(Context c, List<Ev> evs) {
        java.util.Calendar heute = java.util.Calendar.getInstance();
        boolean deu = "de".equals(java.util.Locale.getDefault().getLanguage());
        for (de.schlenstedt.mp02.ui.Kontakte.Geburtstag g : de.schlenstedt.mp02.ui.Kontakte.geburtstage(c)) {
            for (int j = heute.get(java.util.Calendar.YEAR) - 1; j <= heute.get(java.util.Calendar.YEAR) + 1; j++) {
                java.util.Calendar t = java.util.Calendar.getInstance();
                t.clear(); t.set(j, g.monat, g.tag);
                if (t.get(java.util.Calendar.MONTH) != g.monat) continue; // 29.2. in Nicht-Schaltjahren
                Ev e = new Ev();
                e.allDay = true; e.start = t.getTimeInMillis(); t.add(java.util.Calendar.DAY_OF_MONTH, 1); e.end = t.getTimeInMillis();
                int alter = g.jahr > 0 ? j - g.jahr : -1;
                e.title = (deu ? "Geburtstag " : "Birthday ") + g.name + (alter > 0 ? " (" + alter + ")" : "");
                e.uid = "geburtstag:" + g.name + ":" + j;
                evs.add(e);
            }
        }
        Collections.sort(evs);
    }

    private static void save(Context c, List<Ev> evs) throws Exception {
        JSONArray a = new JSONArray();
        for (Ev e : evs) a.put(e.toJson());
        File tmp = new File(c.getFilesDir(), "termine.tmp");
        try (OutputStream o = new FileOutputStream(tmp)) { o.write(a.toString().getBytes(StandardCharsets.UTF_8)); }
        if (!tmp.renameTo(new File(c.getFilesDir(), "termine.json"))) throw new Exception("Speichern fehlgeschlagen");
        Erinnerung.plan(c, evs);
        teilen(evs);
    }

    /**
     * Kurzfassung fuer andere Apps (z. B. „Guten Morgen“ im Wecker): /sdcard/MP02/heute.txt mit den Terminen
     * von heute bis uebermorgen, je Zeile „Beginn(ms) TAB Ende(ms) TAB ganztags(0/1) TAB Titel TAB Ort“.
     * Drei Tage, damit die Datei auch am naechsten Morgen ohne neuen Abgleich stimmt; der Leser waehlt den Tag selbst.
     */
    static void teilen(List<Ev> evs) {
        try {
            java.util.Calendar k = java.util.Calendar.getInstance();
            k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
            long von = k.getTimeInMillis(), bis = von + 3 * 86400000L;
            StringBuilder b = new StringBuilder("# stand=" + System.currentTimeMillis() + "\n");
            for (Ev e : evs) {
                if (e.start >= bis || e.end <= von) continue;
                b.append(e.start).append('\t').append(e.end).append('\t').append(e.allDay ? 1 : 0).append('\t')
                    .append(rein(e.title)).append('\t').append(rein(e.location)).append('\n');
            }
            File dir = new File(android.os.Environment.getExternalStorageDirectory(), "MP02");
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            File tmp = new File(dir, "heute.tmp");
            try (OutputStream o = new FileOutputStream(tmp)) { o.write(b.toString().getBytes(StandardCharsets.UTF_8)); }
            if (!tmp.renameTo(new File(dir, "heute.txt"))) tmp.delete();
        } catch (Exception ignored) { } // ohne Speicher-Berechtigung: einfach nicht teilen
    }

    private static String rein(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' '); }

    // ---------- Abgleich ----------
    /** Laedt alle Kalender neu. Gibt eine Fehlermeldung oder null zurueck. */
    static String run(Context c) {
        if (Agenda.aktiv(c)) { Agenda.abgleichen(c); return null; } // der Sync-Adapter gleicht ab, die App liest danach neu
        if (!Erinnerung.uhrOk()) return c.getString(R.string.clock_not_set);
        SharedPreferences p = prefs(c);
        String auth = auth(c);
        try {
            // ab Werk iCloud; eine eigene CalDAV-Adresse kommt nur vom Rechner (Zugang, nur https)
            String base = p.getString("url", "https://caldav.icloud.com").replaceAll("/+$", "");
            String principal = href(dav("PROPFIND", base + "/", "0", auth,
                    "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:current-user-principal/></d:prop></d:propfind>"), "current-user-principal");
            if (principal == null) return c.getString(R.string.login_failed);
            String home = href(dav("PROPFIND", abs(base, principal), "0", auth,
                    "<d:propfind xmlns:d=\"DAV:\" xmlns:c=\"urn:ietf:params:xml:ns:caldav\"><d:prop><c:calendar-home-set/></d:prop></d:propfind>"), "calendar-home-set");
            if (home == null) return c.getString(R.string.calendar_not_found);
            home = abs(base, home);
            List<String[]> cals = calendars(dav("PROPFIND", home, "1", auth,
                    "<d:propfind xmlns:d=\"DAV:\" xmlns:c=\"urn:ietf:params:xml:ns:caldav\"><d:prop><d:displayname/><d:resourcetype/><c:supported-calendar-component-set/><d:current-user-privilege-set/></d:prop></d:propfind>"));
            long now = System.currentTimeMillis(), from = now - PAST, to = now + FUTURE;
            SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            String range = "start=\"" + f.format(from) + "\" end=\"" + f.format(to) + "\"";
            JSONArray liste = new JSONArray();
            for (String[] cal : cals) liste.put(new JSONArray().put(abs(home, cal[0])).put(cal[1]).put(!cal[2].isEmpty()));
            p.edit().putString("liste", liste.toString()).apply();
            for (int versuch = 0; ; versuch++) {
                int vorher;
                synchronized (SPERRE) { vorher = stand; }
                List<Ev> all = new ArrayList<>();
                for (String[] cal : cals) {
                    String xml = dav("REPORT", abs(home, cal[0]), "1", auth,
                            "<c:calendar-query xmlns:d=\"DAV:\" xmlns:c=\"urn:ietf:params:xml:ns:caldav\"><d:prop><c:calendar-data><c:expand " + range + "/></c:calendar-data></d:prop>"
                                    + "<c:filter><c:comp-filter name=\"VCALENDAR\"><c:comp-filter name=\"VEVENT\"><c:time-range " + range + "/></c:comp-filter></c:comp-filter></c:filter></c:calendar-query>");
                    Agenda.Kal kal = new Agenda.Kal(abs(home, cal[0]), cal[1]);
                    for (String[] t : termine(xml)) all.addAll(lesen(t[1], abs(home, t[0]), kal, from, to));
                }
                Collections.sort(all);
                synchronized (SPERRE) {
                    if (vorher == stand) { save(c, all); break; }
                }
                if (versuch == 2) return null;   // es wird gerade viel geaendert: der naechste Abgleich holt den Rest
            }
            p.edit().putLong("last", now).apply();
            de.schlenstedt.mp02.ui.Stoerung.weg(c);
            return null;
        } catch (SecurityException e) {
            // heilt nicht von selbst (Apple widerruft App-Passwoerter bei jeder Passwortaenderung): am Startbildschirm melden
            de.schlenstedt.mp02.ui.Stoerung.melden(c, "iCloud: " + c.getString(R.string.wrong_password), MainActivity.class);
            return c.getString(R.string.wrong_password);
        } catch (java.net.UnknownHostException | java.net.ConnectException | java.net.SocketTimeoutException e) {
            return c.getString(R.string.common_no_connection);
        } catch (Exception e) {
            return c.getString(R.string.no_sync, e.getMessage());
        }
    }

    private static String abs(String base, String href) {
        if (href.startsWith("http")) return href;
        try { return new URL(new URL(base), href).toString(); } catch (Exception e) { return base + href; }
    }

    private static String auth(Context c) {
        SharedPreferences p = prefs(c);
        return "Basic " + Base64.encodeToString((p.getString("user", "") + ":" + p.getString("pass", "")).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    static final class Antwort { int code; String etag, text = ""; }

    /** GET, PUT oder DELETE eines Termins; bedingung z. B. „If-Match“. Fehlercodes wertet der Aufrufer aus. */
    static Antwort http(Context c, String method, String url, String ics, String bedingung, String wert) throws Exception {
        for (int hop = 0; hop < 4; hop++) {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setRequestMethod(method);
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(10000);
            h.setReadTimeout(20000);
            h.setUseCaches(false);
            h.setRequestProperty("Authorization", auth(c));
            h.setRequestProperty("User-Agent", "MP02-Kalender/1.0");
            h.setRequestProperty("Accept-Encoding", "identity");   // gepackt haengen manche Server etwas an den ETag
            if (bedingung != null) h.setRequestProperty(bedingung, wert);
            try {
                if (ics != null) {
                    byte[] b = ics.getBytes(StandardCharsets.UTF_8);
                    h.setDoOutput(true);
                    h.setRequestProperty("Content-Type", "text/calendar; charset=utf-8");
                    h.setFixedLengthStreamingMode(b.length);
                    try (OutputStream o = h.getOutputStream()) { o.write(b); }
                }
                Antwort a = new Antwort();
                a.code = h.getResponseCode();
                if (a.code >= 300 && a.code < 400 && a.code != 304) { url = weiter(url, h.getHeaderField("Location")); continue; }
                a.etag = h.getHeaderField("ETag");
                if (a.code == 200 && "GET".equals(method)) try (InputStream in = h.getInputStream()) { a.text = lies(in); }
                return a;
            } finally {
                h.disconnect();
            }
        }
        throw new Exception("zu viele Weiterleitungen");
    }

    /** ETag eines Termins per PROPFIND, [0] = null, wenn der Server keinen nennt. */
    static String[] etag(Context c, String url) throws Exception {
        List<String> l = texts(dav("PROPFIND", url, "0", auth(c), "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:getetag/></d:prop></d:propfind>"), "getetag");
        return new String[]{l.isEmpty() || l.get(0).trim().isEmpty() ? null : l.get(0).trim()};
    }

    /** Ziel einer Weiterleitung. Zugangsdaten nur an iCloud ueber https weitergeben, nie an fremde oder unverschluesselte Ziele. */
    private static String weiter(String url, String location) throws Exception {
        String ziel = abs(url, location == null ? "" : location);
        URL z = new URL(ziel);
        String host = z.getHost() == null ? "" : z.getHost().toLowerCase(java.util.Locale.ROOT);
        if (!"https".equals(z.getProtocol()) || !(host.equals("icloud.com") || host.endsWith(".icloud.com")))
            throw new Exception("Weiterleitung abgelehnt");
        return ziel;
    }

    private static String lies(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toString("UTF-8");
    }

    /** HTTP-Anfrage mit WebDAV-Methode (PROPFIND/REPORT). */
    private static String dav(String method, String url, String depth, String auth, String body) throws Exception {
        for (int hop = 0; hop < 4; hop++) {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            setMethod(h, method);
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            h.setDoOutput(true);
            h.setRequestProperty("Authorization", auth);
            h.setRequestProperty("Depth", depth);
            h.setRequestProperty("Content-Type", "application/xml; charset=utf-8");
            h.setRequestProperty("User-Agent", "MP02-Kalender/1.0");
            byte[] b = ("<?xml version=\"1.0\" encoding=\"utf-8\"?>" + body).getBytes(StandardCharsets.UTF_8);
            h.setFixedLengthStreamingMode(b.length);
            try (OutputStream o = h.getOutputStream()) { o.write(b); }
            int code = h.getResponseCode();
            if (code == 401 || code == 403) throw new SecurityException();
            if (code >= 300 && code < 400) {
                url = weiter(url, h.getHeaderField("Location"));
                h.disconnect();
                continue;
            }
            if (code >= 400) throw new Exception("HTTP " + code);
            try (InputStream in = h.getInputStream()) {
                return lies(in);
            } finally {
                h.disconnect();
            }
        }
        throw new Exception("zu viele Weiterleitungen");
    }

    /** HttpURLConnection kennt kein PROPFIND/REPORT; Methode direkt setzen (Android 8). */
    private static void setMethod(HttpURLConnection h, String m) throws Exception {
        try {
            h.setRequestMethod(m);
        } catch (Exception e) {
            Field f = HttpURLConnection.class.getDeclaredField("method");
            f.setAccessible(true);
            f.set(h, m);
            try { // eingebettete Verbindung (HTTPS-Delegate) ebenfalls setzen
                Field d = h.getClass().getDeclaredField("delegate");
                d.setAccessible(true);
                Object inner = d.get(h);
                if (inner instanceof HttpURLConnection) f.set(inner, m);
            } catch (NoSuchFieldException ignored) { }
        }
    }

    /** Erstes href innerhalb des genannten Elements. */
    private static String href(String xml, String inside) throws Exception {
        XmlPullParser x = Xml.newPullParser();
        x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        x.setInput(new StringReader(xml));
        boolean in = false;
        for (int t = x.getEventType(); t != XmlPullParser.END_DOCUMENT; t = x.next()) {
            if (t == XmlPullParser.START_TAG) {
                if (x.getName().equals(inside)) in = true;
                else if (in && x.getName().equals("href")) return x.nextText().trim();
            } else if (t == XmlPullParser.END_TAG && x.getName().equals(inside)) in = false;
        }
        return null;
    }

    /** Liste [href, Anzeigename, „w“ = eintragen erlaubt] aller Kalender mit Terminen (VEVENT). */
    private static List<String[]> calendars(String xml) throws Exception {
        List<String[]> out = new ArrayList<>();
        XmlPullParser x = Xml.newPullParser();
        x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        x.setInput(new StringReader(xml));
        String href = null, name = "";
        boolean isCal = false, hasComp = false, vevent = false, inRecht = false, rechte = false, w = false;
        for (int t = x.getEventType(); t != XmlPullParser.END_DOCUMENT; t = x.next()) {
            if (t == XmlPullParser.START_TAG) {
                switch (x.getName()) {
                    case "response": href = null; name = ""; isCal = false; hasComp = false; vevent = false; rechte = false; w = false; break;
                    case "href": if (href == null) href = x.nextText().trim(); break;
                    case "displayname": name = x.nextText().trim(); break;
                    case "calendar": if ("urn:ietf:params:xml:ns:caldav".equals(x.getNamespace())) isCal = true; break;
                    case "comp": hasComp = true; if ("VEVENT".equals(x.getAttributeValue(null, "name"))) vevent = true; break;
                    case "current-user-privilege-set": inRecht = true; break;
                    case "privilege": if (inRecht) rechte = true; break;
                    case "all": case "write": case "write-content": case "bind": if (inRecht) w = true; break;
                    default: break;
                }
            } else if (t == XmlPullParser.END_TAG && x.getName().equals("current-user-privilege-set")) inRecht = false;
            else if (t == XmlPullParser.END_TAG && x.getName().equals("response")) {
                // Nennt der Server keine Rechte, gilt der Kalender als beschreibbar; ein Nein kommt dann beim Speichern
                if (isCal && href != null && (vevent || !hasComp)) out.add(new String[]{href, name, w || !rechte ? "w" : ""});
            }
        }
        return out;
    }

    /** Liste [href, calendar-data] aus einem REPORT. */
    private static List<String[]> termine(String xml) throws Exception {
        List<String[]> out = new ArrayList<>();
        XmlPullParser x = Xml.newPullParser();
        x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        x.setInput(new StringReader(xml));
        String href = "";
        for (int t = x.getEventType(); t != XmlPullParser.END_DOCUMENT; t = x.next()) {
            if (t != XmlPullParser.START_TAG) continue;
            if (x.getName().equals("response")) href = "";
            else if (x.getName().equals("href") && href.isEmpty()) href = x.nextText().trim();
            else if (x.getName().equals("calendar-data")) out.add(new String[]{href, x.nextText()});
        }
        return out;
    }

    private static List<String> texts(String xml, String tag) throws Exception {
        List<String> out = new ArrayList<>();
        XmlPullParser x = Xml.newPullParser();
        x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        x.setInput(new StringReader(xml));
        for (int t = x.getEventType(); t != XmlPullParser.END_DOCUMENT; t = x.next()) {
            if (t == XmlPullParser.START_TAG && x.getName().equals(tag)) out.add(x.nextText());
        }
        return out;
    }
}
