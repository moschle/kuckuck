package de.schlenstedt.mp02.start;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import de.schlenstedt.mp02.ui.Stille;

/** Schaltet „Nicht stoeren“ fuer Helfer (Ruhemodus) und Wecker (Schlafenszeit), die das Recht am MP02 nicht bekommen; siehe Stille. */
public class NichtStoeren extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { Stille.anwenden(c, i.getIntExtra("filter", 0)); }
}
