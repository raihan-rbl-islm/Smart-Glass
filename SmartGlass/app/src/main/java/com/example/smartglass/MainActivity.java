package com.example.smartglass;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.smartglass.ble.BleDialogFragment;
import com.example.smartglass.call.CallNotificationListener;
import com.example.smartglass.ui.PhoneFragment;
import com.example.smartglass.ui.NavigateFragment;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;

public class MainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNav;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setOnItemSelectedListener(item -> {
            if (item.getItemId() == R.id.nav_navigate) {
                getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_container, new NavigateFragment())
                        .commit();
                return true;
            } else if (item.getItemId() == R.id.nav_phone) {
                getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_container, new PhoneFragment())
                        .commit();
                return true;
            }
            return false;
        });

        // default tab
        if (savedInstanceState == null) {
            bottomNav.setSelectedItemId(R.id.nav_navigate);
        }
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_ble) {
            BleDialogFragment.show(getSupportFragmentManager());
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override protected void onResume() {
        super.onResume();
        // If user enabled Notification Access, rebind instantly
        try {
            android.service.notification.NotificationListenerService.requestRebind(
                    new ComponentName(this, CallNotificationListener.class));
        } catch (Throwable ignored) {}
    }
}
