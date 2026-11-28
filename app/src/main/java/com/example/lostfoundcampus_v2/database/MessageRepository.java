package com.example.lostfoundcampus_v2.database;

import android.content.Context;

import androidx.annotation.Nullable;

import com.example.lostfoundcampus_v2.models.Conversation;
import com.example.lostfoundcampus_v2.models.Message;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Messagerie par polling : conversations (fonctions SQL), messages après un identifiant, envoi. */
public final class MessageRepository {

    private static MessageRepository instance;
    private final Context app;

    private MessageRepository(Context context) {
        app = context.getApplicationContext();
    }

    public static synchronized MessageRepository get(Context context) {
        if (instance == null) instance = new MessageRepository(context);
        return instance;
    }

    public void myConversations(@Nullable String search, ResultCallback<List<Conversation>> cb) {
        Map<String, Object> body = new HashMap<>();
        body.put("p_search", search == null ? "" : search.trim());
        Calls.enqueue(app, Calls.api().myConversations(body),
                list -> list == null ? new ArrayList<Conversation>() : list, cb);
    }

    /** Ouvre (ou crée, sans doublon) la conversation avec l'auteur de l'annonce. Renvoie son identifiant. */
    public void open(String announcementId, ResultCallback<String> cb) {
        Map<String, Object> body = new HashMap<>();
        body.put("p_announcement", announcementId);
        Calls.enqueue(app, Calls.api().openConversation(body), cb);
    }

    /** Messages d'identifiant strictement supérieur à afterId, dans l'ordre (polling incrémental). */
    public void messagesAfter(String conversationId, long afterId, ResultCallback<List<Message>> cb) {
        Map<String, String> q = new HashMap<>();
        q.put("select", "*");
        q.put("conversation_id", "eq." + conversationId);
        q.put("id", "gt." + afterId);
        q.put("order", "id.asc");
        q.put("limit", "200");
        Calls.enqueue(app, Calls.api().messages(q), list -> list == null ? new ArrayList<Message>() : list, cb);
    }

    public void send(String conversationId, String text, ResultCallback<Message> cb) {
        Map<String, Object> body = new HashMap<>();
        body.put("conversation_id", conversationId);
        body.put("body", text.trim());
        Calls.enqueue(app, Calls.api().sendMessage(body), list -> {
            if (list == null || list.isEmpty()) throw new IllegalStateException("Message non enregistré");
            return list.get(0);
        }, cb);
    }

    /** Marque les messages reçus comme lus (sans attendre de réponse). */
    public void markRead(String conversationId) {
        Map<String, Object> body = new HashMap<>();
        body.put("p_conversation", conversationId);
        Calls.fireAndForget(Calls.api().markConversationRead(body));
    }
}
