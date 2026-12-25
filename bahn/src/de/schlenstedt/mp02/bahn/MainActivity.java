package de.schlenstedt.mp02.bahn;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Bahn: Fahrten, D-Ticket, BahnCard, Komfort Check-in – und Kauf einer Verbindung, die Karten uebergibt.
 * Die Arbeit macht der unveraenderte DB Navigator; Dienst liest ihn aus und zeigt ihn als Liste im Punkt-Look.
 * D-Ticket und BahnCard zeigt der DB Navigator selbst (auch ohne Netz); nur wenn er sie nicht hat, kommt die Kopie aus Tickets.
 * Aufruf aus der Ticketkontrolle (* lang): Extra „kontrolle“ = true.
 * Aufruf aus Karten: Extras „von“, „nach“ (Bahnhofsnamen), „zeit“ (planmaessige Abfahrt, Millisekunden), „an“ (Ankunft, darf fehlen).
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final int FAHRTEN = 0, DTICKET = 1, BAHNCARD = 2, CHECKIN = 3, KAUF = 4;
    static final String DB = "de.hafas.android.db", TICKETS = "de.schlenstedt.mp02.tickets";
    Punkt.Liste liste;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        setContentView(liste);
        liste.setFocusableInTouchMode(true); liste.requestFocus();   // sonst schluckt Android die erste Taste: der Dienst wischt, das gilt als Beruehrung
        liste.addOnLayoutChangeListener((v, l, o, r, u, a1, b1, c1, d1) -> Karte.merken(this, r - l > u - o));
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.trips), null, FAHRTEN));
        it.add(new Punkt.Item(getString(R.string.d_ticket), null, DTICKET));
        it.add(new Punkt.Item(getString(R.string.bahncard), null, BAHNCARD));
        it.add(new Punkt.Item(getString(R.string.checkin), null, CHECKIN));
        liste.set(it, 0);
        uebergabe(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); uebergabe(i); }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        String m = Dienst.meldung;
        Dienst.meldung = null;
        if (m != null) Punkt.toast(this, m);
    }

    void uebergabe(Intent i) {
        int e = i == null ? -1 : i.getIntExtra("ersatz", -1);
        if (e >= 0) { i.removeExtra("ersatz");
            // Der DB Navigator hat die Karte, sie gilt aber gerade nicht: dann auch keine Kopie zeigen
            if (i.getBooleanExtra("ungueltig", false)) { Dienst.kontrolle = false; Punkt.toast(this, getString(R.string.keine_karte)); } else ersatz(e);
            return; }
        if (i != null && i.getBooleanExtra("kontrolle", false)) {
            i.removeExtra("kontrolle");
            karte(DTICKET, true); return;
        }
        String von = i == null ? null : i.getStringExtra("von"), nach = i == null ? null : i.getStringExtra("nach");
        long zeit = i == null ? 0 : i.getLongExtra("zeit", 0);
        if (von == null || nach == null || zeit <= 0) return;
        i.removeExtra("von"); i.removeExtra("nach");
        java.util.Date d = new java.util.Date(zeit);
        java.util.Locale l = java.util.Locale.ROOT;
        Uri u = Uri.parse("https://www.bahn.de/buchung/start?sts=true&so=" + Uri.encode(von) + "&zo=" + Uri.encode(nach)
            + "&kl=2" + reisende() + "&hd=" + new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", l).format(d));
        Dienst.abfahrt = new java.text.SimpleDateFormat("HH:mm", l).format(d);
        long an = i.getLongExtra("an", 0);
        Dienst.ankunft = an <= 0 ? null : new java.text.SimpleDateFormat("HH:mm", l).format(new java.util.Date(an));
        Dienst.nach = nach;
        Dienst.tag = new java.text.SimpleDateFormat("EE d.M.", java.util.Locale.getDefault()).format(d);
        starte(KAUF, new Intent(Intent.ACTION_VIEW, u).setPackage(DB));
    }

    /** BahnCard fuer den Link: 13 = Erwachsene, 17 = BahnCard 25, 23 = BahnCard 50. */
    String reisende() {
        android.content.SharedPreferences p = getSharedPreferences("bahn", 0);
        String b = p.getString("bahncard", null);
        return b == null ? "" : "&r=13:" + (b.equals("25") ? 17 : 23) + ":KLASSE_" + p.getString("klasse", "2") + ":1";
    }

    void starte(int was, Intent i) {
        if (getPackageManager().getLaunchIntentForPackage(DB) == null) { Punkt.toast(this, getString(R.string.kein_navigator)); return; }
        if (Dienst.da == null) { Punkt.toast(this, getString(R.string.kein_dienst)); return; }
        if (i == null) i = getPackageManager().getLaunchIntentForPackage(DB);
        Dienst.da.vonKarten = false; Dienst.da.neueFahrt = null;
        Dienst.da.auftrag(was == CHECKIN ? FAHRTEN : was); Dienst.da.checkin = was == CHECKIN;
        // Auflegen beendet am MP02 alles aus der Liste der letzten Apps. Der DB Navigator bleibt draussen und damit im Speicher:
        // ein Kaltstart dauert bis zum Code um die 40 s, sonst sind es 4 bis 7
        Intent start = i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        Dienst.da.wennSteht(() -> startActivity(start));   // erst unser Fenster, dann der DB Navigator
    }

    void karte(int was, boolean kontrolle) {
        Dienst.kontrolle = kontrolle;
        if (getPackageManager().getLaunchIntentForPackage(DB) == null || Dienst.da == null) ersatz(was); else starte(was, null);
    }

    /** Der DB Navigator hat die Karte nicht oder fehlt: gespeicherte Kopie aus Tickets, mit Hinweis. */
    void ersatz(int was) {
        if (Dienst.kontrolle) {
            Dienst.kontrolle = false;
            try { startActivity(new Intent().setClassName(TICKETS, TICKETS + ".Kontrolle").putExtra("kopie", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (Exception ignored) { }
        }
        try {
            startActivityForResult(new Intent().setClassName(TICKETS, TICKETS + ".MainActivity").putExtra("zeige", was == DTICKET ? "deutschland-?\\s?ticket|d-ticket" : "bahncard"), was);
            Punkt.toast(this, getString(R.string.kopie));
        } catch (Exception e) { Punkt.toast(this, getString(R.string.keine_karte)); }
    }

    @Override protected void onActivityResult(int was, int r, Intent d) { if (r != RESULT_OK) Punkt.toast(this, getString(R.string.keine_karte)); }

    /** Ausdruecklich zum Startbildschirm: Unter dieser Seite liegt noch der DB Navigator, der kaeme sonst zum Vorschein. */
    @Override public void onBackPressed() {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        liste.postDelayed(this::finish, 600);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                int w = (Integer) liste.current().tag;
                if (e.getRepeatCount() > 0) return true;
                if (w == DTICKET || w == BAHNCARD) karte(w, false);
                else starte(w, null);
                return true;
            default: return super.onKeyDown(c, e);
        }
    }
}
