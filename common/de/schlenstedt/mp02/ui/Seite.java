package de.schlenstedt.mp02.ui;

import android.app.Activity;
import android.view.KeyEvent;
import android.widget.EditText;

/**
 * Grundlage aller Bildschirme: Ein Druck ist ein Schritt.
 * Haelt man eine Taste einen Augenblick zu lang, wiederholt Android sie etwa zwanzigmal je Sekunde. Ohne diese Sperre fiele
 * man mit Zurueck durch mehrere Ebenen, und die Mitteltaste liefe durch Menue und Rueckfrage („Löschen“, „Ja“).
 * Wo Halten etwas bedeutet, sagt es der Bildschirm mit zurueckGehalten() oder okGehalten().
 */
public abstract class Seite extends Activity {
    private int geschluckt = -1;   // Taste, die nur eine Meldung weggenommen hat: auch ihr Loslassen gilt nicht

    /** true: Gehaltenes Zurueck gehoert gerade der Eingabe und kommt wiederholt an. */
    protected boolean zurueckGehalten() { return false; }

    /** true: Mitteltaste und Anruftaste haben gehalten eine eigene Bedeutung (onKeyLongPress), Wiederholungen kommen an. */
    protected boolean okGehalten() { return false; }

    /** Tastendruck, der diesen Bildschirm nichts angeht: Wiederholung einer gehaltenen Taste, die niemand braucht, oder der
     *  Druck, der eine Meldung wegnimmt. Wer dispatchKeyEvent selbst liest, fragt zuerst hier. */
    protected final boolean zuviel(KeyEvent e) {
        int c = e.getKeyCode();
        boolean ok = c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_CALL;
        if (e.getAction() == KeyEvent.ACTION_UP) {
            if (c != geschluckt) return false;
            geschluckt = -1;
            return true;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
        if (e.getRepeatCount() > 0) return c == geschluckt || c == KeyEvent.KEYCODE_BACK && !zurueckGehalten() || ok && !okGehalten();
        geschluckt = -1;
        // Eine Meldung deckt den Bildschirm zu: der erste Druck nimmt sie weg, statt unsichtbar etwas auszuloesen
        if (bedient(c) && !(getCurrentFocus() instanceof EditText) && Punkt.Liste.meldungWeg(this)) { geschluckt = c; return true; }
        if (ok || c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_STAR || c == KeyEvent.KEYCODE_POUND) Punkt.Liste.gedrueckt(c == KeyEvent.KEYCODE_BACK);
        return false;
    }

    private static boolean bedient(int c) {
        return c == KeyEvent.KEYCODE_BACK || c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_POUND
            || c >= KeyEvent.KEYCODE_DPAD_UP && c <= KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) { return zuviel(e) || super.dispatchKeyEvent(e); }
}
