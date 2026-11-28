package com.example.lostfoundcampus_v2.activities;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.adapters.PhotoThumbAdapter;
import com.example.lostfoundcampus_v2.database.AnnouncementPublisher;
import com.example.lostfoundcampus_v2.database.AnnouncementRepository;
import com.example.lostfoundcampus_v2.database.ResultCallback;
import com.example.lostfoundcampus_v2.databinding.ActivityPublishBinding;
import com.example.lostfoundcampus_v2.models.Announcement;
import com.example.lostfoundcampus_v2.models.AnnouncementType;
import com.example.lostfoundcampus_v2.models.CampusLocation;
import com.example.lostfoundcampus_v2.models.Category;
import com.example.lostfoundcampus_v2.models.DetectedColor;
import com.example.lostfoundcampus_v2.models.Draft;
import com.example.lostfoundcampus_v2.models.ImageAnalysis;
import com.example.lostfoundcampus_v2.models.PhotoAnalysis;
import com.example.lostfoundcampus_v2.utils.CameraFiles;
import com.example.lostfoundcampus_v2.utils.DateUtil;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.LocationHelper;
import com.example.lostfoundcampus_v2.utils.MapHelper;
import com.example.lostfoundcampus_v2.utils.MiniMapController;
import com.example.lostfoundcampus_v2.utils.UiUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/**
 * Activity 3 : publier une annonce (« J'ai perdu » / « J'ai trouvé ») ou modifier une des miennes.
 * Photos (appareil photo ou galerie), suggestions de l'IA, catégorie (Spinner), couleur, date, lieu.
 * Le brouillon est gardé dans Draft.current, partagé avec PhotoActivity.
 */
public class PublishActivity extends AppCompatActivity {

    /** Clés de l'Intent : type d'une nouvelle annonce, ou identifiant de l'annonce à modifier. */
    public static final String EXTRA_TYPE = "type";
    public static final String EXTRA_EDIT_ID = "edit_id";
    private static final String TAG_DATE_PICKER = "date_picker";
    private static final int MAX_PICK = 5;

    private ActivityPublishBinding b;
    private final Draft draft = Draft.current;
    private PhotoThumbAdapter thumbs;
    private MiniMapController miniMap;
    /** Vrai pendant que le code remplit les champs (les écouteurs ne modifient pas le brouillon). */
    private boolean binding;
    private boolean loadingEdit;
    private boolean permissionAsked;
    /** Catégorie manquante au moment de publier. */
    private boolean categoryError;

    /** Retour bloqué pendant l'envoi : l'annonce pourrait être enregistrée sans que l'utilisateur le sache. */
    private final OnBackPressedCallback blockBack = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            snack(getString(R.string.publish_in_progress));
        }
    };

    // ---- Résultats : sélecteur de photos, appareil photo, permission, PhotoActivity, carte
    private final ActivityResultLauncher<PickVisualMediaRequest> pickPhotos =
            registerForActivityResult(new ActivityResultContracts.PickMultipleVisualMedia(MAX_PICK), this::onPhotosPicked);
    private final ActivityResultLauncher<Uri> takePicture =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), this::onPhotoTaken);
    private final ActivityResultLauncher<String[]> askLocation =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> captureLocation());
    private final ActivityResultLauncher<Intent> photoScreen = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                // Le brouillon a été mis à jour par PhotoActivity : onResume() réaffiche tout.
                if (result.getData() != null) {
                    String message = result.getData().getStringExtra(UiUtils.EXTRA_MESSAGE);
                    if (message != null) snack(message);
                }
            });
    private final ActivityResultLauncher<Intent> pickLocation = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                CampusLocation picked = LocationPickerActivity.resultOf(result);
                if (picked == null) return;
                draft.setLocation(picked);
                b.txtLocationError.setVisibility(View.GONE);
                renderLocation();
            });

    /** Intent explicite : nouvelle annonce du type donné. */
    public static Intent newIntent(Context context, AnnouncementType type) {
        Intent intent = new Intent(context, PublishActivity.class);
        intent.putExtra(EXTRA_TYPE, type.name());
        return intent;
    }

    /** Intent explicite : modification d'une de mes annonces. */
    public static Intent newEditIntent(Context context, String announcementId) {
        Intent intent = new Intent(context, PublishActivity.class);
        intent.putExtra(EXTRA_EDIT_ID, announcementId);
        return intent;
    }

    private int maxPhotos() {
        return getResources().getInteger(R.integer.lf_max_photos);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtils.edgeToEdge(this, false);
        b = ActivityPublishBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        // Nouveau brouillon (ou rechargement de l'annonce à modifier), sauf après une rotation.
        String editId = getIntent().getStringExtra(EXTRA_EDIT_ID);
        boolean editLost = editId != null && !(editId.equals(draft.editingId) && draft.editLoaded);
        if (savedInstanceState == null || editLost) {
            if (editId != null) {
                draft.reset(AnnouncementType.LOST);
                draft.editingId = editId;
                loadForEdit(editId);
            } else {
                String type = getIntent().getStringExtra(EXTRA_TYPE);
                draft.reset(type == null ? AnnouncementType.LOST : AnnouncementType.valueOf(type));
            }
        }

        InsetsUtil.applyTop(b.scroll);
        InsetsUtil.applyBottom(b.bottomBar, true);
        b.header.txtTitle.setText(draft.isEditing() ? R.string.publish_edit_title : R.string.publish_title);
        b.header.btnBack.setOnClickListener(v -> {
            if (draft.publisher != null) snack(getString(R.string.publish_in_progress));
            else finish();
        });
        getOnBackPressedDispatcher().addCallback(this, blockBack);
        b.tabsType.setVisibility(draft.isEditing() ? View.GONE : View.VISIBLE);

        setUpTabs();
        setUpPhotos();
        setUpFields();
        miniMap = new MiniMapController(b.miniMap, this::openLocationPicker);
        b.btnAnalyze.setOnClickListener(v ->
                photoScreen.launch(PhotoActivity.newIntent(this, PhotoActivity.MODE_ANALYZE, null)));
        b.btnPublish.setOnClickListener(v -> submit());

        render();
        ensureCapturedLocation();
        followPublisher();
    }

    // ------------------------------------------------------------------ Modification

    private void loadForEdit(String id) {
        loadingEdit = true;
        AnnouncementRepository repo = AnnouncementRepository.get(this);
        repo.get(id, new ResultCallback<Announcement>() {
            @Override
            public void onSuccess(Announcement a) {
                if (isStaleEdit(id)) return;
                repo.analyses(id, new ResultCallback<List<PhotoAnalysis>>() {
                    @Override
                    public void onSuccess(List<PhotoAnalysis> analyses) {
                        if (isStaleEdit(id)) return;
                        draft.loadForEdit(a, analyses);
                        loadingEdit = false;
                        render();
                    }

                    @Override
                    public void onError(String message) {
                        if (isStaleEdit(id)) return;
                        draft.loadForEdit(a, Collections.<PhotoAnalysis>emptyList());
                        loadingEdit = false;
                        render();
                    }
                });
            }

            @Override
            public void onError(String message) {
                loadingEdit = false;
                Toast.makeText(PublishActivity.this, message, Toast.LENGTH_LONG).show();
                finish();
            }
        });
    }

    /** Réponse tardive : l'écran est fermé ou le brouillon sert déjà à autre chose. */
    private boolean isStaleEdit(String id) {
        return isFinishing() || !id.equals(draft.editingId) || draft.editLoaded;
    }

    // ------------------------------------------------------------------ Onglets Perdu / Trouvé

    private void setUpTabs() {
        TabLayout.Tab tab = b.tabsType.getTabAt(draft.type == AnnouncementType.FOUND ? 1 : 0);
        if (tab != null) tab.select();
        b.tabsType.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab t) {
                draft.setType(t.getPosition() == 1 ? AnnouncementType.FOUND : AnnouncementType.LOST);
                b.txtPhotoError.setVisibility(View.GONE);
                render();
                ensureCapturedLocation();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab t) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab t) {
            }
        });
    }

    // ------------------------------------------------------------------ Photos

    private void setUpPhotos() {
        // RecyclerView horizontal de miniatures (LinearLayoutManager HORIZONTAL).
        thumbs = new PhotoThumbAdapter(new PhotoThumbAdapter.Listener() {
            @Override
            public void onRemove(int index) {
                draft.removePhoto(index);
                renderPhotos();
            }

            @Override
            public void onAdd() {
                addPhotos();
            }

            @Override
            public void onOpen(int index) {
                if (index < draft.photos.size() && draft.photos.get(index).localUri != null) {
                    openCrop(draft.photos.get(index).localUri);
                }
            }
        });
        b.rvPhotos.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        b.rvPhotos.setAdapter(thumbs);
        b.btnAddPhotos.setOnClickListener(v -> addPhotos());
        b.btnCrop.setOnClickListener(v -> {
            Uri first = draft.firstLocalPhoto();
            if (first != null) openCrop(first);
        });
    }

    private void openCrop(@NonNull Uri uri) {
        photoScreen.launch(PhotoActivity.newIntent(this, PhotoActivity.MODE_CROP, uri));
    }

    private void addPhotos() {
        if (draft.remainingSlots(maxPhotos()) == 0) return;
        b.txtPhotoError.setVisibility(View.GONE);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.publish_add_photo_title)
                .setItems(new CharSequence[]{
                        getString(R.string.publish_take_photo),
                        getString(R.string.publish_pick_gallery)
                }, (dialog, which) -> {
                    if (which == 0) launchCamera();
                    else launchGallery();
                })
                .show();
    }

    /** Intent implicite : l'appareil photo enregistre la photo dans un fichier partagé (FileProvider). */
    private void launchCamera() {
        try {
            draft.cameraTarget = CameraFiles.newTarget(this);
            takePicture.launch(draft.cameraTarget);
        } catch (IOException | ActivityNotFoundException e) {
            snack(getString(R.string.error_camera_unavailable));
        }
    }

    /** Intent implicite : sélecteur de photos Android (jusqu'à 5 images). */
    private void launchGallery() {
        pickPhotos.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    private void onPhotosPicked(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return;
        if (draft.type == AnnouncementType.FOUND && uris.size() == 1 && draft.photos.isEmpty()) {
            draft.pendingPhoto = uris.get(0);
            photoScreen.launch(PhotoActivity.newIntent(this, PhotoActivity.MODE_PREVIEW, null));
        } else {
            draft.addLocalPhotos(uris, maxPhotos());
            renderPhotos();
        }
    }

    private void onPhotoTaken(Boolean saved) {
        if (Boolean.TRUE.equals(saved) && draft.cameraTarget != null) {
            draft.pendingPhoto = draft.cameraTarget;
            draft.cameraTarget = null;
            photoScreen.launch(PhotoActivity.newIntent(this, PhotoActivity.MODE_PREVIEW, null));
        }
    }

    private void renderPhotos() {
        boolean found = draft.type == AnnouncementType.FOUND;
        int count = draft.photos.size();
        int max = maxPhotos();
        boolean full = count >= max;

        thumbs.submit(draft.photos, count > 0 && !full, found);
        b.rvPhotos.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        b.txtPhotoCount.setText(getString(R.string.publish_photos_count, count, max));
        if (full) {
            b.txtPhotosHint.setText(R.string.publish_photos_max);
        } else {
            b.txtPhotosHint.setText(found ? R.string.publish_photos_empty_found : R.string.publish_photos_empty_lost);
        }
        b.btnAddPhotos.setText(R.string.publish_add_photo_title);
        b.btnAddPhotos.setIconResource(found ? R.drawable.ic_camera : R.drawable.ic_gallery);
        b.btnAddPhotos.setVisibility(count == 0 ? View.VISIBLE : View.GONE);

        boolean toAnalyze = !draft.analysisTargets().isEmpty();
        b.groupAnalyze.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        b.txtAnalysisStatus.setText(!toAnalyze && draft.analysis != null
                ? R.string.publish_analysis_done : R.string.publish_analysis_none);
        b.btnAnalyze.setVisibility(toAnalyze ? View.VISIBLE : View.GONE);
        boolean canCrop = draft.firstLocalPhoto() != null;
        b.btnCrop.setVisibility(canCrop ? View.VISIBLE : View.GONE);
        b.txtCropHint.setVisibility(canCrop && !toAnalyze && draft.analysis != null ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ Résultat de l'IA

    private void renderAnalysis() {
        ImageAnalysis a = draft.analysis;
        b.cardAnalysis.setVisibility(a == null ? View.GONE : View.VISIBLE);
        if (a == null) return;
        b.rowLabel.txtRowLabel.setText(R.string.analysis_label);
        b.rowLabel.txtRowValue.setText(getString(R.string.analysis_label_value, a.displayLabel, a.confidence));
        b.rowText.txtRowLabel.setText(R.string.analysis_text);
        String text = a.mainText();
        b.rowText.txtRowValue.setText(text != null ? text : getString(R.string.analysis_text_none));
        b.rowColor.txtRowLabel.setText(R.string.analysis_color);
        if (!a.colors.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (DetectedColor c : a.colors) names.add(c.name);
            b.rowColor.txtRowValue.setText(TextUtils.join(", ", names));
            b.rowColor.swatch.setVisibility(View.VISIBLE);
            ViewCompat.setBackgroundTintList(b.rowColor.swatch, ColorStateList.valueOf(a.colors.get(0).rgb));
        } else {
            b.rowColor.txtRowValue.setText(R.string.color_unknown);
            b.rowColor.swatch.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------------------ Champs

    private void setUpFields() {
        // Spinner des catégories : la première ligne est l'invite « Choisir une catégorie ».
        List<String> items = new ArrayList<>();
        items.add(getString(R.string.hint_category));
        for (Category c : Category.values()) items.add(getString(c.labelRes));
        ArrayAdapter<String> categories = new ArrayAdapter<>(this, R.layout.item_spinner_category, items);
        categories.setDropDownViewResource(R.layout.item_spinner_category);
        b.spCategory.setAdapter(categories);
        b.spCategory.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Category chosen = position == 0 ? null : Category.values()[position - 1];
                if (chosen == draft.category) return;   // sélection faite par le code
                draft.category = chosen;
                showCategoryError(false);
                renderAiHelpers();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        b.etColor.addTextChangedListener(UiUtils.afterTextChanged(s -> {
            if (binding) return;
            draft.color = s.toString();
            renderAiHelpers();
        }));
        b.etTitle.addTextChangedListener(UiUtils.afterTextChanged(s -> {
            if (binding) return;
            draft.title = s.toString();
            b.tilTitle.setError(null);
            renderAiHelpers();
        }));
        b.etDescription.addTextChangedListener(UiUtils.afterTextChanged(s -> {
            if (!binding) draft.description = s.toString();
        }));

        b.etDate.setOnClickListener(v -> openDatePicker());
        b.tilDate.setEndIconOnClickListener(v -> openDatePicker());
    }

    /** Affiche (ou retire) l'erreur « Choisissez une catégorie » sous le Spinner. */
    private void showCategoryError(boolean error) {
        categoryError = error;
        renderAiHelpers();
    }

    /** « Suggestion IA : à vérifier » tant que la valeur proposée n'a pas été modifiée. */
    private void renderAiHelpers() {
        String hint = getString(R.string.ai_suggestion_chip);
        b.tilTitle.setHelperText(draft.titleIsAiSuggestion() ? hint : null);
        b.tilColor.setHelperText(draft.colorIsAiSuggestion() ? hint : null);
        // Une catégorie est choisie (par l'utilisateur ou par l'IA) : plus d'erreur.
        if (draft.category != null) categoryError = false;
        // Sous le Spinner : l'erreur (contour rouge) passe avant l'aide de l'IA.
        b.spCategory.setBackgroundResource(categoryError ? R.drawable.bg_spinner_field_error : R.drawable.bg_spinner_field);
        b.txtCategoryHelper.setText(categoryError ? getString(R.string.error_category) : hint);
        b.txtCategoryHelper.setTextColor(ContextCompat.getColor(this, categoryError ? R.color.lf_error : R.color.lf_ink_secondary));
        b.txtCategoryHelper.setVisibility(categoryError || draft.categoryIsAiSuggestion() ? View.VISIBLE : View.GONE);
        renderColorChips();
    }

    /** Couleurs détectées sur la photo, avec leur teinte réelle : un appui remplit le champ. */
    private void renderColorChips() {
        b.chipsColors.removeAllViews();
        List<DetectedColor> detected = draft.analysis == null ? new ArrayList<>() : draft.analysis.colors;
        b.txtColorsDetected.setVisibility(detected.isEmpty() ? View.GONE : View.VISIBLE);
        b.chipsColors.setVisibility(detected.isEmpty() ? View.GONE : View.VISIBLE);
        float density = getResources().getDisplayMetrics().density;
        for (DetectedColor c : detected) {
            Chip chip = new Chip(this);
            chip.setText(c.name);
            chip.setCheckable(false);
            chip.setContentDescription(getString(R.string.cd_color_chip, c.name));
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(c.rgb);
            dot.setStroke(Math.round(density), ContextCompat.getColor(this, R.color.lf_outline));
            dot.setSize(Math.round(16 * density), Math.round(16 * density));
            chip.setChipIcon(dot);
            chip.setChipIconVisible(true);
            chip.setOnClickListener(v -> {
                draft.color = c.name;
                renderFields();
            });
            b.chipsColors.addView(chip);
        }
    }

    /** Recopie le brouillon dans les champs. */
    private void renderFields() {
        binding = true;
        if (!UiUtils.text(b.etTitle).equals(draft.title.trim())) b.etTitle.setText(draft.title);
        if (!UiUtils.text(b.etDescription).equals(draft.description.trim())) b.etDescription.setText(draft.description);
        b.spCategory.setSelection(draft.category == null ? 0 : draft.category.ordinal() + 1);
        String color = draft.color == null ? "" : draft.color;
        if (!UiUtils.text(b.etColor).equals(color.trim())) b.etColor.setText(color);
        b.txtDateLabel.setText(draft.type == AnnouncementType.FOUND ? R.string.label_date_found : R.string.label_date_lost);
        b.etDate.setText(draft.date == null ? "" : DateUtil.longDate(draft.date));
        binding = false;
        renderAiHelpers();
    }

    /** Calendrier Material : pas de date dans le futur. */
    private void openDatePicker() {
        if (getSupportFragmentManager().findFragmentByTag(TAG_DATE_PICKER) != null) return;
        long selection = draft.date != null ? toUtcMidnight(draft.date) : MaterialDatePicker.todayInUtcMilliseconds();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(draft.type == AnnouncementType.FOUND
                        ? R.string.date_picker_title_found : R.string.date_picker_title_lost)
                .setSelection(selection)
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointBackward.now()).build())
                .build();
        picker.addOnPositiveButtonClickListener(utc -> {
            draft.date = fromUtcMidnight(utc);
            b.tilDate.setError(null);
            renderFields();
        });
        picker.show(getSupportFragmentManager(), TAG_DATE_PICKER);
    }

    /** Le calendrier travaille en minuit UTC ; on convertit vers le jour local. */
    private static long fromUtcMidnight(long utc) {
        Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        u.setTimeInMillis(utc);
        Calendar local = Calendar.getInstance();
        local.clear();
        local.set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 12, 0);
        return local.getTimeInMillis();
    }

    private static long toUtcMidnight(long local) {
        Calendar l = Calendar.getInstance();
        l.setTimeInMillis(local);
        Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        u.clear();
        u.set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH));
        return u.getTimeInMillis();
    }

    // ------------------------------------------------------------------ Lieu

    /** « J'ai trouvé » : le lieu est prérempli avec la position actuelle. */
    private void ensureCapturedLocation() {
        if (!draft.needsCapturedLocation() || draft.locating) return;
        if (LocationHelper.hasPermission(this)) {
            captureLocation();
        } else if (!permissionAsked) {
            permissionAsked = true;
            askLocation.launch(LocationHelper.PERMISSIONS);
        }
    }

    private void captureLocation() {
        if (!draft.needsCapturedLocation()) return;
        if (!LocationHelper.hasPermission(this)) {
            miniMap.show(null, MapHelper.defaultCenter(), getString(R.string.location_permission_denied));
            return;
        }
        draft.locating = true;
        renderLocation();
        LocationHelper.current(this, new LocationHelper.Callback() {
            @Override
            public void onLocation(@NonNull CampusLocation location) {
                draft.locating = false;
                if (draft.needsCapturedLocation()) draft.setCapturedLocation(location);
                if (!isFinishing()) renderLocation();
            }

            @Override
            public void onUnavailable(int reason) {
                draft.locating = false;
                if (!isFinishing()) miniMap.show(null, MapHelper.defaultCenter(), getString(reason));
            }
        });
    }

    /** Intent explicite vers la carte ; le lieu choisi revient par registerForActivityResult. */
    private void openLocationPicker() {
        pickLocation.launch(LocationPickerActivity.newIntent(this, draft.location));
    }

    private void renderLocation() {
        if (draft.locating && draft.location == null) {
            miniMap.show(null, MapHelper.defaultCenter(), getString(R.string.location_searching));
            return;
        }
        String override = draft.locationCaptured && draft.location != null && !draft.location.hasPrecision()
                ? getString(R.string.map_captured_position) : null;
        miniMap.show(draft.location, MapHelper.defaultCenter(), override);
    }

    // ------------------------------------------------------------------ Affichage global

    private void render() {
        b.btnPublish.setEnabled(!loadingEdit && draft.publisher == null);
        b.btnPublish.setText(loadingEdit ? getString(R.string.loading)
                : getString(draft.isEditing() ? R.string.publish_save : R.string.publish_submit));
        renderPhotos();
        renderAnalysis();
        renderFields();
        renderLocation();
    }

    // ------------------------------------------------------------------ Publication

    /** Vérifie le formulaire, puis lance l'envoi (photos → annonce → analyses). */
    private void submit() {
        draft.title = UiUtils.text(b.etTitle);
        draft.description = UiUtils.text(b.etDescription);
        View firstError = null;

        if (draft.photos.isEmpty()) {
            b.txtPhotoError.setText(R.string.error_photo_required);
            b.txtPhotoError.setVisibility(View.VISIBLE);
            firstError = b.cardPhotos;
        }
        if (draft.title.isEmpty()) {
            b.tilTitle.setError(getString(R.string.error_item_name));
            if (firstError == null) firstError = b.tilTitle;
        }
        if (draft.category == null) {
            showCategoryError(true);
            if (firstError == null) firstError = b.spCategory;
        }
        if (draft.location == null) {
            b.txtLocationError.setVisibility(View.VISIBLE);
            if (firstError == null) firstError = b.miniMap.getRoot();
        }
        if (draft.date == null) {
            b.tilDate.setError(getString(R.string.error_date));
            if (firstError == null) firstError = b.tilDate;
        }
        if (firstError != null) {
            final View target = firstError;
            b.scroll.post(() -> b.scroll.smoothScrollTo(0, Math.max(0, target.getTop() - b.content.getPaddingTop())));
            Snackbar.make(b.getRoot(), R.string.error_form_summary, Snackbar.LENGTH_SHORT)
                    .setAnchorView(b.bottomBar).show();
            return;
        }

        if (draft.publisher != null) return;
        b.btnPublish.setEnabled(false);
        b.btnPublish.setText(R.string.publish_loading);
        draft.publisher = new AnnouncementPublisher(this, draft);
        draft.publisher.start();
        followPublisher();
    }

    /** Suit l'envoi en cours (aussi après une rotation) et empêche de quitter l'écran avant la fin. */
    private void followPublisher() {
        blockBack.setEnabled(draft.publisher != null);
        if (draft.publisher == null) return;
        draft.publisher.setListener(new AnnouncementPublisher.Listener() {
            @Override
            public void onProgress(String message) {
                if (!message.isEmpty()) b.btnPublish.setText(message);
            }

            @Override
            public void onDone(@NonNull String announcementId) {
                blockBack.setEnabled(false);
                showPublished();
            }

            @Override
            public void onError(@NonNull String message) {
                blockBack.setEnabled(false);
                render();
                snack(message);
            }
        });
    }

    /** Publication terminée : le détail de l'annonce remplace ce formulaire. */
    private void showPublished() {
        String id = draft.publishedId;
        if (id == null || isFinishing()) return;
        boolean editing = draft.isEditing();
        draft.reset(draft.type);
        Intent intent = DetailActivity.newIntent(this, id);
        intent.putExtra(UiUtils.EXTRA_MESSAGE, getString(editing ? R.string.publish_updated : R.string.publish_success));
        startActivity(intent);
        finish();
    }

    private void snack(String message) {
        Snackbar.make(b.getRoot(), message, Snackbar.LENGTH_LONG).setAnchorView(b.bottomBar).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        miniMap.onResume();
        // Retour de PhotoActivity : le brouillon a pu changer (photo, analyse, cadrage).
        render();
        // Envoi terminé pendant que l'écran était masqué.
        if (draft.publishedId != null) b.getRoot().post(this::showPublished);
    }

    @Override
    protected void onPause() {
        super.onPause();
        miniMap.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        miniMap.onDestroy();
        if (draft.publisher != null) {
            draft.publisher.setListener(null);
            // Rotation : l'envoi continue. Sinon l'écran est vraiment fermé : on l'annule.
            if (!isChangingConfigurations()) {
                draft.publisher.cancel();
                draft.publisher = null;
            }
        }
    }
}
