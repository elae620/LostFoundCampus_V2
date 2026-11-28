package com.example.lostfoundcampus_v2.config;

import android.content.Context;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.lostfoundcampus_v2.BuildConfig;
import com.example.lostfoundcampus_v2.database.SupabaseApi;
import com.example.lostfoundcampus_v2.models.AuthSession;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.Authenticator;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Configuration de la connexion à Supabase (même projet que la version 1).
 * - URL et clé publique : lues dans local.properties, copiées dans BuildConfig par Gradle.
 * - Chaque requête porte l'en-tête « apikey ».
 * - Les requêtes vers les tables et Storage portent aussi « Authorization: Bearer <jeton> » :
 *   c'est ce jeton qui fait appliquer les règles de sécurité RLS.
 * - Le jeton est rafraîchi avant expiration et après une réponse 401.
 */
public final class SupabaseConfig {

    public static final String URL = BuildConfig.SUPABASE_URL;
    public static final String API_KEY = BuildConfig.SUPABASE_PUBLISHABLE_KEY;

    private static SupabaseConfig instance;

    public final SessionStore session;
    public final SupabaseApi api;
    public final Gson gson = new GsonBuilder().serializeNulls().create();
    private final Object refreshLock = new Object();

    private SupabaseConfig(Context context) {
        session = new SessionStore(context);

        HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
        logging.setLevel(BuildConfig.DEBUG ? HttpLoggingInterceptor.Level.BASIC : HttpLoggingInterceptor.Level.NONE);

        OkHttpClient http = new OkHttpClient.Builder()
                .addInterceptor(this::addHeaders)
                .addInterceptor(logging)
                .authenticator(new TokenAuthenticator())
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build();

        String base = isConfigured() ? URL : "https://configuration-manquante.invalid";
        api = new Retrofit.Builder()
                .baseUrl(base + "/")
                .client(http)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(SupabaseApi.class);
    }

    /** Appelé une fois au démarrage de l'application (classe App). */
    public static synchronized void init(Context context) {
        if (instance == null) instance = new SupabaseConfig(context.getApplicationContext());
    }

    @NonNull
    public static SupabaseConfig get() {
        if (instance == null) throw new IllegalStateException("SupabaseConfig.init() non appelé");
        return instance;
    }

    /** Les clés sont-elles présentes dans local.properties ? */
    public static boolean isConfigured() {
        return URL.startsWith("https://") && !API_KEY.isEmpty();
    }

    /** Requête vers Supabase Auth : pas de jeton utilisateur automatique. */
    private static boolean isAuthRequest(Request request) {
        return request.url().encodedPath().startsWith("/auth/v1/");
    }

    /** Ajoute « apikey » et, hors Auth, le jeton de l'utilisateur connecté. */
    private Response addHeaders(Interceptor.Chain chain) throws IOException {
        Request request = chain.request();
        Request.Builder builder = request.newBuilder().header("apikey", API_KEY);
        if (!isAuthRequest(request) && request.header("Authorization") == null) {
            if (session.isSignedIn() && session.isExpiringSoon()) refreshBlocking(session.accessToken());
            String token = session.accessToken();
            if (token != null) builder.header("Authorization", "Bearer " + token);
        }
        return chain.proceed(builder.build());
    }

    /**
     * Jeton valide, rafraîchi si besoin (hors du fil principal). Utilisé par Glide pour les photos :
     * Storage répond 400 (et non 401) à un jeton périmé, il faut donc le rafraîchir avant.
     */
    @Nullable
    public String freshAccessToken() {
        if (Looper.myLooper() != Looper.getMainLooper() && session.isSignedIn() && session.isExpiringSoon()) {
            refreshBlocking(session.accessToken());
        }
        return session.accessToken();
    }

    /**
     * Rafraîchit la session de façon synchrone (sur un fil OkHttp).
     * @param staleToken jeton utilisé par la requête ; si un autre fil l'a déjà remplacé, on ne refait rien.
     */
    boolean refreshBlocking(@Nullable String staleToken) {
        synchronized (refreshLock) {
            String current = session.accessToken();
            if (current != null && !current.equals(staleToken) && !session.isExpiringSoon()) return true;
            String refresh = session.refreshToken();
            if (refresh == null) return false;
            try {
                Map<String, Object> body = new HashMap<>();
                body.put("refresh_token", refresh);
                retrofit2.Response<AuthSession> r = api.refresh(body).execute();
                // Déconnexion pendant l'appel : ne pas rouvrir l'ancienne session.
                if (!refresh.equals(session.refreshToken())) return false;
                if (r.isSuccessful() && r.body() != null && r.body().hasTokens()) {
                    session.save(r.body());
                    return true;
                }
                if (r.code() == 400 || r.code() == 401) {
                    session.clear();
                    session.notifyExpired();
                }
                return false;
            } catch (IOException | RuntimeException e) {
                return false;   // hors ligne : on garde la session, la requête échouera proprement
            }
        }
    }

    /** Après une réponse 401 : rafraîchit le jeton puis rejoue la requête une seule fois. */
    private final class TokenAuthenticator implements Authenticator {
        @Nullable
        @Override
        public Request authenticate(@Nullable Route route, @NonNull Response response) {
            if (response.priorResponse() != null || isAuthRequest(response.request())) return null;
            String header = response.request().header("Authorization");
            String used = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
            if (!refreshBlocking(used)) return null;
            String token = session.accessToken();
            if (token == null) return null;
            return response.request().newBuilder().header("Authorization", "Bearer " + token).build();
        }
    }
}
