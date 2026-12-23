package ch.punkt.mp02.calendar;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Process;

/**
 * Gibt die iCloud-Anmeldung an die Kontakte-App weiter, damit sie nur einmal eingetippt wird. Lesen duerfen allein Apps
 * mit demselben Signaturschluessel; alle anderen (auch die adb-Shell) werden abgewiesen. Nur lesen, nichts aendern.
 */
public class Anmeldung extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri u, String[] f, String s, String[] a, String o) {
        PackageManager pm = getContext().getPackageManager();
        if (pm.checkSignatures(Process.myUid(), Binder.getCallingUid()) != PackageManager.SIGNATURE_MATCH) throw new SecurityException("nur eigene Apps");
        MatrixCursor c = new MatrixCursor(new String[]{"user", "pass", "url"});
        SharedPreferences p = Sync.prefs(getContext());
        if (Sync.hasLogin(getContext())) c.addRow(new Object[]{p.getString("user", ""), p.getString("pass", ""), p.getString("url", "")});
        return c;
    }

    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
