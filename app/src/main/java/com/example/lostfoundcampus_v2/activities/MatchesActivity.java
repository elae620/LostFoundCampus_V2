package com.example.lostfoundcampus_v2.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.adapters.MatchAdapter;
import com.example.lostfoundcampus_v2.database.AnnouncementRepository;
import com.example.lostfoundcampus_v2.database.ResultCallback;
import com.example.lostfoundcampus_v2.databinding.ActivityMatchesBinding;
import com.example.lostfoundcampus_v2.models.Announcement;
import com.example.lostfoundcampus_v2.models.Match;
import com.example.lostfoundcampus_v2.utils.DateUtil;
import com.example.lostfoundcampus_v2.utils.ImageLoader;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.MapHelper;
import com.example.lostfoundcampus_v2.utils.UiUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Activity 7 : correspondances d'une de mes annonces, au-dessus du seuil de 60 %.
 * Le score est calculé par la base (fonction SQL match_candidates) : une indication, jamais une preuve.
 */
public class MatchesActivity extends AppCompatActivity {

    public static final String EXTRA_ID = "announcement_id";

    private ActivityMatchesBinding b;
    private MatchAdapter adapter;
    private int threshold;
    private String announcementId;

    public static Intent newIntent(Context context, String announcementId) {
        Intent intent = new Intent(context, MatchesActivity.class);
        intent.putExtra(EXTRA_ID, announcementId);
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtils.edgeToEdge(this, false);
        b = ActivityMatchesBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        announcementId = getIntent().getStringExtra(EXTRA_ID);
        if (announcementId == null) {
            finish();
            return;
        }
        InsetsUtil.applyPadding(b.scroll, true, true, false);
        b.header.txtTitle.setText(R.string.matches_title);
        b.header.btnBack.setOnClickListener(v -> finish());
        b.cardMine.setOnClickListener(v -> finish());
        threshold = getResources().getInteger(R.integer.lf_match_threshold);

        adapter = new MatchAdapter(new MatchAdapter.Listener() {
            @Override
            public void onView(Announcement a) {
                startActivity(DetailActivity.newIntent(MatchesActivity.this, a.id));
            }

            @Override
            public void onContact(Announcement a, View button) {
                ChatActivity.openWithAuthor(MatchesActivity.this, a, button);
            }
        });
        b.list.setLayoutManager(new LinearLayoutManager(this));
        b.list.setAdapter(adapter);
        b.list.setVisibility(View.GONE);
        b.txtFooter.setVisibility(View.GONE);
        b.empty.getRoot().setVisibility(View.GONE);
        b.txtCount.setText(R.string.loading);
        load();
    }

    /** 1) mon annonce, 2) les scores (fonction SQL), 3) les annonces candidates en une requête. */
    private void load() {
        AnnouncementRepository repo = AnnouncementRepository.get(this);
        repo.get(announcementId, new ResultCallback<Announcement>() {
            @Override
            public void onSuccess(Announcement mine) {
                bindMine(mine);
                repo.matches(mine.id, threshold, new ResultCallback<List<Match>>() {
                    @Override
                    public void onSuccess(List<Match> matches) {
                        loadCandidates(matches);
                    }

                    @Override
                    public void onError(String message) {
                        showError(message);
                    }
                });
            }

            @Override
            public void onError(String message) {
                showError(message);
            }
        });
    }

    private void bindMine(Announcement mine) {
        ImageLoader.announcementPhoto(b.imgMine, mine.coverPath());
        b.imgMine.setContentDescription(getString(R.string.cd_announcement_photo, mine.title));
        b.txtMineLabel.setText(getString(R.string.matches_your_announcement, getString(mine.type.labelRes)));
        b.txtMineTitle.setText(mine.title);
        b.txtMineMeta.setText(getString(R.string.separator_dot, MapHelper.label(this, mine.location()),
                DateUtil.shortDate(mine.eventTime())));
    }

    /** Récupère les annonces candidates en une requête, dans l'ordre des scores. */
    private void loadCandidates(List<Match> matches) {
        List<String> ids = new ArrayList<>();
        for (Match m : matches) ids.add(m.announcementId);
        AnnouncementRepository.get(this).byIds(ids, new ResultCallback<Map<String, Announcement>>() {
            @Override
            public void onSuccess(Map<String, Announcement> byId) {
                List<Match> items = new ArrayList<>();
                for (Match m : matches) {
                    m.announcement = byId.get(m.announcementId);
                    if (m.announcement != null) items.add(m);
                }
                render(items);
            }

            @Override
            public void onError(String message) {
                b.txtCount.setText("");
                UiUtils.snack(b.getRoot(), message);
            }
        });
    }

    private void render(List<Match> items) {
        adapter.submit(items);
        b.txtCount.setText(getResources().getQuantityString(R.plurals.matches_count, items.size(), items.size(), threshold));
        boolean empty = items.isEmpty();
        b.list.setVisibility(empty ? View.GONE : View.VISIBLE);
        b.txtFooter.setVisibility(empty ? View.GONE : View.VISIBLE);
        b.empty.getRoot().setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            b.empty.imgEmpty.setImageResource(R.drawable.ic_search);
            b.empty.txtEmptyTitle.setText(R.string.matches_empty_title);
            b.empty.txtEmptyBody.setText(R.string.matches_empty_body);
            b.empty.btnEmptyAction.setVisibility(View.GONE);
        }
    }

    private void showError(String message) {
        b.txtCount.setText("");
        b.list.setVisibility(View.GONE);
        b.txtFooter.setVisibility(View.GONE);
        b.empty.getRoot().setVisibility(View.VISIBLE);
        b.empty.imgEmpty.setImageResource(R.drawable.ic_map_off);
        b.empty.txtEmptyTitle.setText(R.string.state_error_title);
        b.empty.txtEmptyBody.setText(message);
        b.empty.btnEmptyAction.setVisibility(View.VISIBLE);
        b.empty.btnEmptyAction.setText(R.string.action_retry);
        b.empty.btnEmptyAction.setOnClickListener(v -> {
            b.empty.getRoot().setVisibility(View.GONE);
            b.txtCount.setText(R.string.loading);
            load();
        });
    }
}
