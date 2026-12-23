package de.schlenstedt.mp02.wetter;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import de.schlenstedt.mp02.ui.Ortung;
import java.util.Locale;
import org.json.JSONArray;

/**
 * Wetter fuer „Guten Morgen“: call("laden") holt es fuer den eigenen Ort, wenn es aelter als 30 Minuten ist, schreibt wetter.txt
 * und gibt deren Inhalt zurueck („text“, null ohne Netz). Blockiert bis zur Antwort, also nie im Hauptfaden aufrufen.
 * Geschuetzt durch die Signatur-Berechtigung der Schlafenszeit. Es wird nichts eigens geortet: nur eine schon bekannte Position
 * (hoechstens 12 Stunden alt), sonst die erste Stadt der Liste.
 */
public class Quelle extends ContentProvider {
    private long zuletzt; private String text;

    @Override public boolean onCreate() { return true; }

    @Override public synchronized Bundle call(String was, String arg, Bundle b) {
        Bundle r = new Bundle();
        if (!"laden".equals(was)) return r;
        if (text == null || Math.abs(System.currentTimeMillis() - zuletzt) > 30 * 60000L) {
            Context c = getContext();
            try {
                MainActivity.WMO = c.getResources().getStringArray(R.array.wmo);
                String[] ort = ort(c);
                String neu = MainActivity.teilen(MainActivity.HIER.equals(ort[0]) ? c.getString(R.string.here) : ort[0], MainActivity.get(MainActivity.adresse(ort)));
                if (neu != null) { text = neu; zuletzt = System.currentTimeMillis(); }
                else return r;
            } catch (Exception e) { return r; }
        }
        r.putString("text", text);
        return r;
    }

    private static String[] ort(Context c) throws Exception {
        if (c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Location l = Ortung.frisch(c, 12 * 3600000L, 5000f);
            if (l != null) return new String[]{MainActivity.HIER, String.format(Locale.ROOT, "%.3f", l.getLatitude()), String.format(Locale.ROOT, "%.3f", l.getLongitude())};
        }
        SharedPreferences p = c.getSharedPreferences("wetter", Context.MODE_PRIVATE);
        JSONArray o = new JSONArray(p.getString("orte", MainActivity.ORTE)).getJSONArray(0);
        return new String[]{o.getString(0), o.getString(1), o.getString(2)};
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
