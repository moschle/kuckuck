package de.schlenstedt.mp02.hoeren;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import java.io.*;
import java.util.*;
import org.json.JSONArray;

/**
 * Was in den Musikdateien steht (Titel, Album, Interpret, CD, Nummer, Jahr). Jede Datei wird einmal gelesen und gemerkt;
 * neu gelesen wird sie nur, wenn sich Zeit oder Groesse geaendert haben. Nicht im UI-Faden aufrufen.
 */
final class Angaben {
    private static final int FASSUNG = 1;   // erhoehen, wenn mehr oder anders gelesen wird
    private final File merk;
    private final Map<String, JSONArray> da = new HashMap<>();
    private boolean neu;

    Angaben(Context c) {
        merk = new File(c.getFilesDir(), "musik" + FASSUNG + ".txt");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(merk), "UTF-8"))) {
            for (String z; (z = r.readLine()) != null; ) { JSONArray a = new JSONArray(z); da.put(a.getString(0), a); }
        } catch (Exception ignored) { } // noch nichts gemerkt oder beschaedigt: dann eben neu lesen
    }

    /** Angaben aus dem Gemerkten; null, wenn die Datei neu oder geaendert ist. */
    Musik.Stueck gemerkt(File f) {
        JSONArray a = da.get(f.getPath());
        if (a == null || a.optLong(1) != f.lastModified() || a.optLong(2) != f.length()) return null;
        Musik.Stueck s = new Musik.Stueck();
        s.datei = f.getPath();
        s.titel = a.optString(3); s.album = a.optString(4); s.von = a.optString(5); s.albumVon = a.optString(6);
        s.cd = a.optInt(7); s.nr = a.optInt(8); s.jahr = a.optInt(9);
        return s;
    }

    void lesen(File f) {
        JSONArray a = new JSONArray().put(f.getPath()).put(f.lastModified()).put(f.length());
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            Quelle q = Quelle.fuer(f.getPath());
            if (q != null) m.setDataSource(q); else m.setDataSource(f.getPath());
            a.put(text(m, MediaMetadataRetriever.METADATA_KEY_TITLE)).put(text(m, MediaMetadataRetriever.METADATA_KEY_ALBUM))
             .put(text(m, MediaMetadataRetriever.METADATA_KEY_ARTIST)).put(text(m, MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
             .put(zahl(text(m, MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER), 99)).put(zahl(text(m, MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER), 9999))
             .put(jahr(m, f));
        } catch (Exception ignored) { // unlesbar: dann gelten Ordner und Dateiname
        } finally { try { m.release(); } catch (Exception ignored) { } }
        da.put(f.getPath(), a);
        neu = true;
    }

    private static String text(MediaMetadataRetriever m, int was) { String s = m.extractMetadata(was); return s == null ? "" : s.trim(); }

    /** Android 8.1 nennt das Jahr nur bei M4A und aelteren MP3; sonst steht es im Datum (FLAC, Ogg) oder im Feld TDRC (ID3v2.4). */
    private static int jahr(MediaMetadataRetriever m, File f) throws IOException {
        int j = zahl(text(m, MediaMetadataRetriever.METADATA_KEY_YEAR), 9999);
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (j == 0 && n.endsWith(".mp3")) j = tdrc(f);
        else if (j == 0 && !Kapitel.moeglich(n)) j = zahl(text(m, MediaMetadataRetriever.METADATA_KEY_DATE), 9999);   // bei M4A waere das der Tag, an dem die Datei entstand
        return j < 1000 ? 0 : j;
    }

    private static int tdrc(File datei) throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(datei, "r")) {
            byte[] k = new byte[10];
            f.readFully(k);
            if (k[0] != 'I' || k[1] != 'D' || k[2] != '3' || k[3] != 4 || (k[5] & 0x40) != 0) return 0;
            long ende = Math.min(f.length(), 10 + sieben(k, 6));
            for (long p = 10; p + 10 < ende; ) {
                f.seek(p);
                f.readFully(k);
                int lang = sieben(k, 4);
                if (k[0] == 0 || lang <= 0) return 0;
                if (k[0] == 'T' && k[1] == 'D' && k[2] == 'R' && k[3] == 'C') {
                    byte[] b = new byte[Math.min(lang, 32)];
                    f.readFully(b);
                    return zahl(new String(b, "ISO-8859-1").replaceAll("[^0-9-]", ""), 9999);   // auch UTF-16
                }
                p += 10 + lang;
            }
        } catch (EOFException e) { return 0; }
        return 0;
    }
    private static int sieben(byte[] b, int i) { return (b[i] & 127) << 21 | (b[i + 1] & 127) << 14 | (b[i + 2] & 127) << 7 | b[i + 3] & 127; }

    /** „3/12“ -> 3, „2022-01-28“ -> 2022; Unsinn -> 0. */
    static int zahl(String s, int hoechstens) {
        int e = 0;
        while (e < s.length() && e < 4 && s.charAt(e) >= '0' && s.charAt(e) <= '9') e++;
        int n = e == 0 ? 0 : Integer.parseInt(s.substring(0, e));
        return n > hoechstens ? 0 : n;
    }

    /** Merken, was gelesen ist; Dateien, die es nicht mehr gibt, fallen heraus. */
    void sichern(Collection<File> alle) {
        if (!neu) return;
        synchronized (Angaben.class) { schreiben(alle); }   // App und Autobildschirm lesen vielleicht zugleich
    }

    private void schreiben(Collection<File> alle) {
        File tmp = new File(merk.getPath() + ".neu");
        try (Writer w = new OutputStreamWriter(new BufferedOutputStream(new FileOutputStream(tmp)), "UTF-8")) {
            for (File f : alle) { JSONArray a = da.get(f.getPath()); if (a != null) w.write(a + "\n"); }
        } catch (IOException e) { return; }
        if (tmp.renameTo(merk)) neu = false;
    }
}
