package com.example.lostfoundcampus_v2.models;

import androidx.annotation.Nullable;

import com.google.gson.annotations.SerializedName;

/** Un profil utilisateur (table Supabase « profiles »). */
public class User {

    public String id;
    @SerializedName("full_name")
    public String fullName = "";
    @SerializedName("university_email")
    public String universityEmail = "";
    /** Chemin de la photo dans le bucket « avatars », ou null (initiales affichées). */
    @SerializedName("photo_path")
    @Nullable
    public String photoPath;

    public User() {
    }

    public User(String id, String fullName, String universityEmail, @Nullable String photoPath) {
        this.id = id;
        this.fullName = fullName == null ? "" : fullName;
        this.universityEmail = universityEmail == null ? "" : universityEmail;
        this.photoPath = photoPath;
    }

    public String firstName() {
        String name = fullName == null ? "" : fullName.trim();
        int space = name.indexOf(' ');
        return space > 0 ? name.substring(0, space) : name;
    }

    public boolean hasPhoto() {
        return photoPath != null && !photoPath.isEmpty();
    }
}
