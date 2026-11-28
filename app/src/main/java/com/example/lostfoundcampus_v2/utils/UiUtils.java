package com.example.lostfoundcampus_v2.utils;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.ColorRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputLayout;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.models.AnnouncementStatus;
import com.example.lostfoundcampus_v2.models.AnnouncementType;
import com.example.lostfoundcampus_v2.models.User;

import java.util.Locale;

/** Liaisons visuelles communes (badges, avatars) pour garder un rendu identique partout. */
public final class UiUtils {

    private static final int[] AVATAR_COLORS = {
            R.color.lf_peach_ink, R.color.lf_mauve, R.color.lf_violet_600
    };

    private UiUtils() {
    }

    public static void bindTypeBadge(TextView badge, AnnouncementType type) {
        badge.setText(type.labelRes);
        tintBadge(badge, type == AnnouncementType.LOST ? R.color.lf_pink_100 : R.color.lf_peach,
                type == AnnouncementType.LOST ? R.color.lf_pink_ink : R.color.lf_peach_ink);
    }

    /** Badge « Perdu · Actif » du détail. */
    public static void bindTypeStatusBadge(TextView badge, AnnouncementType type, AnnouncementStatus status) {
        Context c = badge.getContext();
        badge.setText(c.getString(R.string.badge_type_status, c.getString(type.labelRes),
                c.getString(status.detailLabelRes)));
        if (status == AnnouncementStatus.RETURNED) {
            tintBadge(badge, R.color.lf_returned_bg, R.color.lf_returned_ink);
        } else {
            tintBadge(badge, type == AnnouncementType.LOST ? R.color.lf_pink_100 : R.color.lf_peach,
                    type == AnnouncementType.LOST ? R.color.lf_pink_ink : R.color.lf_peach_ink);
        }
    }

    public static void bindStatusBadge(TextView badge, AnnouncementStatus status) {
        badge.setText(status.labelRes);
        if (status == AnnouncementStatus.ACTIVE) {
            tintBadge(badge, R.color.lf_pink_100, R.color.lf_pink_ink);
        } else {
            tintBadge(badge, R.color.lf_returned_bg, R.color.lf_returned_ink);
        }
    }

    private static void tintBadge(TextView badge, @ColorRes int bg, @ColorRes int fg) {
        Context c = badge.getContext();
        ViewCompat.setBackgroundTintList(badge, ColorStateList.valueOf(ContextCompat.getColor(c, bg)));
        badge.setTextColor(ContextCompat.getColor(c, fg));
    }

    public static String initials(@Nullable String fullName) {
        if (fullName == null) return "";
        String[] parts = fullName.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            char ch = p.charAt(0);
            if (Character.isLetter(ch)) sb.append(ch);
            if (sb.length() == 2) break;
        }
        return sb.toString().toUpperCase(Locale.FRANCE);
    }

    @ColorRes
    public static int avatarColor(@Nullable String uid) {
        if (uid == null) return R.color.lf_violet_600;
        return AVATAR_COLORS[Math.abs(uid.hashCode() % AVATAR_COLORS.length)];
    }

    /** Avatar à initiales ; si l'utilisateur a une photo, elle s'affiche par-dessus. */
    public static void bindAvatar(TextView initials, @Nullable ImageView photo, User user) {
        Context c = initials.getContext();
        initials.setVisibility(View.VISIBLE);
        initials.setText(initials(user.fullName));
        ViewCompat.setBackgroundTintList(initials,
                ColorStateList.valueOf(ContextCompat.getColor(c, avatarColor(user.id))));
        if (photo == null) return;
        if (user.hasPhoto()) {
            photo.setVisibility(View.VISIBLE);
            ImageLoader.avatar(photo, user.photoPath);
        } else {
            photo.setVisibility(View.GONE);
        }
    }

    public static void bindInitialsAvatar(TextView initials, User user) {
        bindAvatar(initials, null, user);
    }

    // ------------------------------------------------------------------ Formulaires

    /** Texte d'un champ, sans espaces au début et à la fin. */
    public static String text(@Nullable EditText edit) {
        return edit == null || edit.getText() == null ? "" : edit.getText().toString().trim();
    }

    /** Texte brut d'un champ (mot de passe : les espaces comptent). */
    public static String raw(TextInputLayout til) {
        EditText edit = til.getEditText();
        return edit == null || edit.getText() == null ? "" : edit.getText().toString();
    }

    /** Efface l'erreur d'un champ dès que l'utilisateur le corrige. */
    public static void clearErrorOnEdit(TextInputLayout... layouts) {
        for (TextInputLayout layout : layouts) {
            if (layout.getEditText() == null) continue;
            layout.getEditText().addTextChangedListener(afterTextChanged(s -> {
                if (layout.getError() != null) layout.setError(null);
            }));
        }
    }

    /** Action exécutée quand le texte d'un champ change. */
    public interface OnTextChanged {
        void onChanged(Editable s);
    }

    /** TextWatcher réduit à afterTextChanged (les deux autres méthodes sont inutiles ici). */
    public static TextWatcher afterTextChanged(OnTextChanged listener) {
        return new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                listener.onChanged(s);
            }
        };
    }

    /** Lance une action quand on appuie sur « Terminé » / « Rechercher » du clavier. */
    public static void onKeyboardAction(EditText edit, int action, Runnable run) {
        edit.setOnEditorActionListener((tv, actionId, event) -> {
            if (actionId != action) return false;
            run.run();
            return true;
        });
    }

    // ------------------------------------------------------------------ Écrans

    /** Clé d'Intent : message à afficher à l'ouverture de l'Activity suivante (ex. « Annonce publiée »). */
    public static final String EXTRA_MESSAGE = "message";

    /** Affichage plein écran (comme la V1) et couleur des icônes de la barre d'état. */
    public static void edgeToEdge(AppCompatActivity activity, boolean darkScreen) {
        EdgeToEdge.enable(activity);
        setDarkScreen(activity, darkScreen);
    }

    /** Écran à fond sombre : icônes claires dans les barres système. */
    public static void setDarkScreen(AppCompatActivity activity, boolean darkScreen) {
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(activity.getWindow(),
                activity.getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(!darkScreen);
        bars.setAppearanceLightNavigationBars(!darkScreen);
    }

    public static void snack(View root, CharSequence message) {
        Snackbar.make(root, message, Snackbar.LENGTH_LONG).show();
    }

    /** Affiche le message transmis par l'Activity précédente (extra EXTRA_MESSAGE), s'il existe. */
    public static void showIntentMessage(AppCompatActivity activity, View root) {
        String message = activity.getIntent().getStringExtra(EXTRA_MESSAGE);
        if (message == null) return;
        activity.getIntent().removeExtra(EXTRA_MESSAGE);
        snack(root, message);
    }
}
