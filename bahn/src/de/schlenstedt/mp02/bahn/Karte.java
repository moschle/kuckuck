package de.schlenstedt.mp02.bahn;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Fahrkarte im eigenen Bild: nur der Code, so gross wie der Bildschirm, ringsum weiss. Wofuer er ist, zeigt Runter; Punkt wechselt zwischen Ticket und BahnCard. Dahinter steht der echte Code des
 * unveraenderten DB Navigators, sonst ist von ihm nichts zu sehen. Er zeigt ihn nur hochkant, das Telefon haelt man quer:
 * Der Text steht darum gedreht im Bild.
 */
class Karte extends FrameLayout {
    static int quer = -1;   // Drehung des Bildschirms, wenn unsere Startseite quer steht; -1 = noch nicht geholt, -2 = sie steht hochkant

    final Dienst dienst;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), frei = new Paint();
    final List<String> angaben = new ArrayList<>();
    Rect loch;            // Lage des Codes auf dem Bildschirm, null = laedt noch
    final Punkt.Liste haupt;
    boolean zeigtCode, gezeichnet;
    Punkt.Liste liste;    // Angaben der Fahrkarte, null = der Code steht da

    Karte(Dienst d, Punkt.Liste l) {
        super(d);
        dienst = d; haupt = l;
        haupt.setFocusable(false); haupt.setBackgroundColor(Punkt.BG); addView(haupt);
        setWillNotDraw(false); setClipChildren(false);
        setFocusable(true); setFocusableInTouchMode(true); setDefaultFocusHighlightEnabled(false);
        frei.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        p.setTypeface(Punkt.FONT);
    }

    static int drehung(Context c) { return ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation(); }
    static int geholt(Context c) { if (quer == -1) quer = c.getSharedPreferences("bahn", 0).getInt("quer", -2); return quer; }
    /** Von der Startseite, sobald sie liegt. Ein Telefon, das man hochkant haelt, dreht nichts. */
    static void merken(Context c, boolean liegt) {
        int r = liegt ? drehung(c) : geholt(c);
        if (r == geholt(c)) return;
        quer = r; c.getSharedPreferences("bahn", 0).edit().putInt("quer", r).apply();
    }
    void zeigeCode(boolean an) {
        if (an == zeigtCode) return;
        zeigtCode = an; if (!an) { zeigeAngaben(false); code(null); }
        haupt.setVisibility(an ? INVISIBLE : VISIBLE); requestFocus(); invalidate();
    }
    boolean gedreht() { return getMeasuredWidth() < getMeasuredHeight() && geholt(getContext()) >= 0; }
    /** Um wie viel Grad der Text gedreht stehen muss, damit er so steht wie in unseren Listen. */
    int winkel() {
        if (!gedreht()) return 0;
        int g = ((quer - drehung(getContext())) * 90 % 360 + 360) % 360;
        return g > 180 ? g - 360 : g;
    }

    void code(Rect r) { if (r == null ? loch == null : r.equals(loch)) return; loch = r == null ? null : new Rect(r); if (r == null) dienst.klein(); invalidate(); }

    android.widget.TextView hinweis;
    final Runnable still = () -> { if (hinweis != null) removeView(hinweis); hinweis = null; };
    /** Hinweis ueber den ganzen Bildschirm, wie Punkt.toast. */
    void sage(String s) {
        removeCallbacks(still); still.run();
        float k = Punkt.scale(getContext());
        hinweis = new android.widget.TextView(getContext());
        hinweis.setText(s); hinweis.setTextColor(Punkt.FG); hinweis.setBackgroundColor(Punkt.BG); hinweis.setTypeface(Punkt.FONT);
        hinweis.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 24 * k); hinweis.setGravity(android.view.Gravity.CENTER);
        hinweis.setPadding((int) (30 * k), 0, (int) (30 * k), 0);
        addView(hinweis); postDelayed(still, 2000);
    }

    void zeigeAngaben(boolean an) {
        if (an == (liste != null) || an && angaben.isEmpty()) return;
        if (!an) { removeView(liste); liste = null; requestFocus(); invalidate(); if (loch != null) dienst.gross(loch); return; }
        dienst.klein(); dienst.lupeAus.run();   // gleich, sonst stuenden die Angaben kurz vergroessert da
        liste = new Punkt.Liste(getContext()); liste.setFocusable(false); liste.setBackgroundColor(Punkt.BG);
        List<Punkt.Item> it = new ArrayList<>(); for (String s : angaben) it.add(new Punkt.Item(s));
        liste.set(it, 0); addView(liste); requestFocus(); invalidate();
    }

    @Override protected void onMeasure(int bw, int bh) {
        int b = MeasureSpec.getSize(bw), t = MeasureSpec.getSize(bh); setMeasuredDimension(b, t);
        boolean g = gedreht(); int m = MeasureSpec.EXACTLY;
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(g ? t : b, m), MeasureSpec.makeMeasureSpec(g ? b : t, m));
    }
    @Override protected void onLayout(boolean neu, int l, int t, int r, int b) {
        int w = r - l, h = b - t, kb = gedreht() ? h : w, kh = gedreht() ? w : h, x = (w - kb) / 2, y = (h - kh) / 2;
        for (int i = 0; i < getChildCount(); i++) { android.view.View v = getChildAt(i); v.layout(x, y, x + kb, y + kh); v.setPivotX(kb / 2f); v.setPivotY(kh / 2f); v.setRotation(winkel()); }
    }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG, PorterDuff.Mode.SRC); gezeichnet = true;
        if (!zeigtCode) return;
        float k = Punkt.scale(getContext());
        if (loch == null || liste != null) {
            if (liste == null) { Punkt.puls(c, p, getWidth() / 2f, getHeight() / 2f, k); postInvalidateDelayed(50); }
            return;
        }
        // Ringsum weiss: Der Code bekommt den ganzen Bildschirm, und das Lesegeraet regelt die Helligkeit nach dem Umfeld
        c.drawColor(0xffffffff, PorterDuff.Mode.SRC); c.drawRect(loch, frei);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int c = e.getKeyCode();
        if (c != KeyEvent.KEYCODE_BACK && c != KeyEvent.KEYCODE_DPAD_UP && c != KeyEvent.KEYCODE_DPAD_DOWN && c != KeyEvent.KEYCODE_DPAD_CENTER && c != KeyEvent.KEYCODE_ENTER) return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0 && c != KeyEvent.KEYCODE_DPAD_UP && c != KeyEvent.KEYCODE_DPAD_DOWN) return true;
        if (!zeigtCode) return dienst.taste(c, e);
        if (liste != null) {
            if (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN) liste.move(c == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
            else zeigeAngaben(false);
        } else if (c == KeyEvent.KEYCODE_BACK) dienst.karteZurueck();
        else if (loch != null && (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN || !dienst.wechseln())) zeigeAngaben(true);   // Punkt: Ticket und BahnCard im Wechsel
        return true;
    }
}
