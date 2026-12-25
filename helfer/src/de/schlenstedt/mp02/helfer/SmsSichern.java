package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Alle SMS als Tabelle (CSV, fuer Excel/Numbers) nach Download/SMS-JJJJ-MM-TT.csv sichern (Forenwunsch).
 * Spalten: Datum, Richtung, Nummer, Text. Laeuft im Hintergrund, einmal auf Knopfdruck.
 */
final class SmsSichern {
    /** Gibt die Anzahl gesicherter Nachrichten zurueck, -1 bei Fehler. */
    static int run(Context c) {
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT), ts = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.GERMANY);
        File f = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "SMS-" + day.format(new Date()) + ".csv");
        File neu = new File(f.getPath() + ".neu");   // erst fertig schreiben, dann ersetzen: eine gute Sicherung geht nie verloren
        int n = 0;
        try (Cursor cur = c.getContentResolver().query(Uri.parse("content://sms"), new String[]{"date", "type", "address", "body"}, null, null, "date ASC");
             Writer w = new OutputStreamWriter(new FileOutputStream(neu), StandardCharsets.UTF_8)) {
            if (cur == null) throw new IllegalStateException("keine SMS lesbar");
            w.write('﻿'); // damit Excel die Umlaute richtig liest
            w.write(c.getString(R.string.csv_header) + "\n");
            String[] richtung = c.getResources().getStringArray(R.array.csv_direction);
            while (cur.moveToNext()) {
                int type = cur.getInt(1);
                String dir = richtung[type >= 1 && type <= 3 ? type - 1 : 3];
                w.write(ts.format(new Date(cur.getLong(0))) + ";" + dir + ";" + q(cur.getString(2)) + ";" + q(cur.getString(3)) + "\n");
                n++;
            }
        } catch (Exception e) { android.util.Log.w("SmsSichern", e); if (!neu.delete()) neu.deleteOnExit(); return -1; }
        return neu.renameTo(f) ? n : -1;
    }

    static String q(String s) { return s == null ? "" : "\"" + s.replace("\"", "\"\"") + "\""; }
}
