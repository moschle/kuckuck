package de.schlenstedt.mp02.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/**
 * Fuer Nachrichten und Chat: Gespraech als Sprechblasen wie im Original (MessageListAdapter, shape_left/right_text_*): empfangen links, gesendet rechts,
 * beide nur als Umriss 1 px mit einer spitzen Ecke oben aussen. Die gewaehlte Nachricht ist gross (24), weiss und ganz zu lesen;
 * die uebrigen stehen klein (16), grau und auf zwei Zeilen gekuerzt da. Beim Weitergehen waechst die neue in 270 ms.
 * Eine Nachricht, die nicht auf den Bildschirm passt, wird seitenweise gelesen (2 Zeilen bleiben stehen).
 */
public final class Faden extends View {
    public static final class B {
        public final long id; public final String text, kopf; public final boolean ich; public final int typ;
        final List<String> zeilen = new ArrayList<>();
        public String eid = "", art = "text"; public boolean medium;   // Chat: Matrix-Event, Art (text, voice, image, …), Anhang vorhanden
        public String wann;   // Datum fuer die Leseseite, auch wenn es im Verlauf nicht noch einmal steht
        float y, h, bw; // Lage im Inhalt, Breite der Blase
        float g; // 0 = klein, 1 = gewaehlt und gross
        public B(long id, String text, String kopf, boolean ich, int typ) { this.id = id; this.text = text; this.kopf = wann = kopf; this.ich = ich; this.typ = typ; }
    }

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF r = new RectF();
    final float k;
    public final List<B> b = new ArrayList<>();
    public String titel = "";
    public int fokus = -1, breite = -1, start = -1; // start: zu Beginn gewaehlte Nachricht
    public float oben, gesamt;
    public boolean aktiv = true;   // false: das Schreibfeld ist dran, dann stehen alle Nachrichten klein da und das Ende ist zu sehen
    final Path weg = new Path();
    public ValueAnimator lauf;

    public Faden(Context c) { super(c); k = Punkt.scale(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

    public float zh() { return zh(1); }
    float zh(float g) { return groesse(g) * 1.15f; }
    float groesse(float g) { return (16 + 8 * g) * k; }

    /** Neuer Inhalt; start = Nachricht, die zuerst gewaehlt ist (-1 = die letzte). */
    public void set(String titel, List<B> l, int start) {
        this.titel = titel;
        b.clear(); b.addAll(l);
        this.start = start < 0 ? b.size() - 1 : start;
        breite = fokus = -1;
        if (lauf != null) lauf.cancel();
        invalidate();
    }

    public void aktiv(boolean an) {
        if (aktiv == an) return;
        aktiv = an;
        fertig();
        start = b.size() - 1;   // aus dem Feld geht es zur juengsten Nachricht
        breite = -1;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { breite = -1; }   // das Feld waechst mit dem Text

    public B gewaehlt() { return fokus >= 0 && fokus < b.size() ? b.get(fokus) : null; }

    /** Zeilen und Masse einer Nachricht fuer ihren Stand g; nur die gewaehlte zeigt mehr als zwei Zeilen. */
    void setzen(B x, boolean ganz) {
        p.setTextSize(groesse(x.g));
        float innen = breite - 5 * k - (82 - 52 * x.g) * k - rechts(x) - 10 * k;
        x.zeilen.clear();
        wrap(p, x.text, innen, x.zeilen);
        if (!ganz && x.zeilen.size() > 2) {
            String z = x.zeilen.get(1);
            while (!z.isEmpty() && p.measureText(z + "…") > innen) z = z.substring(0, z.length() - 1);
            while (x.zeilen.size() > 1) x.zeilen.remove(x.zeilen.size() - 1);
            x.zeilen.add(z.trim() + "…");
        }
        float tw = 0;
        for (String z : x.zeilen) tw = Math.max(tw, p.measureText(z));
        x.bw = tw + 10 * k + rechts(x);
        x.h = kopfH(x) + x.zeilen.size() * zh(x.g) + (8 - 5 * x.g) * k;
    }

    /** Innenabstand rechts: klein 17 (empfangen) bzw. 15, gross 10. */
    float rechts(B x) { float n = x.ich ? 15 : 17; return (n + (10 - n) * x.g) * k; }

    /** Platz fuer das Datum; ohne Datum (gleiche Minute wie davor) steht die Blase dicht unter der vorigen. */
    float kopfH(B x) { return (x.kopf.isEmpty() ? 2 : 20) * k; }

    void stapeln() {
        float y = 34 * k;
        for (B x : b) { x.y = y; y += x.h + 8 * k; }
        gesamt = y;
    }

    void anordnen() {
        breite = getWidth();
        if (fokus < 0 || start >= 0) fokus = start;
        start = -1;
        for (int i = 0; i < b.size(); i++) { B x = b.get(i); boolean f = aktiv && i == fokus; x.g = f ? 1 : 0; setzen(x, f); }
        stapeln();
        if (aktiv) zeigen(1); else { oben = gesamt - getHeight(); klemmen(); }
    }

    /** Die gewaehlte Nachricht in den Blick: passt sie nicht, dann beim Runtergehen ihr Anfang, beim Hochgehen ihr Ende. */
    void zeigen(int d) {
        if (fokus >= 0) {
            B f = b.get(fokus);
            float hh = getHeight();
            if (f.h > hh) oben = d > 0 ? f.y - 4 * k : f.y + f.h - hh + 8 * k;
            else if (f.y + f.h + 8 * k > oben + hh) oben = f.y + f.h - hh + 8 * k;
            else if (f.y - 4 * k < oben) oben = f.y - 4 * k;
        }
        klemmen();
    }

    /** Nur einen laufenden Wechsel beenden: end() auf einem fertigen spielt ihn noch einmal ab und setzt die Seite zurueck. */
    void fertig() { if (lauf != null && lauf.isStarted()) lauf.end(); }

    void wechseln(final int neu, final int d) {
        fertig();
        final B alt = b.get(fokus), x = b.get(neu);
        fokus = neu;
        lauf = ValueAnimator.ofFloat(0f, 1f);
        lauf.setDuration(270);
        lauf.addUpdateListener(a -> {
            float s = (float) a.getAnimatedValue();
            alt.g = 1 - s; x.g = s;
            setzen(alt, false); setzen(x, true);
            stapeln(); zeigen(d);
            invalidate();
        });
        lauf.start();
    }

    public static void wrap(Paint p, String s, float w, List<String> out) {
        for (String para : (s == null ? "" : s).split("\n", -1)) {
            if (para.isEmpty()) { out.add(""); continue; }
            boolean vonRechts = Richtung.vonRechts(para);
            while (!para.isEmpty()) {
                int n = p.breakText(para, true, w, null);
                if (n < para.length()) { int sp = para.lastIndexOf(' ', n); if (sp > 0) n = sp + 1; }
                if (n <= 0) n = 1;
                out.add(Richtung.zeile(para.substring(0, n).trim(), vonRechts));
                para = para.substring(n);
            }
        }
    }

    void klemmen() { oben = Math.max(0, Math.min(oben, Math.max(0, gesamt - getHeight()))); }

    /** d = +1 runter, -1 hoch; false am Ende (unten: weiter zum Schreibfeld). */
    public boolean bewegen(int d) {
        if (b.isEmpty() || fokus < 0) return false;
        float hh = getHeight(), seite = hh - 2 * zh();
        fertig();
        B f = b.get(fokus);
        if (d > 0) {
            if (f.y + f.h > oben + hh) oben = Math.min(oben + seite, f.y + f.h - hh + 8 * k);
            else if (fokus < b.size() - 1) { wechseln(fokus + 1, d); return true; }
            else return false;
        } else {
            if (f.y < oben) oben = Math.max(oben - seite, f.y - 4 * k);
            else if (fokus > 0) { wechseln(fokus - 1, d); return true; }
            else { if (oben > 0) { oben = 0; invalidate(); return true; } return false; }
        }
        klemmen();
        invalidate();
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        if (getWidth() != breite) anordnen();
        float w = getWidth();
        p.setTextSize(16 * k); p.setColor(Punkt.DIM);
        c.drawText(Punkt.fit(p, titel, w - 10), Punkt.FOCUS_X, 22 * k - oben, p);
        for (int i = 0; i < b.size(); i++) {
            B x = b.get(i);
            float y = x.y - oben;
            if (y + x.h < 0 || y > getHeight()) continue;
            boolean f = aktiv && i == fokus;
            p.setTextSize(16 * k); p.setColor(f ? Punkt.FG : Punkt.DIM);
            float dw = p.measureText(x.kopf);
            c.drawText(x.kopf, x.ich ? w - 5 * k - 11 * k - dw : 5 * k + 11 * k, y + 15 * k, p);
            p.setTextSize(groesse(x.g));
            float bx = x.ich ? w - 5 * k - x.bw : 5 * k, e = 12 * k;
            r.set(bx, y + kopfH(x), bx + x.bw, y + x.h);
            weg.reset();
            weg.addRoundRect(r, x.ich ? new float[]{e, e, 0, 0, e, e, e, e} : new float[]{0, 0, e, e, e, e, e, e}, Path.Direction.CW);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, k));
            c.drawPath(weg, p);
            p.setStyle(Paint.Style.FILL);
            float zh = zh(x.g), ty = y + kopfH(x) + (4 - 2 * x.g) * k + zh * 0.8f;
            for (String z : x.zeilen) { c.drawText(z, Richtung.x(p, z, bx + 10 * k, bx + x.bw - rechts(x)), ty, p); ty += zh; }
        }
    }
}
