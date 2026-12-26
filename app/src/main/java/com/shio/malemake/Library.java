package com.shio.malemake;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import static android.provider.MediaStore.MediaColumns.*;

final class Library {
    private static final String FOLDER = "Download/MalaMake/";
    private static final Uri DIR = MediaStore.Downloads.EXTERNAL_CONTENT_URI;

    static void publish(Context ctx, File file, String title) throws IOException, InterruptedException {
        String ext = file.getName().substring("clip.".length());
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        ContentValues values = new ContentValues();
        values.put(DISPLAY_NAME, Clip.safeName(title)+"."+ext);
        values.put(MIME_TYPE, mime == null ? "video/"+ext : mime);
        values.put(RELATIVE_PATH, FOLDER);
        values.put(IS_PENDING,1);
        ContentResolver cr = ctx.getContentResolver();
        Uri uri = cr.insert(DIR, values);
        if (uri == null) throw new IOException();
        boolean saved = false;
        try {
            try (InputStream in = new FileInputStream(file); OutputStream out = cr.openOutputStream(uri)) {
                if (out == null) throw new IOException();
                byte[] buffer = new byte[128*1024];
                for (int len; (len=in.read(buffer))!=-1;) {
                    if (Thread.interrupted()) throw new InterruptedException();
                    out.write(buffer,0,len);
                }
            }
            values.clear();
            values.put(IS_PENDING,0);
            if (cr.update(uri,values,null,null) != 1) throw new IOException();
            saved = true;
        } finally {
            if (!saved) cr.delete(uri,null,null);
        }
    }

    static JSONArray list(Context ctx) throws Exception {
        JSONArray entries = new JSONArray();
        String[] columns = {_ID,DISPLAY_NAME,SIZE,DATE_ADDED};
        try (Cursor c = ctx.getContentResolver().query(DIR,columns,
                RELATIVE_PATH+" IN (?,?) AND "+OWNER_PACKAGE_NAME+"=? AND "+IS_PENDING+"=0",
                new String[]{FOLDER,"Download/MaleMake/",ctx.getPackageName()}, DATE_ADDED+" DESC, "+_ID+" DESC")) {
            if (c == null) throw new IOException();
            while(c.moveToNext()) entries.put(new JSONObject().put("id", c.getLong(0))
                    .put("name", c.getString(1)).put("size",c.getLong(2)).put("date",c.getLong(3)));
        }
        return entries;
    }

    static Intent open(long id) {
        return new Intent(Intent.ACTION_VIEW).setDataAndType(ContentUris.withAppendedId(DIR,id),"video/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
}
