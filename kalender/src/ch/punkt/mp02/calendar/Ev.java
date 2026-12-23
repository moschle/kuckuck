package ch.punkt.mp02.calendar;

import org.json.JSONObject;

/** Ein Termin (ein Vorkommnis; Wiederholungen sind bereits aufgeloest). */
final class Ev implements Comparable<Ev> {
    long start, end;
    boolean allDay;
    int rem = -1; // Erinnerung in Minuten vor Beginn, -1 = keine
    int[] rems = {};  // alle Erinnerungen in Minuten vor Beginn; negativ = danach (ganztaegig: „am Tag um 9 Uhr“)
    String title = "", location = "", cal = "", uid = "", note = "";
    // Nur aus Androids Kalenderspeicher (Agenda): Termin-ID, Kalender, Serie, darf geaendert werden
    long id = -1, calId = -1;
    boolean serie, schreibbar;
    // Nur aus der eigenen iCloud-Anmeldung (Sync): Adresse des Termins auf dem Server, Kalender, Gaeste eingeladen
    String href = "", kal = "";
    boolean gaeste;
    static final int KEINE = Integer.MIN_VALUE;

    /** Die Erinnerung, die das Formular zeigt und aendert: Minuten vor Beginn, negativ = danach, KEINE = ohne. */
    int erinnerung() {
        if (rems.length == 0) return rem < 0 ? KEINE : rem;
        for (int m : rems) if (m >= 0) return m;
        return rems[rems.length - 1];
    }

    void erinnerung(int min) {
        rem = min == KEINE || min < 0 ? -1 : min;
        rems = min == KEINE ? new int[0] : new int[]{min};
    }

    /** Zeitpunkte aller Erinnerungen dieses Termins. */
    long[] erinnerungen() {
        if (rems.length == 0) return rem < 0 || allDay ? new long[0] : new long[]{start - rem * 60000L};
        long[] z = new long[rems.length];
        for (int i = 0; i < z.length; i++) z[i] = start - rems[i] * 60000L;
        return z;
    }

    /** Notiz fuer die Anzeige: Kalender von Google und Outlook schicken HTML; hoechstens eine Leerzeile, gekuerzt. */
    static String notiz(String s) {
        if (s == null) return "";
        if (s.matches("(?is).*<(br|p|a|b|i|div|span|html|ul|ol|li|table)\\b[^>]*>.*")) s = android.text.Html.fromHtml(s, 0).toString();
        s = s.replace("\r", "").replace('\u00a0', ' ').replaceAll("[ \\t]+\n", "\n").replaceAll("\n{3,}", "\n\n").trim();
        return s.length() > 4000 ? s.substring(0, 4000).trim() + " …" : s;
    }

    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("s", start); o.put("e", end); o.put("a", allDay);
        o.put("t", title); o.put("l", location); o.put("c", cal); o.put("u", uid); o.put("r", rem);
        org.json.JSONArray m = new org.json.JSONArray();
        for (int x : rems) m.put(x);
        o.put("m", m);
        if (!note.isEmpty()) o.put("n", note);
        if (!href.isEmpty()) { o.put("h", href); o.put("k", kal); o.put("w", serie); o.put("g", gaeste); }
        return o;
    }

    static Ev fromJson(JSONObject o) {
        Ev e = new Ev();
        e.start = o.optLong("s"); e.end = o.optLong("e"); e.allDay = o.optBoolean("a");
        e.title = o.optString("t"); e.location = o.optString("l"); e.cal = o.optString("c"); e.uid = o.optString("u"); e.note = o.optString("n"); e.rem = o.optInt("r", -1);
        e.href = o.optString("h"); e.kal = o.optString("k"); e.serie = o.optBoolean("w"); e.gaeste = o.optBoolean("g");
        org.json.JSONArray m = o.optJSONArray("m");
        if (m != null) { e.rems = new int[m.length()]; for (int i = 0; i < e.rems.length; i++) e.rems[i] = m.optInt(i); }
        return e;
    }

    @Override public int compareTo(Ev o) {
        if (allDay != o.allDay) return allDay ? -1 : 1;
        return Long.compare(start, o.start);
    }
}
