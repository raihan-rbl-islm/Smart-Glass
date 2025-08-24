package com.example.smartglass.ble;

import android.Manifest;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class BleManager {

    public interface UiCallbacks {
        void onScanStatus(String status);
        void onDeviceFound(DeviceItem item);
        void onConnected();
        void onDisconnected();
        void onReady();
    }

    // Nordic UART Service UUIDs
    private static final UUID NUS_SERVICE = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E");
    private static final UUID NUS_RX      = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E");

    private static BleManager INSTANCE;
    public static BleManager get(Context ctx) {
        if (INSTANCE == null) INSTANCE = new BleManager(ctx.getApplicationContext());
        return INSTANCE;
    }

    private final Context appCtx;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar;

    private UiCallbacks ui;

    private BleManager(Context ctx) {
        this.appCtx = ctx;
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        this.adapter = bm.getAdapter();
    }

    public void setUiCallbacks(UiCallbacks cb) { this.ui = cb; }

    private boolean hasBlePerms() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(appCtx, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(appCtx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    // Scan
    public void startScan() {
        if (adapter == null || !adapter.isEnabled()) { if (ui!=null) ui.onScanStatus("Bluetooth OFF"); return; }
        if (!hasBlePerms()) { if (ui!=null) ui.onScanStatus("Missing BLE permission"); return; }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) { if (ui!=null) ui.onScanStatus("Scanner unavailable"); return; }
        if (ui!=null) ui.onScanStatus("Scanning...");
        scanner.startScan(scanCb);
        handler.postDelayed(this::stopScan, 8000);
    }
    public void stopScan() {
        if (scanner != null) { try { scanner.stopScan(scanCb); } catch (Exception ignore) {} }
        if (ui!=null) ui.onScanStatus("Scan finished");
    }
    private final ScanCallback scanCb = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) {
            if (ui != null && r.getDevice() != null) ui.onDeviceFound(new DeviceItem(r.getDevice(), r.getRssi()));
        }
    };

    // Connect
    public void connect(BluetoothDevice dev) {
        if (!hasBlePerms()) { if (ui!=null) ui.onScanStatus("Missing CONNECT permission"); return; }
        closeGatt();
        gatt = dev.connectGatt(appCtx, false, gattCb);
        if (ui!=null) ui.onScanStatus("Connecting...");
    }
    private final BluetoothGattCallback gattCb = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices();
                if (ui!=null) ui.onConnected();
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                writeChar = null;
                if (ui!=null) ui.onDisconnected();
                closeGatt();
            }
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService svc = g.getService(NUS_SERVICE);
            if (svc != null) writeChar = svc.getCharacteristic(NUS_RX);
            if (ui!=null) { if (writeChar != null) ui.onReady(); else ui.onScanStatus("NUS not found"); }
        }
    };
    private void closeGatt() {
        if (gatt != null) { try { gatt.close(); } catch (Exception ignore) {} gatt = null; }
        writeChar = null;
    }

    // Send one line (with trailing \n)
    public void send(String line) {
        if (gatt == null || writeChar == null) return;
        byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
        writeChar.setValue(bytes);
        gatt.writeCharacteristic(writeChar);
    }
}
