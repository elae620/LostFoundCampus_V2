package com.example.lostfoundcampus_v2.adapters;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.models.Announcement;
import com.example.lostfoundcampus_v2.models.Match;
import com.example.lostfoundcampus_v2.models.AnnouncementType;
import com.example.lostfoundcampus_v2.databinding.ItemMatchBinding;
import com.example.lostfoundcampus_v2.utils.ImageLoader;
import com.example.lostfoundcampus_v2.utils.MapHelper;
import com.example.lostfoundcampus_v2.utils.DateUtil;

import java.util.ArrayList;
import java.util.List;

public class MatchAdapter extends RecyclerView.Adapter<MatchAdapter.Holder> {

    public interface Listener {
        void onView(Announcement a);

        void onContact(Announcement a, android.view.View button);
    }

    private final List<Match> items = new ArrayList<>();
    private final Listener listener;

    public MatchAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<Match> data) {
        items.clear();
        items.addAll(data);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemMatchBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Match item = items.get(position);
        Announcement a = item.announcement;
        Context c = h.b.getRoot().getContext();
        ImageLoader.announcementPhoto(h.b.imgPhoto, a.coverPath());
        h.b.imgPhoto.setContentDescription(c.getString(R.string.cd_announcement_photo, a.title));
        String kind = c.getString(a.type == AnnouncementType.FOUND ? R.string.matches_object_found : R.string.matches_object_lost);
        h.b.txtKind.setText(c.getString(R.string.matches_other_type, kind, c.getString(a.type.labelRes)));
        h.b.txtTitle.setText(a.title);
        h.b.txtMeta.setText(c.getString(R.string.separator_dot, MapHelper.label(c, a.location()),
                DateUtil.shortDate(a.eventTime())));
        h.b.txtScore.setText(c.getString(R.string.matches_score, item.score));
        h.b.scoreRow.setContentDescription(c.getString(R.string.cd_match_score, item.score));
        h.b.progressScore.setProgress(item.score);
        int strong = c.getResources().getInteger(R.integer.lf_match_strong);
        h.b.progressScore.setIndicatorColor(ContextCompat.getColor(c,
                item.score >= strong ? R.color.lf_violet_600 : R.color.lf_mauve));
        h.b.btnView.setOnClickListener(v -> listener.onView(a));
        h.b.btnContact.setOnClickListener(v -> listener.onContact(a, v));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ItemMatchBinding b;

        Holder(ItemMatchBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
