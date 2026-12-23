package de.schlenstedt.mp02.tickets;

import android.content.Context;
import android.graphics.Bitmap;
import com.google.zxing.BarcodeFormat;
import java.io.File;
import java.io.FileInputStream;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/** Tickets aus einem PDF oder Bild uebernehmen, ob aus Download oder vom Server. */
final class PdfImport {
    private PdfImport() { }

    static File dir(Context c) { File d = new File(c.getFilesDir(), "passes"); d.mkdirs(); return d; }

    /** Tickets aus einer Fassung der App, die noch keine Zuege las, bekommen sie nachgetragen. */
    private static void ergaenzen(File[] olds, String code, String titel, Reise reise) {
        if (olds == null || reise.zuege.isEmpty()) return;
        for (File old : olds) {
            Pass o = Pass.read(old);
            if (o == null || !o.ausPdf || o.tag.isEmpty() || o.zuege.length() > 0 || !o.message.equals(code)) continue;
            File tmp = new File(old.getPath() + ".neu");
            if (!Pass.ausPdf(tmp, titel, o.format, code, reise) || !tmp.renameTo(old)) tmp.delete();
        }
    }

    /** Dateiname ohne Endung als Titel, falls im PDF keine Strecke steht. */
    static String titel(String datei) {
        String t = datei.replaceAll("\\.[A-Za-z]+$", "").replace('_', ' ').trim();
        return t.isEmpty() ? "Ticket" : t;
    }

    /** Codes aus einem PDF ablegen. Ergebnis: Zahl der neuen Tickets, 0 = kein Code gefunden, -1 = alle schon vorhanden.
     *  mail: vom Server in den Mails gefunden; laengst gefahrene Reisen werden dann gar nicht erst abgelegt. */
    static int lesen(Context c, File f, String titel, boolean mail) { return lesen(c, f, titel, mail, false); }

    /** nurErgaenzen: schon abgelegten Tickets fehlende Zuege nachtragen, aber nichts Neues ablegen. */
    static synchronized int lesen(Context c, File f, String titel, boolean mail, boolean nurErgaenzen) {
        if (f.length() > 20_000_000) return 0;
        java.util.Set<String> da = new java.util.HashSet<>();
        File[] olds = dir(c).listFiles();
        if (olds != null) for (File old : olds) { Pass o = Pass.read(old); if (o != null) da.add(o.message); }
        int neu = 0, alt = 0;
        byte[] roh;
        try (FileInputStream in = new FileInputStream(f)) { roh = Pass.readAll(in); } catch (Exception | OutOfMemoryError e) { return 0; }
        // Erst die eingebetteten Bilder: genau und schnell. Nur wenn dort kein Code steckt, die Seiten rechnen.
        java.util.List<com.google.zxing.Result> codes = new java.util.ArrayList<>();
        try { for (PdfText.Bild b : PdfText.bilder(roh)) { com.google.zxing.Result r = Seite.bild(b); if (r != null) codes.add(r); } } catch (OutOfMemoryError e) { /* dann die Seiten */ }
        if (codes.isEmpty()) try (android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
             android.graphics.pdf.PdfRenderer pdf = new android.graphics.pdf.PdfRenderer(fd)) {
            for (int i = 0; i < Math.min(4, pdf.getPageCount()); i++) { com.google.zxing.Result r = seite(pdf, i); if (r != null) codes.add(r); }
        } catch (Exception | OutOfMemoryError e) { /* kaputt oder mit Kennwort: wie ohne Code */ }
        Reise reise = null;
        for (int i = 0; i < codes.size(); i++) {
            com.google.zxing.Result r = codes.get(i);
            boolean neuer = da.add(r.getText());
            if (reise == null) reise = Reise.lesen(PdfText.lesen(roh, 4), java.time.LocalDate.now());
            if (!neuer) { alt++; ergaenzen(olds, r.getText(), titel, reise); continue; }
            if (nurErgaenzen) continue;
            if (mail && Uic.karte(r.getText()) == null && reise.bis != null && reise.bis.plusDays(14).isBefore(java.time.LocalDate.now())) { alt++; continue; } // gelesen, nur zu alt: gilt als erledigt
            String fmt = r.getBarcodeFormat() == BarcodeFormat.AZTEC ? "PKBarcodeFormatAztec" : "PKBarcodeFormatQR";
            if (Pass.ausPdf(new File(dir(c), System.currentTimeMillis() + "_p" + i + ".pkpass"), titel, fmt, r.getText(), reise)) neu++;
        }
        return neu > 0 ? neu : alt > 0 ? -1 : 0;
    }

    /** Bild eines Tickets (Bildschirmfoto): Code ablegen. BahnCard und Deutschlandticket heissen wie im Code, sonst gilt titel.
     *  Ergebnis: 1 = neu, 0 = kein Code, -1 = schon vorhanden. Ein neues Bild ersetzt das alte gleichen Titels; gilt die alte
     *  Karte noch (naechster Monat schon da), bleibt sie bis dahin daneben stehen. */
    static synchronized int bild(Context c, File f, String titel) {
        com.google.zxing.Result r = lesen(f);
        if (r == null) return 0;
        String fmt;
        switch (r.getBarcodeFormat()) {
            case AZTEC: fmt = "PKBarcodeFormatAztec"; break;
            case PDF_417: fmt = "PKBarcodeFormatPDF417"; break;
            case CODE_128: fmt = "PKBarcodeFormatCode128"; break;
            case EAN_13: fmt = "PKBarcodeFormatEAN13"; break;
            case EAN_8: fmt = "PKBarcodeFormatEAN8"; break;
            default: fmt = "PKBarcodeFormatQR";
        }
        File[] olds = dir(c).listFiles();
        if (olds != null) for (File old : olds) { Pass o = Pass.read(old); if (o != null && o.message.equals(r.getText())) return -1; }
        File dst = new File(dir(c), System.currentTimeMillis() + "_b.pkpass");
        if (!Pass.schreiben(dst, titel, fmt, r.getText())) { dst.delete(); return 0; }
        Pass neu = Pass.read(dst);
        if (olds != null && neu != null) for (File old : olds) {
            Pass o = Pass.read(old);
            if (o != null && !o.ausPdf && o.title.equals(neu.title) && (o.expires <= 0 || o.expired() || o.expires == neu.expires)) old.delete();
        }
        return 1;
    }

    /** Strichcode im Bild suchen: erst in voller Groesse, dann halb (grosse Fotos, wenig Speicher). */
    static com.google.zxing.Result lesen(File f) {
        for (int teil = 1; teil <= 4; teil *= 2) {
            Bitmap b = null;
            try {
                android.graphics.BitmapFactory.Options op = new android.graphics.BitmapFactory.Options();
                op.inSampleSize = teil;
                b = android.graphics.BitmapFactory.decodeFile(f.getPath(), op);
                if (b == null) return null;
                int w = b.getWidth(), hh = b.getHeight();
                int[] px = new int[w * hh];
                b.getPixels(px, 0, w, 0, 0, w, hh);
                Map<com.google.zxing.DecodeHintType, Object> hints = new EnumMap<>(com.google.zxing.DecodeHintType.class);
                hints.put(com.google.zxing.DecodeHintType.TRY_HARDER, Boolean.TRUE);
                hints.put(com.google.zxing.DecodeHintType.CHARACTER_SET, "ISO-8859-1");
                hints.put(com.google.zxing.DecodeHintType.POSSIBLE_FORMATS, Arrays.asList(BarcodeFormat.AZTEC, BarcodeFormat.QR_CODE, BarcodeFormat.PDF_417, BarcodeFormat.CODE_128, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8));
                // erst den Code im Bild suchen und ausschneiden (der Aztec-Leser braucht ihn bildfuellend), sonst das ganze Bild
                int[] kk = Sucher.kasten(px, w, hh);
                if (kk != null) {
                    try {
                        int[] cc = new int[kk[2] * kk[3]];
                        for (int y = 0; y < kk[3]; y++) System.arraycopy(px, (kk[1] + y) * w + kk[0], cc, y * kk[2], kk[2]);
                        return new com.google.zxing.MultiFormatReader().decode(new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(new com.google.zxing.RGBLuminanceSource(kk[2], kk[3], cc))), hints);
                    } catch (Exception e) { /* dann das ganze Bild */ }
                }
                return new com.google.zxing.MultiFormatReader().decode(new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(new com.google.zxing.RGBLuminanceSource(w, hh, px))), hints);
            } catch (OutOfMemoryError | Exception e) { /* naechste Groesse */ }
            finally { if (b != null) b.recycle(); }
        }
        return null;
    }

    /** Eine Seite gross genug rechnen und den Code darauf suchen; reicht der Speicher nicht, kleiner. */
    static com.google.zxing.Result seite(android.graphics.pdf.PdfRenderer pdf, int i) {
        for (int w : new int[]{1700, 1100}) {
            Bitmap b = null;
            try (android.graphics.pdf.PdfRenderer.Page s = pdf.openPage(i)) {
                int h = Math.min(2 * w, Math.round(w * (float) s.getHeight() / s.getWidth()));
                b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                b.eraseColor(0xffffffff);
                s.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                int[] px = new int[w * h];
                b.getPixels(px, 0, w, 0, 0, w, h);
                b.recycle(); b = null;
                com.google.zxing.Result r = Seite.code(px, w, h);
                if (r != null) return r;
            } catch (OutOfMemoryError e) { /* naechste Groesse */ }
            finally { if (b != null) b.recycle(); }
        }
        return null;
    }
}
