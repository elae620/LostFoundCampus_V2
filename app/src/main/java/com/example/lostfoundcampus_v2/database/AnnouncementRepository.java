package com.example.lostfoundcampus_v2.database;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.example.lostfoundcampus_v2.config.SupabaseConfig;
import com.example.lostfoundcampus_v2.models.Announcement;
import com.example.lostfoundcampus_v2.models.AnnouncementType;
import com.example.lostfoundcampus_v2.models.CampusLocation;
import com.example.lostfoundcampus_v2.models.Category;
import com.example.lostfoundcampus_v2.models.Match;
import com.example.lostfoundcampus_v2.models.PhotoAnalysis;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Annonces, analyses de photos et correspondances (tables Supabase + fonction match_candidates). */
public final class AnnouncementRepository {

    /** Filtres de l'écran Profil. */
    public enum ProfileFilter { ALL, LOST, FOUND, RETURNED }

    public static final int PAGE_SIZE = 20;

    private static AnnouncementRepository instance;
    private final Context app;

    private AnnouncementRepository(Context context) {
        app = context.getApplicationContext();
    }

    public static synchronized AnnouncementRepository get(Context context) {
        if (instance == null) instance = new AnnouncementRepository(context);
        return instance;
    }

    /** Fil des annonces actives, paginé, filtré par type, catégorie et mot-clé. */
    public void feed(@Nullable AnnouncementType type, @Nullable Category category, @Nullable String query,
                     int offset, ResultCallback<List<Announcement>> cb) {
        Map<String, String> q = new HashMap<>();
        q.put("select", "*");
        q.put("status", "eq.ACTIVE");
        if (type != null) q.put("type", "eq." + type.name());
        if (category != null) q.put("category", "eq." + category.name());
        String term = sanitize(query);
        if (!term.isEmpty()) {
            q.put("or", "(title.ilike.*" + term + "*,description.ilike.*" + term
                    + "*,location_precision.ilike.*" + term + "*)");
        }
        q.put("order", "created_at.desc,id.desc");   // id : ordre stable entre les pages
        q.put("limit", String.valueOf(PAGE_SIZE));
        q.put("offset", String.valueOf(offset));
        Calls.enqueue(app, Calls.api().announcements(q), AnnouncementRepository::orEmpty, cb);
    }

    /** Une annonce par son identifiant. */
    public void get(String id, ResultCallback<Announcement> cb) {
        Map<String, String> q = new HashMap<>();
        q.put("select", "*");
        q.put("id", "eq." + id);
        Calls.enqueue(app, Calls.api().announcements(q), AnnouncementRepository::first, cb);
    }

    /** Plusieurs annonces en une requête (id=in.(…)), rangées par identifiant. */
    public void byIds(List<String> ids, ResultCallback<Map<String, Announcement>> cb) {
        if (ids.isEmpty()) {
            cb.onSuccess(new HashMap<>());
            return;
        }
        Map<String, String> q = new HashMap<>();
        q.put("select", "*");
        q.put("id", "in.(" + TextUtils.join(",", ids) + ")");
        Calls.enqueue(app, Calls.api().announcements(q), list -> {
            Map<String, Announcement> out = new HashMap<>();
            for (Announcement a : orEmpty(list)) out.put(a.id, a);
            return out;
        }, cb);
    }

    /** Mes annonces, selon le filtre choisi dans le profil. */
    public void mine(ProfileFilter filter, ResultCallback<List<Announcement>> cb) {
        Map<String, String> q = new HashMap<>();
        q.put("select", "*");
        q.put("author_id", "eq." + SupabaseConfig.get().session.userId());
        switch (filter) {
            case LOST:
                q.put("type", "eq.LOST");
                q.put("status", "eq.ACTIVE");
                break;
            case FOUND:
                q.put("type", "eq.FOUND");
                q.put("status", "eq.ACTIVE");
                break;
            case RETURNED:
                q.put("status", "eq.RETURNED");
                break;
            default:
                q.put("status", "neq.ARCHIVED");
                break;
        }
        q.put("order", "created_at.desc");
        Calls.enqueue(app, Calls.api().announcements(q), AnnouncementRepository::orEmpty, cb);
    }

    public void insert(Map<String, Object> body, ResultCallback<Announcement> cb) {
        Calls.enqueue(app, Calls.api().insertAnnouncement(body), AnnouncementRepository::first, cb);
    }

    public void update(String id, Map<String, Object> body, ResultCallback<Announcement> cb) {
        Calls.enqueue(app, Calls.api().updateAnnouncement("eq." + id, body), AnnouncementRepository::first, cb);
    }

    /** « Marquer comme restituée » : l'annonce sort du fil (statut RETURNED). */
    public void markReturned(String id, ResultCallback<Announcement> cb) {
        Map<String, Object> body = new HashMap<>();
        body.put("status", "RETURNED");
        update(id, body, cb);
    }

    public void updateLocation(String id, CampusLocation location, ResultCallback<Announcement> cb) {
        Map<String, Object> body = new HashMap<>();
        body.put("latitude", location.latitude);
        body.put("longitude", location.longitude);
        body.put("location_precision", location.hasPrecision() ? location.precision.trim() : null);
        update(id, body, cb);
    }

    public void analyses(String announcementId, ResultCallback<List<PhotoAnalysis>> cb) {
        Calls.enqueue(app, Calls.api().analyses("eq." + announcementId, "photo_index.asc"),
                list -> list == null ? new ArrayList<PhotoAnalysis>() : list, cb);
    }

    /** Remplace les analyses d'une annonce (suppression puis insertion). */
    public void replaceAnalyses(String announcementId, List<Map<String, Object>> rows, ResultCallback<Void> cb) {
        Calls.enqueue(app, Calls.api().deleteAnalyses("eq." + announcementId), new ResultCallback<Void>() {
            @Override
            public void onSuccess(Void value) {
                if (rows.isEmpty()) cb.onSuccess(null);
                else Calls.enqueue(app, Calls.api().insertAnalyses(rows), cb);
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    /** Correspondances calculées par la base, au-dessus du seuil (score sur 100). */
    public void matches(String announcementId, int threshold, ResultCallback<List<Match>> cb) {
        Map<String, Object> body = new HashMap<>();
        body.put("p_announcement", announcementId);
        body.put("p_threshold", threshold);
        Calls.enqueue(app, Calls.api().matchCandidates(body), list -> list == null ? new ArrayList<Match>() : list, cb);
    }

    private static List<Announcement> orEmpty(@Nullable List<Announcement> list) {
        return list == null ? new ArrayList<>() : list;
    }

    private static Announcement first(@Nullable List<Announcement> list) {
        if (list == null || list.isEmpty()) throw new IllegalStateException("Annonce introuvable");
        return list.get(0);
    }

    /** Retire les caractères qui ont un sens dans la syntaxe de filtre PostgREST (anti-injection). */
    static String sanitize(@Nullable String query) {
        if (query == null) return "";
        return query.replaceAll("[,()*%:\"\\\\.]", " ").trim().replaceAll("\\s+", " ");
    }
}
