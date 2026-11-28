package com.example.lostfoundcampus_v2.database;

import android.content.Context;

import androidx.annotation.Nullable;

import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.load.model.LazyHeaders;
import com.example.lostfoundcampus_v2.config.SupabaseConfig;

import okhttp3.MediaType;
import okhttp3.RequestBody;

/** Supabase Storage : envoi des JPEG compressés et adresses authentifiées pour Glide (buckets privés). */
public final class StorageRepository {

    public static final String BUCKET_PHOTOS = "announcement-photos";
    public static final String BUCKET_AVATARS = "avatars";
    private static final MediaType JPEG = MediaType.get("image/jpeg");

    /**
     * En-têtes partagés par toutes les images (Glide compare aussi les en-têtes pour son cache).
     * Le jeton est relu à chaque téléchargement.
     */
    private static final LazyHeaders HEADERS = new LazyHeaders.Builder()
            .addHeader("apikey", SupabaseConfig.API_KEY)
            .addHeader("Authorization", () -> "Bearer " + SupabaseConfig.get().freshAccessToken())
            .build();

    private StorageRepository() {
    }

    public static void upload(Context context, String bucket, String path, byte[] jpeg, boolean upsert,
                              ResultCallback<String> cb) {
        RequestBody body = RequestBody.create(jpeg, JPEG);
        Calls.enqueue(context, Calls.api().upload(bucket, path, upsert ? "true" : "false", body), r -> path, cb);
    }

    /** Suppression sans attendre (fichier devenu inutile). */
    public static void deleteQuietly(String bucket, String path) {
        Calls.fireAndForget(Calls.api().delete(bucket, path));
    }

    /** Adresse de lecture authentifiée : Glide envoie la clé et le jeton de l'utilisateur. */
    @Nullable
    public static GlideUrl glideUrl(String bucket, @Nullable String path) {
        if (path == null || path.isEmpty()) return null;
        return new GlideUrl(SupabaseConfig.URL + "/storage/v1/object/" + bucket + "/" + path, HEADERS);
    }
}
