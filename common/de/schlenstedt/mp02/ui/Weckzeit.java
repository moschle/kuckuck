package de.schlenstedt.mp02.ui;

import android.app.AlarmManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

/** Was als Naechstes klingelt. Android kennt nur „den naechsten Wecker“ und nennt auch unseren Timer so; die App Wecker sagt, was es ist. */
public final class Weckzeit {
    /** Zeiten in Millisekunden seit 1970, 0 = nichts gestellt. */
    public long wecker, timer;

    public static Weckzeit lesen(Context c) {
        Weckzeit z = new Weckzeit();
        try {
            AlarmManager.AlarmClockInfo n = ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).getNextAlarmClock();
            if (n == null) return z;
            z.wecker = n.getTriggerTime();
            try (Cursor cu = c.getContentResolver().query(Uri.parse("content://de.schlenstedt.mp02.wecker.welt/zeiten"), null, null, null, null)) {
                if (cu != null && cu.moveToFirst() && cu.getColumnIndex("timer") >= 0 && cu.getLong(0) == z.wecker) { z.timer = z.wecker; z.wecker = cu.getLong(1); }
            }
        } catch (Exception ignored) { }
        return z;
    }
}
