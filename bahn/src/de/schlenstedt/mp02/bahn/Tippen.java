package de.schlenstedt.mp02.bahn;

import android.os.Bundle;
import android.text.InputType;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/** Text fuer ein Feld im DB Navigator: Beschriftung oben, Eingabe gross darunter. Punkt uebernimmt, Zurueck bricht ab. Nichts wird gespeichert. */
public class Tippen extends de.schlenstedt.mp02.ui.Seite {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        neu();
    }
    /** Lebt die Seite noch von einem frueheren Feld (mit Auflegen verlassen), gilt trotzdem das neue. */
    @Override protected void onNewIntent(android.content.Intent i) { super.onNewIntent(i); setIntent(i); neu(); }

    void neu() {
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        Punkt.Liste liste = new Punkt.Liste(this);
        List<Punkt.Item> it = new ArrayList<>(); it.add(new Punkt.Item(""));
        liste.set(it, 0); liste.ueberschrift = getIntent().getStringExtra("name");
        liste.setFocusable(false);
        Eingabe feld = new Eingabe(this, "").gross();
        boolean geheim = getIntent().getBooleanExtra("geheim", false);
        feld.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        feld.setInputType(InputType.TYPE_CLASS_TEXT | (geheim ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        String t = getIntent().getStringExtra("text");
        if (t != null) { feld.setText(t); feld.setSelection(t.length()); }
        feld.setOnEditorActionListener((v, a, e) -> { String x = feld.getText().toString(); fertig(geheim ? x : x.trim()); return true; });
        FrameLayout f = new FrameLayout(this);
        f.addView(liste, new FrameLayout.LayoutParams(-1, -1));
        f.addView(feld);
        liste.addOnLayoutChangeListener((v, l0, t0, r0, b0, l1, t1, r1, b1) -> { if (b0 - t0 != b1 - t1) feld.post(() -> feld.aufAuswahl(liste, 0)); });
        setContentView(f);
        feld.requestFocus();
    }

    void fertig(String text) {
        if (Dienst.da != null) Dienst.da.getippt(text);
        finish();
    }
    @Override public void onBackPressed() { fertig(null); }
}
