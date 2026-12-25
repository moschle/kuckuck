package de.schlenstedt.mp02.ui;

import android.app.AlarmManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

/** Was als Naechstes klingelt. Android kennt nur „den naechsten Wecker“ und nennt auch unseren Timer so; die App Wecker sagt, was es ist. */
public final class Weckzeit {
    /** Zeiten in Millisekunden seit 1970, 0 = nichts gestellt. */
    public long wecker, timer;

    private static Weckzeit zuletzt;
    private static long zuletztKlingelt, zuletztUm;

    public static Weckzeit lesen(Context c) {
        Weckzeit z = new Weckzeit();
        try {
            AlarmManager.AlarmClockInfo n = ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).getNextAlarmClock();
            if (n == null) return z;
            z.wecker = n.getTriggerTime();
            long um = android.os.SystemClock.uptimeMillis();   // jeder Tastendruck am Startbildschirm fragt: kurz merken statt jedes Mal die andere App zu wecken
            if (zuletzt != null && zuletztKlingelt == z.wecker && um - zuletztUm < 5000) return zuletzt;
            try (Cursor cu = c.getContentResolver().query(Uri.parse("content://de.schlenstedt.mp02.wecker.welt/zeiten"), null, null, null, null)) {
                if (cu != null && cu.moveToFirst() && cu.getColumnIndex("timer") >= 0) {
                    long t = cu.getLong(0), danach = cu.getLong(1), jetzt = System.currentTimeMillis();
                    if (t > jetzt) z.timer = t;   // auch hinter einem frueheren Wecker
                    if (t == z.wecker) z.wecker = danach > jetzt ? danach : 0;
                }
            }
            zuletzt = z; zuletztKlingelt = n.getTriggerTime(); zuletztUm = um;
        } catch (Exception ignored) { }
        return z;
    }
}
