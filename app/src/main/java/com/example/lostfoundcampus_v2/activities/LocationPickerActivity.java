package com.example.lostfoundcampus_v2.activities;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.databinding.ActivityLocationPickerBinding;
import com.example.lostfoundcampus_v2.models.CampusLocation;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.LocationHelper;
import com.example.lostfoundcampus_v2.utils.MapHelper;
import com.example.lostfoundcampus_v2.utils.UiUtils;
import com.google.android.material.snackbar.Snackbar;

import org.osmdroid.events.MapEventsReceiver;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Marker;

/**
 * Activity 5 : choix d'un point réel sur la carte (toucher la carte ou faire glisser le marqueur).
 * Le lieu choisi est renvoyé à l'Activity appelante dans l'Intent résultat (setResult).
 */
public class LocationPickerActivity extends AppCompatActivity {

    /** Clés de l'Intent : lieu de départ (entrée) et lieu choisi (résultat). */
    public static final String EXTRA_INITIAL = "initial_location";
    public static final String EXTRA_RESULT = "picked_location";

    private ActivityLocationPickerBinding b;
    @Nullable
    private MapView map;
    @Nullable
    private Marker marker;
    private GeoPoint current;

    private final ActivityResultLauncher<String[]> askLocation =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> locate());

    public static Intent newIntent(Context context, @Nullable CampusLocation initial) {
        Intent intent = new Intent(context, LocationPickerActivity.class);
        if (initial != null) intent.putExtra(EXTRA_INITIAL, initial);
        return intent;
    }

    /** Lit le lieu renvoyé par cette Activity (null si l'utilisateur est revenu sans valider). */
    @Nullable
    public static CampusLocation resultOf(ActivityResult result) {
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) return null;
        return IntentCompat.getSerializableExtra(result.getData(), EXTRA_RESULT, CampusLocation.class);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtils.edgeToEdge(this, false);
        b = ActivityLocationPickerBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        InsetsUtil.applyTop(b.topBar);
        InsetsUtil.applyBottom(b.sheet, true);

        CampusLocation initial = IntentCompat.getSerializableExtra(getIntent(), EXTRA_INITIAL, CampusLocation.class);
        CampusLocation start = initial != null ? initial : MapHelper.defaultCenter();
        current = MapHelper.toGeoPoint(start);
        if (savedInstanceState == null && initial != null && initial.hasPrecision()) {
            b.etPrecision.setText(initial.precision);
        }

        map = MapHelper.createMap(b.mapContainer, true);
        if (map == null) {
            b.fallback.setVisibility(View.VISIBLE);
            b.btnMyLocation.setVisibility(View.GONE);
            b.txtInstructions.setVisibility(View.INVISIBLE);
            b.txtAttribution.setVisibility(View.GONE);
        } else {
            MapHelper.center(map, start, getResources().getInteger(R.integer.lf_map_zoom_picker));
            // La couche d'événements passe sous le marqueur pour qu'il reste déplaçable.
            map.getOverlays().add(0, new MapEventsOverlay(new MapEventsReceiver() {
                @Override
                public boolean singleTapConfirmedHelper(GeoPoint p) {
                    moveMarker(p);
                    return true;
                }

                @Override
                public boolean longPressHelper(GeoPoint p) {
                    moveMarker(p);
                    return true;
                }
            }));
            marker = MapHelper.addMarker(map, current, true);
            marker.setOnMarkerDragListener(new Marker.OnMarkerDragListener() {
                @Override
                public void onMarkerDrag(Marker m) {
                }

                @Override
                public void onMarkerDragEnd(Marker m) {
                    current = m.getPosition();
                }

                @Override
                public void onMarkerDragStart(Marker m) {
                }
            });
        }

        b.btnBack.setOnClickListener(v -> finish());
        b.btnMyLocation.setOnClickListener(v -> useMyPosition());
        b.btnConfirm.setOnClickListener(v -> confirm());
    }

    private void moveMarker(GeoPoint p) {
        current = p;
        if (marker != null && map != null) {
            marker.setPosition(p);
            map.invalidate();
        }
    }

    /** « Ma position » : demande la permission si besoin ; en cas de refus, le point se place à la main. */
    private void useMyPosition() {
        if (LocationHelper.hasPermission(this)) locate();
        else askLocation.launch(LocationHelper.PERMISSIONS);
    }

    private void locate() {
        if (!LocationHelper.hasPermission(this)) {
            showHint(R.string.location_permission_denied);
            return;
        }
        b.btnMyLocation.setEnabled(false);
        showHint(R.string.location_searching);
        LocationHelper.current(this, new LocationHelper.Callback() {
            @Override
            public void onLocation(@NonNull CampusLocation location) {
                b.btnMyLocation.setEnabled(true);
                moveMarker(MapHelper.toGeoPoint(location));
                if (map != null) map.getController().animateTo(current);
            }

            @Override
            public void onUnavailable(@StringRes int reason) {
                b.btnMyLocation.setEnabled(true);
                showHint(reason);
            }
        });
    }

    private void showHint(@StringRes int message) {
        Snackbar.make(b.getRoot(), message, Snackbar.LENGTH_SHORT).setAnchorView(b.sheet).show();
    }

    /** Renvoie le lieu choisi à l'Activity précédente, puis ferme la carte. */
    private void confirm() {
        String precision = UiUtils.text(b.etPrecision);
        CampusLocation result = new CampusLocation(current.getLatitude(), current.getLongitude(),
                precision.isEmpty() ? null : precision);
        Intent data = new Intent();
        data.putExtra(EXTRA_RESULT, result);
        setResult(RESULT_OK, data);
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (map != null) map.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (map != null) map.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (map != null) map.onDetach();
    }
}
