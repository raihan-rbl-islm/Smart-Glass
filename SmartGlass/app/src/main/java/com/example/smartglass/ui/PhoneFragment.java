package com.example.smartglass.ui;

import android.Manifest;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import android.provider.Settings;
import android.text.TextUtils;
import android.view.*;
import android.widget.Button;
import android.widget.TextView;

import com.example.smartglass.R;
import com.example.smartglass.call.CallNotificationListener;

public class PhoneFragment extends Fragment {

    private static final int REQ_CALL = 3001;

    private TextView tvNlStatus, tvBleStatus;
    private Button btnGrantNl, btnGrantCallPerms;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_phone, container, false);
        tvNlStatus = v.findViewById(R.id.tvNlStatus);
        tvBleStatus = v.findViewById(R.id.tvBleStatus);
        btnGrantNl = v.findViewById(R.id.btnGrantNl);
        btnGrantCallPerms = v.findViewById(R.id.btnGrantCallPerms);

        btnGrantNl.setOnClickListener(v1 ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));

        btnGrantCallPerms.setOnClickListener(v12 -> requestCallPerms());

        return v;
    }

    @Override public void onResume() {
        super.onResume();
        tvNlStatus.setText("Notification Access: " + (isNotificationServiceEnabled() ? "Enabled" : "Disabled"));
        try {
            android.service.notification.NotificationListenerService.requestRebind(
                    new ComponentName(requireContext(), CallNotificationListener.class));
        } catch (Throwable ignored) {}
    }

    private void requestCallPerms() {
        ActivityCompat.requestPermissions(requireActivity(),
                new String[]{ Manifest.permission.READ_PHONE_STATE,
                        Manifest.permission.READ_CALL_LOG,
                        Manifest.permission.READ_CONTACTS },
                REQ_CALL);
    }

    private boolean isNotificationServiceEnabled() {
        String enabled = Settings.Secure.getString(requireContext().getContentResolver(), "enabled_notification_listeners");
        if (TextUtils.isEmpty(enabled)) return false;
        String me = new ComponentName(requireContext(), CallNotificationListener.class).flattenToString();
        for (String s : enabled.split(":")) if (me.equalsIgnoreCase(s)) return true;
        return false;
    }

    @Override public void onRequestPermissionsResult(int c, @NonNull String[] p, @NonNull int[] r) {
        super.onRequestPermissionsResult(c, p, r);
    }
}
