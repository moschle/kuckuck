package de.schlenstedt.mp02.wecker;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/** Gibt die Orte der eigenen Weltuhr (Name, Zeitzone) an den Startbildschirm weiter: content://de.schlenstedt.mp02.wecker.welt */
public class WeltQuelle extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        if ("zeiten".equals(u.getLastPathSegment())) {   // fuer Weckzeit: Ende des Timers, naechster Wecker
            android.content.SharedPreferences sp = Plan.sp(getContext());
            MatrixCursor z = new MatrixCursor(new String[] {"timer", "wecker"});
            z.addRow(new Object[] {sp.getLong("timer", 0), sp.getLong("naechster", 0)});
            return z;
        }
        MatrixCursor c = new MatrixCursor(new String[] {"name", "zone"});
        boolean de = getContext().getResources().getConfiguration().getLocales().get(0).getLanguage().equals("de");
        for (String t : getContext().getSharedPreferences("welt", 0).getString("orte", "").split(",")) {
            try {
                int i = Integer.parseInt(t); String[] n = ((String) Welt.ORTE[i][0]).split("\\|");
                c.addRow(new Object[] {n.length > 1 && !de ? n[1] : n[0], Welt.ORTE[i][1]});
            } catch (Exception ignored) { }
        }
        return c;
    }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
