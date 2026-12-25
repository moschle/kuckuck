package de.schlenstedt.mp02.telefon;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import de.schlenstedt.mp02.ui.Lautstaerke;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Waehlfeld und Anruf, nach Punkts Telefon gebaut (dort ausgemessen und im Simulator daneben gelegt, siehe ABGLEICH.md).
 *
 * Waehlfeld: Nummer 40 gross auf Grundlinie 72, darunter die Handlungen als graue Zeilen (ab 107, Schritt 33).
 *   Mit „runter“ wird die Nummer zur grauen Zeile und die gewaehlte Handlung steht gross auf Grundlinie 116.
 * Anruf: Zustandszeile (Pfeil, „Eingehender Anruf“, rechts die Dauer) auf Grundlinie 72, Name oder Nummer gross auf 116,
 *   ganz unten grau die erste Handlung (mehr passt nicht, wie auf Punkts Fotos). Nach „runter“ sind Name und Dauer die erste
 *   graue Zeile einer gewoehnlichen Liste und die gewaehlte Handlung steht gross (SimInCallAdapter).
 * Keine Fusszeilen, keine Kleinschrift.
 */
final class Tafel extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float k;
    String gross = "", klein, zustand, links, rechts, meldung, zweit; // Anruf: links = Name/Nummer, rechts = Dauer, meldung ersetzt kurz den Zustand
    String leer; // Platzhalter, wenn gross leer ist
    int pfeil;   // Anruf: 1 = eingehend, 2 = ausgehend, 0 = keiner
    /** Anzeigetext je Auswahlpunkt: die Punkte selbst sind feste (deutsche) Schluessel, gezeigt wird die Uebersetzung. */
    final java.util.Map<String, String> namen = new java.util.HashMap<>();
    String name(String s) { String n = namen.get(s); return n == null ? s : n; }
    final List<String> punkte = new ArrayList<>();
    int sel = -1;
    int marke = -1; // Waehlfeld: Schreibmarke in der Nummer (-1 = keine)
    boolean grossOben = true; // true: Waehlfeld · false: Anruf
    boolean toene;   // Anruf: links ist die Nummer mit den gesendeten Tastentoenen
    private float shift; // Bewegung beim Schritt, laeuft gegen 0 (positiv: kommt von unten)
    private android.animation.ValueAnimator lauf;

    static final float ZUSTAND = 72, FOKUS = 116, DRUEBER = 63, DRUNTER = 152, SCHRITT = 33;

    Tafel(Context c) { super(c); k = Punkt.scale(c); p.setTypeface(Punkt.FONT); setFocusable(true); setDefaultFocusHighlightEnabled(false); }

    void punkte(List<String> l, int s) {
        punkte.clear(); punkte.addAll(l); sel = Math.min(s, punkte.size() - 1); invalidate();
    }

    /** Auswahl bewegen; von der grossen Zeile (-1) nach unten in die Auswahl und zurueck. */
    boolean bewege(int d, boolean grossWaehlbar) {
        int n = Math.max(grossWaehlbar ? -1 : 0, Math.min(punkte.size() - 1, sel + d));
        if (n == sel) return false;
        sel = n;
        {
            if (lauf != null) lauf.cancel();
            lauf = android.animation.ValueAnimator.ofFloat(sel < 0 || d > 0 ? 1 : -1, 0);
            lauf.setDuration(sel < 0 ? 270 : 300);
            lauf.setInterpolator(new android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f));
            lauf.addUpdateListener(a -> { shift = (float) a.getAnimatedValue(); invalidate(); });
            lauf.start();
        }
        invalidate(); return true;
    }
    String gewaehlt() { return sel >= 0 && sel < punkte.size() ? punkte.get(sel) : null; }

    private float text(Canvas c, String s, float x, float y, float size, int farbe, float breite) {
        p.setTextSize(size); p.setColor(farbe);
        s = Punkt.fit(p, s, breite);
        c.drawText(s, x, y, p);
        return p.measureText(s);
    }

    private final de.schlenstedt.mp02.ui.Lauftext lang = new de.schlenstedt.mp02.ui.Lauftext();

    /** Grosse Zeile in 40: Namen und Handlungen laufen durch, wenn sie zu lang sind. Nur Nummern werden kleiner und vorn gekuerzt, das Ende bleibt sichtbar. */
    private void grosseZeile(Canvas c, String s, float y, int farbe, boolean nummer) {
        float g = Punkt.FOCUS_T * k, platz = getWidth() - 2 * Punkt.FOCUS_X;
        p.setTextSize(g);
        if (!nummer) { p.setColor(farbe); lang.zeichne(c, p, s, Punkt.FOCUS_X, y, platz, k, isShown() && getWindowVisibility() == VISIBLE, this, neuZeichnen); return; }
        while (g > 28 * k && p.measureText(s) > platz) { g -= 2; p.setTextSize(g); }
        if (nummer && p.measureText(s) > platz) {
            while (s.length() > 1 && p.measureText("…" + s) > platz) s = s.substring(1);
            s = "…" + s;
        }
        text(c, s, Punkt.FOCUS_X, y, g, farbe, platz);
        if (nummer && marke >= 0 && marke <= s.length() && !s.startsWith("…") && grossOben && sel < 0) { // wie Punkt: blinkende Schreibmarke
            if ((android.os.SystemClock.uptimeMillis() / 500) % 2 == 0) {
                float x = Punkt.FOCUS_X + p.measureText(s, 0, marke) + 1 * k;
                p.setColor(farbe); c.drawRect(x, y - 30 * k, x + 1.5f * k, y + 4 * k, p);
            }
            postInvalidateDelayed(500);
        }
    }

    private final Runnable neuZeichnen = this::invalidate;

    private void zeile(Canvas c, String s, float y) {
        if (y - Punkt.ROW_T * k > getHeight() || y < 0) return;
        text(c, s, Punkt.ROW_X, y, Punkt.ROW_T * k, Punkt.DIM, getWidth() - Punkt.ROW_X - 6);
    }

    /** Liste um die grosse Zeile auf Grundlinie FOKUS: zeilen[f] gross, die anderen grau darueber und darunter. */
    private void liste(Canvas c, List<String> zeilen, int f, float obenFrei) {
        for (int i = 0; i < zeilen.size(); i++) {
            if (i == f) { grosseZeile(c, zeilen.get(i), FOKUS * k, Punkt.FG, false); continue; }
            float y = i < f ? (DRUEBER - (f - i - 1) * SCHRITT) * k : (DRUNTER + (i - f - 1) * SCHRITT) * k;
            if (i < f && y - Punkt.ROW_T * k < obenFrei * k) continue;
            zeile(c, zeilen.get(i), y);
        }
    }

    /** Punkts Lautstaerke-Bildschirm im Gespraech (SimDialer volume_layout): >= 0 zeigt diese Zahl. */
    int laut = -1;

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        float w = getWidth();
        if (laut >= 0) {
            Lautstaerke.zeichne(c, this, p, k, laut, true);
            return;
        }
        c.translate(0, Punkt.tiefer(this, k));   // andere Telefone: derselbe Aufbau, auf der Ankerlinie (MP02: 0)
        List<String> z = new ArrayList<>();
        if (grossOben) {
            // ---------- Waehlfeld ----------
            if (sel < 0) {
                if (gross.isEmpty()) {   // wie Punkt: leeres Feld zeigt nur die Schreibmarke, keinen Hinweis
                    if ((android.os.SystemClock.uptimeMillis() / 500) % 2 == 0) { p.setColor(Punkt.FG); c.drawRect(Punkt.FOCUS_X * k + 2 * k, ZUSTAND * k - 30 * k, Punkt.FOCUS_X * k + 3.5f * k, ZUSTAND * k + 4 * k, p); }
                    postInvalidateDelayed(500);
                }
                else grosseZeile(c, gross, ZUSTAND * k, Punkt.FG, true);
                if (klein != null && !klein.isEmpty()) zeile(c, klein, 34 * k);
                for (int i = 0; i < punkte.size(); i++) zeile(c, name(punkte.get(i)), (107 + i * SCHRITT) * k);
                return;
            }
            if (!gross.isEmpty()) z.add(gross);
            for (String s : punkte) z.add(name(s));
            c.save(); c.translate(0, shift * SCHRITT * k);
            liste(c, z, sel + (gross.isEmpty() ? 0 : 1), 0);
            c.restore();
            return;
        }
        // ---------- Anruf ----------
        String wer = links != null ? links : "";
        float rw = 0;
        if (rechts != null) { p.setTextSize(Punkt.ROW_T * k); rw = p.measureText(rechts); }
        float hin = sel < 0 ? shift : sel == 0 && shift > 0 ? 1 - shift : 1;   // 0 = der Name ist gewaehlt, 1 = in der Liste
        if (hin < 1) {   // Zustandszeile: faehrt beim Wechsel in die Liste nach oben weg
            c.save(); c.translate(0, -ZUSTAND * k * hin);
            String zs = meldung != null && !meldung.isEmpty() ? meldung : zustand;
            float x = Punkt.FOCUS_X;
            if (pfeil != 0) { p.setColor(Punkt.FG); Punkt.pfeil(c, p, x + 2 * k, ZUSTAND * k - 2 * k, 14 * k, k, pfeil); x = Punkt.ROW_X; }
            if (rechts != null) text(c, rechts, w - rw - 4 * k, ZUSTAND * k, Punkt.ROW_T * k, Punkt.FG, rw + 1);
            if (zs != null) text(c, zs, x, ZUSTAND * k, Punkt.ROW_T * k, Punkt.FG, w - x - rw - 12 * k);
            c.restore();
        }
        if (sel < 0) {
            c.save(); c.translate(0, -shift * SCHRITT * k);
            p.setTextSize(Punkt.FOCUS_T * k);
            boolean zwei = toene && p.measureText(wer) > w - 2 * Punkt.FOCUS_X;
            if (zwei) {   // Nummer mit den gesendeten Toenen: zwei Zeilen, das Ende bleibt sichtbar
                float platz = w - 2 * Punkt.FOCUS_X;
                int n = p.breakText(wer, true, platz, null);
                String rest = wer.substring(n);
                while (p.measureText(rest) > platz) { wer = wer.substring(1); n = p.breakText(wer, true, platz, null); rest = wer.substring(n); }
                text(c, wer.substring(0, n), Punkt.FOCUS_X, FOKUS * k, Punkt.FOCUS_T * k, Punkt.FG, platz + 1);
                text(c, rest, Punkt.FOCUS_X, (FOKUS + 40) * k, Punkt.FOCUS_T * k, Punkt.FG, platz + 1);
            } else grosseZeile(c, wer, FOKUS * k, Punkt.FG, !wer.matches(".*\\p{L}.*"));   // Nummern vorn kuerzen, Namen hinten
            if (zweit != null && !zwei) text(c, zweit, Punkt.ROW_X, DRUNTER * k, Punkt.ROW_T * k, Punkt.DIM, w - Punkt.ROW_X - 5 * k);   // der andere Anruf
            c.restore();
            // die Namenszeile ist im Original 121 hoch: darunter ist nur die erste Handlung zu sehen
            if (!punkte.isEmpty()) text(c, name(punkte.get(0)), Punkt.ROW_X, (224 - shift * (224 - DRUNTER)) * k, Punkt.ROW_T * k, Punkt.DIM, w - Punkt.ROW_X - 5 * k);
            return;
        }
        // In der Liste: Name und Dauer sind ihre erste, graue Zeile; die gewaehlte Handlung steht gross
        c.save(); c.translate(0, shift * SCHRITT * k);
        float y = (DRUEBER - sel * SCHRITT) * k;
        if (y > 0) {
            if (rechts != null) text(c, rechts, w - rw - 5 * k, y, Punkt.ROW_T * k, Punkt.DIM, rw + 1);
            else if (pfeil != 0) { p.setColor(Punkt.DIM); Punkt.pfeil(c, p, Punkt.FOCUS_X + 2 * k, y - 2 * k, 14 * k, k, pfeil); }
            text(c, wer, Punkt.ROW_X, y, Punkt.ROW_T * k, Punkt.DIM, w - Punkt.ROW_X - rw - 12 * k);
        }
        for (String t : punkte) z.add(name(t));
        liste(c, z, sel, 0);
        c.restore();
    }
}
