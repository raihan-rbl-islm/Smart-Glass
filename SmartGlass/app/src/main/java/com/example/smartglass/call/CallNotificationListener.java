package com.example.smartglass.call;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CallNotificationListener extends NotificationListenerService {

    private static final String PKG_SAMSUNG = "com.samsung.android.dialer";
    private static final String PKG_GOOGLE  = "com.google.android.dialer";
    private static final Pattern PHONE_PATTERN = Pattern.compile("(\\+?\\d[\\d\\s\\-()]{5,})");

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        if (n==null) return;
        if (!looksLikeCall(sbn, n)) return;

        Bundle ex = n.extras;
        String title = ex!=null ? ex.getString(Notification.EXTRA_TITLE) : null;
        String text  = ex!=null ? ex.getString(Notification.EXTRA_TEXT)  : null;

        String name = safe(title, "Unknown");
        String number = parseNumber(text);
        if (TextUtils.isEmpty(number)) number = parseNumber(title);

        CallEvents.get(getApplicationContext()).start(name, number);
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        if (n!=null && looksLikeCall(sbn, n)) {
            CallEvents.get(getApplicationContext()).stop();
        }
    }

    private static boolean looksLikeCall(StatusBarNotification sbn, Notification n){
        boolean categoryCall = TextUtils.equals(Notification.CATEGORY_CALL, n.category);
        String template = n.extras!=null ? n.extras.getString("android.template") : null;
        boolean callStyle = template!=null && template.contains("CallStyle");
        String pkg = sbn.getPackageName();
        int flags = n.flags;
        boolean knownDialer = PKG_SAMSUNG.equals(pkg) || PKG_GOOGLE.equals(pkg);
        boolean ongoing = (flags & Notification.FLAG_ONGOING_EVENT)!=0 || n.fullScreenIntent!=null;
        return categoryCall || callStyle || (knownDialer && ongoing);
    }

    private static String parseNumber(String s){
        if (s==null) return "";
        Matcher m = PHONE_PATTERN.matcher(s);
        if (m.find()){
            String raw = m.group(1);
            return raw!=null ? raw.replaceAll("\\s+","") : "";
        }
        return "";
    }
    private static String safe(String s, String fb){ return (s==null||s.trim().isEmpty())?fb:s.trim(); }
}
