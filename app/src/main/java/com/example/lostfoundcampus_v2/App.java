package com.example.lostfoundcampus_v2;

import android.app.Application;
import android.content.Intent;

import com.example.lostfoundcampus_v2.activities.AuthActivity;
import com.example.lostfoundcampus_v2.config.SupabaseConfig;
import com.example.lostfoundcampus_v2.utils.UiUtils;

/** S'exécute avant toutes les Activities : prépare la connexion à Supabase. */
public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        SupabaseConfig.init(this);

        // Session expirée (rafraîchissement refusé) : retour à la connexion avec une pile vide.
        SupabaseConfig.get().session.setExpiredListener(() -> {
            Intent intent = new Intent(this, AuthActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            intent.putExtra(UiUtils.EXTRA_MESSAGE, getString(R.string.error_session_expired));
            startActivity(intent);
        });
    }
}
