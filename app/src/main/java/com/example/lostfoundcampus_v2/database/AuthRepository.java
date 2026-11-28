package com.example.lostfoundcampus_v2.database;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.config.SessionStore;
import com.example.lostfoundcampus_v2.config.SupabaseConfig;
import com.example.lostfoundcampus_v2.models.AuthSession;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;

/** Comptes : inscription, connexion, réinitialisation par code, changement de mot de passe. */
public final class AuthRepository {

    private static AuthRepository instance;
    private final Context app;
    private final SessionStore session;
    /** E-mail et code déjà vérifiés : le code ne sert qu'une fois, un nouvel essai ne le revérifie pas. */
    @Nullable
    private String verifiedRecovery;

    private AuthRepository(Context context) {
        app = context.getApplicationContext();
        session = SupabaseConfig.get().session;
    }

    public static synchronized AuthRepository get(Context context) {
        if (instance == null) instance = new AuthRepository(context);
        return instance;
    }

    public boolean isSignedIn() {
        return session.isSignedIn();
    }

    @Nullable
    public String currentUserId() {
        return session.userId();
    }

    @Nullable
    public String currentEmail() {
        return session.email();
    }

    public void signIn(String email, String password, ResultCallback<Void> cb) {
        Map<String, Object> body = new HashMap<>();
        body.put("email", normalize(email));
        body.put("password", password);
        enqueueSession(Calls.api().signIn(body), cb);
    }

    /** Le callback reçoit true si l'adresse doit d'abord être confirmée par e-mail. */
    public void signUp(String fullName, String email, String password, ResultCallback<Boolean> cb) {
        Map<String, Object> data = new HashMap<>();
        data.put("full_name", fullName.trim());
        Map<String, Object> body = new HashMap<>();
        body.put("email", normalize(email));
        body.put("password", password);
        body.put("data", data);
        // Le profil est créé côté base par le trigger handle_new_user.
        Calls.enqueue(app, Calls.api().signUp(body), s -> {
            if (s != null && s.hasTokens()) {
                session.save(s);
                return false;
            }
            return true;
        }, cb);
    }

    public void sendRecoveryCode(String email, ResultCallback<Void> cb) {
        Map<String, Object> body = new HashMap<>();
        body.put("email", normalize(email));
        Calls.enqueue(app, Calls.api().recover(body), v -> null, cb);
    }

    /** Vérifie le code reçu par e-mail (ouvre une session), puis enregistre le nouveau mot de passe. */
    public void resetPassword(String email, String code, String newPassword, ResultCallback<Void> cb) {
        final String recovery = normalize(email) + "|" + code.trim();
        ResultCallback<Void> save = new ResultCallback<Void>() {
            @Override
            public void onSuccess(Void v) {
                verifiedRecovery = null;
                cb.onSuccess(null);
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        };
        if (recovery.equals(verifiedRecovery) && normalize(email).equals(currentEmail()) && isSignedIn()) {
            updatePassword(newPassword, save);
            return;
        }
        Map<String, Object> body = new HashMap<>();
        body.put("type", "recovery");
        body.put("email", normalize(email));
        body.put("token", code.trim());
        enqueueSession(Calls.api().verify(body), new ResultCallback<Void>() {
            @Override
            public void onSuccess(Void v) {
                verifiedRecovery = recovery;
                updatePassword(newPassword, save);
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    /** Vérifie le mot de passe actuel (nouvelle connexion), puis enregistre le nouveau. */
    public void changePassword(String currentPassword, String newPassword, ResultCallback<Void> cb) {
        String email = currentEmail();
        if (email == null) {
            cb.onError(app.getString(R.string.error_session_expired));
            return;
        }
        signIn(email, currentPassword, new ResultCallback<Void>() {
            @Override
            public void onSuccess(Void v) {
                updatePassword(newPassword, cb);
            }

            @Override
            public void onError(String message) {
                String wrong = app.getString(R.string.login_error_credentials);
                cb.onError(message.equals(wrong) ? app.getString(R.string.error_password_current) : message);
            }
        });
    }

    private void updatePassword(String newPassword, ResultCallback<Void> cb) {
        Map<String, Object> body = new HashMap<>();
        body.put("password", newPassword);
        Calls.enqueue(app, Calls.api().updateUser("Bearer " + session.accessToken(), body), cb);
    }

    public void signOut() {
        String token = session.accessToken();
        if (token != null) Calls.fireAndForget(Calls.api().logout("Bearer " + token));
        verifiedRecovery = null;
        session.clear();
        ProfileRepository.get(app).clearCache();
    }

    /** Enregistre la session renvoyée par Supabase Auth. */
    private void enqueueSession(Call<AuthSession> call, ResultCallback<Void> cb) {
        Calls.enqueue(app, call, s -> {
            if (s == null || !s.hasTokens()) throw new IllegalStateException("Session vide");
            session.save(s);
            return null;
        }, cb);
    }

    @NonNull
    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
