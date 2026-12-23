package de.schlenstedt.mp02.hoeren;

import android.media.MediaDataSource;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Reicht eine .m4b/.m4a an Android weiter und berichtigt dabei ein Bit, ohne die Datei zu aendern. Hoerbuecher von Audible tragen
 * im AAC-Kopf 12 12 statt 12 10: Das Bit dependsOnCoreCoder kuendigt 14 weitere Bits an, die fehlen. Android 8.1 lehnt die ganze
 * Datei dann ab („source has no track“), andere Programme sehen darueber hinweg.
 */
final class Quelle extends MediaDataSource {
    private final RandomAccessFile f;
    private final long lang, ort; // ort: Stelle des falschen Bytes

    private Quelle(RandomAccessFile f, long ort) throws IOException { this.f = f; this.ort = ort; lang = f.length(); }

    /** null = Datei ist in Ordnung (oder nicht lesbar): Android wie gewohnt selbst oeffnen lassen. */
    static Quelle fuer(String datei) {
        if (!Kapitel.moeglich(datei)) return null;
        RandomAccessFile f = null;
        try {
            f = new RandomAccessFile(datei, "r");
            long ort = Kapitel.falschesBit(f);
            if (ort >= 0) return new Quelle(f, ort);
        } catch (Exception ignored) { }
        if (f != null) try { f.close(); } catch (IOException ignored) { }
        return null;
    }

    @Override public synchronized int readAt(long stelle, byte[] b, int ab, int n) throws IOException {
        if (n == 0) return 0;
        if (stelle >= lang) return -1;
        f.seek(stelle);
        int r = f.read(b, ab, n);
        if (ort >= stelle && ort < stelle + r) b[ab + (int) (ort - stelle)] &= ~Kapitel.KERN;
        return r;
    }
    @Override public long getSize() { return lang; }
    @Override public synchronized void close() throws IOException { f.close(); }
}
