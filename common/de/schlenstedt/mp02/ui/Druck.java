package de.schlenstedt.mp02.ui;

import android.os.SystemClock;
import android.view.KeyEvent;

/**
 * Ein Druck auf die Mitteltaste gilt nur einmal. In mehrzeiligen Textfeldern kann er doppelt ankommen: erst als Enter
 * von der Tastatur, dann als die Taste selbst; gehaltene Tasten wiederholen sich ausserdem. Was vor dem Seitenwechsel
 * gedrueckt wurde, darf auf der neuen Seite nichts ausloesen (sonst oeffnet ein Druck das Menue und sendet sofort).
 */
public final class Druck {
    private long gewechselt;

    /** Bei jedem Seitenwechsel aufrufen. */
    public void wechsel() { gewechselt = SystemClock.uptimeMillis(); }

    /** true: gehoert noch zur vorigen Seite, verwerfen. */
    public boolean alt(KeyEvent e) {
        int c = e.getKeyCode();
        if (e.getAction() != KeyEvent.ACTION_DOWN || (c != KeyEvent.KEYCODE_DPAD_CENTER && c != KeyEvent.KEYCODE_ENTER)) return false;
        if (e.getDownTime() > 0) return e.getDownTime() <= gewechselt;
        return SystemClock.uptimeMillis() - gewechselt < 400;   // das Enter der Tastatur traegt keine Zeit
    }
}
