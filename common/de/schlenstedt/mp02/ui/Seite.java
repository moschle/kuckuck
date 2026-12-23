package de.schlenstedt.mp02.ui;

import android.app.Activity;
import android.view.KeyEvent;

/**
 * Grundlage aller Bildschirme: Ein Druck auf Zurueck geht genau eine Ebene zurueck.
 * Haelt man die Taste einen Augenblick zu lang, wiederholt Android sie etwa zwanzigmal je Sekunde. Ohne diese Sperre
 * fiele man dabei durch mehrere Ebenen, auch in den Bildschirm darunter hinein. Wo Halten etwas bedeutet
 * (Eingabe loeschen), sagt es der Bildschirm mit zurueckGehalten().
 */
public abstract class Seite extends Activity {
    /** true: Gehaltenes Zurueck gehoert gerade der Eingabe und kommt wiederholt an. */
    protected boolean zurueckGehalten() { return false; }

    /** Wiederholung einer gehaltenen Zurueck-Taste, die niemand braucht. Wer dispatchKeyEvent selbst liest, fragt zuerst hier. */
    protected final boolean zuviel(KeyEvent e) {
        return e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() > 0 && !zurueckGehalten();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) { return zuviel(e) || super.dispatchKeyEvent(e); }
}
