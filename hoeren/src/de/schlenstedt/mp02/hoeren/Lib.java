package de.schlenstedt.mp02.hoeren;

import android.content.Context;
import android.os.Environment;
import android.util.Xml;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.*;

/** Bibliothek: Hoerbuecher aus /sdcard/Hörbücher, Podcasts aus /sdcard/Podcasts/feeds.txt. */
final class Lib {
    static final File ROOT = Environment.getExternalStorageDirectory();
    static final File BOOKS = new File(ROOT, "Hörbücher");
    static final File PODS = new File(ROOT, "Podcasts");
    static final File MUSIK = new File(ROOT, "Musik");

    /** Uebersetzte Namen, die Musik.java einsetzt. */
    static void namen(Context c) {
        Musik.einzelne = c.getString(R.string.single_tracks);
        Musik.verschiedene = c.getString(R.string.various_artists);
        Musik.ohne = c.getString(R.string.no_artist);
    }

    private static final String[] EXT = {".mp3", ".m4a", ".m4b", ".aac", ".ogg", ".opus", ".oga", ".flac", ".wav"};

    /** Ein abspielbares Stueck: Hoerbuch (mehrere Dateien) oder Folge (eine Quelle). */
    static final class Track {
        String key, title, sub;
        String[] uris, names;
        String[] von;   // Musik: Interpret je Titel, sonst null
        int jahr;
    }

    static final class Ep {
        String title, url, guid, feed; long date; int dur;
        String key() { return "p:" + Integer.toHexString((guid == null ? url : guid).hashCode()); }
    }

    static final class Feed { String url, title; List<Ep> eps = new ArrayList<>(); }

    // ---------- Hoerbuecher ----------

    static boolean audio(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        for (String e : EXT) if (l.endsWith(e)) return true;
        return false;
    }

    static final Comparator<File> NATURAL = (a, b) -> natural(a.getName(), b.getName());

    static int natural(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i), y = b.charAt(j);
            if (Character.isDigit(x) && Character.isDigit(y)) {
                int si = i, sj = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
                while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
                String na = a.substring(si, i).replaceFirst("^0+(?=.)", ""), nb = b.substring(sj, j).replaceFirst("^0+(?=.)", "");
                if (na.length() != nb.length()) return na.length() - nb.length();
                int c = na.compareTo(nb);
                if (c != 0) return c;
            } else {
                int c = Character.toLowerCase(x) - Character.toLowerCase(y);
                if (c != 0) return c;
                i++; j++;
            }
        }
        return (a.length() - i) - (b.length() - j);
    }

    private static void collect(File d, List<File> out) {
        File[] fs = d.listFiles();
        if (fs == null) return;
        Arrays.sort(fs, NATURAL);
        for (File f : fs) {
            if (f.isDirectory()) collect(f, out);
            else if (audio(f.getName())) out.add(f);
        }
    }

    /** Grober Aenderungsstand eines Ordners: er selbst und seine direkten Unterordner (billig, ohne Rekursion). */
    static long stand(File d) {
        long s = d.lastModified();
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) if (f.isDirectory()) s = s * 31 + f.lastModified();
        return s;
    }

    static String bare(String n) { int p = n.lastIndexOf('.'); return p > 0 ? n.substring(0, p) : n; }

    static List<Track> books() {
        List<Track> r = new ArrayList<>();
        BOOKS.mkdirs();
        File[] fs = BOOKS.listFiles();
        if (fs == null) return r;
        Arrays.sort(fs, NATURAL);
        for (File f : fs) {
            List<File> files = new ArrayList<>();
            if (f.isDirectory()) collect(f, files);
            else if (audio(f.getName())) files.add(f);
            if (files.isEmpty()) continue;
            Track t = new Track();
            t.key = "b:" + f.getName();
            t.title = bare(f.getName());
            t.uris = new String[files.size()];
            t.names = new String[files.size()];
            for (int i = 0; i < files.size(); i++) { t.uris[i] = files.get(i).getAbsolutePath(); t.names[i] = bare(files.get(i).getName()); }
            r.add(t);
        }
        return r;
    }

    // ---------- Musik ----------

    /** Alben und Interpreten, wie die Listen sie zeigen. */
    static final class Sammlung {
        final List<Track> alben = new ArrayList<>(), neueste = new ArrayList<>();
        final List<Interpret> interpreten = new ArrayList<>();
        long stand;             // Stand des Musikordners beim Lesen
        boolean vollstaendig;   // false: einige Dateien sind noch nicht gelesen, dort gelten Ordner und Dateinamen

        /** Album oder lose Titel eines Interpreten mit diesem Schluessel, null = gibt es nicht (mehr). */
        Track finde(String key) {
            for (Track t : alben) if (t.key.equals(key)) return t;
            for (Interpret i : interpreten) for (Track t : i.alben) if (t.key.equals(key)) return t;
            return null;
        }
    }

    static final class Interpret { String name; final List<Track> alben = new ArrayList<>(); }

    private static volatile Sammlung letzte;

    /** Die zuletzt gelesene Sammlung, neu nur, wenn sich der Musikordner geaendert hat. Nicht im UI-Faden aufrufen. */
    static Sammlung sammlung(Context c) {
        Sammlung s = letzte;
        return s != null && s.stand == standTief(MUSIK) ? s : musik(c, false);
    }

    /** Alles, was sich abspielen laesst, nach seinem Schluessel; null = gibt es nicht (mehr). Nicht im UI-Faden aufrufen. */
    static Track finde(Context c, String key) {
        if (key.startsWith("m:")) return sammlung(c).finde(key);
        if (key.startsWith("b:")) { for (Track t : books()) if (t.key.equals(key)) return t; }
        else if (key.startsWith("r:")) { for (Track t : radio()) if (t.key.equals(key)) return t; }
        else for (Feed f : load(c)) for (Ep e : f.eps) if (e.key().equals(key)) return track(e);
        return null;
    }

    /** Unter dem Album: von wem (ausser es heisst so) und das Jahr; beim Interpreten Jahr und Zahl der Titel. */
    static String unterzeile(Context c, Track t, boolean mitInterpret) {
        String wer = !mitInterpret || t.sub.equalsIgnoreCase(t.title) ? "" : t.sub, jahr = t.jahr > 0 ? "" + t.jahr : "";
        String zahl = mitInterpret && !(wer + jahr).isEmpty() ? "" : c.getString(R.string.n_titles, t.uris.length);
        StringBuilder b = new StringBuilder();
        for (String x : new String[]{wer, jahr, zahl}) if (!x.isEmpty()) b.append(b.length() > 0 ? " · " : "").append(x);
        return b.toString();
    }

    /** Die Musik nach den Angaben in den Dateien. lesen = false: sofort, mit dem, was schon gemerkt ist; true: Neues lesen, das dauert. */
    static Sammlung musik(Context c, boolean lesen) {
        MUSIK.mkdirs();
        long stand = standTief(MUSIK);
        List<File> fs = new ArrayList<>();
        dateien(MUSIK, fs);
        Angaben an = new Angaben(c);
        Sammlung r = new Sammlung();
        r.vollstaendig = true;
        r.stand = stand;
        List<Musik.Stueck> l = new ArrayList<>();
        int n = 0;
        for (File f : fs) {
            Musik.Stueck s = an.gemerkt(f);
            if (s == null && lesen && !Thread.currentThread().isInterrupted()) {
                an.lesen(f);
                s = an.gemerkt(f);
                if (++n % 50 == 0) an.sichern(fs);   // wird die App beendet, geht es dort weiter
            }
            if (s == null) { s = new Musik.Stueck(); s.datei = f.getPath(); r.vollstaendig = false; }
            l.add(s);
        }
        an.sichern(fs);
        Musik m = Musik.ordnen(MUSIK.getPath(), l, o -> new File(o).lastModified());
        Map<Musik.Album, Track> t = new IdentityHashMap<>();
        for (Musik.Album a : m.alben) { Track x = track(a); t.put(a, x); r.alben.add(x); }
        for (Musik.Album a : m.neueste()) r.neueste.add(t.get(a));
        for (Musik.Interpret i : m.interpreten) {
            Interpret x = new Interpret();
            x.name = i.name;
            for (Musik.Album a : i.alben) x.alben.add(t.containsKey(a) ? t.get(a) : track(a));
            r.interpreten.add(x);
        }
        letzte = r;
        return r;
    }

    private static Track track(Musik.Album a) {
        Track t = new Track();
        int n = a.stuecke.size();
        t.key = a.key; t.title = a.titel; t.sub = a.von; t.jahr = a.jahr;
        t.uris = new String[n]; t.names = new String[n]; t.von = new String[n];
        for (int i = 0; i < n; i++) { Musik.Stueck s = a.stuecke.get(i); t.uris[i] = s.datei; t.names[i] = s.titel; t.von[i] = s.von.isEmpty() ? a.von : s.von; }
        return t;
    }

    /** Alle Musikdateien, Ordner fuer Ordner in der Reihenfolge der Dateinamen. */
    private static void dateien(File d, List<File> out) {
        File[] fs = d.listFiles();
        if (fs == null) return;
        Arrays.sort(fs, NATURAL);
        for (File f : fs) if (!f.getName().startsWith(".") && f.isFile() && audio(f.getName())) out.add(f);
        for (File f : fs) if (!f.getName().startsWith(".") && f.isDirectory()) dateien(f, out);
    }

    /** Aenderungsstand des Musikordners samt aller Unterordner (Alben liegen zwei oder drei Ebenen tief). */
    static long standTief(File d) {
        long s = d.lastModified();
        File[] fs = d.listFiles();
        if (fs != null) { Arrays.sort(fs); for (File f : fs) if (f.isDirectory()) s = s * 31 + standTief(f); }
        return s;
    }

    // ---------- Radio ----------

    /** Sender aus Podcasts/radio.txt, je Zeile „Name | Adresse“. Beim ersten Mal mit drei Sendern angelegt. */
    static List<Track> radio() {
        List<Track> r = new ArrayList<>();
        PODS.mkdirs();
        File f = new File(PODS, "radio.txt");
        if (!f.exists()) {
            try (Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8")) {
                w.write("# Name | Adresse – eine Zeile pro Sender\n"
                    + "Deutschlandfunk | https://st01.sslstream.dlf.de/dlf/01/high/aac/stream.aac\n"
                    + "Deutschlandfunk Kultur | https://st02.sslstream.dlf.de/dlf/02/high/aac/stream.aac\n"
                    + "MDR Kultur | https://mdr-284310-0.sslcast.mdr.de/mdr/284310/0/mp3/high/stream.mp3\n");
            } catch (IOException ignored) { }
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
            String l;
            while ((l = br.readLine()) != null) {
                int bar = l.indexOf('|');
                if (l.trim().startsWith("#") || bar < 1) continue;
                Track t = new Track();
                t.title = l.substring(0, bar).trim();
                t.key = "r:" + t.title;
                t.sub = "Radio";
                t.uris = new String[]{l.substring(bar + 1).trim()};
                t.names = new String[]{"Radio"};
                r.add(t);
            }
        } catch (IOException ignored) { }
        return r;
    }

    static boolean live(Track t) { return t != null && t.key.startsWith("r:"); }

    // ---------- Podcasts ----------

    static List<String> feedUrls() {
        List<String> r = new ArrayList<>();
        PODS.mkdirs();
        File f = new File(PODS, "feeds.txt");
        if (!f.exists()) {
            try (Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8")) {
                w.write("# Eine Feed-Adresse pro Zeile\n");
            } catch (IOException ignored) { }
            return r;
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"))) {
            String l;
            while ((l = br.readLine()) != null) { l = l.trim(); if (l.startsWith("http")) r.add(l); }
        } catch (IOException ignored) { }
        return r;
    }

    static HttpURLConnection open(String u) throws IOException {
        for (int i = 0; i < 6; i++) {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "MP02-Hoeren/1.0");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                u = new URL(new URL(u), c.getHeaderField("Location")).toString();
                c.disconnect();
                continue;
            }
            if (code >= 400) { c.disconnect(); throw new IOException("HTTP " + code); }
            return c;
        }
        throw new IOException("Zu viele Weiterleitungen");
    }

    private static final String[] DATES = {"EEE, d MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm Z", "d MMM yyyy HH:mm:ss Z"};

    static long date(String s) {
        if (s == null) return 0;
        for (String p : DATES) {
            try { return new SimpleDateFormat(p, Locale.ENGLISH).parse(s.trim()).getTime(); } catch (Exception ignored) { }
        }
        return 0;
    }

    static int dur(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        try {
            int t = 0;
            for (String p : s.trim().split(":")) t = t * 60 + (int) Double.parseDouble(p);
            return t;
        } catch (Exception e) { return 0; }
    }

    static Feed fetch(String url) throws Exception {
        HttpURLConnection c = open(url);
        Feed f = new Feed();
        f.url = url;
        try (InputStream in = new BufferedInputStream(c.getInputStream())) {
            XmlPullParser x = Xml.newPullParser();
            x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            x.setInput(in, null);
            Ep e = null;
            int depthItem = -1;
            for (int t = x.getEventType(); t != XmlPullParser.END_DOCUMENT; t = x.next()) {
                if (t == XmlPullParser.START_TAG) {
                    String n = x.getName();
                    if ("item".equals(n)) { e = new Ep(); depthItem = x.getDepth(); }
                    else if (e == null && "title".equals(n) && f.title == null) f.title = x.nextText().trim();
                    else if (e != null) {
                        if ("title".equals(n)) e.title = x.nextText().trim();
                        else if ("enclosure".equals(n)) e.url = x.getAttributeValue(null, "url");
                        else if ("guid".equals(n)) e.guid = x.nextText().trim();
                        else if ("pubDate".equals(n)) e.date = date(x.nextText());
                        else if ("itunes:duration".equals(n)) e.dur = dur(x.nextText());
                    }
                } else if (t == XmlPullParser.END_TAG && "item".equals(x.getName()) && e != null && x.getDepth() == depthItem) {
                    if (e.url != null) f.eps.add(e);
                    e = null;
                }
            }
        } finally { c.disconnect(); }
        if (f.title == null) f.title = url;
        for (Ep e : f.eps) e.feed = f.title;
        Collections.sort(f.eps, (a, b) -> Long.compare(b.date, a.date));
        if (f.eps.size() > 200) f.eps = new ArrayList<>(f.eps.subList(0, 200));
        return f;
    }

    static File cache(Context c) { return new File(c.getFilesDir(), "feeds.json"); }

    static List<Feed> load(Context c) {
        List<Feed> r = new ArrayList<>();
        try {
            File f = cache(c);
            if (!f.exists()) return r;
            byte[] b = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) { int o = 0; while (o < b.length) { int n = in.read(b, o, b.length - o); if (n < 0) break; o += n; } }
            JSONArray a = new JSONArray(new String(b, "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Feed fd = new Feed();
                fd.url = o.getString("u"); fd.title = o.getString("t");
                JSONArray es = o.getJSONArray("e");
                for (int j = 0; j < es.length(); j++) {
                    JSONObject q = es.getJSONObject(j);
                    Ep e = new Ep();
                    e.title = q.optString("t"); e.url = q.getString("u"); e.guid = q.has("g") ? q.getString("g") : null;
                    e.date = q.optLong("d"); e.dur = q.optInt("l"); e.feed = fd.title;
                    fd.eps.add(e);
                }
                r.add(fd);
            }
        } catch (Exception ignored) { }
        return r;
    }

    static void save(Context c, List<Feed> fs) throws Exception {
        JSONArray a = new JSONArray();
        for (Feed fd : fs) {
            JSONArray es = new JSONArray();
            for (Ep e : fd.eps) {
                JSONObject q = new JSONObject();
                q.put("t", e.title); q.put("u", e.url); if (e.guid != null) q.put("g", e.guid); q.put("d", e.date); q.put("l", e.dur);
                es.put(q);
            }
            JSONObject o = new JSONObject();
            o.put("u", fd.url); o.put("t", fd.title); o.put("e", es);
            a.put(o);
        }
        File tmp = new File(c.getFilesDir(), "feeds.tmp");
        try (OutputStream out = new FileOutputStream(tmp)) { out.write(a.toString().getBytes("UTF-8")); }
        if (!tmp.renameTo(cache(c))) throw new IOException("Speichern fehlgeschlagen");
    }

    /** Laedt alle Feeds neu; behaelt alte Daten eines Feeds, wenn er gerade nicht erreichbar ist. */
    static String refresh(Context c) {
        List<Feed> old = load(c), out = new ArrayList<>();
        int fail = 0;
        List<String> urls = feedUrls();
        if (urls.isEmpty()) return c.getString(R.string.no_shows); // Zwischenspeicher nicht mit Leerem ueberschreiben
        for (String u : urls) {
            try { out.add(fetch(u)); }
            catch (Exception e) {
                fail++;
                for (Feed o : old) if (o.url.equals(u)) out.add(o);
            }
        }
        try { save(c, out); } catch (Exception e) { return c.getString(R.string.save_failed); }
        return fail == 0 ? "" : c.getResources().getQuantityString(R.plurals.feeds_unreachable, fail, fail);
    }

    static String safe(String s) {
        String r = s.replaceAll("[^\\p{L}\\p{N} ._-]", "").trim();
        return r.isEmpty() ? "Podcast" : (r.length() > 60 ? r.substring(0, 60) : r);
    }

    static File local(Ep e) {
        String ext = ".mp3";
        String p = e.url.split("\\?")[0].toLowerCase(Locale.ROOT);
        for (String x : EXT) if (p.endsWith(x)) ext = x;
        return new File(new File(PODS, safe(e.feed == null ? "Podcast" : e.feed)), e.key().substring(2) + ext);
    }

    static void download(Ep e) throws Exception {
        File dst = local(e);
        dst.getParentFile().mkdirs();
        File part = new File(dst.getPath() + ".part");
        HttpURLConnection c = open(e.url);
        try (InputStream in = new BufferedInputStream(c.getInputStream()); OutputStream out = new FileOutputStream(part)) {
            byte[] b = new byte[32768];
            int n;
            while ((n = in.read(b)) > 0) {
                // WLAN oder Strom weg: sofort aufhoeren, sonst liefe der Download ueber Mobilfunk weiter
                if (Thread.currentThread().isInterrupted()) throw new IOException("abgebrochen");
                out.write(b, 0, n);
            }
        } finally { c.disconnect(); }
        if (!part.renameTo(dst)) throw new IOException("Umbenennen fehlgeschlagen");
    }

    static Track track(Ep e) {
        Track t = new Track();
        t.key = e.key();
        t.title = e.title;
        t.sub = e.feed;
        File f = local(e);
        t.uris = new String[]{f.exists() ? f.getAbsolutePath() : e.url};
        t.names = new String[]{e.feed == null ? "" : e.feed};
        return t;
    }

    /** Autor eines Hoerbuchs aus den Daten in der Datei, "" wenn nichts drinsteht. Nicht im UI-Faden aufrufen. */
    static String autor(String datei) {
        android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever();
        try {
            Quelle q = Quelle.fuer(datei);
            if (q != null) m.setDataSource(q); else m.setDataSource(datei);
            // Der Autor steht im Album-Interpreten; „Interpret“ ist oft, wer vorliest
            for (int f : new int[]{android.media.MediaMetadataRetriever.METADATA_KEY_AUTHOR, android.media.MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST, android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST}) {
                String s = m.extractMetadata(f);
                if (s != null && !s.trim().isEmpty()) return s.trim();
            }
        } catch (Exception ignored) {
        } finally { try { m.release(); } catch (Exception ignored) { } }
        return "";
    }

    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                         : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
