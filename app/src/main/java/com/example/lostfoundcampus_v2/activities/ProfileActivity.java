package com.example.lostfoundcampus_v2.activities;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.os.BundleCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.adapters.MyAnnouncementAdapter;
import com.example.lostfoundcampus_v2.database.AnnouncementRepository;
import com.example.lostfoundcampus_v2.database.AuthRepository;
import com.example.lostfoundcampus_v2.database.ProfileRepository;
import com.example.lostfoundcampus_v2.database.ResultCallback;
import com.example.lostfoundcampus_v2.database.StorageRepository;
import com.example.lostfoundcampus_v2.databinding.ActivityProfileBinding;
import com.example.lostfoundcampus_v2.databinding.ContentEditProfileBinding;
import com.example.lostfoundcampus_v2.databinding.ContentProfileBinding;
import com.example.lostfoundcampus_v2.models.Announcement;
import com.example.lostfoundcampus_v2.models.AnnouncementType;
import com.example.lostfoundcampus_v2.models.User;
import com.example.lostfoundcampus_v2.utils.AppExecutors;
import com.example.lostfoundcampus_v2.utils.BottomNav;
import com.example.lostfoundcampus_v2.utils.ImageLoader;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.PhotoCompressor;
import com.example.lostfoundcampus_v2.utils.UiUtils;
import com.example.lostfoundcampus_v2.utils.Validators;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

/**
 * Activity 10 : mon compte, en deux volets d'un ViewFlipper.
 * - volet 0 « Mon profil » : en-tête, mes annonces filtrables, « Marquer comme restituée », déconnexion ;
 * - volet 1 « Modifier le profil » : nom, photo (sélecteur de photos), mot de passe.
 */
public class ProfileActivity extends AppCompatActivity {

    private static final int PAGE_PROFILE = 0;
    private static final int PAGE_EDIT = 1;
    private static final String STATE_PAGE = "page";
    private static final String STATE_PHOTO = "pending_photo";

    private ActivityProfileBinding root;
    private ContentProfileBinding p;
    private ContentEditProfileBinding e;
    private MyAnnouncementAdapter adapter;
    private AnnouncementRepository.ProfileFilter filter = AnnouncementRepository.ProfileFilter.ALL;
    /** Les réponses d'un ancien filtre sont ignorées. */
    private int requestId;
    @Nullable
    private User me;
    /** Photo de profil choisie, pas encore enregistrée. */
    @Nullable
    private Uri pendingPhoto;

    /** Intent implicite : sélecteur de photos Android pour l'avatar. */
    private final ActivityResultLauncher<PickVisualMediaRequest> pickPhoto =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri == null) return;
                pendingPhoto = uri;
                renderEditAvatar();
                snack(getString(R.string.edit_profile_photo_changed));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtils.edgeToEdge(this, false);
        root = ActivityProfileBinding.inflate(getLayoutInflater());
        setContentView(root.getRoot());
        p = root.profile;
        e = root.edit;
        BottomNav.setup(this, root.bottomNav, R.id.tabProfile);

        setUpProfile();
        setUpEdit();

        // « Retour » sur « Modifier le profil » : revient au profil.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (root.flipper.getDisplayedChild() == PAGE_EDIT) showPage(PAGE_PROFILE);
                else finish();
            }
        });

        if (savedInstanceState != null) {
            pendingPhoto = BundleCompat.getParcelable(savedInstanceState, STATE_PHOTO, Uri.class);
            showPage(savedInstanceState.getInt(STATE_PAGE, PAGE_PROFILE));
        }
        me = ProfileRepository.get(this).cachedMe();
        if (me != null) renderHeader(me);
        else p.txtEmail.setText(AuthRepository.get(this).currentEmail());
    }

    @Override
    protected void onResume() {
        super.onResume();
        ProfileRepository.get(this).loadMe(new ResultCallback<User>() {
            @Override
            public void onSuccess(User user) {
                boolean firstLoad = me == null;
                me = user;
                renderHeader(user);
                if (firstLoad && root.flipper.getDisplayedChild() == PAGE_EDIT) bindEditForm(UiUtils.text(e.etName).isEmpty());
            }

            @Override
            public void onError(String message) {
                // L'en-tête garde la dernière valeur connue.
            }
        });
        loadList();
    }

    /** Change de volet ; la barre basse n'est visible que sur « Mon profil » (comme la V1). */
    private void showPage(int page) {
        root.flipper.setDisplayedChild(page);
        root.bottomNav.setVisibility(page == PAGE_PROFILE ? View.VISIBLE : View.GONE);
        if (page == PAGE_EDIT) bindEditForm(true);
    }

    private void snack(String message) {
        Snackbar s = Snackbar.make(root.getRoot(), message, Snackbar.LENGTH_SHORT);
        if (root.bottomNav.getVisibility() == View.VISIBLE) s.setAnchorView(root.bottomNav);
        s.show();
    }

    // ================================================================== Volet « Mon profil »

    private void setUpProfile() {
        InsetsUtil.applyTop(p.scroll);
        adapter = new MyAnnouncementAdapter(new MyAnnouncementAdapter.Listener() {
            @Override
            public void onOpen(Announcement a) {
                startActivity(DetailActivity.newIntent(ProfileActivity.this, a.id));
            }

            @Override
            public void onEdit(Announcement a) {
                startActivity(PublishActivity.newEditIntent(ProfileActivity.this, a.id));
            }

            @Override
            public void onMarkReturned(Announcement a) {
                confirmReturned(a);
            }
        });
        p.list.setLayoutManager(new LinearLayoutManager(this));
        p.list.setAdapter(adapter);

        p.chipsFilter.setOnCheckedStateChangeListener((group, ids) -> {
            int id = ids.isEmpty() ? R.id.chipAll : ids.get(0);
            if (id == R.id.chipLost) filter = AnnouncementRepository.ProfileFilter.LOST;
            else if (id == R.id.chipFound) filter = AnnouncementRepository.ProfileFilter.FOUND;
            else if (id == R.id.chipReturned) filter = AnnouncementRepository.ProfileFilter.RETURNED;
            else filter = AnnouncementRepository.ProfileFilter.ALL;
            loadList();
        });

        p.btnEditProfile.setOnClickListener(v -> showPage(PAGE_EDIT));
        p.btnLogout.setOnClickListener(v -> confirmLogout());
    }

    private void renderHeader(User user) {
        UiUtils.bindAvatar(p.avatar.txtInitials, p.avatar.imgPhoto, user);
        p.txtName.setText(user.fullName);
        p.txtEmail.setText(user.universityEmail);
    }

    private void loadList() {
        final int myRequest = ++requestId;
        AnnouncementRepository.get(this).mine(filter, new ResultCallback<List<Announcement>>() {
            @Override
            public void onSuccess(List<Announcement> data) {
                if (myRequest != requestId) return;
                adapter.submit(data);
                renderList(data.isEmpty(), null);
            }

            @Override
            public void onError(String message) {
                if (myRequest != requestId) return;
                if (adapter.getItemCount() == 0) renderList(true, message);
                else snack(message);
            }
        });
    }

    private void renderList(boolean empty, @Nullable String error) {
        p.list.setVisibility(empty ? View.GONE : View.VISIBLE);
        p.empty.getRoot().setVisibility(empty ? View.VISIBLE : View.GONE);
        if (!empty) return;
        p.empty.btnEmptyAction.setVisibility(View.VISIBLE);
        if (error != null) {
            p.empty.imgEmpty.setImageResource(R.drawable.ic_map_off);
            p.empty.txtEmptyTitle.setText(R.string.state_error_title);
            p.empty.txtEmptyBody.setText(error);
            p.empty.btnEmptyAction.setText(R.string.action_retry);
            p.empty.btnEmptyAction.setOnClickListener(v -> loadList());
        } else {
            p.empty.imgEmpty.setImageResource(R.drawable.ic_inbox);
            p.empty.txtEmptyTitle.setText(R.string.profile_empty_title);
            p.empty.txtEmptyBody.setText(R.string.profile_empty_body);
            p.empty.btnEmptyAction.setText(R.string.profile_empty_action);
            p.empty.btnEmptyAction.setOnClickListener(v ->
                    startActivity(PublishActivity.newIntent(this, AnnouncementType.LOST)));
        }
    }

    /** « Marquer comme restituée » après confirmation (l'annonce sort du fil). */
    private void confirmReturned(Announcement a) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.returned_dialog_title)
                .setMessage(getString(R.string.returned_dialog_body, a.title))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_confirm, (d, w) ->
                        AnnouncementRepository.get(this).markReturned(a.id, new ResultCallback<Announcement>() {
                            @Override
                            public void onSuccess(Announcement updated) {
                                loadList();
                                snack(getString(R.string.returned_done));
                            }

                            @Override
                            public void onError(String message) {
                                snack(message);
                            }
                        }))
                .show();
    }

    /** Déconnexion : retour à AuthActivity avec une pile d'Activities vide. */
    private void confirmLogout() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.logout_dialog_title)
                .setMessage(R.string.logout_dialog_body)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.profile_logout, (d, w) -> {
                    AuthRepository.get(this).signOut();
                    android.content.Intent intent = new android.content.Intent(this, AuthActivity.class);
                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                            | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                })
                .show();
    }

    // ================================================================== Volet « Modifier le profil »

    private void setUpEdit() {
        InsetsUtil.applyPadding(e.scroll, true, true, true);
        e.header.txtTitle.setText(R.string.edit_profile_title);
        e.header.btnBack.setOnClickListener(v -> showPage(PAGE_PROFILE));
        e.btnChangePhoto.setOnClickListener(v -> pickPhoto.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build()));
        e.btnSaveProfile.setOnClickListener(v -> saveProfile());
        e.btnChangePassword.setOnClickListener(v -> changePassword());
        UiUtils.clearErrorOnEdit(e.tilName, e.tilCurrent, e.tilNew, e.tilConfirm);
    }

    /** Remplit le formulaire avec mon profil. */
    private void bindEditForm(boolean fillName) {
        if (me == null) {
            e.txtEmail.setText(AuthRepository.get(this).currentEmail());
            return;
        }
        if (fillName) e.etName.setText(me.fullName);
        e.txtEmail.setText(me.universityEmail);
        renderEditAvatar();
    }

    private void renderEditAvatar() {
        if (pendingPhoto != null) {
            e.avatar.imgPhoto.setVisibility(View.VISIBLE);
            e.avatar.txtInitials.setVisibility(View.INVISIBLE);
            ImageLoader.localAvatar(e.avatar.imgPhoto, pendingPhoto);
        } else if (me != null) {
            UiUtils.bindAvatar(e.avatar.txtInitials, e.avatar.imgPhoto, me);
        }
    }

    /** Enregistre le nom et, si elle a changé, la photo (compressée puis envoyée dans le bucket « avatars »). */
    private void saveProfile() {
        String name = UiUtils.text(e.etName);
        if (Validators.isBlank(name)) {
            e.tilName.setError(getString(R.string.error_name_required));
            e.tilName.requestFocus();
            return;
        }
        String uid = AuthRepository.get(this).currentUserId();
        if (uid == null) {
            snack(getString(R.string.error_session_expired));
            return;
        }
        e.btnSaveProfile.setEnabled(false);
        e.btnSaveProfile.setText(R.string.edit_profile_saving);
        if (pendingPhoto == null) {
            saveRow(name, null, false);
            return;
        }
        Uri photo = pendingPhoto;
        android.content.Context app = getApplicationContext();
        AppExecutors.io(() -> {
            byte[] jpeg;
            try {
                jpeg = PhotoCompressor.compress(app, photo,
                        PhotoCompressor.AVATAR_MAX_SIDE, PhotoCompressor.AVATAR_MAX_BYTES);
            } catch (Exception ex) {
                AppExecutors.main(() -> failSave(getString(R.string.edit_profile_photo_error)));
                return;
            }
            // Nom de fichier unique : l'ancienne image en cache (Glide) n'est jamais réaffichée.
            String path = uid + "/avatar-" + System.currentTimeMillis() + ".jpg";
            AppExecutors.main(() -> StorageRepository.upload(app, StorageRepository.BUCKET_AVATARS, path, jpeg, false,
                    new ResultCallback<String>() {
                        @Override
                        public void onSuccess(String uploaded) {
                            saveRow(name, uploaded, true);
                        }

                        @Override
                        public void onError(String message) {
                            failSave(message);
                        }
                    }));
        });
    }

    private void saveRow(String name, @Nullable String photoPath, boolean setPhoto) {
        final String previous = me == null ? null : me.photoPath;
        ProfileRepository.get(this).updateMe(name, photoPath, setPhoto, new ResultCallback<User>() {
            @Override
            public void onSuccess(User user) {
                if (setPhoto && previous != null && !previous.equals(photoPath)) {
                    StorageRepository.deleteQuietly(StorageRepository.BUCKET_AVATARS, previous);
                }
                me = user;
                pendingPhoto = null;
                resetSaveButton();
                renderEditAvatar();
                renderHeader(user);
                snack(getString(R.string.edit_profile_saved));
            }

            @Override
            public void onError(String message) {
                if (setPhoto && photoPath != null) {
                    StorageRepository.deleteQuietly(StorageRepository.BUCKET_AVATARS, photoPath);
                }
                failSave(message);
            }
        });
    }

    private void failSave(String message) {
        resetSaveButton();
        snack(message);
    }

    private void resetSaveButton() {
        e.btnSaveProfile.setEnabled(true);
        e.btnSaveProfile.setText(R.string.edit_profile_save);
    }

    /** Vérifie l'ancien mot de passe (nouvelle connexion), puis enregistre le nouveau. */
    private void changePassword() {
        String current = UiUtils.raw(e.tilCurrent);
        String next = UiUtils.raw(e.tilNew);
        String confirm = UiUtils.raw(e.tilConfirm);
        TextInputLayout firstError = null;
        if (current.isEmpty()) {
            e.tilCurrent.setError(getString(R.string.error_password_current_required));
            firstError = e.tilCurrent;
        }
        if (!Validators.isPasswordLongEnough(this, next)) {
            e.tilNew.setError(getString(R.string.error_password_short));
            if (firstError == null) firstError = e.tilNew;
        }
        if (!next.equals(confirm)) {
            e.tilConfirm.setError(getString(R.string.error_password_mismatch));
            if (firstError == null) firstError = e.tilConfirm;
        }
        if (firstError != null) {
            firstError.requestFocus();
            return;
        }
        e.btnChangePassword.setEnabled(false);
        AuthRepository.get(this).changePassword(current, next, new ResultCallback<Void>() {
            @Override
            public void onSuccess(Void value) {
                e.etCurrent.setText("");
                e.etNew.setText("");
                e.etConfirm.setText("");
                e.btnChangePassword.setEnabled(true);
                snack(getString(R.string.edit_profile_password_saved));
            }

            @Override
            public void onError(String message) {
                e.btnChangePassword.setEnabled(true);
                if (message.equals(getString(R.string.error_password_current))) {
                    e.tilCurrent.setError(message);
                    e.tilCurrent.requestFocus();
                } else {
                    snack(message);
                }
            }
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_PAGE, root.flipper.getDisplayedChild());
        outState.putParcelable(STATE_PHOTO, pendingPhoto);
    }
}
