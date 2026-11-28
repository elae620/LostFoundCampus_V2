package com.example.lostfoundcampus_v2.models;

import com.google.gson.annotations.SerializedName;

/** Réponse de Supabase Auth (connexion, inscription, code). Sans jeton si l'e-mail doit être confirmé. */
public class AuthSession {

    @SerializedName("access_token")
    public String accessToken;
    @SerializedName("refresh_token")
    public String refreshToken;
    @SerializedName("expires_in")
    public long expiresIn;
    @SerializedName("expires_at")
    public long expiresAt;
    public AuthUser user;

    /** Utilisateur Supabase Auth (identifiant et e-mail). */
    public static class AuthUser {
        public String id;
        public String email;
    }

    public boolean hasTokens() {
        return accessToken != null && !accessToken.isEmpty() && refreshToken != null && user != null;
    }
}
