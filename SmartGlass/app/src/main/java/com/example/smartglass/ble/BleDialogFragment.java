package com.example.smartglass.ble;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.*;

import com.example.smartglass.R;

public class BleDialogFragment extends DialogFragment implements BleManager.UiCallbacks {

    private static final int REQ_BLE = 4001;

    private TextView tvStatus;
    private ListView list;
    private DeviceAdapter adapter;

    public static void show(FragmentManager fm) {
        new BleDialogFragment().show(fm, "ble");
    }

    @NonNull @Override
    public android.app.Dialog onCreateDialog(Bundle savedInstanceState) {
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_ble, null, false);
        tvStatus = v.findViewById(R.id.tvStatus);
        list = v.findViewById(R.id.listDevices);
        Button btnScan = v.findViewById(R.id.btnScan);

        adapter = new DeviceAdapter(requireContext());
        list.setAdapter(adapter);

        btnScan.setOnClickListener(v1 -> ensurePermsThenScan());

        list.setOnItemClickListener((parent, view, position, id) ->
                BleManager.get(requireContext()).connect(adapter.getItemAt(position).device));

        BleManager.get(requireContext()).setUiCallbacks(this);

        return new AlertDialog.Builder(requireContext())
                .setTitle("BLE Devices")
                .setView(v)
                .setNegativeButton("Close", (d,w) -> dismiss())
                .create();
    }

    private void ensurePermsThenScan() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(requireActivity(),
                        new String[]{ Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT },
                        REQ_BLE);
                return;
            }
        }
        adapter.clearAll();
        BleManager.get(requireContext()).startScan();
    }

    // UiCallbacks
    @Override public void onScanStatus(String status) { if (tvStatus != null) tvStatus.setText("Status: " + status); }
    @Override public void onDeviceFound(DeviceItem item) { if (adapter != null) adapter.upsert(item); }
    @Override public void onConnected() { onScanStatus("Connected (discovering)"); }
    @Override public void onDisconnected() { onScanStatus("Disconnected"); }
    @Override public void onReady() { onScanStatus("Ready (NUS found)"); }

    @Override public void onDestroyView() {
        super.onDestroyView();
        // avoid leaking callback
        BleManager.get(requireContext()).setUiCallbacks(null);
    }
}
