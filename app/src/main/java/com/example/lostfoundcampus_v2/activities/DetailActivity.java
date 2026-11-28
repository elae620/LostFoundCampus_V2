package com.example.lostfoundcampus_v2.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.viewpager2.widget.ViewPager2;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.adapters.PhotoPagerAdapter;
import com.example.lostfoundcampus_v2.database.AnnouncementRepository;
import com.example.lostfoundcampus_v2.database.AuthRepository;
import com.example.lostfoundcampus_v2.database.ProfileRepository;
import com.example.lostfoundcampus_v2.database.ResultCallback;
import com.example.lostfoundcampus_v2.databinding.ActivityDetailBinding;
import com.example.lostfoundcampus_v2.models.Announcement;
import com.example.lostfoundcampus_v2.models.AnnouncementType;
import com.example.lostfoundcampus_v2.models.CampusLocation;
import com.example.lostfoundcampus_v2.models.User;
import com.example.lostfoundcampus_v2.utils.ColorNames;
import com.example.lostfoundcampus_v2.utils.DateUtil;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.MapHelper;
import com.example.lostfoundcampus_v2.utils.MiniMapController;
import com.example.lostfoundcampus_v2.utils.UiUtils;
import com.google.android.material.tabs.TabLayoutMediator;

/**
 * Activity 6 : détail d'une annonce (galerie de photos, informations, mini-carte, auteur).
 * « Voir les correspondances » et la modification du lieu sont réservés à l'auteur ;
 * « Contacter l'utilisateur » est réservé aux autres utilisateurs.
 */
public class DetailActivity extends AppCompatActivity {

    /** Clé de l'Intent : identifiant de l'annonce à afficher. */
    public static final String EXTRA_ID = "announcement_id";

    private ActivityDetailBinding b;
    private final PhotoPagerAdapter pagerAdapter = new PhotoPagerAdapter();
    @Nullable
    private TabLayoutMediator dotsMediator;
    @Nullable
    private MiniMapController miniMap;
    @Nullable
    private Announcement announcement;
    private String announcementId;
    private boolean resumed;
    /** Vrai après une pause : au retour, on relit l'annonce (elle a pu être modifiée). */
    private boolean needsRefresh;

    /** Résultat de LocationPickerActivity : nouveau lieu choisi par l'auteur. */
    private final ActivityResultLauncher<Intent> pickLocation = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                CampusLocation picked = LocationPickerActivity.resultOf(result);
                if (picked != null) saveLocation(picked);
            });

    /** Intent explicite pour ouvrir le détail d'une annonce. */
    public static Intent newIntent(Context context, String announcementId) {
        Intent intent = new Intent(context, DetailActivity.class);
        intent.putExtra(EXTRA_ID, announcementId);
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtils.edgeToEdge(this, false);
        b = ActivityDetailBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        announcementId = getIntent().getStringExtra(EXTRA_ID);
        if (announcementId == null) {
            finish();
            return;
        }

        InsetsUtil.applyTopMargin(b.btnBack);
        InsetsUtil.applyBottom(b.bottomBar, false);
        b.btnBack.setOnClickListener(v -> finish());

        b.pager.setAdapter(pagerAdapter);
        b.pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                if (announcement == null) return;
                b.pager.setContentDescription(getString(R.string.cd_gallery, position + 1,
                        announcement.photos().size()));
            }
        });

        // Rien n'est affiché avant la réponse du serveur (évite un écran à moitié vide).
        b.scroll.setVisibility(View.INVISIBLE);
        b.bottomBar.setVisibility(View.GONE);
        b.cardAuthor.setVisibility(View.GONE);
        UiUtils.showIntentMessage(this, b.getRoot());
        load();
    }

    private void load() {
        AnnouncementRepository.get(this).get(announcementId, new ResultCallback<Announcement>() {
            @Override
            public void onSuccess(Announcement a) {
                announcement = a;
                bind();
            }

            @Override
            public void onError(String message) {
                if (announcement == null) {
                    // Annonce introuvable ou réseau indisponible : on revient à l'écran précédent.
                    android.widget.Toast.makeText(DetailActivity.this,
                            message.equals(getString(R.string.error_generic)) ? getString(R.string.detail_not_found) : message,
                            android.widget.Toast.LENGTH_LONG).show();
                    finish();
                } else {
                    UiUtils.snack(b.getRoot(), message);
                }
            }
        });
    }

    private boolean isAuthor() {
        String me = AuthRepository.get(this).currentUserId();
        return announcement != null && me != null && me.equals(announcement.authorId);
    }

    private void bind() {
        Announcement a = announcement;
        if (a == null) return;
        boolean author = isAuthor();
        b.scroll.setVisibility(View.VISIBLE);

        // Galerie (ViewPager2) : points de position seulement s'il y a plusieurs photos.
        pagerAdapter.submit(a.photos(), a.title);
        if (dotsMediator != null) dotsMediator.detach();
        dotsMediator = null;
        boolean several = a.photos().size() > 1;
        b.dots.setVisibility(several ? View.VISIBLE : View.GONE);
        if (several) {
            dotsMediator = new TabLayoutMediator(b.dots, b.pager, (tab, position) -> { });
            dotsMediator.attach();
        }
        b.pager.setContentDescription(getString(R.string.cd_gallery, b.pager.getCurrentItem() + 1,
                Math.max(1, a.photos().size())));

        UiUtils.bindTypeStatusBadge(b.txtBadge, a.type, a.status);
        b.txtTitle.setText(a.title);
        b.txtMeta.setText(getString(R.string.separator_dot, DateUtil.published(this, a.createdTime()),
                getString(a.category().labelRes)));
        b.txtDescription.setText(a.description);
        b.txtDescription.setVisibility(a.hasDescription() ? View.VISIBLE : View.GONE);

        b.rowColor.txtInfoLabel.setText(R.string.detail_color);
        String colorText = ColorNames.display(a.color);
        b.rowColor.txtInfoValue.setText(colorText != null ? colorText : getString(R.string.color_unknown));
        b.rowLocation.txtInfoLabel.setText(R.string.detail_location);
        b.rowLocation.txtInfoValue.setText(MapHelper.label(this, a.location()));
        b.rowDate.txtInfoLabel.setText(a.type == AnnouncementType.LOST ? R.string.detail_date_lost : R.string.detail_date_found);
        b.rowDate.txtInfoValue.setText(DateUtil.longDate(a.eventTime()));

        // Mini-carte : modifiable par l'auteur tant que l'annonce est active, en lecture seule sinon.
        boolean canEdit = author && a.isActive();
        rebuildMiniMap(canEdit);
        b.btnEditLocation.setVisibility(canEdit ? View.VISIBLE : View.GONE);
        b.btnEditLocation.setOnClickListener(v -> openLocationPicker());

        bindAuthor(a.authorId);

        boolean showContact = !author && a.isActive();
        boolean showMatches = author && a.isActive();
        b.btnContact.setVisibility(showContact ? View.VISIBLE : View.GONE);
        b.btnMatches.setVisibility(showMatches ? View.VISIBLE : View.GONE);
        b.bottomBar.setVisibility(showContact || showMatches ? View.VISIBLE : View.GONE);
        b.btnContact.setOnClickListener(v -> ChatActivity.openWithAuthor(this, a, v));
        b.btnMatches.setOnClickListener(v -> startActivity(MatchesActivity.newIntent(this, a.id)));
    }

    private void bindAuthor(String authorId) {
        ProfileRepository profiles = ProfileRepository.get(this);
        User cached = profiles.cached(authorId);
        if (cached != null) showAuthor(cached);
        profiles.loadUser(authorId, false, new ResultCallback<User>() {
            @Override
            public void onSuccess(User user) {
                showAuthor(user);
            }

            @Override
            public void onError(String message) {
                // La carte auteur reste masquée.
            }
        });
    }

    private void showAuthor(User user) {
        UiUtils.bindInitialsAvatar(b.txtAuthorAvatar, user);
        b.txtAuthorName.setText(user.fullName);
        b.txtAuthorSubtitle.setText(R.string.detail_author_subtitle);
        b.cardAuthor.setVisibility(View.VISIBLE);
    }

    private void rebuildMiniMap(boolean editable) {
        if (miniMap != null) {
            if (resumed) miniMap.onPause();
            miniMap.onDestroy();
        }
        b.miniMap.mapContainer.removeAllViews();
        miniMap = new MiniMapController(b.miniMap, editable ? this::openLocationPicker : null);
        if (announcement != null) miniMap.show(announcement.location(), MapHelper.defaultCenter(), null);
        if (resumed) miniMap.onResume();
    }

    private void openLocationPicker() {
        if (announcement == null) return;
        pickLocation.launch(LocationPickerActivity.newIntent(this, announcement.location()));
    }

    private void saveLocation(CampusLocation picked) {
        if (announcement == null) return;
        AnnouncementRepository.get(this).updateLocation(announcement.id, picked, new ResultCallback<Announcement>() {
            @Override
            public void onSuccess(Announcement updated) {
                announcement = updated;
                bind();
                UiUtils.snack(b.getRoot(), getString(R.string.location_updated));
            }

            @Override
            public void onError(String message) {
                UiUtils.snack(b.getRoot(), message);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (miniMap != null) miniMap.onResume();
        if (needsRefresh) load();
        needsRefresh = false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        needsRefresh = true;
        if (miniMap != null) miniMap.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (dotsMediator != null) dotsMediator.detach();
        if (miniMap != null) miniMap.onDestroy();
    }
}
