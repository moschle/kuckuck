package de.schlenstedt.mp02.kontakte;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.KeyEvent;
import android.view.View;
import java.util.Locale;
import de.schlenstedt.mp02.ui.Punkt;

/**
 * Suchzeile wie Punkts Suche in den Kontakten: grosse Schrift an der Stelle der Auswahl, blasser Hinweis, Schreibmarke.
 * Buchstaben durch Mehrfachdruck (2 = a, b, c), lange druecken = Ziffer, # = Ziffern an/aus. Das macht die Zeile selbst,
 * ohne Tastatur-App: so geht der erste Druck aus der Kontaktliste nicht verloren, und keine Worterkennung raet bei Namen.
 */
final class Suchfeld extends View {
    private static final String[] TASTEN = {" 0", ".-+@&'1", "abcä2", "def3", "ghi4", "jkl5", "mnoö6", "pqrsß7", "tuvü8", "wxyz9"};
    private static final long WEITER_MS = 1000;
    private final StringBuilder text = new StringBuilder();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable geaendert;
    private final Runnable fest = () -> { taste = -1; invalidate(); };
    private int taste = -1, stelle;   // letzte Taste, solange derselbe Buchstabe noch weitergeschaltet werden kann
    private boolean ziffern;
    String hinweis = "";

    Suchfeld(Context c, Runnable geaendert) {
        super(c);
        this.geaendert = geaendert;
        p.setTypeface(Punkt.FONT);
    }

    String text() { return text.toString(); }

    void leeren() { text.setLength(0); ziffern = false; removeCallbacks(fest); fest.run(); }

    /** Eine Zifferntaste; wiederholt = sie wird gehalten (macht aus dem Buchstaben die Ziffer). */
    void taste(int kc, int wiederholt) {
        int d = kc - KeyEvent.KEYCODE_0;
        removeCallbacks(fest);
        if (wiederholt > 0) {
            if (wiederholt > 1 || ziffern || text.length() == 0) return;
            text.setCharAt(text.length() - 1, (char) ('0' + d));
            taste = -1;
        } else if (ziffern) {
            text.append((char) ('0' + d));
        } else {
            boolean weiter = taste == d && text.length() > 0;
            stelle = weiter ? (stelle + 1) % TASTEN[d].length() : 0;
            if (weiter) text.setLength(text.length() - 1);
            boolean gross = text.length() == 0 || text.charAt(text.length() - 1) == ' ';
            char z = TASTEN[d].charAt(stelle);
            text.append(gross && z != 'ß' ? String.valueOf(z).toUpperCase(Locale.ROOT) : String.valueOf(z));
            taste = d;
            postDelayed(fest, WEITER_MS);
        }
        invalidate();
        geaendert.run();
    }

    void umschalten() { ziffern = !ziffern; removeCallbacks(fest); fest.run(); }

    /** Letztes Zeichen loeschen (alles = die ganze Zeile); false, wenn nichts da war. */
    boolean loeschen(boolean alles) {
        if (text.length() == 0) return false;
        text.setLength(alles ? 0 : text.length() - 1);
        removeCallbacks(fest); fest.run();
        geaendert.run();
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        float k = Punkt.scale(getContext()), x = Punkt.FOCUS_X * k, y = getHeight() * 0.74f, rechts = getWidth() - 10 * k;
        if (ziffern) {
            p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
            rechts -= p.measureText("123");
            c.drawText("123", rechts, y, p);
            rechts -= 10 * k;
        }
        p.setTextSize(Punkt.FOCUS_T * k);
        String s = text.toString();
        float b = p.measureText(s), marke = x + b + 2 * k;
        if (s.isEmpty()) {
            p.setColor(Punkt.FAINT);
            c.drawText(hinweis, x + 6 * k, y, p);
        } else {
            float weg = Math.max(0, marke + 3 * k - rechts);   // zu lang: das Ende bleibt sichtbar
            c.save(); c.clipRect(x, 0, rechts, getHeight());
            p.setColor(Punkt.FG);
            c.drawText(s, x - weg, y, p);
            if (taste >= 0) {   // dieser Buchstabe laesst sich noch weiterschalten
                float a = p.measureText(s, 0, s.length() - 1);
                c.drawRect(x + a - weg, y + 5 * k, x + b - weg, y + 7 * k, p);
            }
            c.restore();
            marke -= weg;
        }
        p.setColor(Punkt.FG);
        c.drawRect(marke, y - 30 * k, marke + 2 * k, y + 4 * k, p);
    }
}
