package de.schlenstedt.mp02.tickets;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Tickets: Wallet-Tickets (.pkpass) offline zeigen – Deutschlandticket, BahnCard, Fern- und Regionalverkehr.
 * Neue Tickets: .pkpass, PDF der Bahn (Fahrkarte oder BahnCard-Ersatzdokument) oder Bildschirmfoto nach Download legen;
 * die App uebernimmt sie beim Oeffnen. Ein PDF bleibt in Download liegen.
 * Bahntickets aus den Mails findet der eigene Server; die App holt sie dort (siehe Abholen).
 * Liste: Punkt = Code zeigen (volle Helligkeit), 0 zweimal = Ticket entfernen.
 * Fahrkarte: noch einmal Punkt = BahnCard, runter = Zuege, Gleise und Plaetze. An den Ablauf von BahnCard und Deutschlandticket erinnert Ablauf.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    final List<Pass> passes = new ArrayList<>();
    Punkt.Liste liste;
    CodeView code;
    Punkt.Liste fahrt;  // Zuege und Plaetze des gewaehlten Tickets
    Pass gezeigt;       // was die Codeansicht gerade zeigt: das gewaehlte Ticket oder die BahnCard dazu
    Pass frage;         // Rueckfrage „entfernen?“ zu diesem Ticket, null = keine
    int stelle;
    boolean aeltere; // zeigt die Liste „Ältere Tickets“

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        code = new CodeView(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(code);
        fahrt = new Punkt.Liste(this);
        fahrt.setVisibility(View.GONE);
        root.addView(fahrt);
        setContentView(root);
        code.setVisibility(View.GONE);
        erlaubnis(true, Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE);
    }

    @Override protected void onPause() { super.onPause(); if (frage != null) { frage = null; load(stelle); } }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); importNew(); load(); holen(false); Ablauf.planen(this);
        if (code.getVisibility() == View.VISIBLE) { if (gewaehlt() == null) show(false); else code.make(gezeigt); }
        zeigeGewuenscht(); }

    /** Aufruf aus Bahn (Extra „zeige“ = Wort im Titel): gleich den Code zeigen, Zurueck fuehrt wieder nach Bahn.
     *  Keine gueltige Karte dieser Art: mit CANCELED zurueck, dann sieht Bahn im DB Navigator nach. */
    boolean vonBahn;
    void zeigeGewuenscht() {
        String wort = getIntent().getStringExtra("zeige");
        if (wort == null || vonBahn) return;
        vonBahn = true;
        while (liste.move(-1)) { }
        do {
            Pass p = gewaehlt();   // Karten ohne Reisetag, ein D-Ticket nur mit Ablaufdatum (es gilt je einen Monat): eine Fahrkarte „mit BahnCard“ ist nicht gemeint
            if (p == null || p.expired() || p.expires <= 0 && p.deutschlandticket() || !p.tag.isEmpty() || !p.title.toLowerCase(java.util.Locale.ROOT).matches("(?s).*(" + wort + ").*")) continue;
            show(true); setResult(RESULT_OK);
            return;
        } while (liste.move(1));
        setResult(RESULT_CANCELED); finish();
    }

    File dir() { return PdfImport.dir(this); }

    /** .pkpass aus Download uebernehmen (ein neueres Deutschlandticket ersetzt das alte gleichen Titels). */
    void importNew() {
        File[] fs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).listFiles();
        if (fs == null) return;
        int n = 0;
        for (File f : fs) {
            if (!f.getName().toLowerCase().endsWith(".pkpass")) continue;
            Pass p = Pass.read(f);
            if (p == null) continue;
            File dst = new File(dir(), System.currentTimeMillis() + "_" + n + ".pkpass");
            try (FileInputStream in = new FileInputStream(f); FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[8192]; int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                // erst nach erfolgreicher Kopie das alte Ticket gleichen Titels entfernen
                File[] olds = dir().listFiles();
                if (olds != null) for (File old : olds) {
                    if (old.equals(dst)) continue;
                    Pass o = Pass.read(old);
                    // nur was wirklich ersetzt ist: Hin- und Rueckfahrt oder der naechste Monat heissen oft gleich
                    if (o != null && !o.ausPdf && o.title.equals(p.title) && (o.expired() || o.message.equals(p.message) || !p.serie.isEmpty() && o.serie.equals(p.serie) && o.typ.equals(p.typ))) old.delete();
                }
                f.delete();
                n++;
            } catch (Exception ignored) { }
        }
        if (n > 0) liste.status(neue(n));
        bilder(fs);
        abgleich();
    }

    boolean arbeitet;

    /** Bildschirmfotos von Tickets (PNG/JPG in Download): Code lesen und als Ticket ablegen; der Dateiname wird der Titel.
     *  So geht auch ein Deutschlandticket aus dem DB Navigator, das es nicht als Wallet-Datei gibt. */
    void bilder(File[] fs) {
        final List<File> bs = new ArrayList<>();
        // PDFs und Bilder ohne Code nur einmal pruefen (Name + Aenderungszeit gemerkt), sonst liest jede Oeffnung alle Fotos neu
        final android.content.SharedPreferences sp = getSharedPreferences("tickets", MODE_PRIVATE);
        final java.util.Set<String> ohne = new java.util.HashSet<>(sp.getStringSet("ohneCode", new java.util.HashSet<String>()));
        for (File f : fs) { String nm = f.getName().toLowerCase(); if ((nm.endsWith(".png") || nm.endsWith(".jpg") || nm.endsWith(".jpeg") || nm.endsWith(".pdf")) && !ohne.contains(f.getName() + f.lastModified())) bs.add(f); }
        if (bs.isEmpty() || arbeitet) return;
        arbeitet = true;
        liste.status(getString(R.string.reading_image));
        new Thread(() -> {
            int ok = 0, doppelt = 0;
            final List<String> leer = new ArrayList<>();
            for (File f : bs) {
                if (f.getName().toLowerCase().endsWith(".pdf")) {
                    int n = PdfImport.lesen(this, f, PdfImport.titel(f.getName()), false);
                    if (n > 0) ok += n; else if (n < 0) doppelt++; else leer.add(f.getName());
                    ohne.add(f.getName() + f.lastModified()); // das PDF bleibt liegen, wird aber nicht noch einmal gelesen
                    continue;
                }
                int n = PdfImport.bild(this, f, PdfImport.titel(f.getName()));
                ohne.add(f.getName() + f.lastModified()); // das Bild bleibt liegen: es kann auch ein WLAN- oder Anmeldecode sein
                if (n == 0) { leer.add(f.getName()); continue; }
                if (n < 0) { doppelt++; continue; }
                ok++;
            }
            sp.edit().putStringSet("ohneCode", ohne).apply();
            final int n = ok; final boolean da = doppelt > 0;
            runOnUiThread(() -> { arbeitet = false; if (isFinishing()) return; load(); liste.status(n > 0 ? neue(n) : da ? getString(R.string.already_there) : leer.size() == 1 ? getString(R.string.no_code_in_image, leer.get(0)) : getString(R.string.no_code_in_files, leer.size())); });
        }).start();
    }

    /** Tickets mit Wallet-Webdienst beim Oeffnen auffrischen, hoechstens alle 12 Stunden (kein Hintergrunddienst). */
    void abgleich() {
        final android.content.SharedPreferences sp = getSharedPreferences("tickets", MODE_PRIVATE);
        if (System.currentTimeMillis() - sp.getLong("abgleich", 0) < 12 * 3600000L) return;
        sp.edit().putLong("abgleich", System.currentTimeMillis()).apply();
        new Thread(() -> {
            boolean neu = false;
            File[] fs = dir().listFiles();
            if (fs != null) for (File f : fs) { if (!f.getName().endsWith(".pkpass")) continue; Pass p = Pass.read(f); if (p != null && !p.expired() && p.abgleichen()) neu = true; }
            if (neu) runOnUiThread(() -> { if (!isFinishing()) load(); });
        }).start();
    }

    String neue(int n) { return getResources().getQuantityString(R.plurals.tickets_imported, n, n); }

    void load() { load(-1); }

    /** zeile = neue Auswahl, -1 = sie bleibt auf demselben Ticket. */
    void load(int zeile) {
        if (frage != null && zeile < 0) return;   // erst antworten; danach wird neu geladen
        passes.clear();
        File[] fs = dir().listFiles();
        if (fs != null) { Arrays.sort(fs); for (File f : fs) { Pass p = Pass.read(f); if (p != null) passes.add(p); } }
        if (gezeigt != null) for (Pass p : passes) if (p.file.equals(gezeigt.file)) gezeigt = p;   // dieselbe Karte, neu gelesen
        List<Pass> alte = new ArrayList<>();
        for (Pass p : passes) if (p.alt()) alte.add(p);
        if (alte.isEmpty()) aeltere = false;
        List<Pass> zeigen = new ArrayList<>(aeltere ? alte : passes);
        if (!aeltere) zeigen.removeAll(alte);
        // Kommende Reisen zuerst, die naechste oben; dann BahnCard und Tickets ohne Reisetag; zuletzt die gerade vergangenen
        final String heute = java.time.LocalDate.now().toString();
        if (aeltere) java.util.Collections.sort(zeigen, (a, b) -> (b.tag + b.zeit).compareTo(a.tag + a.zeit));
        else java.util.Collections.sort(zeigen, (a, b) -> {
            int x = rang(a, heute), y = rang(b, heute);
            return x != y ? x - y : x == 1 ? 0 : (x == 0 ? 1 : -1) * (a.tag + a.zeit).compareTo(b.tag + b.zeit);
        });
        List<Punkt.Item> it = new ArrayList<>();
        for (Pass p : zeigen) it.add(zeile(p));
        if (!aeltere && !alte.isEmpty()) it.add(new Punkt.Item(getString(R.string.older_tickets), null, AELTERE));
        if (passes.isEmpty()) it.add(new Punkt.Item(getString(R.string.no_tickets), getString(R.string.no_tickets_sub), null));
        if (!aeltere && Abholen.da(this)) it.add(new Punkt.Item(getString(R.string.fetch_tickets), null, HOLEN));
        boolean bahn = Abholen.da(this);
        for (Pass p : passes) bahn |= p.ausPdf || p.bahnCard();
        if (!aeltere && bahn) { // Nummer weiss darueber, damit man sie auch ablesen kann
            Punkt.Item b = new Punkt.Item(getString(R.string.call_db), null, ANRUFEN);
            b.ueber = Abholen.nummer(this);
            it.add(b);
        }
        // Die Auswahl bleibt auf demselben Ticket, auch wenn ein neues davor einsortiert wird
        Pass vorher = gewaehlt();
        int w = liste.selected();
        if (vorher != null) for (int i = 0; i < zeigen.size(); i++) if (zeigen.get(i).file.equals(vorher.file)) w = i;
        if (zeile >= 0) w = zeile;
        if (zeile == AUF_AELTERE) for (int i = 0; i < it.size(); i++) if (it.get(i).tag == AELTERE) w = i;
        liste.set(it, w);
    }

    static final int AUF_AELTERE = 9999;

    static final Object AELTERE = new Object();

    static int rang(Pass p, String heute) { return p.tag.isEmpty() ? 1 : p.bis.compareTo(heute) >= 0 ? 0 : 2; }

    /** Reise: Strecke als Zeile, Tag rechts; gewaehlt stehen Tag und Abfahrt weiss darueber (DESIGN.md, Regel 5). */
    Punkt.Item zeile(Pass p) {
        if (p.tag.isEmpty()) return new Punkt.Item(p.title, p.expired() ? getString(R.string.expired) : p.sub(this), p);
        Punkt.Item it = new Punkt.Item(p.title, null, p);
        java.util.Locale l = java.util.Locale.getDefault();
        java.time.LocalDate t = java.time.LocalDate.parse(p.tag);
        it.rechts = t.format(java.time.format.DateTimeFormatter.ofPattern(getString(R.string.day_pattern), l));
        it.ueber = t.format(java.time.format.DateTimeFormatter.ofPattern(getString(R.string.trip_pattern), l)) + (p.zeit.isEmpty() ? "" : "  " + p.zeit);
        org.json.JSONObject z = p.zuege.optJSONObject(0);
        if (z != null) it.ueber = platz(z).isEmpty() ? it.ueber + "  " + z.optString("zug") : it.rechts + " " + p.zeit + " " + platz(z); // knapp, sonst wird die Zeile gekuerzt
        return it;
    }

    /** „Wg. 34 Pl. 61“ oder leer. */
    String platz(org.json.JSONObject z) {
        String w = z.optString("wagen"), p = z.optString("platz");
        return ((w.isEmpty() ? "" : getString(R.string.coach, w)) + (p.isEmpty() ? "" : " " + getString(R.string.seat, p))).trim();
    }

    /** Die Fahrt Halt fuer Halt: Abfahrt, Zug (rechts Wagen und Platz), Ankunft; gewaehlt stehen Zeit und Gleis weiss darueber. */
    void fahrtZeigen(Pass p) {
        List<Punkt.Item> it = new ArrayList<>();
        String tag = "";
        for (int i = 0; i < p.zuege.length(); i++) {
            org.json.JSONObject z = p.zuege.optJSONObject(i);
            if (z == null) continue;
            String t = z.optString("tag");
            it.add(halt(z.optString("von"), z.optString("ab"), z.optString("gleisAb"), R.string.departs, t.equals(tag) ? "" : t));
            tag = t;
            Punkt.Item zug = new Punkt.Item(z.optString("zug").isEmpty() ? getString(R.string.train) : z.optString("zug"), null, null);
            String pl = platz(z);
            if (!pl.isEmpty()) { zug.rechts = pl; zug.ueber = pl; }
            it.add(zug);
            it.add(halt(z.optString("nach"), z.optString("an"), z.optString("gleisAn"), R.string.arrives, ""));
        }
        fahrt.set(it, 0);
        code.setVisibility(View.GONE);
        fahrt.setVisibility(View.VISIBLE);
    }

    Punkt.Item halt(String ort, String zeit, String gleis, int art, String tag) {
        Punkt.Item i = new Punkt.Item(ort, null, null);
        i.rechts = zeit;
        i.ueber = (tag.isEmpty() ? "" : java.time.LocalDate.parse(tag).format(java.time.format.DateTimeFormatter.ofPattern(getString(R.string.day_pattern), java.util.Locale.getDefault())) + " ")
            + getString(art, zeit) + (gleis.isEmpty() ? "" : " " + getString(R.string.platform, gleis));
        return i;
    }

    /** Die gueltige BahnCard (bei mehreren die am laengsten gueltige), oder null. */
    Pass bahnCard() {
        Pass b = null;
        for (Pass p : passes) if (p.bahnCard() && p.tag.isEmpty() && !p.expired() && (b == null || p.expires > b.expires)) b = p;
        return b;
    }

    /** Das gewaehlte Ticket, oder null (leere Liste, „Ältere Tickets“). */
    Pass gewaehlt() {
        Punkt.Item i = liste.current();
        return i != null && i.tag instanceof Pass ? (Pass) i.tag : null;
    }

    static final Object HOLEN = new Object(), ANRUFEN = new Object();
    boolean holt, angefragt; // angefragt: jemand wartet auf das Ergebnis und bekommt eine Meldung

    /** Tickets vom Server holen: beim Oeffnen hoechstens alle 15 Minuten und ohne Meldung, wenn nur das Netz fehlt. */
    void holen(boolean jetzt) {
        if (holt && jetzt) { angefragt = true; liste.status(getString(R.string.fetching_tickets)); }
        if (holt || !Abholen.da(this)) return;
        Abholen.planen(this);
        if (!jetzt && System.currentTimeMillis() - Abholen.sp(this).getLong("abruf", 0) < 15 * 60000L) return;
        holt = true; angefragt = jetzt;
        if (jetzt) liste.status(getString(R.string.fetching_tickets));
        new Thread(() -> {
            final int n = Abholen.holen(getApplicationContext());
            runOnUiThread(() -> {
                holt = false;
                if (isFinishing()) return;
                if (n > 0) load();
                if (n > 0) liste.status(neue(n));
                else if (angefragt) liste.status(getString(n == Abholen.NETZ ? R.string.common_no_connection : n == Abholen.POSTFACH ? R.string.mail_unavailable : R.string.no_new_tickets));
            });
        }).start();
    }

    void show(boolean c) {
        fahrt.setVisibility(View.GONE);
        code.setVisibility(c ? View.VISIBLE : View.GONE);
        liste.setVisibility(c ? View.GONE : View.VISIBLE);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = c ? 1f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE; // Lesegeraete brauchen Kontrast
        getWindow().setAttributes(lp);
        if (c) { getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); gezeigt = gewaehlt(); code.make(gezeigt); }
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (code.getVisibility() == View.VISIBLE) {
            if (vonBahn && (c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER)) { finish(); return true; }
            Pass t = gewaehlt();
            boolean fahrkarte = t != null && t.ausPdf && gezeigt == t;
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) { // Kontrolle: erst die Fahrkarte, dann die BahnCard
                Pass b = fahrkarte && !t.bahnCard() ? bahnCard() : null;
                if (b == null) show(false); else { gezeigt = b; code.make(b); }
                return true;
            }
            if (c == KeyEvent.KEYCODE_DPAD_UP && t != null && gezeigt != t) { gezeigt = t; code.make(t); return true; }
            if (c == KeyEvent.KEYCODE_DPAD_DOWN && fahrkarte && t.zuege.length() > 0) { fahrtZeigen(t); return true; }
            if (c == KeyEvent.KEYCODE_BACK) { if (t != null && t.ausPdf && gezeigt != t) { gezeigt = t; code.make(t); } else show(false); return true; }
            return super.onKeyDown(c, e);
        }
        if (fahrt.getVisibility() == View.VISIBLE) {
            if (c == KeyEvent.KEYCODE_DPAD_UP) fahrt.move(-1);
            else if (c == KeyEvent.KEYCODE_DPAD_DOWN) fahrt.move(1);
            else if (c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) show(true);
            else return super.onKeyDown(c, e);
            return true;
        }
        if (frage != null) {
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BACK: {
                    boolean weg = c != KeyEvent.KEYCODE_BACK && liste.selected() == 1 && frage.file.delete();
                    frage = null;
                    load(stelle);
                    if (weg) liste.status(getString(R.string.removed));
                    return true;
                }
                default: return super.onKeyDown(c, e);
            }
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (gewaehlt() != null) show(true);
                else if (liste.current() != null && liste.current().tag == AELTERE) { aeltere = true; load(0); }
                else if (liste.current() != null && liste.current().tag == HOLEN) holen(true);
                else if (liste.current() != null && liste.current().tag == ANRUFEN) { // zeigt die Nummer im Telefon, gewaehlt wird erst dort
                    if (!de.schlenstedt.mp02.ui.Apps.starte(this, new android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", Abholen.nummer(this).replace(" ", ""), null)), de.schlenstedt.mp02.ui.Apps.TELEFON)) liste.status(getString(R.string.no_phone_app));
                }
                return true;
            case KeyEvent.KEYCODE_0:
                if (gewaehlt() == null) return true;
                stelle = liste.selected();
                frage = gewaehlt();
                liste.fragen(getString(R.string.remove_q), null, null);
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (!aeltere) return super.onKeyDown(c, e);
                aeltere = false; load(AUF_AELTERE);
                return true;
            default: return super.onKeyDown(c, e);
        }
    }

    /** Code schwarz auf weiss, so gross wie moeglich; Titel klein darunter.
     *  Mit Androids Farbumkehr (Helfer: "Hell, umgekehrt") wird umgekehrt gezeichnet, damit auf dem Bildschirm
     *  trotzdem dunkle Striche auf hellem Grund stehen – Lesegeraete an der Sperre lesen umgekehrte Codes oft nicht. */
    final class CodeView extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bitmap bmp;
        String title = "", err = "";
        int dunkel = 0xff000000, hell = 0xffffffff;

        CodeView(Context c) { super(c); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        void make(Pass pass) {
            title = pass.title;
            err = "";
            bmp = null;
            boolean umgekehrt = false;
            try { umgekehrt = android.provider.Settings.Secure.getInt(getContentResolver(), "accessibility_display_inversion_enabled", 0) == 1; } catch (Exception ignored) { }
            dunkel = umgekehrt ? 0xffffffff : 0xff000000;
            hell = umgekehrt ? 0xff000000 : 0xffffffff;
            // Beim ersten Oeffnen ist die Ansicht noch nicht vermessen (Breite 0): dann Bildschirmmasse nehmen
            int W = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
            int H = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
            int size = Math.min(W, H); // volle Hoehe: grosse Kaestchen sind fuer Lesegeraete wichtiger als der Titel
            if (size <= 0) size = 210;
            try {
                BarcodeFormat f = Pass.art(pass.format);
                boolean striche = f != BarcodeFormat.AZTEC && f != BarcodeFormat.QR_CODE && f != BarcodeFormat.PDF_417;
                Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
                hints.put(EncodeHintType.CHARACTER_SET, pass.encoding);
                hints.put(EncodeHintType.MARGIN, 1);
                int w = f == BarcodeFormat.PDF_417 || striche ? W - 16 : size;
                int h = striche ? size / 2 : size;
                BitMatrix m = new MultiFormatWriter().encode(pass.message, f, w, h, hints);
                int mw = m.getWidth(), mh = m.getHeight();
                int[] px = new int[mw * mh];
                for (int y = 0; y < mh; y++)
                    for (int x = 0; x < mw; x++)
                        px[y * mw + x] = m.get(x, y) ? dunkel : hell;
                bmp = Bitmap.createBitmap(mw, mh, Bitmap.Config.RGB_565);
                bmp.setPixels(px, 0, mw, 0, 0, mw, mh);
            } catch (Exception ex) { err = getString(R.string.code_unreadable); }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(hell);
            float tz = 15 * Punkt.scale(getContext());
            boolean platz = bmp == null || bmp.getHeight() <= getHeight() - tz - 10; // Titel nur, wenn er den Code nicht verkleinert
            if (bmp != null) c.drawBitmap(bmp, (getWidth() - bmp.getWidth()) / 2f, platz ? 4 : (getHeight() - bmp.getHeight()) / 2f, null);
            p.setColor(dunkel);
            p.setTextSize(tz);
            String t = err.isEmpty() ? title : err;
            if (platz || !err.isEmpty()) c.drawText(Punkt.fit(p, t, getWidth() - 10), 5, getHeight() - 5, p);
        }
    }
}
