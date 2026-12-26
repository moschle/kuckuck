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

    /** Eine Meldung (Meldung.zeige) steht da und e nimmt sie weg. true (Regel): der Druck ist damit verbraucht.
     *  false, wo er zugleich wirken soll, etwa im Schreibfeld einer Nachricht. */
    protected boolean meldungSchluckt(KeyEvent e, CharSequence meldung) { return true; }

    private boolean vorn;

    /** true (Regel): Punkt.toast zeigt in diesem Bildschirm die eine Meldung (Meldung.zeige) statt eines eigenen Fensters. */
    protected boolean meldetSelbst() { return vorn && !isFinishing(); }

    /** Geht der Bildschirm, solange eine solche Meldung steht, zieht sie als Fenster mit: sie soll gelesen werden koennen. */
    @Override protected void onPause() {
        vorn = false;
        CharSequence m = Meldung.wandernd(this);
        if (m != null) { Meldung.weg(this); Punkt.toastFenster(getApplicationContext(), m); }
        String g = Meldung.gelungenGehend(this);
        if (g != null) Punkt.hakenFenster(getApplicationContext(), g);
        super.onPause();
    }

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
        if (bedient(c) && Meldung.steht(this)) {   // auch im Textfeld: die Meldung deckt es zu
            CharSequence m = Meldung.text(this);
            Meldung.weg(this);
            if (meldungSchluckt(e, m)) { geschluckt = c; return true; }
        }
        if (bedient(c) && !(getCurrentFocus() instanceof EditText) && Punkt.Liste.meldungWeg(this)) { geschluckt = c; return true; }
        if (ok || c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_STAR || c == KeyEvent.KEYCODE_POUND) Punkt.Liste.gedrueckt(c == KeyEvent.KEYCODE_BACK);
        return false;
    }

    private static boolean bedient(int c) {
        return c == KeyEvent.KEYCODE_BACK || c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_POUND
            || c >= KeyEvent.KEYCODE_DPAD_UP && c <= KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER;
    }

    // ---------- Berechtigungen ----------

    /**
     * Beim Oeffnen: fehlende Rechte erfragen. Das erste Mal fragt Android. Danach nicht noch einmal ungefragt: Androids zweites
     * Fenster beginnt auf „Nicht mehr fragen“, ein Druck auf die Mitteltaste sperrt das Recht fuer immer. Stattdessen fragt die
     * App selbst (immer = true: sie braucht das Recht) oder laesst es dabei. true, wenn gerade gefragt wird.
     */
    protected final boolean erlaubnis(boolean immer, String... rechte) {
        java.util.List<String> fehlt = fehlend(rechte);
        if (fehlt.isEmpty()) return false;
        boolean schon = false;
        for (String r : fehlt) schon |= merk().getBoolean(r, false) || shouldShowRequestPermissionRationale(r);   // auch vor einem Update abgelehnt
        if (!schon) { fragen(1, fehlt); return true; }
        if (!immer) return false;
        frageErlaubnis(1, fehlt);
        return true;
    }

    /** Auf Wunsch (Zeile „Zugriff erlauben“, Aufnahme, Standort): fragt Android nicht mehr, fuehrt die Rueckfrage in die App-Einstellungen. */
    protected final void erbitten(int code, String... rechte) {
        java.util.List<String> fehlt = fehlend(rechte);
        if (fehlt.isEmpty()) return;
        if (gesperrt(fehlt)) frageErlaubnis(code, fehlt); else fragen(code, fehlt);
    }

    /** Nach „Nein“ in der eigenen Rueckfrage. */
    protected void nachErlaubnis() { }

    protected static String zeileErlauben() { return Punkt.t("Zugriff erlauben", "Allow access"); }

    private android.content.SharedPreferences merk() { return getSharedPreferences("rechte", MODE_PRIVATE); }

    private java.util.List<String> fehlend(String... rechte) {
        java.util.List<String> l = new java.util.ArrayList<>();
        for (String r : rechte) if (checkSelfPermission(r) != android.content.pm.PackageManager.PERMISSION_GRANTED) l.add(r);
        return l;
    }

    /** Android zeigt fuer eines davon kein Fenster mehr („Nicht mehr fragen“). */
    private boolean gesperrt(java.util.List<String> l) {
        for (String r : l) if (merk().getBoolean(r, false) && !shouldShowRequestPermissionRationale(r)) return true;
        return false;
    }

    private void fragen(int code, java.util.List<String> l) {
        android.content.SharedPreferences.Editor e = merk().edit();
        for (String r : l) e.putBoolean(r, true);
        e.apply();
        requestPermissions(l.toArray(new String[0]), code);
    }

    private android.app.Dialog erlaubnisFrage;
    private boolean inEinstellungen;

    /** Zurueck aus Androids App-Einstellungen: weiter wie nach der Rueckfrage. */
    @Override protected void onResume() {
        super.onResume();
        vorn = true;
        if (inEinstellungen) { inEinstellungen = false; nachErlaubnis(); }
    }

    private void frageErlaubnis(int code, java.util.List<String> l) {
        if (erlaubnisFrage != null) return;
        final Punkt.Liste liste = new Punkt.Liste(this);
        liste.fragen(gesperrt(l) ? Punkt.t("In Einstellungen erlauben?", "Allow in settings?") : Punkt.t("Zugriff auf ", "Access to ") + wovon(l.get(0)) + "?", null, null);
        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.setContentView(liste);
        d.setOnKeyListener((x, c, e) -> {
            if (c != KeyEvent.KEYCODE_BACK && !bedient(c)) return false;
            if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0) return true;
            if (c == KeyEvent.KEYCODE_DPAD_UP) liste.move(-1);
            else if (c == KeyEvent.KEYCODE_DPAD_DOWN) liste.move(1);
            else if (c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {
                boolean ja = c != KeyEvent.KEYCODE_BACK && liste.selected() == 1;
                geschluckt = c;   // das Loslassen gehoert noch zur Rueckfrage
                d.dismiss();
                if (!ja) nachErlaubnis();
                else if (!gesperrt(l)) fragen(code, l);
                else try {
                    inEinstellungen = true;
                    startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName())));
                } catch (Exception ignored) { }
            }
            return true;
        });
        d.setOnDismissListener(x -> erlaubnisFrage = null);
        erlaubnisFrage = d;
        d.show();
    }

    @Override protected void onDestroy() { if (erlaubnisFrage != null) erlaubnisFrage.dismiss(); super.onDestroy(); }

    private static String wovon(String r) {
        if (r.contains("STORAGE")) return Punkt.t("Dateien", "files");
        if (r.contains("CONTACTS")) return Punkt.t("Kontakte", "contacts");
        if (r.contains("SMS")) return "SMS";
        if (r.contains("CALENDAR")) return Punkt.t("Kalender", "calendar");
        if (r.contains("LOCATION")) return Punkt.t("Standort", "location");
        if (r.contains("AUDIO")) return Punkt.t("Mikrofon", "microphone");
        if (r.contains("anki")) return "Anki";
        return Punkt.t("Telefon", "phone");
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) { return zuviel(e) || super.dispatchKeyEvent(e); }
}
