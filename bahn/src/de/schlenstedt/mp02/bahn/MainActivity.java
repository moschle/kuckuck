package de.schlenstedt.mp02.bahn;

import android.app.Activity;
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
 * D-Ticket und BahnCard kommen zuerst aus Tickets (geht ohne Netz und ohne Anmeldung).
 * Aufruf aus Karten: Extras „von“, „nach“ (Bahnhofsnamen), „zeit“ (planmaessige Abfahrt, Millisekunden).
 */
public class MainActivity extends Activity {
    static final int FAHRTEN = 0, DTICKET = 1, BAHNCARD = 2, CHECKIN = 3, KAUF = 4;
    static final String DB = "de.hafas.android.db", TICKETS = "de.schlenstedt.mp02.tickets";
    Punkt.Liste liste;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        setContentView(liste);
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
        String von = i == null ? null : i.getStringExtra("von"), nach = i == null ? null : i.getStringExtra("nach");
        long zeit = i == null ? 0 : i.getLongExtra("zeit", 0);
        if (von == null || nach == null || zeit <= 0) return;
        i.removeExtra("von"); i.removeExtra("nach");
        java.util.Date d = new java.util.Date(zeit);
        java.util.Locale l = java.util.Locale.ROOT;
        Uri u = Uri.parse("https://www.bahn.de/buchung/start?sts=true&so=" + Uri.encode(von) + "&zo=" + Uri.encode(nach)
            + "&kl=2" + reisende() + "&hd=" + new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", l).format(d));
        Dienst.abfahrt = new java.text.SimpleDateFormat("HH:mm", l).format(d);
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
        Dienst.da.auftrag(was);
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    /** Erst in Tickets nachsehen (offline); hat es keins, meldet es sich mit CANCELED zurueck. */
    void ausTickets(int was, String wort) {
        try { startActivityForResult(new Intent().setClassName(TICKETS, TICKETS + ".MainActivity").putExtra("zeige", wort), was); }
        catch (Exception e) { starte(was, null); }
    }

    @Override protected void onActivityResult(int was, int r, Intent d) { if (r != RESULT_OK) starte(was, null); }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                int w = (Integer) liste.current().tag;
                if (w == DTICKET) ausTickets(w, "deutschland-?\\s?ticket|d-ticket");
                else if (w == BAHNCARD) ausTickets(w, "bahncard");
                else starte(w, null);
                return true;
            default: return super.onKeyDown(c, e);
        }
    }
}
