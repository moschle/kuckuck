package de.schlenstedt.mp02.aktualisieren;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Die App hat sich als letzte selbst erneuert: jetzt ist die ganze Version aufgespielt. */
public class Erneuert extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        String v = c.getSharedPreferences("stand", 0).getString("fertig", null);
        if (v == null) return;
        c.getSharedPreferences("stand", 0).edit().remove("fertig").apply();
        Ausgabe.merken(c, v);
        // wieder zeigen, wo man war; ab Android 10 darf eine App das nicht mehr von hinten, dann bleibt der Startbildschirm
        try { c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("fertig", v)); } catch (RuntimeException ignored) { }
    }
}
