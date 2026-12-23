package de.schlenstedt.mp02.nachrichten;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Process;

/** Die Vorlagen zum Lesen fuer das Telefon („Ablehnen mit Nachricht“), wie Punkts MessageTemplateProvider. Nur fuer Apps mit derselben Signatur. */
public class Vorlagenquelle extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        Context c = getContext();
        if (c.getPackageManager().checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) return null;
        MatrixCursor m = new MatrixCursor(new String[]{"message"});
        for (String t : MainActivity.vorlagenText(c, c.getSharedPreferences("nachrichten", Context.MODE_PRIVATE))) m.addRow(new Object[]{t});
        return m;
    }

    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
