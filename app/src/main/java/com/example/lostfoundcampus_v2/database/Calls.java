package com.example.lostfoundcampus_v2.database;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.config.SupabaseConfig;

import java.io.IOException;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Lance un appel Retrofit en arrière-plan et rappelle un ResultCallback sur le fil principal.
 * Les erreurs (réseau, Auth, tables, Storage) sont traduites en messages français.
 */
public final class Calls {

    /** Transforme la réponse brute en valeur utile (ex. liste → premier élément). */
    public interface Mapper<A, B> {
        B map(A value);
    }

    private Calls() {
    }

    public static <A, B> void enqueue(Context context, Call<A> call, Mapper<A, B> mapper, ResultCallback<B> cb) {
        final Context app = context.getApplicationContext();
        call.enqueue(new Callback<A>() {
            @Override
            public void onResponse(@NonNull Call<A> c, @NonNull Response<A> response) {
                if (!response.isSuccessful()) {
                    cb.onError(errorMessage(app, response));
                    return;
                }
                B mapped;
                try {
                    mapped = mapper.map(response.body());
                } catch (RuntimeException e) {
                    cb.onError(app.getString(R.string.error_generic));
                    return;
                }
                cb.onSuccess(mapped);
            }

            @Override
            public void onFailure(@NonNull Call<A> c, @NonNull Throwable t) {
                if (c.isCanceled()) return;
                cb.onError(app.getString(t instanceof IOException ? R.string.error_network : R.string.error_generic));
            }
        });
    }

    public static <A> void enqueue(Context context, Call<A> call, ResultCallback<A> cb) {
        enqueue(context, call, value -> value, cb);
    }

    /** Appel dont la réponse ne nous intéresse pas (déconnexion, « lu », suppression). */
    public static <A> void fireAndForget(Call<A> call) {
        call.enqueue(new Callback<A>() {
            @Override
            public void onResponse(@NonNull Call<A> c, @NonNull Response<A> r) {
            }

            @Override
            public void onFailure(@NonNull Call<A> c, @NonNull Throwable t) {
            }
        });
    }

    /** Message français à partir du corps d'erreur Supabase (ou du code HTTP). */
    @NonNull
    public static String errorMessage(Context c, Response<?> response) {
        String text = "";
        try {
            if (response.errorBody() != null) text = response.errorBody().string().toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
            // corps illisible : on se rabat sur le code HTTP
        }
        return c.getString(map(response.code(), text));
    }

    @StringRes
    static int map(int http, String t) {
        if (t.contains("invalid_credentials") || t.contains("invalid login credentials")) return R.string.login_error_credentials;
        if (t.contains("email_not_confirmed") || t.contains("email not confirmed")) return R.string.error_email_not_confirmed;
        if (t.contains("user_already_exists") || t.contains("already registered") || t.contains("email_exists")) return R.string.error_user_exists;
        if (t.contains("weak_password") || t.contains("password should be")) return R.string.error_password_short;
        if (t.contains("otp_expired") || t.contains("token has expired") || t.contains("invalid token")) return R.string.error_code_invalid;
        if (t.contains("rate_limit") || t.contains("rate limit") || http == 429) return R.string.error_rate_limit;
        if (t.contains("database error saving new user") || t.contains("university_email")) return R.string.error_email_university;
        if (t.contains("signup_disabled") || t.contains("signups not allowed")) return R.string.error_signup_disabled;
        if (t.contains("dans le futur")) return R.string.error_date_future;
        if (t.contains("payload too large") || t.contains("maximum allowed size") || http == 413) return R.string.error_photo_too_large;
        if (t.contains("row-level security") || http == 403) return R.string.error_forbidden;
        if (http == 401) return R.string.error_session_expired;
        if (http >= 500) return R.string.error_server;
        return R.string.error_generic;
    }

    /** Raccourci pour les dépôts. */
    static SupabaseApi api() {
        return SupabaseConfig.get().api;
    }
}
