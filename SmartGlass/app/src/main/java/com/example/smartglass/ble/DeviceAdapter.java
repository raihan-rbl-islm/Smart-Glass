package com.example.smartglass.ble;

import android.content.Context;
import android.view.*;
import android.widget.*;

import com.example.smartglass.R;

import java.util.ArrayList;
import java.util.List;

public class DeviceAdapter extends BaseAdapter {
    private final List<DeviceItem> items = new ArrayList<>();
    private final LayoutInflater inflater;
    public DeviceAdapter(Context c){ inflater = LayoutInflater.from(c); }

    public void upsert(DeviceItem it){
        for(int i=0;i<items.size();i++){
            if(items.get(i).device.getAddress().equals(it.device.getAddress())){
                items.get(i).rssi = it.rssi; notifyDataSetChanged(); return;
            }
        }
        items.add(it); notifyDataSetChanged();
    }
    public void clearAll(){ items.clear(); notifyDataSetChanged(); }
    public DeviceItem getItemAt(int pos){ return items.get(pos); }

    @Override public int getCount(){ return items.size(); }
    @Override public Object getItem(int i){ return items.get(i); }
    @Override public long getItemId(int i){ return i; }

    @Override public View getView(int i, View v, ViewGroup parent) {
        ViewHolder h;
        if(v==null){
            v = inflater.inflate(R.layout.item_device, parent, false);
            h = new ViewHolder();
            h.tvName = v.findViewById(R.id.tvName);
            h.tvMac  = v.findViewById(R.id.tvMac);
            h.tvRssi = v.findViewById(R.id.tvRssi);
            v.setTag(h);
        } else h = (ViewHolder) v.getTag();

        DeviceItem d = items.get(i);
        h.tvName.setText(d.nameOrUnknown());
        h.tvMac.setText(d.device.getAddress());
        h.tvRssi.setText("RSSI: " + d.rssi);
        return v;
    }
    static class ViewHolder { TextView tvName,tvMac,tvRssi; }
}
