package com.example.lostfoundcampus_v2.models;

import androidx.annotation.Nullable;

import com.example.lostfoundcampus_v2.utils.DateUtil;
import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.List;

/**
 * Une annonce (ligne de la table Supabase « announcements »).
 * Gson remplit directement les champs à partir du JSON : les noms SQL sont donnés par @SerializedName.
 */
public class Announcement {

    public String id;
    @SerializedName("author_id")
    public String authorId;
    /** LOST ou FOUND (Gson convertit le texte en enum). */
    public AnnouncementType type;
    /** ACTIVE, RETURNED ou ARCHIVED. */
    public AnnouncementStatus status;
    public String title = "";
    public Category category;
    /** Couleur saisie librement (ex. « Bleu marine »). */
    @Nullable
    public String color;
    public String description = "";
    public double latitude;
    public double longitude;
    @SerializedName("location_precision")
    @Nullable
    public String locationPrecision;
    /** Jour de la perte ou de la découverte, format SQL « 2026-11-09 ». */
    @SerializedName("event_date")
    public String eventDate;
    @SerializedName("created_at")
    public String createdAt;
    /** Chemins des photos dans le bucket « announcement-photos » (1 à 5). */
    @SerializedName("photo_paths")
    public List<String> photoPaths = new ArrayList<>();

    /** Lieu sur la carte (latitude, longitude, précision). */
    public CampusLocation location() {
        return new CampusLocation(latitude, longitude, locationPrecision);
    }

    /** Date de l'événement en millisecondes. */
    public long eventTime() {
        return DateUtil.parseDay(eventDate);
    }

    /** Date de publication en millisecondes. */
    public long createdTime() {
        return DateUtil.parseIso(createdAt);
    }

    /** Liste des photos, jamais nulle (le JSON peut contenir null). */
    public List<String> photos() {
        if (photoPaths == null) photoPaths = new ArrayList<>();
        return photoPaths;
    }

    /** Catégorie, « Autre » si la valeur est inconnue. */
    public Category category() {
        return category == null ? Category.OTHER : category;
    }

    public boolean isActive() {
        return status == AnnouncementStatus.ACTIVE;
    }

    @Nullable
    public String coverPath() {
        return photos().isEmpty() ? null : photos().get(0);
    }

    public boolean hasDescription() {
        return description != null && !description.trim().isEmpty();
    }
}
