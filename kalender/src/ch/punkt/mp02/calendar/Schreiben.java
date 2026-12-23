package ch.punkt.mp02.calendar;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * Termine ueber die eigene iCloud-Anmeldung anlegen, aendern und loeschen (CalDAV).
 * Vor jeder Aenderung wird der Termin frisch vom Server geholt: Serien und Termine mit Gaesten bleiben unberuehrt, und
 * wurde er inzwischen woanders geaendert, wird nichts ueberschrieben. Gegen gleichzeitige Aenderungen schuetzt If-Match.
 */
final class Schreiben {
    /** Meldung fuer den Bildschirm; veraltet = der gezeigte Termin stimmt nicht mehr, die App muss neu laden. */
    static final class Fehler extends Exception {
        final boolean veraltet;
        Fehler(String s, boolean veraltet) { super(s); this.veraltet = veraltet; }
    }

    private Schreiben() {}

    /** Neuer Termin. uid bleibt je Formular gleich: ein zweiter Versuch nach einem Abbruch legt keinen doppelten an. */
    static void anlegen(Context c, Ev e, Agenda.Kal kal, String uid) throws Fehler {
        String url = kal.url + (kal.url.endsWith("/") ? "" : "/") + uid + ".ics";
        try {
            Sync.Antwort a = Sync.http(c, "PUT", url, IcsText.neu(e, uid, TimeZone.getDefault(), System.currentTimeMillis()), "If-None-Match", "*");
            if (a.code == 412) {   // der erste Versuch kam doch an
                Sync.Antwort da = holen(c, url);
                if (da.code != 200) throw new Fehler(c.getString(R.string.no_sync, "HTTP " + da.code), false);
                Ev alt = lesen(da.text, kal.name);
                if (alt == null || !uid.equals(alt.uid)) throw new Fehler(c.getString(R.string.ed_save_failed), false);
                if (!gleich(alt, e)) a = Sync.http(c, "PUT", url, IcsText.aendern(da.text, alt, e, TimeZone.getDefault(), System.currentTimeMillis()), "If-Match", da.etag);
                else a = da;
            }
            pruefe(c, a);
            merken(c, url, kal);
        } catch (Fehler f) { throw f; }
        catch (Exception x) { throw netz(c, x); }
    }

    /** alt = Termin, wie er auf dem Bildschirm stand; neu = Stand aus dem Formular. */
    static void aendern(Context c, Ev alt, Ev neu) throws Fehler {
        Agenda.Kal kal = Sync.kalender(c, alt);
        try {
            Sync.Antwort da = holen(c, alt.href);
            Ev jetzt = aktuell(c, da, alt, neu);
            if (!gleich(jetzt, neu)) pruefe(c, Sync.http(c, "PUT", alt.href, IcsText.aendern(da.text, jetzt, neu, TimeZone.getDefault(), System.currentTimeMillis()), "If-Match", da.etag));
            merken(c, alt.href, kal);
        } catch (Fehler f) { throw f; }
        catch (Exception x) { throw netz(c, x); }
    }

    static void loeschen(Context c, Ev alt) throws Fehler {
        try {
            Sync.Antwort da = holen(c, alt.href);
            if (da.code != 404 && da.code != 410) {
                aktuell(c, da, alt, null);
                Sync.Antwort a = Sync.http(c, "DELETE", alt.href, null, "If-Match", da.etag);
                if (a.code != 404 && a.code != 410) pruefe(c, a);
            }
            Sync.ersetzen(c, alt.href, new ArrayList<>());
        } catch (Fehler f) { throw f; }
        catch (Exception x) { throw netz(c, x); }
    }

    /** Der Termin, wie er jetzt auf dem Server steht, falls er hier bearbeitet werden darf. */
    private static Ev aktuell(Context c, Sync.Antwort da, Ev alt, Ev neu) throws Fehler {
        if (da.code == 404 || da.code == 410) throw new Fehler(c.getString(R.string.ed_gone), true);
        pruefe(c, da);
        switch (IcsText.art(da.text)) {
            case IcsText.SERIE: throw new Fehler(c.getString(R.string.ed_series), true);
            case IcsText.GAESTE: throw new Fehler(c.getString(R.string.ed_guests), true);
            case IcsText.EINZELN: break;
            default: throw new Fehler(c.getString(R.string.ed_save_failed), true);
        }
        Ev jetzt = lesen(da.text, alt.cal);
        // Ohne ETag liesse sich eine gleichzeitige Aenderung nicht erkennen: dann lieber nichts schreiben
        if (jetzt == null || da.etag == null) throw new Fehler(c.getString(R.string.ed_save_failed), true);
        if (neu != null && gleich(jetzt, neu)) return jetzt;   // ein frueherer Versuch kam an, nur die Antwort fehlte
        // Beim Aendern bleibt eine woanders ergaenzte Notiz ohnehin stehen; beim Loeschen ginge sie ungesehen verloren
        if (!gleich(jetzt, alt) || (neu == null && !jetzt.note.equals(alt.note))) throw new Fehler(c.getString(R.string.ed_conflict), true);
        return jetzt;
    }

    static boolean gleich(Ev a, Ev b) {
        return a.title.equals(b.title) && a.location.equals(b.location) && a.start == b.start && a.end == b.end
            && a.allDay == b.allDay && a.erinnerung() == b.erinnerung();
    }

    private static Ev lesen(String ics, String kal) {
        List<Ev> l = new ArrayList<>();
        Ics.parse(ics, kal, Long.MIN_VALUE / 2, Long.MAX_VALUE / 2, l);
        return l.size() == 1 ? l.get(0) : null;
    }

    /** Termin samt ETag; manche Server nennen ihn nur auf Nachfrage. */
    private static Sync.Antwort holen(Context c, String url) throws Exception {
        Sync.Antwort a = Sync.http(c, "GET", url, null, null, null);
        if (a.code == 200 && a.etag == null) {
            String[] e = Sync.etag(c, url);
            a.etag = e[0];
        }
        return a;
    }

    /** Nach dem Schreiben den Stand des Servers in den Zwischenspeicher uebernehmen; klappt das nicht, holt ihn der naechste Abgleich. */
    private static void merken(Context c, String url, Agenda.Kal kal) {
        try {
            Sync.Antwort a = holen(c, url);
            if (a.code == 200) Sync.ersetzen(c, url, Sync.lesen(a.text, url, kal, Long.MIN_VALUE / 2, Long.MAX_VALUE / 2));
            else Sync.veraltet(c);
        } catch (Exception ignored) { Sync.veraltet(c); }
    }

    private static void pruefe(Context c, Sync.Antwort a) throws Fehler {
        if (a.code < 300) return;
        if (a.code == 401) throw new Fehler(c.getString(R.string.wrong_password), false);
        if (a.code == 403) throw new Fehler(c.getString(R.string.ed_read_only), false);
        if (a.code == 404 || a.code == 410) throw new Fehler(c.getString(R.string.ed_gone), true);
        if (a.code == 409 || a.code == 412) throw new Fehler(c.getString(R.string.ed_conflict), true);
        throw new Fehler(c.getString(R.string.no_sync, "HTTP " + a.code), false);
    }

    private static Fehler netz(Context c, Exception x) {
        return new Fehler(x instanceof java.io.IOException ? c.getString(R.string.common_no_connection) : c.getString(R.string.ed_save_failed), false);
    }
}
