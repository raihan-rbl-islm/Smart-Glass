package com.example.smartglass.call;

import android.content.*;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

public class PhoneStateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        if (!TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction())) return;

        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        String incoming = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER); // needs READ_CALL_LOG on Android 9+

        if (TextUtils.equals(state, TelephonyManager.EXTRA_STATE_RINGING)) {
            String name = ContactsHelper.nameForNumber(ctx, incoming);
            CallEvents.get(ctx).start(name, incoming==null?"":incoming);
        } else if (TextUtils.equals(state, TelephonyManager.EXTRA_STATE_IDLE) ||
                TextUtils.equals(state, TelephonyManager.EXTRA_STATE_OFFHOOK)) {
            CallEvents.get(ctx).stop();
        }
    }
}
