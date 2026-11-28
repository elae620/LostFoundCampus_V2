package com.example.lostfoundcampus_v2.database;

import android.content.Context;

import androidx.annotation.Nullable;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.config.SupabaseConfig;
import com.example.lostfoundcampus_v2.models.User;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Profils (nom, e-mail universitaire, photo), avec un petit cache mémoire. */
public final class ProfileRepository {

    private static ProfileRepository instance;
    private final Context app;
    private final Map<String, User> cache = new HashMap<>();

    private ProfileRepository(Context context) {
        app = context.getApplicationContext();
    }

    public static synchronized ProfileRepository get(Context context) {
        if (instance == null) instance = new ProfileRepository(context);
        return instance;
    }

    @Nullable
    private static String myId() {
        return SupabaseConfig.get().session.userId();
    }

    @Nullable
    public User cachedMe() {
        String id = myId();
        return id == null ? null : cache.get(id);
    }

    @Nullable
    public User cached(String id) {
        return cache.get(id);
    }

    public void clearCache() {
        cache.clear();
    }

    /** Mon profil, toujours relu depuis la base. */
    public void loadMe(ResultCallback<User> cb) {
        String id = myId();
        if (id == null) {
            cb.onError(app.getString(R.string.error_session_expired));
            return;
        }
        loadUser(id, true, cb);
    }

    public void loadUser(String id, boolean forceRefresh, ResultCallback<User> cb) {
        User cached = cache.get(id);
        if (cached != null && !forceRefresh) {
            cb.onSuccess(cached);
            return;
        }
        Calls.enqueue(app, Calls.api().profiles("eq." + id), this::firstAndCache, cb);
    }

    /** Modifie mon nom et/ou ma photo. */
    public void updateMe(@Nullable String fullName, @Nullable String photoPath, boolean setPhoto, ResultCallback<User> cb) {
        String id = myId();
        if (id == null) {
            cb.onError(app.getString(R.string.error_session_expired));
            return;
        }
        Map<String, Object> body = new HashMap<>();
        if (fullName != null) body.put("full_name", fullName.trim());
        if (setPhoto) body.put("photo_path", photoPath);
        Calls.enqueue(app, Calls.api().updateProfile("eq." + id, body), this::firstAndCache, cb);
    }

    private User firstAndCache(@Nullable List<User> list) {
        if (list == null || list.isEmpty()) throw new IllegalStateException("Profil introuvable");
        User u = list.get(0);
        cache.put(u.id, u);
        return u;
    }
}
