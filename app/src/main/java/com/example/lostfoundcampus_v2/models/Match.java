package com.example.lostfoundcampus_v2.models;

import com.google.gson.annotations.SerializedName;

/** Résultat de la fonction SQL match_candidates : une annonce candidate et son score (sur 100). */
public class Match {

    @SerializedName("announcement_id")
    public String announcementId;
    public int score;
    /** Annonce candidate, chargée dans un second temps (absente du JSON : transient). */
    public transient Announcement announcement;
}
