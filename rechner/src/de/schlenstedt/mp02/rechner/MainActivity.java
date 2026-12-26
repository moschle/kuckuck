package de.schlenstedt.mp02.rechner;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Rechner, nach Punkts eigenem Rechner gebaut (dort ausgemessen, siehe ABGLEICH.md):
 * die Rechnung steht rechtsbuendig und gross, darunter klein das Ergebnis, nach „=“ rueckt die Rechnung grau nach oben.
 * Darunter drei Zeilen: Loeschen, Hilfe, Beenden.
 * Tasten wie bei Punkt: Ziffern tippen · * wechselt durch + − × ÷ · # wechselt durch . ( ) % · Punkt-Taste rechnet aus ·
 * runter fuehrt zu Loeschen/Hilfe/Beenden · Zurueck loescht ein Zeichen.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final String OPS = "+−×÷", ZEICHEN = ".()%";
    String formel = "";       // laufende Rechnung
    boolean ergebnis;         // in der Rechnung steht gerade ein Ergebnis
    String letzte = "";       // Rechnung vor dem letzten „=“
    char zuletztTaste;        // '*' oder '#', solange dieselbe Taste weiter durchwechselt
    int zeile;                // 0 = Rechnung, 1 = Loeschen, 2 = Hilfe, 3 = Beenden
    boolean hilfe;
    Anzeige anzeige;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        anzeige = new Anzeige(this);
        setContentView(anzeige);
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); anzeige.invalidate(); }

    @Override protected boolean zurueckGehalten() { return zeile == 0 && !formel.isEmpty(); }   // gehalten: weiter loeschen

    /** Beim Tippen wirkt der Druck zugleich, der eine Meldung wegnimmt: keine Ziffer geht verloren. */
    @Override protected boolean meldungSchluckt(KeyEvent e, CharSequence m) { return false; }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (hilfe) { hilfe = false; anzeige.invalidate(); return true; }
        boolean fertig = ergebnis;
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_POUND || zeile == 0 && (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DEL)) ergebnis = false;
        char vorher = zuletztTaste; zuletztTaste = 0;
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
            zeile = 0;
            if (fertig) { formel = ""; letzte = ""; }   // wie Punkt: nach „=“ beginnt eine Ziffer neu, ein Rechenzeichen rechnet weiter
            formel += (char) ('0' + code - KeyEvent.KEYCODE_0);
        } else if (code == KeyEvent.KEYCODE_STAR) {
            zeile = 0; wechsle(OPS, vorher == '*'); zuletztTaste = '*';
        } else if (code == KeyEvent.KEYCODE_POUND) {
            zeile = 0;
            if (fertig) { davor = formel; formel = ""; }   // wie Punkt: Komma und Klammer beginnen neu, nur % rechnet mit dem Ergebnis weiter
            else if (vorher != '#') davor = "";
            wechsle(ZEICHEN, vorher == '#'); zuletztTaste = '#';
            if (!davor.isEmpty()) formel = formel.endsWith("%") ? davor + "%" : formel.substring(formel.length() - 1);
        } else if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (zeile < 3) zeile++;
        } else if (code == KeyEvent.KEYCODE_DPAD_UP) {
            if (zeile > 0) zeile--;
        } else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_CALL) {
            if (zeile == 0) gleich();
            else if (zeile == 1) { formel = ""; letzte = ""; zeile = 0; }
            else if (zeile == 2) hilfe = true;
            else { finish(); return true; }
        } else if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DEL) {
            if (zeile > 0) zeile = 0;
            else if (!formel.isEmpty()) formel = formel.substring(0, formel.length() - 1);
            else return super.onKeyDown(code, e);
        } else return super.onKeyDown(code, e);
        anzeige.invalidate();
        return true;
    }

    /** Dieselbe Taste noch einmal: das letzte Zeichen wird durch das naechste der Reihe ersetzt. */
    void wechsle(String reihe, boolean weiter) {
        int n = formel.length();
        int i = n > 0 ? reihe.indexOf(formel.charAt(n - 1)) : -1;
        if (weiter && i >= 0) formel = formel.substring(0, n - 1) + reihe.charAt((i + 1) % reihe.length());
        else if (reihe == OPS && i >= 0) formel = formel.substring(0, n - 1) + reihe.charAt((i + 1) % reihe.length());
        else formel += reihe.charAt(0);
    }

    void gleich() {
        String e = ergebnis(formel);
        if (durchNull) { Punkt.toast(this, getString(R.string.divide_by_zero)); return; }
        if (e == null || !hatRechnung(formel)) return;
        letzte = formel; formel = e; ergebnis = true;
    }

    static boolean hatRechnung(String f) {
        for (int i = 1; i < f.length(); i++) if (OPS.indexOf(f.charAt(i)) >= 0 && f.charAt(i - 1) != 'E' || f.charAt(i) == '%' || f.charAt(i) == '(') return true;
        return f.startsWith("(");
    }

    // ---------- Rechnen: Punkt vor Strich, Klammern, Prozent ----------
    String davor = "";   // das Ergebnis, solange # nach „=“ noch durchwechselt
    String s; int pos;
    boolean durchNull;

    String ergebnis(String f) {
        durchNull = false;
        if (f.isEmpty()) return null;
        try {
            s = f; pos = 0;
            BigDecimal v = summe();
            if (pos < s.length()) return null;
            v = v.round(new MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros();
            String t = v.toPlainString();
            if (t.length() > 16) t = v.toString().replace("E+", "E");
            return t.replace('-', '−');   // dasselbe Minus wie auf der Taste, damit man weiterrechnen kann
        } catch (Exception e) { return null; }
    }

    BigDecimal summe() {
        BigDecimal v = produkt();
        while (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '−')) {
            char o = s.charAt(pos++);
            int a = pos;
            BigDecimal r = produkt();
            // wie Punkt: „200+10%“ ist 220
            if (s.charAt(pos - 1) == '%' && s.substring(a, pos - 1).matches("[0-9.]+") && (pos == s.length() || "+−)".indexOf(s.charAt(pos)) >= 0)) r = v.multiply(r);
            v = o == '+' ? v.add(r) : v.subtract(r);
        }
        return v;
    }

    BigDecimal produkt() {
        BigDecimal v = teil();
        while (pos < s.length() && (s.charAt(pos) == '×' || s.charAt(pos) == '÷' || s.charAt(pos) == '(')) {
            char o = s.charAt(pos);
            if (o != '(') pos++;
            BigDecimal r = teil();
            if (o == '÷' && r.signum() == 0) { durchNull = true; throw new ArithmeticException(); }
            v = o == '÷' ? v.divide(r, 20, RoundingMode.HALF_UP) : v.multiply(r);
        }
        return v;
    }

    BigDecimal teil() {
        if (pos < s.length() && s.charAt(pos) == '−') { pos++; return teil().negate(); }
        BigDecimal v;
        if (pos < s.length() && s.charAt(pos) == '(') {
            pos++; v = summe();
            if (pos < s.length() && s.charAt(pos) == ')') pos++;
        } else {
            int a = pos;
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) pos++;
            if (pos > a && pos < s.length() && s.charAt(pos) == 'E') {   // sehr grosse und kleine Ergebnisse: 1E17
                pos++;
                if (pos < s.length() && s.charAt(pos) == '−') pos++;
                while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
            }
            v = new BigDecimal(s.substring(a, pos).replace('−', '-'));
        }
        while (pos < s.length() && s.charAt(pos) == '%') { pos++; v = v.movePointLeft(2); }
        return v;
    }

    // ---------- Anzeige: Masse von Punkts Rechner (320 breit) ----------
    class Anzeige extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;
        // Rechnung und Ergebnis in Punkts duenner Schrift (sans-serif-light = Noto Sans Display Light), Menue regulaer
        Typeface duenn = Punkt.FONT;
        Anzeige(Context c) { super(c); k = Punkt.scale(c); p.setTypeface(Punkt.FONT);
            try { duenn = Typeface.createFromAsset(c.getAssets(), "noto_sans_display_light.ttf"); } catch (Exception ignored) { } setFocusable(true); setFocusableInTouchMode(true); setDefaultFocusHighlightEnabled(false); }

        void rechts(Canvas c, String t, float rand, float y, float groesse, int farbe) {
            if (Punkt.de()) t = t.replace('.', ',');   // gerechnet wird mit Punkt, gezeigt wird das Komma
            p.setTextSize(groesse * k); p.setTypeface(duenn);
            float w = getWidth(), platz = w - rand * k - Punkt.FOCUS_X;
            while (t.length() > 1 && p.measureText(t) > platz) t = t.substring(1);   // zu lang: das Ende bleibt sichtbar
            float x = w - rand * k - p.measureText(t);
            for (int i = 0; i < t.length(); i++) {   // Rechenzeichen grau, wie bei Punkt
                String z = t.substring(i, i + 1);
                p.setColor(farbe == Punkt.FG && OPS.indexOf(z) >= 0 && i > 0 ? Punkt.DIM : farbe);
                c.drawText(z, x, y, p); x += p.measureText(z);
            }
            p.setTypeface(Punkt.FONT);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth();
            if (hilfe) {
                c.drawColor(0xff343434);
                p.setTextSize(Punkt.ROW_T * k); p.setColor(0x93ffffff);
                String[] z = getString(R.string.help_tips).split("\n");
                float y = 98 * k + Punkt.tiefer(this, k);
                for (String t : z) { t = t.trim(); c.drawText(t, (w - p.measureText(t)) / 2, y, p); y += 28 * k; }
                return;
            }
            c.drawColor(Punkt.BG);
            c.translate(0, Punkt.tiefer(this, k));   // andere Telefone: derselbe Aufbau, auf der Ankerlinie (MP02: 0)
            String[] zeilen = {getString(R.string.clear), getString(R.string.help), getString(R.string.quit)};
            if (zeile == 0) {
                if (!letzte.isEmpty()) rechts(c, letzte, 34, 74 * k, Punkt.ROW_T, Punkt.DIM);
                rechts(c, formel, 9, 114 * k, Punkt.FOCUS_T, Punkt.FG);
                String e = letzte.isEmpty() || hatRechnung(formel) ? ergebnis(formel) : null;
                if (e != null && hatRechnung(formel)) rechts(c, "=" + e, 7, 149 * k, Punkt.ROW_T, Punkt.FG);
                p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
                // MP02: Punkts Lagen (Hilfe/Beenden liegen unter dem Bildschirmrand). Andere Telefone: alle drei sichtbar,
                // daher als ruhige Liste im Zeilenraster (32) statt mit Punkts Luecke zwischen Loeschen und Hilfe
                float[] ys = Punkt.MP02 ? new float[]{205, 254, 286} : new float[]{149 + Punkt.ROW_H, 149 + 2 * Punkt.ROW_H, 149 + 3 * Punkt.ROW_H};
                for (int i = 0; i < 3; i++) c.drawText(zeilen[i], Punkt.ROW_X, ys[i] * k, p);
                return;
            }
            // Loeschen / Hilfe / Beenden: Auswahl gross auf Punkts Linie, die anderen grau darueber und darunter
            int f = zeile - 1;
            for (int i = 0; i < 3; i++) {
                if (i == f) { p.setTextSize(Punkt.FOCUS_T * k); p.setColor(Punkt.FG); c.drawText(zeilen[i], Punkt.FOCUS_X, 111 * k, p); continue; }
                float y = i < f ? (66 - (f - i - 1) * Punkt.ROW_H) * k : (160 + (i - f - 1) * Punkt.ROW_H) * k;
                p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
                c.drawText(zeilen[i], Punkt.ROW_X, y, p);
            }
        }
    }
}
