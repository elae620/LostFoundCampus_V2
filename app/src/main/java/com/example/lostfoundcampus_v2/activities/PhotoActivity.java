package com.example.lostfoundcampus_v2.activities;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.ai.PhotoAnalyzer;
import com.example.lostfoundcampus_v2.databinding.ActivityPhotoBinding;
import com.example.lostfoundcampus_v2.models.Draft;
import com.example.lostfoundcampus_v2.models.ImageAnalysis;
import com.example.lostfoundcampus_v2.utils.AppExecutors;
import com.example.lostfoundcampus_v2.utils.CameraFiles;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.PhotoCompressor;
import com.example.lostfoundcampus_v2.utils.UiUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Activity 4 : traitement d'une photo, en trois volets d'un ViewFlipper (fond sombre plein écran).
 * - volet 0 « Aperçu »   : photo prise ; Analyser avec l'IA, Cadrer l'objet, Reprendre la photo ;
 * - volet 1 « Cadrage »  : zone de l'objet, pour que l'IA ignore la main ou le fond ;
 * - volet 2 « Analyse »  : IA sur l'appareil (MediaPipe, ML Kit, Palette), avec animation.
 * Les résultats sont rangés dans le brouillon (Draft) ; l'Activity se ferme avec setResult(RESULT_OK).
 */
public class PhotoActivity extends AppCompatActivity {

    /** Clés de l'Intent : volet de départ et photo à cadrer. */
    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_URI = "uri";
    public static final int MODE_PREVIEW = 0;
    public static final int MODE_CROP = 1;
    public static final int MODE_ANALYZE = 2;
    private static final String STATE_HISTORY = "history";
    private static final String STATE_CROP_URI = "crop_uri";

    private static final int[] STATUS_MESSAGES = {
            R.string.ai_status_detect, R.string.ai_status_text,
            R.string.ai_status_color, R.string.ai_status_ready
    };
    /** Durée minimale de l'analyse à l'écran, pour que l'animation ne clignote pas. */
    private static final long MIN_DISPLAY_MS = 1500;

    private ActivityPhotoBinding b;
    private final Draft draft = Draft.current;
    /** Volets ouverts, dans l'ordre : « Retour » revient au volet précédent. */
    private final ArrayList<Integer> history = new ArrayList<>();
    @Nullable
    private Uri cropUri;

    private PhotoAnalyzer analyzer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Uri> queue = new ArrayList<>();
    private int statusIndex;
    private long startedAt;
    private boolean analyzing;
    private boolean anySuccess;

    /** Intent implicite : appareil photo (« Reprendre la photo »). */
    private final ActivityResultLauncher<Uri> retake =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), saved -> {
                if (Boolean.TRUE.equals(saved) && draft.cameraTarget != null) {
                    draft.pendingPhoto = draft.cameraTarget;
                    draft.pendingCrop = null;
                    draft.cameraTarget = null;
                    showPreviewPhoto();
                }
            });

    public static Intent newIntent(Context context, int mode, @Nullable Uri uri) {
        Intent intent = new Intent(context, PhotoActivity.class);
        intent.putExtra(EXTRA_MODE, mode);
        if (uri != null) intent.putExtra(EXTRA_URI, uri.toString());
        return intent;
    }

    private final Runnable nextStatus = new Runnable() {
        @Override
        public void run() {
            statusIndex = (statusIndex + 1) % STATUS_MESSAGES.length;
            b.analysis.txtStatus.setText(STATUS_MESSAGES[statusIndex]);
            handler.postDelayed(this, getResources().getInteger(R.integer.ai_status_interval_ms));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtils.edgeToEdge(this, true);
        b = ActivityPhotoBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        analyzer = new PhotoAnalyzer(this);

        InsetsUtil.applyTop(b.preview.topBar);
        InsetsUtil.applyBottom(b.preview.actions, false);
        InsetsUtil.applyTop(b.crop.topBar);
        InsetsUtil.applyBottom(b.crop.actions, false);
        InsetsUtil.applyBottom(b.analysis.panel, false);
        setUpPreview();
        setUpCrop();
        b.analysis.btnCancel.setOnClickListener(v -> back());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                back();
            }
        });

        if (savedInstanceState != null) {
            // Rotation : on rouvre le dernier volet.
            String saved = savedInstanceState.getString(STATE_CROP_URI);
            cropUri = saved == null ? null : Uri.parse(saved);
            ArrayList<Integer> restored = savedInstanceState.getIntegerArrayList(STATE_HISTORY);
            if (restored != null && !restored.isEmpty()) {
                int last = restored.remove(restored.size() - 1);
                history.addAll(restored);
                open(last);
                return;
            }
        }
        String uri = getIntent().getStringExtra(EXTRA_URI);
        cropUri = uri == null ? null : Uri.parse(uri);
        open(getIntent().getIntExtra(EXTRA_MODE, MODE_PREVIEW));
    }

    /** Ouvre un volet et l'ajoute à l'historique. */
    private void open(int mode) {
        history.add(mode);
        show(mode);
    }

    private void show(int mode) {
        b.flipper.setDisplayedChild(mode);
        if (mode == MODE_PREVIEW) {
            if (draft.pendingPhoto == null) {
                finish();
                return;
            }
            showPreviewPhoto();
        } else if (mode == MODE_CROP) {
            loadCropImage();
        } else {
            startAnalysis();
        }
    }

    /** « Retour » / « Fermer » / « Annuler » : volet précédent, ou fermeture de l'Activity. */
    private void back() {
        stopAnalysis();
        int current = history.remove(history.size() - 1);
        if (current == MODE_PREVIEW) {
            // Fermer l'aperçu abandonne la photo prise.
            draft.pendingPhoto = null;
            draft.pendingCrop = null;
        }
        if (history.isEmpty()) {
            finish();
        } else {
            show(history.get(history.size() - 1));
        }
    }

    // ================================================================== Volet Aperçu

    private void setUpPreview() {
        b.preview.btnClose.setOnClickListener(v -> back());
        b.preview.btnAnalyze.setOnClickListener(v -> open(MODE_ANALYZE));
        b.preview.btnCrop.setOnClickListener(v -> {
            if (draft.pendingPhoto == null) return;
            cropUri = draft.pendingPhoto;
            open(MODE_CROP);
        });
        b.preview.btnRetake.setOnClickListener(v -> {
            try {
                draft.cameraTarget = CameraFiles.newTarget(this);
                retake.launch(draft.cameraTarget);
            } catch (IOException | ActivityNotFoundException e) {
                UiUtils.snack(b.getRoot(), getString(R.string.error_camera_unavailable));
            }
        });
    }

    private void showPreviewPhoto() {
        Glide.with(this).load(draft.pendingPhoto).fitCenter().into(b.preview.imgPhoto);
    }

    // ================================================================== Volet Cadrage

    private void setUpCrop() {
        b.crop.btnClose.setOnClickListener(v -> back());
        b.crop.btnFull.setOnClickListener(v -> b.crop.cropView.resetToFullImage());
        b.crop.btnAnalyzeZone.setOnClickListener(v -> {
            if (cropUri == null) return;
            RectF rel = b.crop.cropView.getRelativeCrop();
            draft.setCrop(cropUri, rel == null || b.crop.cropView.isFullImage() ? null : rel);
            open(MODE_ANALYZE);
        });
    }

    /** Charge la photo en arrière-plan, à la même taille que l'analyse (coordonnées identiques). */
    private void loadCropImage() {
        if (cropUri == null) {
            back();
            return;
        }
        Uri uri = cropUri;
        b.crop.btnAnalyzeZone.setEnabled(false);
        RectF saved = draft.cropFor(uri);
        Context app = getApplicationContext();
        AppExecutors.io(() -> {
            Bitmap bmp;
            try {
                bmp = PhotoCompressor.decode(app, uri, PhotoCompressor.ANALYSIS_MAX_SIDE);
            } catch (Exception e) {
                bmp = null;
            }
            final Bitmap loaded = bmp;
            AppExecutors.main(() -> {
                if (isFinishing()) return;
                if (loaded == null) {
                    android.widget.Toast.makeText(PhotoActivity.this, R.string.crop_error,
                            android.widget.Toast.LENGTH_LONG).show();
                    back();
                    return;
                }
                b.crop.cropView.setImage(loaded, saved);
                b.crop.btnAnalyzeZone.setEnabled(true);
            });
        });
    }

    // ================================================================== Volet Analyse IA

    /** Analyse les photos du brouillon une par une, puis applique les suggestions au formulaire. */
    private void startAnalysis() {
        queue.clear();
        queue.addAll(draft.analysisTargets());
        if (queue.isEmpty()) {
            back();
            return;
        }
        Glide.with(this).load(queue.get(0)).centerCrop().into(b.analysis.imgPhoto);
        b.analysis.aiScan.start();
        if (b.analysis.aiScan.isReducedMotion()) {
            b.analysis.txtStatus.setText(R.string.ai_status_static);
        } else {
            statusIndex = 0;
            b.analysis.txtStatus.setText(R.string.ai_status_prepare);
            handler.postDelayed(nextStatus, getResources().getInteger(R.integer.ai_status_interval_ms));
        }
        startedAt = SystemClock.elapsedRealtime();
        analyzing = true;
        anySuccess = false;
        analyzeNext();
    }

    private void analyzeNext() {
        if (!analyzing) return;
        if (queue.isEmpty()) {
            finishWhenReady();
            return;
        }
        Uri uri = queue.remove(0);
        int max = getResources().getInteger(R.integer.lf_max_photos);
        analyzer.analyze(uri, draft.cropFor(uri), new PhotoAnalyzer.Callback() {
            @Override
            public void onResult(@NonNull ImageAnalysis analysis) {
                if (!analyzing) return;
                anySuccess = true;
                draft.attachAnalysis(uri, analysis, max);
                analyzeNext();
            }

            @Override
            public void onError() {
                if (!analyzing) return;
                // La photo est gardée sans analyse : l'utilisateur remplit les champs lui-même.
                draft.attachAnalysis(uri, null, max);
                analyzeNext();
            }
        });
    }

    /** Fin de l'analyse : suggestions appliquées, retour au formulaire avec setResult. */
    private void finishWhenReady() {
        long elapsed = SystemClock.elapsedRealtime() - startedAt;
        handler.postDelayed(() -> {
            if (!analyzing) return;
            stopAnalysis();
            draft.applyBestSuggestions();
            Intent data = new Intent();
            if (!anySuccess) data.putExtra(UiUtils.EXTRA_MESSAGE, getString(R.string.ai_error));
            setResult(RESULT_OK, data);
            finish();
        }, Math.max(0, MIN_DISPLAY_MS - elapsed));
    }

    private void stopAnalysis() {
        analyzing = false;
        handler.removeCallbacksAndMessages(null);
        b.analysis.aiScan.stop();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putIntegerArrayList(STATE_HISTORY, history);
        if (cropUri != null) outState.putString(STATE_CROP_URI, cropUri.toString());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopAnalysis();
        analyzer.close();
    }
}
