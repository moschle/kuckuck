package de.schlenstedt.mp02.kontakte;

import android.Manifest;
import android.content.ContentProviderOperation;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Email;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.StructuredName;
import android.provider.ContactsContract.Contacts;
import android.provider.ContactsContract.Data;
import android.provider.ContactsContract.RawContacts;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import de.schlenstedt.mp02.ui.Apps;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Kontakte wie bei Punkt: oben das Menue (Neuer Kontakt, Suchen, Meine Nummer, Kurzwahl), darunter die Kontakte,
 * Favoriten zuerst; der Fokus steht auf dem ersten Kontakt. Punkt = oeffnen; im Kontakt oben Loeschen, Favorit, Bearbeiten,
 * darunter Nummern und E-Mail. Punkt auf einer Nummer = Auswahl (Anrufen, Nachricht senden, Kurzwahl festlegen).
 * Anruftaste = anrufen, # = Nachricht. „Suchen“ oder eine Zifferntaste oeffnet wie bei Punkt die Suchseite: oben die Eingabe
 * (siehe Suchfeld), darunter die Treffer aus Androids Kontaktsuche (Vorname, Nachname, Firma, Nummer, ohne Umlaut-Unterschied).
 * Besser als das Original: Kurzwahl 2–9, lange Mails und Nummern gekuerzt statt abgeschnitten, Nummer aus dem Telefon zu vorhandenem Kontakt.
 */
public class MainActivity extends de.schlenstedt.mp02.ui.Seite {
    static final class Kontakt {
        long id;
        String name;
        boolean verborgen, fav;
        final List<String> nummern = new ArrayList<>();
    }

    // Feste Schluessel (Tags) der Menuezeilen; angezeigt wird text(…) aus den Ressourcen
    static final String NEU = "Neuer Kontakt", SUCHEN = "Suchen", MEINE = "Meine Nummer", KURZWAHL = "Kurzwahl",
        LOESCHEN = "Löschen", FAV_AN = "Zu Favoriten hinzufügen", FAV_AUS = "Aus Favoriten entfernen", BEARBEITEN = "Bearbeiten",
        ANRUFEN = "Anrufen", SMS = "Nachricht senden", KURZ = "Kurzwahl festlegen", NEIN = "Abbrechen", JA = "ja",
        TEILEN = "Via SMS teilen", SIM = "Auf Telefon/SIM kopieren",
        ICLOUD = "iCloud", ANMELDEN = "Anmelden", EIN = "Einschalten", JETZT = "Jetzt abgleichen", SENDEN = "Senden", AUS = "Ausschalten",
        FEHLT = "fehlt", WEG = "weg", HOLEN = "zurueckholen", HIER = "hier", DORT = "dort";
    static final int LISTE = 0, KONTAKT = 1, NUMMER = 2, TASTE = 3, UEBERSICHT = 4, FRAGE = 5, FORM = 6, EIGENE = 7, SUCHE = 8, ABGLEICH = 9, KONFLIKT = 10;
    boolean bewegt, geladen;   // Auswahl von Hand bewegt: Nachladen laesst sie auf ihrem Kontakt
    boolean direkt;            // Seite „Kurzwahl“ oder „iCloud“ vom Helfer geoeffnet: Zurueck fuehrt dorthin
    String hinzuVorher;        // Neuer Kontakt aus „Nummer hinzufügen zu“: Zurueck fuehrt wieder zu dieser Liste
    View feldVorher;           // Eingabefeld vor der Rueckfrage
    int selNummer;
    int modus, selListe = -1, selKontakt = -1, selUeber, zurueck;
    List<Kontakt> alle = new ArrayList<>();
    Suchfeld suchfeld;
    int selSuche;
    boolean ausSuche;       // Kontakt aus den Treffern geoeffnet: Zurueck fuehrt wieder zur Suche
    List<Long> treffer;     // Kontakt-IDs aus Androids Suche, null = Eingabe leer
    int suchLauf;           // nur das Ergebnis der letzten Eingabe zaehlt
    private final java.util.concurrent.ExecutorService sucher = java.util.concurrent.Executors.newSingleThreadExecutor();
    Kontakt offen;
    String nummer;          // gewaehlte Nummer im Kontakt
    String hinzu;           // INSERT_OR_EDIT: diese Nummer einem vorhandenen Kontakt hinzufuegen
    Uri zeigen;             // VIEW: diesen Kontakt oeffnen
    String frage = "";
    String formAnfang = "";   // Formularinhalt beim Oeffnen: Zurueck fragt nur, wenn sich etwas geaendert hat
    Runnable ja;            // was die Bestaetigung in der Frage tut
    String[] konflikt;      // {Rohkontakt, Name hier, Name in iCloud oder null}
    boolean vonAussen, bearbeiten;
    Punkt.Liste liste;
    TextView kopf;
    LinearLayout form;
    Eingabe name, nr;
    SharedPreferences kurz;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setBackgroundColor(Punkt.BG);
        kurz = getSharedPreferences("kurzwahl", MODE_PRIVATE);
        float k = Punkt.scale(this);
        liste = new Punkt.Liste(this);
        kopf = new TextView(this);
        kopf.setTypeface(Punkt.FONT);
        kopf.setTextColor(Punkt.DIM);
        kopf.setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * k);
        kopf.setPadding(Punkt.ROW_X, 4, 8, 0);
        kopf.setSingleLine(true);
        kopf.setEllipsize(TextUtils.TruncateAt.END);
        name = new Eingabe(this, getString(R.string.name));
        nr = new Eingabe(this, getString(R.string.number));
        nr.setInputType(InputType.TYPE_CLASS_PHONE);
        name.setOnEditorActionListener((v, act, ev) -> { nr.requestFocus(); return true; });
        nr.setOnEditorActionListener((v, act, ev) -> { speichern(); return true; });
        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(Punkt.ROW_X - 4, 8, 16, 0);
        form.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        form.addView(nr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(kopf, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(form, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        suchfeld = new Suchfeld(this, this::suchen);
        suchfeld.hinweis = getString(R.string.search);
        suchfeld.setVisibility(View.GONE);
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        f.addView(liste, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        f.addView(suchfeld, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (Punkt.FOCUS_H * k), android.view.Gravity.TOP));
        liste.addOnLayoutChangeListener((v, l0, t0, r0, b0, l1, t1, r1, b1) -> suchfeld.setTranslationY(Punkt.kopf(v.getHeight() / k) * k));
        root.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        erlaubnis(checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED, RECHTE);
        Intent i = getIntent();
        String a = i.getAction();
        String p = i.getStringExtra(ContactsContract.Intents.Insert.PHONE);
        if (Intent.ACTION_INSERT.equals(a)) { vonAussen = true; neu(i.getStringExtra(ContactsContract.Intents.Insert.NAME), p); }
        else if (Intent.ACTION_INSERT_OR_EDIT.equals(a)) { vonAussen = true; hinzu = p; zeige(LISTE); }
        else if (Intent.ACTION_VIEW.equals(a) && i.getData() != null) { vonAussen = true; zeigen = i.getData(); zeige(LISTE); }
        else if ("kurzwahl".equals(i.getStringExtra("seite"))) { direkt = true; zeige(UEBERSICHT); } // Ersteinrichtung im Helfer
        else if ("icloud".equals(i.getStringExtra("seite"))) { direkt = true; zeige(ABGLEICH); }
        else zeige(LISTE);
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        laden();
    }

    @Override protected void onPause() {
        super.onPause();
        if (modus == LISTE) selListe = liste.selected(); // nach Anruf oder dunklem Display an derselben Stelle weiter
        if (modus == UEBERSICHT) selUeber = liste.selected();
        if (modus == SUCHE) selSuche = liste.selected();
        if ((modus == FORM || modus == FRAGE && zurueck == FORM) && !meine && !bearbeiten && aendern == null)   // Auflegen, Anruf: ein angefangener Kontakt geht nicht verloren
            getSharedPreferences("entwurf", MODE_PRIVATE).edit().putString("name", name.getText().toString()).putString("nr", nr.getText().toString()).apply();
    }

    @Override protected void onDestroy() { sucher.shutdownNow(); super.onDestroy(); }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { laden(); }

    void sag(String s) { Punkt.toast(this, s); }
    /** Gelungen: Punkts Bestaetigung mit dem Haken, wie „Gespeichert“ in seinen Kontakten. */
    void gut(String s) { de.schlenstedt.mp02.ui.Meldung.gelungen(this, s); }

    // ---------- Daten ----------

    static final String[] RECHTE = {Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE};
    static final String NR_AENDERN = "nr_aendern", NR_WEG = "nr_weg";
    static final String ERLAUBEN = "erlauben";

    boolean darf() { return checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED; }

    void laden() {
        if (!darf()) return;
        new Thread(() -> {
            List<Kontakt> l = new ArrayList<>();
            Map<Long, Kontakt> nachId = new HashMap<>();
            java.util.Set<Long> weg = de.schlenstedt.mp02.ui.Kontakte.verborgen(this);
            try (Cursor c = getContentResolver().query(Contacts.CONTENT_URI, new String[]{Contacts._ID, Contacts.DISPLAY_NAME_PRIMARY, Contacts.STARRED},
                    null, null, Contacts.STARRED + " DESC, " + Contacts.DISPLAY_NAME_PRIMARY + " COLLATE LOCALIZED ASC")) {
                while (c != null && c.moveToNext()) {
                    Kontakt x = new Kontakt();
                    x.id = c.getLong(0);
                    x.name = c.getString(1) == null ? "" : c.getString(1);
                    x.fav = c.getInt(2) != 0;
                    x.verborgen = !x.fav && weg.contains(x.id);
                    l.add(x);
                    nachId.put(x.id, x);
                }
            } catch (Exception ignored) { }
            try (Cursor c = getContentResolver().query(Phone.CONTENT_URI, new String[]{Phone.CONTACT_ID, Phone.NUMBER}, null, null, Phone.IS_SUPER_PRIMARY + " DESC")) {
                while (c != null && c.moveToNext()) {
                    Kontakt x = nachId.get(c.getLong(0));
                    if (x != null && c.getString(1) != null && !x.nummern.contains(c.getString(1))) x.nummern.add(c.getString(1));
                }
            } catch (Exception ignored) { }
            long gesucht = -1;
            if (zeigen != null) { // VIEW von aussen (z. B. „Kontakt anzeigen“ in der Anrufliste)
                try { Uri u = Contacts.lookupContact(getContentResolver(), zeigen); if (u != null) gesucht = ContentUris.parseId(u); } catch (Exception ignored) { }
            }
            final long g = gesucht;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                Object vor = modus == LISTE && bewegt && liste.current() != null ? liste.current().tag : null;
                alle = l; geladen = true;
                if (vor instanceof Kontakt) { // die Auswahl bleibt auf demselben Kontakt
                    selListe = trennerListe;
                    for (Kontakt x : alle) { if (x.id == ((Kontakt) vor).id) { vor = null; break; } if (!x.verborgen) selListe++; }
                    if (vor != null) selListe = liste.selected();
                } else if (vor != null) selListe = liste.selected();
                if (zeigen != null) {
                    zeigen = null;
                    for (Kontakt x : alle) if (x.id == g) { offen = x; selKontakt = -1; zeige(KONTAKT); return; }
                    sag(getString(R.string.contact_not_found));
                }
                if (offen != null) {
                    Kontakt neu = null;
                    for (Kontakt x : alle) if (x.id == offen.id) neu = x;
                    if (neu != null) offen = neu;
                    else if (modus == KONTAKT || modus == NUMMER || modus == TASTE) { offen = null; selListe = -1; zeige(start()); return; } // inzwischen geloescht
                }
                if (modus == SUCHE) suchen();
                else if (modus == ABGLEICH) { selAbgleich = liste.selected(); zeige(ABGLEICH); }
                else if (modus == LISTE || modus == KONTAKT || modus == UEBERSICHT) zeige(modus);
            });
        }).start();
    }

    /** Suchseite oeffnen; taste = Zifferntaste, mit der sie aus der Liste geoeffnet wurde (0 = ueber „Suchen“). */
    void sucheAuf(int taste) {
        suchfeld.leeren(); treffer = null; selSuche = 0; suchLauf++;
        zeige(SUCHE);
        if (taste != 0) suchfeld.taste(taste, 0);
    }

    /** Wohin Zurueck aus einem Kontakt fuehrt. */
    int start() { return ausSuche ? SUCHE : LISTE; }

    /** Eingabe geaendert: Androids Kontaktsuche fragen, wie Punkts Suche (Contacts.CONTENT_FILTER_URI). */
    void suchen() {
        final int lauf = ++suchLauf;
        selSuche = liste.selected();
        final String q = suchfeld.text().trim();
        if (q.isEmpty()) { treffer = null; zeige(SUCHE); return; }
        final List<Kontakt> k = alle;
        sucher.execute(() -> {
            java.util.Set<Long> ids = new java.util.HashSet<>();
            try (Cursor c = getContentResolver().query(Uri.withAppendedPath(Contacts.CONTENT_FILTER_URI, Uri.encode(q)), new String[]{Contacts._ID}, null, null, null)) {
                while (c != null && c.moveToNext()) ids.add(c.getLong(0));
            } catch (Exception ignored) { }
            String z = q.replaceAll("[ +./()-]", "");
            boolean nummer = z.length() > 1 && z.matches("[0-9]+");   // Ziffern auch mitten in der Nummer finden
            List<Long> l = new ArrayList<>();
            for (Kontakt x : k) {
                boolean da = ids.contains(x.id);
                if (!da && nummer) for (String n : x.nummern) if (n.replaceAll("[^0-9]", "").contains(z)) { da = true; break; }
                if (da) l.add(x.id);
            }
            runOnUiThread(() -> { if (lauf == suchLauf) { treffer = l; if (modus == SUCHE) { selSuche = liste.selected(); zeige(SUCHE); } } });
        });
    }

    /** Die Eingabe steht dort, wo sonst die Auswahl steht, solange sie gewaehlt ist. */
    void suchfeldZeigen() {
        Punkt.Item i = liste.current();
        suchfeld.setVisibility(modus == SUCHE && i != null && i.feld ? View.VISIBLE : View.GONE);
    }

    String kurzVon(String n) {
        for (int d = 2; d <= 9; d++) if (n.equals(kurz.getString("" + d, null))) return getString(R.string.speed_dial_n, d);
        return null;
    }

    /** Anzeigetext zu einem festen Schluessel (Tag) der Menuezeilen. */
    String text(String tag) {
        switch (tag) {
            case NEU: return getString(R.string.new_contact);
            case SUCHEN: return getString(R.string.search);
            case MEINE: return getString(R.string.my_number);
            case KURZWAHL: return getString(R.string.speed_dial);
            case LOESCHEN: return getString(R.string.delete);
            case FAV_AN: return getString(R.string.add_to_favorites);
            case FAV_AUS: return getString(R.string.remove_from_favorites);
            case BEARBEITEN: return getString(R.string.edit);
            case TEILEN: return getString(R.string.share_sms);
            case SIM: return getString(R.string.copy_sim);
            case ANRUFEN: return getString(R.string.call);
            case SMS: return getString(R.string.send_message);
            case KURZ: return getString(R.string.set_speed_dial);
            case NEIN: return getString(R.string.cancel);
            default: return tag;
        }
    }

    String nameVon(String n) {
        for (Kontakt x : alle) if (x.nummern.contains(n)) return x.name;
        return n;
    }

    // ---------- Anzeige ----------

    void kopf(String s) { kopf.setText(s); kopf.setVisibility(View.VISIBLE); }

    /** Kopfzeile mit Nummer: passt beides nicht nebeneinander, steht nur die Nummer da, die aber ganz. */
    void kopfNummer(String s) {
        kopf.setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * Punkt.scale(this));
        kopf(kopf.getPaint().measureText(s) <= getResources().getDisplayMetrics().widthPixels - Punkt.ROW_X - 8 ? s : nummer);
    }

    int trennerListe = -1;

    void zeige(int m) {
        if (modus == LISTE && m != LISTE) selListe = liste.selected();
        if (modus == SUCHE && m != SUCHE) selSuche = liste.selected();
        if (modus == KONTAKT) selKontakt = liste.selected();
        modus = m;
        if (m == LISTE) ausSuche = false;
        form.setVisibility(m == FORM ? View.VISIBLE : View.GONE);
        liste.setVisibility(m == FORM ? View.GONE : View.VISIBLE);
        kopf.setVisibility(View.GONE);
        if (m == FORM) { suchfeld.setVisibility(View.GONE); kopf(aendern != null ? offen.name : getString(meine ? R.string.my_number : bearbeiten ? R.string.edit : R.string.new_contact)); if (feldVorher != null) { feldVorher.requestFocus(); feldVorher = null; } return; }
        List<Punkt.Item> it = new ArrayList<>();
        int sel = 0;
        if (m == LISTE) {
            if (hinzu != null) { kopf(getString(R.string.add_number_to)); it.add(new Punkt.Item(text(NEU), hinzu, NEU)); }
            else {
                // Reihenfolge wie Punkts Kontakte: Verwalten (bei uns Kurzwahl), Meine Nummer, Neuer Kontakt, Suchen
                it.add(new Punkt.Item(ICLOUD, null, ICLOUD));
                it.add(new Punkt.Item(text(KURZWAHL), null, KURZWAHL));
                it.add(new Punkt.Item(text(MEINE), null, MEINE));
                it.add(new Punkt.Item(text(NEU), null, NEU));
                it.add(new Punkt.Item(text(SUCHEN), null, SUCHEN));
            }
            int menue = it.size();
            trennerListe = menue;
            for (Kontakt x : alle) if (!x.verborgen) it.add(zeile(x));
            if (!darf()) it.add(new Punkt.Item(zeileErlauben(), null, ERLAUBEN));   // sonst saehe das Telefonbuch leer aus
            else if (it.size() == menue && geladen) it.add(new Punkt.Item(getString(R.string.no_contacts), null, null));
            sel = selListe >= 0 ? selListe : menue; // Fokus auf dem ersten Kontakt, das Menue liegt darueber
            liste.hint = getString(R.string.hint_list);
        } else if (m == SUCHE) {
            String q = suchfeld.text();
            Punkt.Item f = new Punkt.Item(q.isEmpty() ? getString(R.string.search) : q, null, null);
            f.feld = true;
            it.add(f);
            for (Kontakt x : alle) if (treffer == null ? !x.verborgen : treffer.contains(x.id)) it.add(zeile(x));
            if (treffer != null && it.size() == 1) { Punkt.Item n = new Punkt.Item(getString(R.string.nothing_found), null, null); n.still = true; it.add(n); }
            sel = selSuche;
            liste.hint = "";
        } else if (m == KONTAKT) {
            kopf(offen.name);
            it.add(new Punkt.Item(text(LOESCHEN), null, LOESCHEN));
            it.add(new Punkt.Item(text(offen.fav ? FAV_AUS : FAV_AN), null, offen.fav ? FAV_AUS : FAV_AN));
            it.add(new Punkt.Item(text(BEARBEITEN), null, BEARBEITEN));
            it.add(new Punkt.Item(text(TEILEN), null, TEILEN));   // Punkts Optionen (arrays.xml:25-30)
            it.add(new Punkt.Item(text(SIM), null, SIM));
            int menue = it.size();
            trennerListe = menue;
            try (Cursor c = getContentResolver().query(Data.CONTENT_URI, new String[]{Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3},
                    Data.CONTACT_ID + "=? AND " + Data.MIMETYPE + " IN (?,?)",
                    new String[]{"" + offen.id, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE}, Data.MIMETYPE + " DESC, " + Data.IS_SUPER_PRIMARY + " DESC")) {
                while (c != null && c.moveToNext()) {
                    String wert = c.getString(1);
                    if (wert == null) continue;
                    if (Phone.CONTENT_ITEM_TYPE.equals(c.getString(0))) {
                        String kz = kurzVon(wert);
                        it.add(new Punkt.Item(wert, Phone.getTypeLabel(getResources(), c.getInt(2), c.getString(3)) + (kz == null ? "" : " · " + kz), new String[]{"tel", wert}));
                    } else it.add(new Punkt.Item(wert, getString(R.string.email), new String[]{"mail", wert}));
                }
            } catch (Exception ignored) { }
            sel = selKontakt >= 0 ? selKontakt : it.size() > menue ? menue : 2;   // ohne Nummer: „Bearbeiten“, nicht das SIM-Kopieren
            liste.hint = getString(R.string.hint_contact);
        } else if (m == NUMMER) {
            kopfNummer(offen.name + ": " + nummer);
            sel = selNummer; selNummer = 0;
            it.add(new Punkt.Item(text(ANRUFEN), null, ANRUFEN));
            it.add(new Punkt.Item(text(SMS), null, SMS));
            it.add(new Punkt.Item(text(KURZ), kurzVon(nummer), KURZ));
            it.add(new Punkt.Item(text(BEARBEITEN), null, NR_AENDERN));
            it.add(new Punkt.Item(text(LOESCHEN), null, NR_WEG));
        } else if (m == TASTE) {
            kopfNummer(getString(R.string.speed_dial_for, nummer));
            for (int d = 2; d <= 9; d++) {
                String n = kurz.getString("" + d, null);
                it.add(new Punkt.Item(getString(R.string.key_n, d), n == null ? getString(R.string.free) : nameVon(n), d));
                if (nummer.equals(n)) sel = d - 2;
            }
            liste.hint = getString(R.string.hint_set);
        } else if (m == UEBERSICHT) {
            kopf(getString(R.string.speed_dial_header));
            for (int d = 2; d <= 9; d++) {
                String n = kurz.getString("" + d, null);
                it.add(new Punkt.Item(n == null ? getString(R.string.key_n, d) : getString(R.string.key_n_name, d, nameVon(n)), n == null ? getString(R.string.free) : n, d));
            }
            sel = selUeber; selUeber = 0;   // nach dunklem Display an derselben Stelle weiter
            liste.hint = getString(R.string.hint_remove);
        } else if (m == EIGENE) {   // wie Punkts „My number“: oben weiss der Titel, darunter die Nummer gross
            String n = meineNummer();
            Punkt.Item z = new Punkt.Item(n == null || n.isEmpty() ? getString(R.string.no_number) : n, null, null);
            z.ueber = getString(R.string.my_number);
            it.add(z);
        } else if (m == ABGLEICH) {
            abgleichSeite(it);
            sel = Math.min(selAbgleich, it.size() - 1); selAbgleich = 0;
            liste.hint = "";
        } else if (m == KONFLIKT) {   // zwei Fassungen: gewaehlt wird die, die gelten soll
            kopf(getString(konflikt[2] == null ? R.string.sync_deleted_there : R.string.sync_two_names));
            Punkt.Item dort = new Punkt.Item(konflikt[2] == null ? getString(R.string.delete) : konflikt[2], "iCloud", DORT),
                hier = new Punkt.Item(konflikt[2] == null ? getString(R.string.sync_keep) : konflikt[1], getString(R.string.sync_phone), HIER);
            if (konflikt[2] == null) { it.add(hier); it.add(dort); } else { it.add(dort); it.add(hier); }   // Loeschen nie vorgewaehlt
            liste.hint = "";
        } else if (m == FRAGE) {
            // wie bei Punkt: Frage auf grauem Grund; Nein vorn, wie in allen Apps, wenn Ja etwas loescht
            Punkt.Item nein = new Punkt.Item(getString(R.string.no), null, NEIN), ja = new Punkt.Item(getString(R.string.yes), null, JA);
            it.add(nein); it.add(ja);
        }
        liste.set(it, sel);
        suchfeldZeigen();
        if (kopf.getVisibility() == View.VISIBLE) liste.obenFrei = 34;   // Zeilen laufen nicht unter den Namen
        if (m == LISTE) liste.trenner = trennerListe;
        if (m == FRAGE) liste.frage = frage;
        liste.requestFocus();
        if (m == ABGLEICH && Abgleich.laeuft) { liste.removeCallbacks(fertigSchauen); liste.postDelayed(fertigSchauen, 1000); }
    }

    /** Der Hintergrundlauf meldet sein Ende nicht: solange die Seite offen ist, jede Sekunde nachsehen. */
    final Runnable fertigSchauen = new Runnable() { @Override public void run() {
        if (modus != ABGLEICH || isDestroyed()) return;
        if (Abgleich.laeuft) liste.postDelayed(this, 1000); else laden();
    } };

    int selAbgleich;

    /** Seite „iCloud“: oben der Stand, darunter was zu tun ist (Fragen zuerst), dann die Schalter. */
    void abgleichSeite(List<Punkt.Item> it) {
        SharedPreferences p = Abgleich.prefs(this);
        if (!Abgleich.an(this)) {
            boolean da = Abgleich.zugang(this) != null;
            kopf(getString(da ? R.string.sync_off : R.string.sync_no_login));
            it.add(da ? new Punkt.Item(getString(R.string.sync_turn_on), null, EIN) : new Punkt.Item(getString(R.string.sync_open_calendar), null, ANMELDEN));
            return;
        }
        Abgleich.nachplanen(this);
        String fehler = p.getString("fehler", null);
        long l = p.getLong("letzte", 0);
        boolean heute = android.text.format.DateUtils.isToday(l);
        kopf(Abgleich.laeuft ? getString(R.string.sync_running) : fehler != null ? fehler : l == 0 ? "iCloud"
            : p.getInt("wartet", 0) > 0 ? getString(R.string.sync_waiting, p.getInt("anzahl", 0), p.getInt("wartet", 0))
            : getString(R.string.sync_status, p.getInt("anzahl", 0), new java.text.SimpleDateFormat(heute ? "HH:mm" : "d.M. HH:mm", Locale.getDefault()).format(new java.util.Date(l))));
        int fehlt = p.getInt("fehlt", 0), weg = p.getInt("weg", 0);
        if (fehlt > 0) it.add(paar(R.string.sync_gone_there, getString(R.string.sync_check, fehlt), FEHLT));
        if (weg > 0) it.add(paar(R.string.sync_gone_here, getString(R.string.sync_check, weg), WEG));
        for (String[] k : Abgleich.konflikte(this)) it.add(paar(R.string.sync_conflict, k[1], k));
        it.add(new Punkt.Item(getString(R.string.sync_now), null, JETZT));
        if (weg > 0) it.add(new Punkt.Item(getString(R.string.sync_restore), null, HOLEN));
        it.add(paar(R.string.sync_send, getString(Abgleich.schreiben(this) ? R.string.sync_on : R.string.sync_is_off), SENDEN));
        it.add(new Punkt.Item(getString(R.string.sync_turn_off), null, AUS));
    }

    /** „Bezeichnung Wert“ in einer Zeile, gewaehlt die Bezeichnung klein darueber. */
    Punkt.Item paar(int ueber, String wert, Object tag) {
        Punkt.Item i = new Punkt.Item(wert, null, tag);
        i.ueber = getString(ueber); i.zusammen = true;
        return i;
    }

    /** Im Hintergrund, danach Liste und Seite neu; Meldung nur bei Fehlern. */
    void abgleichen(java.util.concurrent.Callable<String> was) {
        if (Abgleich.laeuft) { sag(getString(R.string.sync_busy)); zeige(ABGLEICH); return; }
        Abgleich.laeuft = true;
        zeige(ABGLEICH);
        new Thread(() -> {
            String f = null;
            try { f = was.call(); } catch (Exception e) { f = getString(R.string.sync_failed, e.getClass().getSimpleName()); }
            finally { Abgleich.laeuft = false; }
            final String fehler = f;
            runOnUiThread(() -> { if (isDestroyed()) return; if (fehler != null) sag(fehler); laden(); });
        }).start();
    }

    Punkt.Item zeile(Kontakt x) {
        return new Punkt.Item(x.name, (x.fav ? getString(R.string.favorite_prefix) : "") + (x.nummern.isEmpty() ? getString(R.string.no_number) : x.nummern.get(0)), x);
    }

    void fragen(String text, Runnable r) {
        if (modus == UEBERSICHT) selUeber = liste.selected();   // danach steht die Auswahl wieder hier
        if (modus == ABGLEICH) selAbgleich = liste.selected();
        frage = text; ja = r; zurueck = modus; zeige(FRAGE);
    }

    String aendern;  // Formular bearbeitet diese Nummer des offenen Kontakts

    void nummerBearbeiten() {
        aendern = nummer; meine = bearbeiten = false;
        name.setVisibility(View.GONE);
        name.setText(""); nr.setText(nummer); nr.setHint(getString(R.string.number));
        nr.setSelection(nr.length());
        formAnfang = "\n" + nr.getText();
        zeige(FORM);
        kopf(offen.name);
        nr.requestFocus();
    }

    /** Nummer des offenen Kontakts ersetzen (neu) oder loeschen (neu == null); die Kurzwahl geht mit. */
    boolean nummerSetzen(String alt, String neu) {
        try {
            String wo = Data.CONTACT_ID + "=? AND " + Data.MIMETYPE + "=? AND " + Phone.NUMBER + "=?";
            String[] was = {"" + offen.id, Phone.CONTENT_ITEM_TYPE, alt};
            ContentValues v = new ContentValues();
            v.put(Phone.NUMBER, neu);
            int n = neu == null ? getContentResolver().delete(Data.CONTENT_URI, wo, was) : getContentResolver().update(Data.CONTENT_URI, v, wo, was);
            if (n == 0) return false;
        } catch (Exception e) { return false; }
        for (int d = 2; d <= 9; d++) if (alt.equals(kurz.getString("" + d, null))) {
            if (neu == null) kurz.edit().remove("" + d).apply(); else kurz.edit().putString("" + d, neu).apply();
            global(d, neu);
        }
        int i = offen.nummern.indexOf(alt);
        if (i >= 0) { if (neu == null) offen.nummern.remove(i); else offen.nummern.set(i, neu); }
        Abgleich.bald(this);
        return true;
    }

    boolean meine;   // Formular bearbeitet „Meine Nummer“

    void meineBearbeiten() {
        meine = true; bearbeiten = false;
        name.setVisibility(View.GONE);
        String n = getSharedPreferences("eigene", MODE_PRIVATE).getString("nr", null);
        if (n == null) try { n = ((TelephonyManager) getSystemService(TELEPHONY_SERVICE)).getLine1Number(); } catch (Exception ignored) { }
        name.setText(""); nr.setText(n == null ? "" : n);
        nr.setHint(getString(R.string.number));
        formAnfang = "\n" + nr.getText();
        zeige(FORM);
        kopf(text(MEINE));
        nr.requestFocus();
    }

    String meineNummer() {
        String eigen = getSharedPreferences("eigene", MODE_PRIVATE).getString("nr", null);
        if (eigen != null && !eigen.isEmpty()) return eigen;
        try {
            String n = ((TelephonyManager) getSystemService(TELEPHONY_SERVICE)).getLine1Number();
            if (n != null && !n.isEmpty()) return n;
        } catch (Exception ignored) { }
        return getString(R.string.not_on_sim);
    }

    void neu(String n, String num) {
        bearbeiten = false;
        name.setText(n == null ? "" : n);
        nr.setText(num == null ? "" : num);
        nr.setHint(getString(R.string.number));
        formAnfang = name.getText() + "\n" + nr.getText();
        if (formAnfang.length() == 1) {
            android.content.SharedPreferences da = getSharedPreferences("entwurf", MODE_PRIVATE);
            name.setText(da.getString("name", "")); nr.setText(da.getString("nr", ""));
            name.setSelection(name.length()); nr.setSelection(nr.length());
        }
        zeige(FORM);
        kopf(text(NEU));
        (n == null || n.isEmpty() ? name : nr).requestFocus();
    }

    // ---------- Aktionen ----------

    /** Der Rohkontakt, der den angezeigten Namen liefert (bei zusammengefuehrten Kontakten), sonst der erste. */
    long rawId(long kontakt) {
        try (Cursor c = getContentResolver().query(ContentUris.withAppendedId(Contacts.CONTENT_URI, kontakt), new String[]{Contacts.NAME_RAW_CONTACT_ID}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getLong(0) > 0) return c.getLong(0);
        } catch (Exception ignored) { }
        try (Cursor c = getContentResolver().query(RawContacts.CONTENT_URI, new String[]{RawContacts._ID}, RawContacts.CONTACT_ID + "=?", new String[]{"" + kontakt}, null)) {
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Exception ignored) { }
        return -1;
    }

    /** Konto fuer neue Kontakte: das synchronisierte Adressbuch mit den meisten Kontakten (z. B. DAVx5/iCloud),
     *  damit neue Kontakte mit dem Server abgeglichen werden. SIM-Konten zaehlen nicht. null = nur auf dem Telefon. */
    String[] konto() {
        if (Abgleich.an(this)) return new String[]{Abgleich.TYP, Abgleich.KONTO};
        Map<String, Integer> anzahl = new HashMap<>();
        String[] best = null; int max = 0;
        try (Cursor c = getContentResolver().query(RawContacts.CONTENT_URI, new String[]{RawContacts.ACCOUNT_TYPE, RawContacts.ACCOUNT_NAME},
                RawContacts.ACCOUNT_TYPE + " IS NOT NULL AND " + RawContacts.DELETED + "=0", null, null)) {
            while (c != null && c.moveToNext()) {
                String typ = c.getString(0), name = c.getString(1);
                if (typ == null || name == null || typ.toLowerCase(Locale.ROOT).contains("sim")) continue;
                String k = typ + "\n" + name;
                Integer n = anzahl.get(k); n = n == null ? 1 : n + 1;
                anzahl.put(k, n);
                if (n > max) { max = n; best = new String[]{typ, name}; }
            }
        } catch (Exception ignored) { }
        return best;
    }

    boolean hatNamen(long raw) {
        try (Cursor c = getContentResolver().query(Data.CONTENT_URI, new String[]{Data._ID}, Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?",
                new String[]{"" + raw, StructuredName.CONTENT_ITEM_TYPE}, null)) { return c != null && c.getCount() > 0; }
    }

    static ContentProviderOperation telefon(ContentProviderOperation.Builder b, String n) {
        return b.withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, n).withValue(Phone.TYPE, Phone.TYPE_MOBILE).build();
    }

    void speichern() {
        if (aendern != null) {
            String neu = nr.getText().toString().trim();
            if (neu.isEmpty()) { sag(getString(R.string.no_number)); return; }
            name.hideKeyboard();
            if (!neu.equals(aendern)) {
                boolean ok = nummerSetzen(aendern, neu);
                if (ok) gut(getString(R.string.saved)); else sag(getString(R.string.save_failed));
                if (ok) nummer = neu;
            }
            fertig(); laden(); return;
        }
        if (meine) {
            getSharedPreferences("eigene", MODE_PRIVATE).edit().putString("nr", nr.getText().toString().trim()).apply();
            name.hideKeyboard(); meine = false; name.setVisibility(View.VISIBLE);
            gut(getString(R.string.saved)); zeige(EIGENE); return;
        }
        String n = name.getText().toString().trim(), num = nr.getText().toString().trim();
        if (n.isEmpty() && (bearbeiten || num.isEmpty())) { sag(getString(R.string.name_missing)); name.requestFocus(); return; }
        name.hideKeyboard();
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        if (bearbeiten) {
            long raw = rawId(offen.id);
            if (raw >= 0 && !n.isEmpty() && !n.equals(offen.name)) {
                if (!hatNamen(raw)) ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, raw) // Firma: bisher nur der Firmenname
                    .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE).withValue(StructuredName.DISPLAY_NAME, n).build());
                else ops.add(ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                    .withSelection(Data.RAW_CONTACT_ID + "=? AND " + Data.MIMETYPE + "=?", new String[]{"" + raw, StructuredName.CONTENT_ITEM_TYPE})
                    .withValue(StructuredName.DISPLAY_NAME, n).withValue(StructuredName.GIVEN_NAME, null)
                    .withValue(StructuredName.FAMILY_NAME, null).withValue(StructuredName.MIDDLE_NAME, null).build());
            }
            if (raw >= 0 && !num.isEmpty()) ops.add(telefon(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, raw), num));
        } else if (!n.isEmpty() || !num.isEmpty()) {
            String[] k = konto();
            ops.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, k == null ? null : k[0]).withValue(RawContacts.ACCOUNT_NAME, k == null ? null : k[1]).build());
            ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE).withValue(StructuredName.DISPLAY_NAME, n.isEmpty() ? num : n).build());
            if (!num.isEmpty()) ops.add(telefon(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0), num));
        }
        if (!ops.isEmpty()) {
            try {
                getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
                gut(getString(R.string.saved));
                hinzuVorher = null;
                Abgleich.bald(this);
                setResult(RESULT_OK);
            } catch (Exception e) { sag(getString(R.string.save_failed)); return; }   // die Eingabe bleibt stehen
        }
        fertig();
    }

    /** Nummer aus dem Telefon einem vorhandenen Kontakt hinzufuegen. */
    void hinzufuegen(Kontakt x) {
        long raw = rawId(x.id);
        ArrayList<ContentProviderOperation> ops = new ArrayList<>();
        ops.add(telefon(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, raw), hinzu));
        try {
            if (raw < 0) throw new IllegalStateException("kein Rohkontakt");
            getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
            gut(getString(R.string.added_to, x.name));
            Abgleich.bald(this);
            setResult(RESULT_OK);
        } catch (Exception e) { sag(getString(R.string.save_failed)); }
        finish();
    }

    void fertig() {
        if (aendern != null) { aendern = null; name.setVisibility(View.VISIBLE); selNummer = 3; zeige(NUMMER); return; }
        if (meine) { meine = false; name.setVisibility(View.VISIBLE); zeige(EIGENE); return; }
        boolean warBearbeiten = bearbeiten;
        bearbeiten = false;
        if (!warBearbeiten) { name.setText(""); nr.setText(""); getSharedPreferences("entwurf", MODE_PRIVATE).edit().clear().apply(); }
        if (hinzuVorher != null) { hinzu = hinzuVorher; hinzuVorher = null; selListe = 0; zeige(LISTE); return; }
        if (vonAussen && !warBearbeiten) { finish(); return; }
        laden();
        zeige(warBearbeiten ? KONTAKT : LISTE);
    }

    void anrufen(String n) {
        try { startActivity(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", n, null))); }
        catch (Exception e) { sag(getString(R.string.calling_not_allowed)); }
    }

    void sms(String n) {
        if (!Apps.starte(this, new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n, null)), Apps.NACHRICHTEN)) sag(getString(R.string.no_messages_app));
    }

    void favorit(Kontakt x) {
        ContentValues v = new ContentValues();
        v.put(Contacts.STARRED, x.fav ? 0 : 1);
        try {
            getContentResolver().update(ContentUris.withAppendedId(Contacts.CONTENT_URI, x.id), v, null, null);
            x.fav = !x.fav;
            sag(getString(x.fav ? R.string.added_to_favorites : R.string.removed_from_favorites));
        } catch (Exception e) { sag(getString(R.string.change_not_allowed)); }
        laden();
    }

    /** Kurzwahl in den eigenen Einstellungen; zusaetzlich in Settings.Global (mp02_kurzN) fuer das Telefon, falls erlaubt. */
    void kurzwahl(int d, String n) {
        if (n == null) kurz.edit().remove("" + d).apply(); else kurz.edit().putString("" + d, n).apply();
        for (int t = 2; t <= 9; t++) // eine Nummer liegt nur auf einer Taste
            if (t != d && n != null && n.equals(kurz.getString("" + t, null))) { kurz.edit().remove("" + t).apply(); global(t, null); }
        boolean ok = global(d, n);
        sag(getString(n == null ? R.string.speed_dial_removed : R.string.speed_dial_set, d) + (ok ? "" : getString(R.string.only_here)));
    }

    boolean global(int d, String n) {
        try { Settings.Global.putString(getContentResolver(), "mp02_kurz" + d, n); return true; }
        catch (SecurityException e) { return false; }
    }

    // ---------- Tasten ----------

    /** In der Sucheingabe leert gehaltenes Zurueck das Feld. */
    @Override protected boolean zurueckGehalten() { Punkt.Item i = liste.current(); return modus == SUCHE && i != null && i.feld; }

    /** Hoch und runter wechseln im Formular das Feld; sonst nimmt die Eingabezeile die Taste fuer sich. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int c = e.getKeyCode();
        if (modus == FORM && aendern == null && !meine && e.getAction() == KeyEvent.ACTION_DOWN && (c == KeyEvent.KEYCODE_DPAD_DOWN && name.hasFocus() || c == KeyEvent.KEYCODE_DPAD_UP && nr.hasFocus())) {
            (c == KeyEvent.KEYCODE_DPAD_DOWN ? nr : name).requestFocus();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (modus == FORM) {
            if (c == KeyEvent.KEYCODE_BACK) {   // wie Punkt: Aenderungen verwerfen? (Nein zuerst)
                feldVorher = nr.hasFocus() ? nr : name;
                name.hideKeyboard();
                if ((name.getText() + "\n" + nr.getText()).equals(formAnfang)) { feldVorher = null; fertig(); }
                else fragen(getString(R.string.discard_changes), () -> { feldVorher = null; fertig(); });
                return true;
            }
            if (c == KeyEvent.KEYCODE_CALL) { speichern(); return true; }   // Anruftaste speichert wie bei Punkt
            if (c == KeyEvent.KEYCODE_DPAD_DOWN && name.hasFocus()) { nr.requestFocus(); return true; }
            if (c == KeyEvent.KEYCODE_DPAD_UP && nr.hasFocus()) { name.requestFocus(); return true; }
            if ((c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) && nr.hasFocus()) { speichern(); return true; }
            return super.onKeyDown(c, e);
        }
        Punkt.Item i = liste.current();
        Object tag = i == null ? null : i.tag;
        String[] feld = tag instanceof String[] ? (String[]) tag : null;
        Kontakt x = tag instanceof Kontakt ? (Kontakt) tag : null;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); if (modus == LISTE) bewegt = true; suchfeldZeigen(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); if (modus == LISTE) bewegt = true; suchfeldZeigen(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (modus == EIGENE) { meineBearbeiten(); return true; }   // wie Punkt: Eingabefeld, darunter Speichern
                punkt(tag); return true;
            case KeyEvent.KEYCODE_CALL: {
                String n = feld != null && "tel".equals(feld[0]) ? feld[1] : modus == NUMMER ? nummer : null;
                if (x != null) {
                    if (x.nummern.size() == 1) n = x.nummern.get(0);
                    else if (x.nummern.size() > 1) { ausSuche = modus == SUCHE; offen = x; selKontakt = -1; zeige(KONTAKT); return true; } // erst Nummer waehlen
                }
                if (n != null) anrufen(n); else if (x != null) sag(getString(R.string.no_number));
                return true;
            }
            case KeyEvent.KEYCODE_F1:   // wie Punkt: Nachrichtentaste schreibt an den Kontakt
            case KeyEvent.KEYCODE_POUND: {
                if (modus == SUCHE && i != null && i.feld) { if (c == KeyEvent.KEYCODE_POUND) suchfeld.umschalten(); return true; }
                String n = feld != null && "tel".equals(feld[0]) ? feld[1] : modus == NUMMER ? nummer : x != null && !x.nummern.isEmpty() ? x.nummern.get(0) : null;
                if (n != null) sms(n);
                return true;
            }
            case KeyEvent.KEYCODE_BACK:
                if (modus == SUCHE) {   // wie Punkt: in der Eingabe loescht Zurueck einen Buchstaben (gehalten: alles), sonst zur Liste
                    if (i != null && i.feld && suchfeld.loeschen(e.getRepeatCount() > 0)) return true;
                    if (e.getRepeatCount() == 0) { suchLauf++; zeige(LISTE); }
                    return true;
                }
                if (modus == LISTE || (vonAussen && modus == KONTAKT) || direkt && (modus == UEBERSICHT || modus == ABGLEICH)) return super.onKeyDown(c, e);
                if (modus == TASTE) selNummer = 2;
                zeige(modus == FRAGE ? zurueck : modus == NUMMER ? KONTAKT : modus == TASTE ? NUMMER : modus == KONTAKT ? start() : modus == KONFLIKT ? ABGLEICH : LISTE);
                return true;
            default: break;
        }
        if (modus == TASTE && c >= KeyEvent.KEYCODE_2 && c <= KeyEvent.KEYCODE_9) { kurzwahl(c - KeyEvent.KEYCODE_0, nummer); selNummer = 2; zeige(NUMMER); return true; }
        if ((modus == LISTE || modus == SUCHE) && c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) {
            if (modus == LISTE) { if (e.getRepeatCount() == 0) sucheAuf(c); return true; }
            if (i == null || !i.feld) { selSuche = 0; zeige(SUCHE); }   // auch aus den Treffern heraus weitertippen
            suchfeld.taste(c, e.getRepeatCount());
            return true;
        }
        return super.onKeyDown(c, e);
    }

    void punkt(Object tag) {
        if (ERLAUBEN.equals(tag)) { erbitten(1, RECHTE); return; }
        if (tag instanceof Kontakt) {
            Kontakt x = (Kontakt) tag;
            if (hinzu != null) { hinzufuegen(x); return; }
            ausSuche = modus == SUCHE;
            offen = x; selKontakt = -1; zeige(KONTAKT);
            return;
        }
        if (tag instanceof String[]) {
            String[] f = (String[]) tag;
            if (modus == ABGLEICH) { konflikt = f; zeige(KONFLIKT); return; }
            if ("tel".equals(f[0])) { nummer = f[1]; zeige(NUMMER); }
            else try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", f[1], null))); } catch (Exception e) { sag(getString(R.string.no_mail_app)); }
            return;
        }
        if (tag instanceof Integer) {
            final int d = (Integer) tag;
            if (modus == TASTE) { kurzwahl(d, nummer); selNummer = 2; zeige(NUMMER); }
            else if (kurz.getString("" + d, null) != null) fragen(getString(R.string.remove_speed_dial_n, d), () -> { kurzwahl(d, null); zeige(UEBERSICHT); });
            return;
        }
        if (!(tag instanceof String)) return;
        switch ((String) tag) {
            case NEU: { String h = hinzu; hinzuVorher = hinzu; hinzu = null; neu(null, h); break; }
            case SUCHEN: sucheAuf(0); break;
            case MEINE: zeige(EIGENE); break;
            case KURZWAHL: zeige(UEBERSICHT); break;
            case ICLOUD: zeige(ABGLEICH); break;
            case ANMELDEN: {
                Intent k = getPackageManager().getLaunchIntentForPackage("de.schlenstedt.mp02.kalender");
                if (k != null) startActivity(k); else sag(getString(R.string.sync_no_calendar));
                break;
            }
            case EIN: if (Abgleich.einschalten(this)) abgleichen(() -> Abgleich.lauf(this)); else sag(getString(R.string.change_not_allowed)); break;
            case JETZT: abgleichen(() -> Abgleich.lauf(this)); break;
            case SENDEN:
                if (Abgleich.laeuft) break;
                if (Abgleich.schreiben(this)) { Abgleich.schreibenAus(this); zeige(ABGLEICH); }
                else fragen(getString(R.string.sync_send_question), () -> abgleichen(() -> Abgleich.schreibenAn(this)));
                break;
            case AUS:
                if (Abgleich.laeuft) break;
                fragen(getString(R.string.sync_off_question, Abgleich.prefs(this).getInt("anzahl", 0)), () -> abgleichen(() -> { Abgleich.ausschalten(this); return null; }));
                break;
            case FEHLT: case WEG: {
                final boolean dort = WEG.equals(tag);
                final int n = Abgleich.prefs(this).getInt(dort ? "weg" : "fehlt", 0);
                fragen(getString(dort ? R.string.sync_delete_there : R.string.sync_delete_here, n), () -> {
                    Abgleich.freigeben(this, dort ? "frei_icloud" : "frei_telefon", n);
                    abgleichen(() -> Abgleich.lauf(this));
                });
                break;
            }
            case HOLEN: abgleichen(() -> { Abgleich.wiederherstellen(this); return Abgleich.lauf(this); }); break;
            case HIER: case DORT: {
                final String id = konflikt[0]; final boolean hier = HIER.equals(tag);
                abgleichen(() -> { Abgleich.entscheide(this, id, hier); return Abgleich.lauf(this); });
                break;
            }
            case LOESCHEN: {
                final Kontakt x = offen;
                fragen(getString(R.string.delete_name, x.name), () -> {
                    try { getContentResolver().delete(ContentUris.withAppendedId(Contacts.CONTENT_URI, x.id), null, null); Abgleich.bald(this); }   // wie bei Punkt ohne Meldung, der Kontakt ist weg
                    catch (Exception ex) { sag(getString(R.string.delete_not_allowed)); }
                    offen = null; alle.remove(x);   // gleich weg, nicht erst nach dem Nachladen; die Auswahl steht dann auf dem Nachbarn
                    if (vonAussen) { finish(); return; }
                    laden();
                    zeige(start());
                });
                break;
            }
            case FAV_AN: case FAV_AUS: favorit(offen); break;
            case TEILEN: {   // wie Punkt: Name und Nummern als Text in eine neue Nachricht
                StringBuilder b = new StringBuilder(offen.name);
                for (String n : offen.nummern) b.append('\n').append(n);
                if (!Apps.starte(this, new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", b.toString()), Apps.NACHRICHTEN)) sag(getString(R.string.no_messages_app));
                break;
            }
            case SIM: {   // SIM-Speicher schreibt nur Punkts System-App: auf dem MP02 dorthin, sonst Hinweis
                Uri u = ContentUris.withAppendedId(Contacts.CONTENT_URI, offen.id);
                if (!Punkt.MP02) { sag(getString(R.string.sim_not_possible)); break; }
                try { startActivity(new Intent(Intent.ACTION_VIEW, u).setClassName("com.android.contacts", "com.android.contacts.activities.SimcomSingleContactActivity")); }
                catch (Exception e) { sag(getString(R.string.sim_not_possible)); }
                break;
            }
            case BEARBEITEN:
                bearbeiten = true;
                zeige(FORM);
                name.setText(offen.name); name.setSelection(name.length());   // weiterschreiben, nicht davor
                nr.setText("");
                nr.setHint(getString(R.string.another_number));
                formAnfang = name.getText() + "\n" + nr.getText();
                kopf(text(BEARBEITEN));
                name.requestFocus();
                break;
            case NR_AENDERN: nummerBearbeiten(); break;
            case NR_WEG: selNummer = 4; fragen(getString(R.string.delete_number), () -> {
                    boolean ok = nummerSetzen(nummer, null);
                    if (!ok) sag(getString(R.string.delete_not_allowed));
                    selNummer = 0; selKontakt = -1; zeige(ok ? KONTAKT : NUMMER); laden();
                });
                break;
            case ANRUFEN: anrufen(nummer); break;
            case SMS: sms(nummer); break;
            case KURZ: zeige(TASTE); break;
            case NEIN: zeige(zurueck); break;
            case JA: if (ja != null) ja.run(); break;
            default: break;
        }
    }
}
