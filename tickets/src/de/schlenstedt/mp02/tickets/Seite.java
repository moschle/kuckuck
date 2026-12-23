package de.schlenstedt.mp02.tickets;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** Sucht den Ticket-Code auf einer ganzen, zu einem Bild gerechneten PDF-Seite. Ohne Android-Klassen (testbar). */
final class Seite {
    private Seite() { }

    /** Code in einem eingebetteten Bild. Welcher Wert dunkel ist, steht in der Farbtabelle; hier wird beides probiert. */
    static Result bild(PdfText.Bild b) {
        int mal = Math.max(1, (300 + Math.min(b.w, b.h) - 1) / Math.min(b.w, b.h)), rand = 40, w = b.w * mal + 2 * rand, h = b.h * mal + 2 * rand;
        for (int um = 0; um < 2; um++) {
            int[] px = new int[w * h];
            java.util.Arrays.fill(px, 0xffffff);
            for (int y = 0; y < b.h * mal; y++) for (int x = 0; x < b.w * mal; x++)
                px[(y + rand) * w + x + rand] = ((b.hell[y / mal * b.w + x / mal] & 255) ^ (um * 255)) * 0x010101;
            LuminanceSource s = new RGBLuminanceSource(w, h, px);
            Result r = lesen(s, BarcodeFormat.AZTEC);
            if (r == null) r = lesen(s, BarcodeFormat.QR_CODE);
            if (r != null) return link(r) ? null : r;
        }
        return null;
    }

    private static boolean link(Result r) { return r.getText().toLowerCase(java.util.Locale.ROOT).startsWith("http"); } // Werbe- und Hilfelinks sind kein Ticket

    static Result code(int[] px, int w, int h) {
        LuminanceSource bild = new RGBLuminanceSource(w, h, px);
        int[] k = Sucher.kasten(px, w, h);
        Result r = k == null ? null : lesen(bild.crop(k[0], k[1], k[2], k[3]), BarcodeFormat.AZTEC);
        if (r == null) r = fenster(bild, w, h);
        if (r != null) return r;
        r = lesen(bild, BarcodeFormat.QR_CODE);
        return r == null || link(r) ? null : r;
    }

    /** Der Aztec-Leser sucht nur um die Bildmitte: ein Fenster ueber die Seite schieben, oben rechts zuerst
     *  (nach FOX Gleis Light, MIT, siehe res/raw/lizenz_fox_gleis_light.txt). */
    private static Result fenster(LuminanceSource bild, int w, int h) {
        int f = Math.max(200, (int) (Math.min(w, h) * 0.45f)), schritt = Math.max(40, f / 4);
        for (int y = schritt / 2; y < h; y += schritt)
            for (int x = w - schritt / 2; x > 0; x -= schritt) {
                int halb = Math.min(f / 2, Math.min(Math.min(x, w - x), Math.min(y, h - y)));
                if (halb < 60) continue;
                Result r = lesen(bild.crop(x - halb, y - halb, 2 * halb, 2 * halb), BarcodeFormat.AZTEC);
                if (r != null) return r;
            }
        return null;
    }

    private static Result lesen(LuminanceSource s, BarcodeFormat f) {
        Map<DecodeHintType, Object> h = new EnumMap<>(DecodeHintType.class);
        h.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        h.put(DecodeHintType.CHARACTER_SET, "ISO-8859-1");
        h.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(f));
        // Beide Verfahren: je nach Bildgroesse findet mal nur das eine, mal nur das andere den Code
        try { return new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(s)), h); } catch (Exception e) { /* weiter */ }
        try { return new MultiFormatReader().decode(new BinaryBitmap(new GlobalHistogramBinarizer(s)), h); } catch (Exception e) { return null; }
    }
}
