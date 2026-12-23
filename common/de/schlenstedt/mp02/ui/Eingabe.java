package de.schlenstedt.mp02.ui;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.text.InputType;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import java.util.ArrayDeque;

/** Eingabezeile im Punkt-Stil (wie Punkts Suchfeld und „Notiz schreiben“): weisse Schrift, keine Linie, Hinweis blass, Tastatur TT9. */
public final class Eingabe extends EditText {
    private String modus;
    private final Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int rechtsVorher;

    public Eingabe(Context c, String hint) {
        super(c);
        setSingleLine(true);
        setTypeface(Punkt.FONT);
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * Punkt.scale(c));
        setTextColor(Punkt.FG);
        setHintTextColor(Punkt.FAINT);
        setHint(hint);
        setBackground(null);   // Punkt zieht unter Eingabezeilen keine Linie (Suchfeld, Nummer hinzufuegen, Notiz)
        setDefaultFocusHighlightEnabled(false);
        setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        setImeOptions(EditorInfo.IME_ACTION_DONE);
        mp.setTypeface(Punkt.FONT);
    }

    /** Grosse Eingabezeile an der Stelle der Auswahl (40, ab x 5, fuer ein Feld 56 hoch), wie Punkts „Nummer hinzufuegen“ und „Suchen“. */
    public Eingabe gross() {
        float k = Punkt.scale(getContext());
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.FOCUS_T * k);
        setIncludeFontPadding(false);
        setPadding((int) (Punkt.FOCUS_X * k), 0, (int) (5 * k), 0);
        return this;
    }

    /**
     * Legt die (grosse) Eingabezeile genau auf die Auswahl der Liste: gleiche Hoehe (56) und Ankerlinie (Punkt.kopf).
     * Die Eingabe muss in einem FrameLayout liegen, ueber der Liste. versatz wie Liste.versatz.
     */
    public void aufAuswahl(Punkt.Liste l, float versatz) {
        float k = Punkt.scale(getContext());
        android.view.ViewGroup.LayoutParams alt = getLayoutParams();
        android.widget.FrameLayout.LayoutParams lp = alt instanceof android.widget.FrameLayout.LayoutParams
            ? (android.widget.FrameLayout.LayoutParams) alt
            : new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0, android.view.Gravity.TOP);
        int top = (int) ((Punkt.kopf(l.getHeight() / k) + versatz) * k), h = (int) (Punkt.FOCUS_H * k);
        if (lp.topMargin != top || lp.height != h || alt != lp) { lp.topMargin = top; lp.height = h; lp.gravity = android.view.Gravity.TOP; setLayoutParams(lp); }
    }

    /**
     * Vorschlag: Eingabeart („abc“, „Abc“, „123“) als gewoehnlicher grauer Wert am rechten Ende der Zeile (24, Punkt.DIM).
     * null blendet ihn aus. Der Text laeuft nicht darunter.
     */
    public void modus(String m) {
        if (modus == null) rechtsVorher = getPaddingRight();
        modus = m;
        float k = Punkt.scale(getContext());
        mp.setTextSize(Punkt.ROW_T * k);
        int rechts = m == null ? rechtsVorher : (int) (mp.measureText(m) + 18 * k);
        setPadding(getPaddingLeft(), getPaddingTop(), rechts, getPaddingBottom());
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (modus == null) return;
        float k = Punkt.scale(getContext());
        mp.setTextSize(Punkt.ROW_T * k); mp.setColor(Punkt.DIM);
        android.text.Layout l = getLayout();
        float grund = l != null ? getExtendedPaddingTop() + l.getLineBaseline(0) : getHeight() * 0.7f;
        c.save(); c.translate(getScrollX(), 0);   // das Feld rollt waagrecht mit, der Wert bleibt rechts stehen
        c.drawText(modus, getWidth() - 6 * k - mp.measureText(modus), grund, mp);
        c.restore();
    }

    // ---------- Zu fruehe Tasten ----------
    // Bekommt das Feld den Fokus, meldet es sich erst bei der Tastatur an (am MP02 bis zu einer Sekunde). Solange kommen
    // Zifferntasten roh hier an und staenden als Ziffer im Text. Darum: nicht schreiben, sondern der Tastatur nachreichen.
    // Kommt nur das Druecken roh an und das Loslassen nicht, hat die Tastatur die Taste schon.
    private static final long ANMELDUNG = 1500, AUFGEBEN = 2500, ANLAUF = 250;   // ANLAUF: so lange braucht die Tastatur nach dem Verbinden noch
    private long seit, verbunden;
    private final java.util.HashSet<Integer> gehalten = new java.util.HashSet<>();   // mehrere: schnell getippt ueberlappen sie
    private final ArrayDeque<Integer> frueh = new ArrayDeque<>();
    private boolean unterwegs, zurueckgekommen;

    @Override protected void onFocusChanged(boolean an, int richtung, Rect r) {
        super.onFocusChanged(an, richtung, r);
        seit = an ? SystemClock.uptimeMillis() : 0;
        if (!an && frueh != null) frueh.clear();
    }

    @Override public InputConnection onCreateInputConnection(EditorInfo a) {
        verbunden = SystemClock.uptimeMillis();
        if (frueh == null || frueh.isEmpty()) seit = verbunden;
        return super.onCreateInputConnection(a);
    }

    private boolean zuFrueh(int c) {
        return ((c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) || c == KeyEvent.KEYCODE_STAR || c == KeyEvent.KEYCODE_POUND)
            && (getInputType() & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
            && (!frueh.isEmpty() || SystemClock.uptimeMillis() - seit < ANMELDUNG);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (zuFrueh(c)) { gehalten.add(c); return true; }
        return super.onKeyDown(c, e);
    }

    @Override public boolean onKeyUp(int c, KeyEvent e) {
        if (!gehalten.remove(c)) return super.onKeyUp(c, e);
        if (unterwegs && !frueh.isEmpty() && frueh.peek() == c) { zurueckgekommen = true; return true; }   // die nachgereichte: noch nicht so weit
        frueh.add(c);
        if (frueh.size() == 1) postDelayed(this::nachreichen, 100);
        return true;
    }

    private void nachreichen() {
        if (unterwegs || frueh.isEmpty()) return;
        if (SystemClock.uptimeMillis() - seit > AUFGEBEN) { roh(); return; }   // keine Tastatur, die Ziffern nimmt
        long warten = verbunden + ANLAUF - SystemClock.uptimeMillis();
        if (warten > 0) { postDelayed(this::nachreichen, warten); return; }
        final int c = frueh.peek();
        unterwegs = true; zurueckgekommen = false;
        new Thread(() -> {
            boolean ging = true;
            try { new Instrumentation().sendKeyDownUpSync(c); } catch (Exception e) { ging = false; }   // geht nur ins eigene Fenster
            final boolean ok = ging;
            post(() -> {
                unterwegs = false;
                if (!ok) { roh(); return; }
                if (!zurueckgekommen) frueh.poll();
                postDelayed(this::nachreichen, zurueckgekommen ? 100 : 0);
            });
        }).start();
    }

    private void roh() {
        while (!frueh.isEmpty()) {
            int c = frueh.poll();
            getText().replace(Math.max(0, getSelectionStart()), Math.max(0, getSelectionEnd()),
                c == KeyEvent.KEYCODE_STAR ? "*" : c == KeyEvent.KEYCODE_POUND ? "#" : String.valueOf(c - KeyEvent.KEYCODE_0));
        }
    }

    public void hideKeyboard() {
        ((InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(), 0);
    }
}
