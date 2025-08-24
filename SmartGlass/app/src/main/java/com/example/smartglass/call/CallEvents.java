package com.example.smartglass.call;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.example.smartglass.ble.BleManager;

class CallEvents {
    private static CallEvents INSTANCE;
    static synchronized CallEvents get(Context c){
        if (INSTANCE==null) INSTANCE=new CallEvents(c.getApplicationContext());
        return INSTANCE;
    }

    private final Context appCtx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean ringing=false;
    private String name="Unknown";
    private String number="";

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if(!ringing) return;
            BleManager.get(appCtx).send("CALL:INCOMING|"+name+"|"+number);
            h.postDelayed(this, 1000);
        }
    };

    private CallEvents(Context c){ this.appCtx=c; }

    void start(String n, String num){
        ringing=true;
        if(n!=null && !n.trim().isEmpty()) name = n.trim();
        if(num!=null) number=num.trim();
        h.removeCallbacks(tick);
        h.post(tick);
    }
    void stop(){
        ringing=false;
        h.removeCallbacks(tick);
    }
}
