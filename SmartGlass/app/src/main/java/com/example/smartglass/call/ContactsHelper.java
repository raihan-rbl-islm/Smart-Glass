package com.example.smartglass.call;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

class ContactsHelper {
    static String nameForNumber(Context ctx, String e164){
        if (e164==null || e164.isEmpty()) return "Unknown";
        try{
            Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(e164));
            Cursor c = ctx.getContentResolver().query(uri, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null,null,null);
            if (c!=null){
                try{
                    if (c.moveToFirst()){
                        String n = c.getString(0);
                        if (n!=null && !n.isEmpty()) return n;
                    }
                } finally { c.close(); }
            }
        } catch (Throwable ignored){}
        return "Unknown";
    }
}
