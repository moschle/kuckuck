package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.InputType;
import android.util.TypedValue;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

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

    public void hideKeyboard() {
        ((InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(), 0);
    }
}
