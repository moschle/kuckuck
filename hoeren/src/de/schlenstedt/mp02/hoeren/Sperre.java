package de.schlenstedt.mp02.hoeren;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Von der Sperre aus zur Wiedergabe. Der Helfer meldet die Taste (nur Apps mit derselben Signatur):
 * Zurueck kurz = was laeuft oder gerade angehalten ist, sonst nichts; Zurueck lang („zuletzt“) = zuletzt Gehoertes, angehalten.
 */
public class Sperre extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        boolean zuletzt = i.getBooleanExtra("zuletzt", false);
        PlayerService s = PlayerService.S;
        if (!zuletzt && (s == null || !s.aktiv())) return;
        c.startActivity(new Intent(c, MainActivity.class).putExtra("player", true).putExtra("zuletzt", zuletzt).putExtra("gesperrt", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
