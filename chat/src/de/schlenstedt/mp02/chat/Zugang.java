package de.schlenstedt.mp02.chat;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

/** Gibt Adresse und Schluessel des eigenen Servers an unsere anderen Apps weiter (Nachrichten: SMS ablegen), an niemanden sonst. */
public class Zugang extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public Bundle call(String was, String arg, Bundle extras) {
        if (getContext().getPackageManager().checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH)
            throw new SecurityException("nur fuer kuckuck");
        Gw g = Gw.laden(getContext());
        if (g == null) return null;
        Bundle b = new Bundle();
        b.putString("url", g.url); b.putString("token", g.token);
        b.putString("cf_id", g.cfId); b.putString("cf_secret", g.cfSecret);
        return b;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
