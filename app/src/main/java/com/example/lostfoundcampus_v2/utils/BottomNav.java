package com.example.lostfoundcampus_v2.utils;

import android.content.Intent;

import androidx.annotation.IdRes;
import androidx.appcompat.app.AppCompatActivity;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.activities.HomeActivity;
import com.example.lostfoundcampus_v2.activities.MessagesActivity;
import com.example.lostfoundcampus_v2.activities.ProfileActivity;
import com.example.lostfoundcampus_v2.activities.PublishActivity;
import com.example.lostfoundcampus_v2.models.AnnouncementType;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Barre de navigation basse (Accueil, Publier, Messages, Profil), comme dans la version 1.
 * L'Accueil reste toujours en bas de la pile : depuis un autre onglet, « Retour » ramène à l'Accueil.
 */
public final class BottomNav {

    private BottomNav() {
    }

    /** Active l'onglet de l'écran courant et branche les clics sur les autres onglets. */
    public static void setup(AppCompatActivity activity, BottomNavigationView nav, @IdRes int currentTab) {
        nav.setSelectedItemId(currentTab);
        nav.setOnItemReselectedListener(item -> {
            // Pas de rechargement quand on retouche l'onglet actif.
        });
        nav.setOnItemSelectedListener(item -> {
            open(activity, item.getItemId(), currentTab);
            return false;   // l'onglet courant reste sélectionné si l'on revient sur cet écran
        });
    }

    /** Ouvre l'écran d'un onglet avec un Intent explicite. */
    public static void open(AppCompatActivity activity, @IdRes int tab, @IdRes int currentTab) {
        if (tab == currentTab) return;
        boolean fromHome = currentTab == R.id.tabHome;
        if (tab == R.id.tabHome) {
            activity.finish();          // l'Accueil est juste en dessous dans la pile
        } else {
            Intent intent;
            if (tab == R.id.tabPublish) {
                intent = PublishActivity.newIntent(activity, AnnouncementType.LOST);
            } else if (tab == R.id.tabMessages) {
                intent = new Intent(activity, MessagesActivity.class);
            } else {
                intent = new Intent(activity, ProfileActivity.class);
            }
            activity.startActivity(intent);
            if (!fromHome) activity.finish();   // un seul onglet au-dessus de l'Accueil
        }
        activity.overridePendingTransition(0, 0);
    }

    /** Raccourci : ouvre l'Accueil en vidant la pile (après connexion, inscription…). */
    public static Intent homeIntent(AppCompatActivity activity) {
        Intent intent = new Intent(activity, HomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return intent;
    }
}
