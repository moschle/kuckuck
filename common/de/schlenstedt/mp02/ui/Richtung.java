package de.schlenstedt.mp02.ui;

import android.graphics.Paint;
import android.text.TextDirectionHeuristics;

/**
 * Schreibrichtung fuer selbst umbrochenen Text: Ein Absatz laeuft nach seinem ersten Buchstaben, persische also von rechts.
 * Canvas.drawText ordnet eine Zeile nach ihrem eigenen ersten Buchstaben. Beginnt eine Folgezeile mit der anderen Schrift,
 * bekommt sie deshalb ein unsichtbares Zeichen mit der Richtung des Absatzes voran. Rein lateinischer Text bleibt unveraendert.
 */
public final class Richtung {
    private static final char VON_LINKS = '\u200E', VON_RECHTS = '\u200F';

    private Richtung() { }

    public static boolean vonRechts(String s) { return TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(s, 0, s.length()); }

    /** Eine Zeile aus einem Absatz, der von rechts bzw. von links laeuft. */
    public static String zeile(String z, boolean vonRechts) {
        if (vonRechts) return VON_RECHTS + z;
        return vonRechts(z) ? VON_LINKS + z : z;
    }

    /** Beginn der Zeile zwischen den Kanten links und rechts: persische stehen an der rechten. */
    public static float x(Paint p, String z, float links, float rechts) {
        return !z.isEmpty() && z.charAt(0) == VON_RECHTS ? rechts - p.measureText(z) : links;
    }

    /** Ein Name mitten in einer Zeile von links, damit Uhrzeit und Datum dahinter ihre Reihenfolge behalten. */
    public static String name(String s) {
        return TextDirectionHeuristics.ANYRTL_LTR.isRtl(s, 0, s.length()) ? VON_LINKS + s + VON_LINKS : s;
    }
}
