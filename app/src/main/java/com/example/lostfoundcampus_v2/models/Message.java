package com.example.lostfoundcampus_v2.models;

import com.example.lostfoundcampus_v2.utils.DateUtil;
import com.google.gson.annotations.SerializedName;

/** Un message d'une conversation (table Supabase « messages »). */
public class Message {

    /** État d'envoi, géré seulement dans l'app (pas dans la base). */
    public enum State { SENDING, SENT, FAILED }

    /** Identifiant serveur (croissant) ; négatif tant que le message n'est pas enregistré. */
    public long id;
    @SerializedName("sender_id")
    public String senderId;
    @SerializedName("body")
    public String text = "";
    @SerializedName("sent_at")
    public String sentAt;
    @SerializedName("read_at")
    public String readAt;
    /** « transient » : Gson ignore ce champ. */
    public transient State state = State.SENT;

    public Message() {
    }

    /** Message local en cours d'envoi (identifiant temporaire négatif). */
    public Message(long localId, String text, String senderId) {
        this.id = localId;
        this.text = text;
        this.senderId = senderId;
        this.state = State.SENDING;
    }

    /** Heure d'envoi en millisecondes (maintenant pour un message local). */
    public long sentTime() {
        return sentAt == null ? System.currentTimeMillis() : DateUtil.parseIso(sentAt);
    }
}
