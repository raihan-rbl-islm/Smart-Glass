package com.example.smartglass.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.example.smartglass.R;
import com.example.smartglass.ble.BleManager;
import com.google.android.gms.location.*;

import org.osmdroid.api.IMapController;
import org.osmdroid.config.Configuration;
import org.osmdroid.events.MapEventsReceiver;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Marker;

import java.util.Locale;

public class NavigateFragment extends Fragment {

    private static final int REQ_LOC = 2001;

    private MapView mapView;
    private TextView tvX, tvY, tvBearing;

    private FusedLocationProviderClient fused;
    private LocationCallback locCb;

    private GeoPoint pointX = null, pointY = null;
    private Marker markerX = null, markerY = null;
    private boolean centered = false;

    private double lastSent = Double.NaN;
    private long lastSentAt = 0L;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        Configuration.getInstance().setUserAgentValue(requireContext().getPackageName());
        View v = inflater.inflate(R.layout.fragment_navigate, container, false);
        mapView = v.findViewById(R.id.map);
        tvX = v.findViewById(R.id.tvX);
        tvY = v.findViewById(R.id.tvY);
        tvBearing = v.findViewById(R.id.tvBearing);

        mapView.setTileSource(TileSourceFactory.MAPNIK);
        mapView.setMultiTouchControls(true);
        IMapController c = mapView.getController();
        c.setZoom(16.0);

        mapView.getOverlays().add(new MapEventsOverlay(new MapEventsReceiver() {
            @Override public boolean singleTapConfirmedHelper(GeoPoint p) { setY(p); return true; }
            @Override public boolean longPressHelper(GeoPoint p) { return false; }
        }));

        fused = LocationServices.getFusedLocationProviderClient(requireContext());

        ensureLocationPermission();
        return v;
    }

    private void ensureLocationPermission() {
        boolean fine = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (!fine) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOC);
        } else {
            startLocation();
        }
    }

    @Override public void onRequestPermissionsResult(int c, @NonNull String[] p, @NonNull int[] r) {
        super.onRequestPermissionsResult(c, p, r);
        startLocation();
    }

    private void startLocation() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return;

        fused.getLastLocation().addOnSuccessListener(loc -> { if (loc != null) updateX(loc); });

        LocationRequest req = new LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 2000)
                .setMinUpdateIntervalMillis(1000).build();

        locCb = new LocationCallback() {
            @Override public void onLocationResult(@NonNull LocationResult result) {
                Location loc = result.getLastLocation();
                if (loc != null) updateX(loc);
            }
        };
        fused.requestLocationUpdates(req, locCb, requireActivity().getMainLooper());
    }

    private void updateX(Location loc) {
        pointX = new GeoPoint(loc.getLatitude(), loc.getLongitude());
        if (markerX == null) {
            markerX = new Marker(mapView);
            markerX.setTitle("You (X)");
            markerX.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            mapView.getOverlays().add(markerX);
        }
        markerX.setPosition(pointX);
        if (!centered) { centered = true; mapView.getController().setCenter(pointX); }
        refresh();
    }

    private void setY(GeoPoint p) {
        pointY = p;
        if (markerY == null) {
            markerY = new Marker(mapView);
            markerY.setTitle("Destination (Y)");
            markerY.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            mapView.getOverlays().add(markerY);
        }
        markerY.setPosition(pointY);
        mapView.invalidate();
        refresh();
    }

    private void refresh() {
        if (pointX != null)
            tvX.setText(String.format(Locale.US, "X: %.6f, %.6f", pointX.getLatitude(), pointX.getLongitude()));
        else tvX.setText("X: (waiting…)");

        if (pointY != null)
            tvY.setText(String.format(Locale.US, "Y: %.6f, %.6f", pointY.getLatitude(), pointY.getLongitude()));
        else tvY.setText("Y: (tap map)");

        if (pointX != null && pointY != null) {
            double brg = bearing(pointX.getLatitude(), pointX.getLongitude(), pointY.getLatitude(), pointY.getLongitude());
            tvBearing.setText(String.format(Locale.US, "Bearing X→Y: %.1f\u00B0", brg));
            maybeSendBearing(brg);
        } else {
            tvBearing.setText("Bearing X→Y: --°");
        }
    }

    private static double bearing(double lat1Deg, double lon1Deg, double lat2Deg, double lon2Deg) {
        double lat1 = Math.toRadians(lat1Deg);
        double lat2 = Math.toRadians(lat2Deg);
        double dLon = Math.toRadians(lon2Deg - lon1Deg);
        double y = Math.sin(dLon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
        double theta = Math.atan2(y, x);
        double deg = Math.toDegrees(theta);
        return (deg + 360.0) % 360.0;
    }

    private void maybeSendBearing(double brg) {
        long now = System.currentTimeMillis();
        boolean changed = Double.isNaN(lastSent) || Math.abs(brg - lastSent) >= 1.0;
        boolean paced = now - lastSentAt >= 500;
        if (changed && paced) {
            BleManager.get(requireContext()).send("BRG:" + String.format(Locale.US, "%.1f", brg));
            lastSent = brg;
            lastSentAt = now;
        }
    }

    @Override public void onResume() {
        super.onResume();
        if (mapView != null) mapView.onResume();
    }
    @Override public void onPause() {
        super.onPause();
        if (mapView != null) mapView.onPause();
        if (locCb != null) fused.removeLocationUpdates(locCb);
    }
}
