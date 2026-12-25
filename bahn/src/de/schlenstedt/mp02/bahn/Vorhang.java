package de.schlenstedt.mp02.bahn;

import android.app.Activity;
import android.os.Bundle;
import de.schlenstedt.mp02.ui.Punkt;

/**
 * Leere Seite vor dem DB Navigator, solange der Bildschirm aus oder gesperrt ist. Ueber der Sperre darf unser Fenster nicht liegen,
 * und nach dem Entsperren haengt es erst einen Moment spaeter wieder: ohne diese Seite stuende dazwischen die Originalapp da.
 */
public class Vorhang extends Activity {
    static Vorhang da;
    static void zu() { if (da != null) da.finish(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); da = this; Punkt.fenster(this);
        if (Dienst.da == null || Dienst.da.was < 0) finish();
    }
    @Override protected void onResume() { super.onResume(); if (Dienst.da == null || Dienst.da.was < 0) finish(); else Dienst.da.aufgewacht(); }
    @Override protected void onDestroy() { if (da == this) da = null; super.onDestroy(); }
}
