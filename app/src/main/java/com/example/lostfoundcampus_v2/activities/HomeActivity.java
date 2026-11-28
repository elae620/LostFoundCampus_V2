package com.example.lostfoundcampus_v2.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.adapters.AnnouncementAdapter;
import com.example.lostfoundcampus_v2.database.AnnouncementRepository;
import com.example.lostfoundcampus_v2.database.ProfileRepository;
import com.example.lostfoundcampus_v2.database.ResultCallback;
import com.example.lostfoundcampus_v2.databinding.ActivityHomeBinding;
import com.example.lostfoundcampus_v2.databinding.ContentHomeBinding;
import com.example.lostfoundcampus_v2.models.Announcement;
import com.example.lostfoundcampus_v2.models.AnnouncementType;
import com.example.lostfoundcampus_v2.models.Category;
import com.example.lostfoundcampus_v2.models.User;
import com.example.lostfoundcampus_v2.utils.BottomNav;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.UiUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;

import java.util.List;

/**
 * Activity 2 : Accueil. Fil des annonces actives (RecyclerView), chargement par pages,
 * filtres Tous / Perdus / Trouvés, catégories, recherche par mot-clé, bouton « Publier ».
 */
public class HomeActivity extends AppCompatActivity {

    private static final String STATE_TAB = "tab";
    private static final String STATE_CATEGORY = "category";
    private static final long SEARCH_DEBOUNCE_MS = 400;

    private ActivityHomeBinding root;
    private ContentHomeBinding b;
    private AnnouncementAdapter adapter;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private int selectedTab = 0;
    @Nullable
    private Category selectedCategory;
    /** Incrémenté à chaque nouvelle recherche : les réponses d'une ancienne requête sont ignorées. */
    private int requestId;
    private int loadedCount;
    private boolean loading;
    private boolean endReached;

    private final Runnable debouncedReload = this::reload;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtils.edgeToEdge(this, false);
        root = ActivityHomeBinding.inflate(getLayoutInflater());
        setContentView(root.getRoot());
        b = root.content;
        BottomNav.setup(this, root.bottomNav, R.id.tabHome);

        if (savedInstanceState != null) {
            selectedTab = savedInstanceState.getInt(STATE_TAB);
            int cat = savedInstanceState.getInt(STATE_CATEGORY, -1);
            selectedCategory = cat >= 0 ? Category.values()[cat] : null;
        }

        InsetsUtil.applyTop(b.appBar);
        b.avatarButton.setOnClickListener(v -> BottomNav.open(this, R.id.tabProfile, R.id.tabHome));
        bindMe(ProfileRepository.get(this).cachedMe());

        // RecyclerView : Adapter + LayoutManager vertical ; page suivante en approchant du bas.
        adapter = new AnnouncementAdapter(this::openDetail);
        LinearLayoutManager lm = new LinearLayoutManager(this);
        b.list.setLayoutManager(lm);
        b.list.setAdapter(adapter);
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy <= 0 || loading || endReached) return;
                if (lm.findLastVisibleItemPosition() >= adapter.getItemCount() - 4) loadPage(false);
            }
        });

        TabLayout.Tab tab = b.tabsType.getTabAt(selectedTab);
        if (tab != null) tab.select();
        b.tabsType.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab t) {
                selectedTab = t.getPosition();
                reload();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab t) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab t) {
            }
        });

        buildCategoryChips();

        // Recherche : rechargement 400 ms après la dernière frappe, ou tout de suite avec « Rechercher ».
        b.etSearch.addTextChangedListener(UiUtils.afterTextChanged(s -> {
            handler.removeCallbacks(debouncedReload);
            handler.postDelayed(debouncedReload, SEARCH_DEBOUNCE_MS);
        }));
        UiUtils.onKeyboardAction(b.etSearch, EditorInfo.IME_ACTION_SEARCH, () -> {
            handler.removeCallbacks(debouncedReload);
            reload();
            hideKeyboard();
        });

        b.fabPublish.setOnClickListener(v -> openPublish());

        String message = getIntent().getStringExtra(UiUtils.EXTRA_MESSAGE);
        if (message != null) {
            getIntent().removeExtra(UiUtils.EXTRA_MESSAGE);
            Snackbar.make(root.getRoot(), message, Snackbar.LENGTH_SHORT).setAnchorView(root.bottomNav).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Retour sur l'écran (publication, restitution…) : on recharge le fil et le profil.
        reload();
        ProfileRepository.get(this).loadMe(new ResultCallback<User>() {
            @Override
            public void onSuccess(User me) {
                bindMe(me);
            }

            @Override
            public void onError(String message) {
                // Le fil reste utilisable sans le profil.
            }
        });
    }

    private void bindMe(@Nullable User me) {
        if (me == null) return;
        b.txtGreeting.setText(getString(R.string.home_greeting, me.firstName()));
        UiUtils.bindAvatar(b.txtAvatar, b.imgAvatar, me);
    }

    /** Une puce (Chip) par catégorie ; une seule peut être cochée. */
    private void buildCategoryChips() {
        LayoutInflater inflater = LayoutInflater.from(this);
        b.chipsCategory.removeAllViews();
        for (Category category : Category.values()) {
            Chip chip = (Chip) inflater.inflate(R.layout.item_category_chip, b.chipsCategory, false);
            chip.setId(View.generateViewId());
            chip.setText(category.labelRes);
            chip.setTag(category);
            chip.setChecked(category == selectedCategory);
            b.chipsCategory.addView(chip);
        }
        b.chipsCategory.setOnCheckedStateChangeListener((group, checkedIds) -> {
            selectedCategory = null;
            if (!checkedIds.isEmpty()) {
                View checked = group.findViewById(checkedIds.get(0));
                if (checked != null) selectedCategory = (Category) checked.getTag();
            }
            reload();
        });
    }

    private void reload() {
        loadPage(true);
    }

    /** Charge la première page (first = true) ou la page suivante du fil. */
    private void loadPage(boolean first) {
        final int myRequest = first ? ++requestId : requestId;
        loading = true;
        if (first && adapter.getItemCount() == 0) {
            b.progress.setVisibility(View.VISIBLE);
            b.empty.getRoot().setVisibility(View.GONE);
        }
        AnnouncementType type = selectedTab == 1 ? AnnouncementType.LOST
                : selectedTab == 2 ? AnnouncementType.FOUND : null;
        AnnouncementRepository.get(this).feed(type, selectedCategory, UiUtils.text(b.etSearch),
                first ? 0 : loadedCount, new ResultCallback<List<Announcement>>() {
                    @Override
                    public void onSuccess(List<Announcement> page) {
                        if (myRequest != requestId) return;
                        loading = false;
                        b.progress.setVisibility(View.GONE);
                        if (first) adapter.submit(page);
                        else adapter.append(page);
                        loadedCount = first ? page.size() : loadedCount + page.size();
                        endReached = page.size() < AnnouncementRepository.PAGE_SIZE;
                        renderEmpty(null);
                    }

                    @Override
                    public void onError(String message) {
                        if (myRequest != requestId) return;
                        loading = false;
                        b.progress.setVisibility(View.GONE);
                        if (adapter.getItemCount() == 0) renderEmpty(message);
                        else Snackbar.make(root.getRoot(), message, Snackbar.LENGTH_SHORT)
                                .setAnchorView(root.bottomNav).show();
                    }
                });
    }

    /** État vide (aucun résultat) ou état d'erreur (avec « Réessayer »). */
    private void renderEmpty(@Nullable String error) {
        boolean empty = adapter.getItemCount() == 0;
        b.list.setVisibility(empty ? View.GONE : View.VISIBLE);
        b.empty.getRoot().setVisibility(empty ? View.VISIBLE : View.GONE);
        if (!empty) return;
        b.empty.btnEmptyAction.setVisibility(View.VISIBLE);
        if (error != null) {
            b.empty.imgEmpty.setImageResource(R.drawable.ic_map_off);
            b.empty.txtEmptyTitle.setText(R.string.state_error_title);
            b.empty.txtEmptyBody.setText(error);
            b.empty.btnEmptyAction.setText(R.string.action_retry);
            b.empty.btnEmptyAction.setOnClickListener(v -> reload());
        } else {
            b.empty.imgEmpty.setImageResource(R.drawable.ic_search_off);
            b.empty.txtEmptyTitle.setText(R.string.home_empty_title);
            b.empty.txtEmptyBody.setText(R.string.home_empty_body);
            b.empty.btnEmptyAction.setText(R.string.home_empty_action);
            b.empty.btnEmptyAction.setOnClickListener(v -> openPublish());
        }
    }

    /** Intent explicite vers le détail, avec l'identifiant de l'annonce. */
    private void openDetail(Announcement a) {
        startActivity(DetailActivity.newIntent(this, a.id));
    }

    private void openPublish() {
        Intent intent = PublishActivity.newIntent(this, AnnouncementType.LOST);
        startActivity(intent);
    }

    private void hideKeyboard() {
        InputMethodManager imm = ContextCompat.getSystemService(this, InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(b.etSearch.getWindowToken(), 0);
        b.etSearch.clearFocus();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, selectedTab);
        outState.putInt(STATE_CATEGORY, selectedCategory == null ? -1 : selectedCategory.ordinal());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}
