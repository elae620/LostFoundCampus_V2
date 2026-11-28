package com.example.lostfoundcampus_v2.models;

import androidx.annotation.Nullable;

import com.example.lostfoundcampus_v2.utils.DateUtil;
import com.google.gson.annotations.SerializedName;

/** Une ligne de l'écran Messages (résultat de la fonction SQL my_conversations). */
public class Conversation {

    @SerializedName("conversation_id")
    public String id;
    @SerializedName("announcement_id")
    @Nullable
    public String announcementId;
    @SerializedName("announcement_title")
    @Nullable
    public String announcementTitle;
    @SerializedName("other_user_id")
    public String otherUserId;
    @SerializedName("other_full_name")
    public String otherFullName;
    @SerializedName("other_photo_path")
    public String otherPhotoPath;
    @SerializedName("last_message_at")
    public String lastMessageAt;
    @SerializedName("last_message_preview")
    @Nullable
    public String lastMessagePreview;
    @SerializedName("unread_count")
    public int unreadCount;

    /** L'autre participant de la conversation. */
    public User other() {
        return new User(otherUserId, otherFullName, "", otherPhotoPath);
    }

    public long lastMessageTime() {
        return DateUtil.parseIso(lastMessageAt);
    }

    public boolean hasMessages() {
        return lastMessagePreview != null;
    }
}
