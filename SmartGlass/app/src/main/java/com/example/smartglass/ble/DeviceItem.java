package com.example.smartglass.ble;

import android.bluetooth.BluetoothDevice;

public class DeviceItem {
    public final BluetoothDevice device;
    public int rssi;
    public DeviceItem(BluetoothDevice d, int rssi){ this.device=d; this.rssi=rssi; }
    public String nameOrUnknown(){ String n=device.getName(); return (n==null||n.isEmpty())?"(Unknown)":n; }
}
