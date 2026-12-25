package de.schlenstedt.mp02.wecker;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Wecker speichern und stellen. Es ist immer nur EIN Systemwecker fuer die Wecker gestellt (der naechste)
 * und einer fuer den Timer – beide ueber setAlarmClock, damit sie in der Statusleiste erscheinen.
 * Als Empfaenger: nach Neustart, Zeit- oder Zeitzonenwechsel und Update neu stellen.
 */
public class Plan extends BroadcastReceiver {
    static final class W {
        int id, h, m, tage; // tage: Bit 0 = Mo … Bit 6 = So; 0 = einmal
        boolean an = true;
        String ton = "";
        String name = ""; // Erinnerung (z. B. aus Notizen): steht beim Klingeln statt „Alarm“
        // Wie bei Mudita je Wecker oder fuer alle (Standard). -1 = wie Standard.
        int anschwellen = -1; // Sekunden bis volle Lautstaerke, 0 = sofort laut
        int vorwecken = -1;   // Minuten vorher ein leiser Gong, 0 = aus
        int schlummer = -1;   // Minuten, 0 = kein Schlummern
        int wiederholen = -1; // hoechstens so oft schlummern, 0 = unbegrenzt
        int vibration = -1;   // 1 = an, 0 = aus
    }

    /** Ids ohne eigenen Eintrag in der Liste: Wecken der Schlafenszeit. */
    static final int AUFWACHEN = -2;

    static final int[] ANSCHWELLEN = {0, 15, 30, 60, 120}, VORWECKEN = {0, 5, 10, 15}, SCHLUMMER = {0, 5, 9, 10, 15}, WIEDERHOLEN = {1, 2, 3, 5, 0};


    @Override public void onReceive(Context c, Intent i) {
        if (i != null && Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) {
            // Die Stoppuhr zaehlt mit der Zeit seit dem Systemstart: nach einem Neustart gilt die alte Basis nicht mehr
            // (sonst liefe sie spaeter scheinbar von selbst weiter). Angehalten mit dem zuletzt gesicherten Stand.
            if (sp(c).getLong("uhrBasis", 0) != 0) sp(c).edit().putLong("uhrBasis", 0).apply();
        }
        verpasst(c);
        planen(c);
    }

    /**
     * War der naechste Wecker faellig, waehrend das Telefon aus war (oder die Uhr ueber ihn hinweg gestellt wurde), hat ihn
     * niemand gehoert: als Benachrichtigung melden statt still den naechsten zu stellen. Ein einmaliger Wecker geht dabei aus,
     * sonst klingelte er einen Tag spaeter. Klingelt ein Wecker normal, stellt Alarm sofort neu: „naechster“ liegt dann vorn.
     */
    static void verpasst(Context c) {
        if (!uhrOk()) return;
        SharedPreferences sp = sp(c);
        long war = sp.getLong("naechster", 0);
        if (war <= 0 || war > System.currentTimeMillis() - 120000) return;
        int id = sp.getInt("naechsterId", -1);
        String name = "";
        if ("wecker".equals(sp.getString("naechsterArt", "")) && id >= 0) {
            List<W> l = laden(c);
            for (W w : l) if (w.id == id) { name = w.name; if (w.tage == 0) w.an = false; }
            speichern(c, l);
        }
        sp.edit().putLong("naechster", 0).apply();   // nur einmal melden
        try {
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(war);
            String zeit = de.schlenstedt.mp02.ui.Punkt.uhr(c, k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE));
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new android.app.NotificationChannel("verpasst", c.getString(R.string.missed_alarm), android.app.NotificationManager.IMPORTANCE_DEFAULT));
            nm.notify(6, new android.app.Notification.Builder(c, "verpasst").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(c.getString(R.string.missed_alarm)).setContentText(name.isEmpty() ? zeit : zeit + " " + name)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), 0)).setAutoCancel(true).build());
        } catch (Exception ignored) { }
    }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("wecker", Context.MODE_PRIVATE); }

    static List<W> laden(Context c) {
        List<W> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("liste", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                W w = new W();
                w.id = o.optInt("id"); w.h = o.optInt("h"); w.m = o.optInt("m"); w.tage = o.optInt("tage");
                w.an = o.optBoolean("an", true); w.ton = o.optString("ton", ""); w.name = o.optString("name", "");
                felder(o, w);
                l.add(w);
            }
        } catch (Exception ignored) { }
        Collections.sort(l, (x, y) -> Integer.compare(x.h * 60 + x.m, y.h * 60 + y.m));
        return l;
    }

    static void speichern(Context c, List<W> l) {
        JSONArray a = new JSONArray();
        try {
            for (W w : l) a.put(json(w));
        } catch (Exception ignored) { }
        sp(c).edit().putString("liste", a.toString()).apply();
    }

    static JSONObject json(W w) throws Exception {
        return new JSONObject().put("id", w.id).put("h", w.h).put("m", w.m).put("tage", w.tage).put("an", w.an).put("ton", w.ton).put("name", w.name)
            .put("anschwellen", w.anschwellen).put("vorwecken", w.vorwecken).put("schlummer", w.schlummer)
            .put("wiederholen", w.wiederholen).put("vibration", w.vibration);
    }

    static void felder(JSONObject o, W w) {
        w.anschwellen = o.optInt("anschwellen", -1); w.vorwecken = o.optInt("vorwecken", -1); w.schlummer = o.optInt("schlummer", -1);
        w.wiederholen = o.optInt("wiederholen", -1); w.vibration = o.optInt("vibration", -1);
    }

    /**
     * Standard fuer alle Wecker (und fuer das Wecken der Schlafenszeit). Voreinstellung: 30 s anschwellen,
     * 5 Minuten vorher sanft wecken (wie frueher „Sanft wecken“ im Helfer), 9 Minuten schlummern, hoechstens 3×, Vibration an.
     */
    static W standard(Context c) {
        W w = new W();
        w.id = AUFWACHEN;
        w.anschwellen = 30; w.vorwecken = 5; w.schlummer = 9; w.wiederholen = 3; w.vibration = 1;
        try {
            JSONObject o = new JSONObject(sp(c).getString("standard", "{}"));
            w.ton = o.optString("ton", "");
            w.anschwellen = o.optInt("anschwellen", 30); w.vorwecken = o.optInt("vorwecken", 5); w.schlummer = o.optInt("schlummer", 9);
            w.wiederholen = o.optInt("wiederholen", 3); w.vibration = o.optInt("vibration", 1);
        } catch (Exception ignored) { }
        return w;
    }

    static void standardSichern(Context c, W w) {
        try { sp(c).edit().putString("standard", json(w).toString()).apply(); } catch (Exception ignored) { }
    }

    /** Wirksame Einstellungen eines Weckers: eigene Werte, sonst Standard. Ton: eigener, sonst Standard-Ton, sonst System. */
    static W wirksam(Context c, int id) {
        W s = standard(c);
        if (id == AUFWACHEN) return s;
        for (W w : laden(c)) if (w.id == id) {
            W r = new W();
            r.id = w.id; r.h = w.h; r.m = w.m; r.tage = w.tage; r.an = w.an; r.name = w.name;
            r.ton = w.ton.isEmpty() ? s.ton : w.ton;
            r.anschwellen = w.anschwellen < 0 ? s.anschwellen : w.anschwellen;
            r.vorwecken = w.vorwecken < 0 ? s.vorwecken : w.vorwecken;
            r.schlummer = w.schlummer < 0 ? s.schlummer : w.schlummer;
            r.wiederholen = w.wiederholen < 0 ? s.wiederholen : w.wiederholen;
            r.vibration = w.vibration < 0 ? s.vibration : w.vibration;
            return r;
        }
        return s; // z. B. geloeschter Wecker beim Schlummern
    }

    static int neueId(Context c) {
        int n = sp(c).getInt("naechsteId", 1);
        sp(c).edit().putInt("naechsteId", n + 1).apply();
        return n;
    }

    static long naechste(W w, long jetzt) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(jetzt);
        c.set(Calendar.HOUR_OF_DAY, w.h); c.set(Calendar.MINUTE, w.m); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        for (int i = 0; i < 8; i++) {
            int tag = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;
            if (c.getTimeInMillis() > jetzt && (w.tage == 0 || (w.tage & (1 << tag)) != 0)) return c.getTimeInMillis();
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        return Long.MAX_VALUE;
    }

    static String tage(Context c, int t) {
        if (t == 0) return c.getString(R.string.once);
        if (t == 0x7f) return c.getString(R.string.every_day);
        if (t == 0x1f) return c.getString(R.string.weekdays);
        if (t == 0x60) return c.getString(R.string.weekend);
        String[] tag = c.getResources().getStringArray(R.array.days_short);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((t & (1 << i)) != 0) b.append(b.length() > 0 ? " " : "").append(tag[i]);
        return b.toString();
    }

    /** Zeile wie im Original (Alarm.toMpString): „07:30 Wochentage“, einmalige mit „Heute“/„Morgen“. */
    static String zeile(Context ctx, W w) {
        String z = de.schlenstedt.mp02.ui.Punkt.uhr(ctx, w.h, w.m) + " ";
        if (w.tage != 0) return z + tage(ctx, w.tage);
        Calendar c = Calendar.getInstance();
        boolean morgen = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE) >= w.h * 60 + w.m;
        return z + ctx.getString(morgen ? R.string.tomorrow : R.string.today);
    }

    static String bis(Context c, long t) {
        long min = Math.max(1, (t - System.currentTimeMillis() + 59999) / 60000);
        return min >= 60 ? c.getString(R.string.in_h_min, min / 60, min % 60) : c.getString(R.string.in_min, min);
    }

    static PendingIntent klingeln(Context c, int nr, String art, int id, String ton) {
        // "art" bleibt nach dem Schlummern erhalten: wecker, aufwachen (Schlafenszeit) oder timer
        Intent i = new Intent(c, Alarm.class).putExtra("art", art).putExtra("id", id).putExtra("ton", ton)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, nr, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /**
     * Wartendes Schlummern verwerfen, wenn sein Wecker ausgeschaltet oder geloescht wird (id) bzw. alle geloescht
     * werden (alle). Sonst klingelte er nach den Schlummer-Minuten noch einmal, obwohl er aus ist. Das Schlummern
     * der Schlafenszeit (art „aufwachen“) bleibt. Danach planen() aufrufen.
     */
    static void schlummerAus(Context c, int id, boolean alle) {
        SharedPreferences sp = sp(c);
        if (sp.getLong("schlummer", 0) <= 0 || !"wecker".equals(sp.getString("schlummerArt", "wecker"))) return;
        if (!alle && sp.getInt("schlummerId", -1) != id) return;
        sp.edit().remove("schlummer").putInt("schlummerZahl", 0).apply();
    }

    /** Wann dieser Wecker nach dem Schlummern wieder klingelt; 0 = er schlummert nicht. */
    static long schlummert(Context c, int id) {
        SharedPreferences sp = sp(c);
        long s = sp.getLong("schlummer", 0);
        return s > System.currentTimeMillis() && sp.getInt("schlummerId", -1) == id && "wecker".equals(sp.getString("schlummerArt", "wecker")) ? s : 0;
    }

    /** Uhr plausibel? Nach Stromausfall steht sie auf 2018, bis das Netz die Zeit liefert (dann kommt TIME_SET). */
    static boolean uhrOk() { return System.currentTimeMillis() > 1_700_000_000_000L; }

    static void planen(Context c) {
        if (!uhrOk()) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        SharedPreferences sp = sp(c);
        long jetzt = System.currentTimeMillis(), best = Long.MAX_VALUE;
        W wer = null;
        for (W w : laden(c)) {
            if (!w.an) continue;
            long t = naechste(w, jetzt);
            if (t < best) { best = t; wer = w; }
        }
        int id = wer == null ? -1 : wer.id;
        String art = "wecker";
        long auf = Schlaf.weckzeit(c, jetzt); // Wecken der Schlafenszeit (Long.MAX_VALUE, wenn aus)
        if (auf < best) { best = auf; id = AUFWACHEN; art = "aufwachen"; }
        boolean vor = true; // Vorwecken nur vor dem eigentlichen Wecker, nicht vor dem Schlummern
        long sch = sp.getLong("schlummer", 0);
        if (sch > jetzt && sch < best) { best = sch; id = sp.getInt("schlummerId", -1); art = sp.getString("schlummerArt", "wecker"); vor = false; }
        String ton = wirksam(c, id).ton;
        sp.edit().putLong("naechster", best == Long.MAX_VALUE ? 0 : best).putInt("naechsterId", id).putString("naechsterArt", art).apply();
        PendingIntent zeigen = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), 0);
        PendingIntent w = klingeln(c, 1, art, id, ton);
        if (best == Long.MAX_VALUE) am.cancel(w);
        else am.setAlarmClock(new AlarmManager.AlarmClockInfo(best, zeigen), w);
        Vorwecken.planen(c, vor && best != Long.MAX_VALUE ? best : 0, vor ? wirksam(c, id).vorwecken : 0);
        Schlaf.planen(c);
        long ende = sp.getLong("timer", 0);
        PendingIntent t = klingeln(c, 2, "timer", -1, "");
        if (ende > jetzt) am.setAlarmClock(new AlarmManager.AlarmClockInfo(ende, zeigen), t);
        else am.cancel(t);
    }
}
