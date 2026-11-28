package com.example.lostfoundcampus_v2.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.adapters.MessageAdapter;
import com.example.lostfoundcampus_v2.database.AnnouncementRepository;
import com.example.lostfoundcampus_v2.database.AuthRepository;
import com.example.lostfoundcampus_v2.database.MessageRepository;
import com.example.lostfoundcampus_v2.database.ProfileRepository;
import com.example.lostfoundcampus_v2.database.ResultCallback;
import com.example.lostfoundcampus_v2.databinding.ActivityChatBinding;
import com.example.lostfoundcampus_v2.models.Announcement;
import com.example.lostfoundcampus_v2.models.Message;
import com.example.lostfoundcampus_v2.models.User;
import com.example.lostfoundcampus_v2.utils.ImageLoader;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.IntroMessageTemplate;
import com.example.lostfoundcampus_v2.utils.Poller;
import com.example.lostfoundcampus_v2.utils.UiUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Activity 9 : conversation liée à une annonce, mise à jour toutes les 4 s quand l'écran est visible.
 * Au début d'une conversation vide, un message d'introduction est proposé en brouillon :
 * il n'est jamais envoyé sans action de l'utilisateur.
 */
public class ChatActivity extends AppCompatActivity {

    /** Clés de l'Intent. */
    public static final String EXTRA_CONVERSATION = "conversation_id";
    public static final String EXTRA_OTHER = "other_user_id";
    public static final String EXTRA_ANNOUNCEMENT = "announcement_id";
    private static final String STATE_DRAFT_SHOWN = "draft_shown";

    private ActivityChatBinding b;
    private String conversationId;
    private String me;
    @Nullable
    private User other;
    @Nullable
    private Announcement linked;
    private final List<Message> messages = new ArrayList<>();
    private MessageAdapter adapter;
    private Poller poller;
    /** Plus grand identifiant serveur reçu : le polling ne demande que les messages suivants. */
    private long lastId;
    private boolean firstLoadDone;
    private boolean draftShown;
    private boolean fillingDraft;
    private boolean errorShown;
    /** Identifiants temporaires (négatifs) des messages en cours d'envoi. */
    private long nextLocalId = -1;

    public static Intent newIntent(Context context, String conversationId, @Nullable String otherUserId,
                                   @Nullable String announcementId) {
        Intent intent = new Intent(context, ChatActivity.class);
        intent.putExtra(EXTRA_CONVERSATION, conversationId);
        intent.putExtra(EXTRA_OTHER, otherUserId);
        intent.putExtra(EXTRA_ANNOUNCEMENT, announcementId);
        return intent;
    }

    /**
     * « Contacter » : ouvre la conversation existante avec l'auteur de l'annonce ou la crée
     * (fonction SQL open_conversation, sans doublon), puis lance ChatActivity.
     * @param trigger bouton désactivé pendant l'appel, pour éviter les doubles touchers.
     */
    public static void openWithAuthor(AppCompatActivity from, Announcement a, @Nullable View trigger) {
        if (trigger != null) trigger.setEnabled(false);
        MessageRepository.get(from).open(a.id, new ResultCallback<String>() {
            @Override
            public void onSuccess(String conversationId) {
                if (trigger != null) trigger.setEnabled(true);
                if (conversationId == null || from.isFinishing()) return;
                from.startActivity(newIntent(from, conversationId, a.authorId, a.id));
            }

            @Override
            public void onError(String message) {
                if (trigger != null) trigger.setEnabled(true);
                UiUtils.snack(from.findViewById(android.R.id.content), message);
            }
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtils.edgeToEdge(this, false);
        b = ActivityChatBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION);
        me = AuthRepository.get(this).currentUserId();
        if (conversationId == null || me == null) {
            finish();
            return;
        }
        if (savedInstanceState != null) draftShown = savedInstanceState.getBoolean(STATE_DRAFT_SHOWN);
        poller = new Poller(getResources().getInteger(R.integer.lf_poll_chat_ms),
                getResources().getInteger(R.integer.lf_poll_max_ms), this::poll);

        InsetsUtil.applyTop(b.header);
        InsetsUtil.applyBottom(b.inputBar, true);
        b.btnBack.setOnClickListener(v -> finish());

        // RecyclerView : deux types de lignes (bulle envoyée / reçue), liste collée en bas.
        adapter = new MessageAdapter(messages, me, this::retry);
        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        b.list.setLayoutManager(lm);
        b.list.setAdapter(adapter);
        b.txtEmpty.setVisibility(View.GONE);
        b.cardLinked.setVisibility(View.GONE);

        String otherId = getIntent().getStringExtra(EXTRA_OTHER);
        if (otherId != null) loadOther(otherId);
        String announcementId = getIntent().getStringExtra(EXTRA_ANNOUNCEMENT);
        if (announcementId != null) loadLinked(announcementId);

        b.chipDraft.setCloseIconContentDescription(getString(R.string.cd_clear_draft));
        b.chipDraft.setOnCloseIconClickListener(v -> {
            b.etMessage.setText("");
            b.groupDraft.setVisibility(View.GONE);
        });
        b.etMessage.addTextChangedListener(UiUtils.afterTextChanged(s -> {
            if (fillingDraft) return;
            if (s.toString().trim().isEmpty()) b.groupDraft.setVisibility(View.GONE);
            updateSendButton();
        }));
        updateSendButton();
        b.btnSend.setOnClickListener(v -> send());
    }

    private void loadOther(String otherId) {
        User cached = ProfileRepository.get(this).cached(otherId);
        if (cached != null) bindOther(cached);
        ProfileRepository.get(this).loadUser(otherId, cached == null, new ResultCallback<User>() {
            @Override
            public void onSuccess(User user) {
                bindOther(user);
            }

            @Override
            public void onError(String message) {
                // L'en-tête reste vide ; la conversation fonctionne quand même.
            }
        });
    }

    private void bindOther(User user) {
        other = user;
        UiUtils.bindInitialsAvatar(b.txtAvatar, user);
        b.txtName.setText(user.fullName);
        maybeShowDraft();
    }

    /** Carte de l'annonce liée en haut de la conversation (touchée : ouvre son détail). */
    private void loadLinked(String announcementId) {
        AnnouncementRepository.get(this).get(announcementId, new ResultCallback<Announcement>() {
            @Override
            public void onSuccess(Announcement a) {
                linked = a;
                b.cardLinked.setVisibility(View.VISIBLE);
                ImageLoader.announcementPhoto(b.imgLinked, a.coverPath());
                b.txtLinkedLabel.setText(getString(R.string.chat_linked, getString(a.type.labelRes)));
                b.txtLinkedTitle.setText(a.title);
                b.cardLinked.setOnClickListener(v -> startActivity(DetailActivity.newIntent(ChatActivity.this, a.id)));
                maybeShowDraft();
            }

            @Override
            public void onError(String message) {
                // Annonce archivée : la conversation reste accessible sans la carte.
            }
        });
    }

    // ------------------------------------------------------------------ Polling

    private void poll(Poller p) {
        Poller.Done done = p.token();
        MessageRepository.get(this).messagesAfter(conversationId, lastId, new ResultCallback<List<Message>>() {
            @Override
            public void onSuccess(List<Message> fresh) {
                done.done(true);
                errorShown = false;
                merge(fresh);
                if (!firstLoadDone) {
                    firstLoadDone = true;
                    renderEmpty();
                    maybeShowDraft();
                }
            }

            @Override
            public void onError(String message) {
                done.done(false);
                if (!errorShown) {
                    errorShown = true;
                    UiUtils.snack(b.getRoot(), firstLoadDone ? message : getString(R.string.chat_load_error));
                }
            }
        });
    }

    /** Ajoute les nouveaux messages en ignorant ceux déjà affichés (envoyés depuis cet écran). */
    private void merge(List<Message> fresh) {
        boolean receivedNew = false;
        int before = messages.size();
        for (Message m : fresh) {
            lastId = Math.max(lastId, m.id);
            if (indexOfServerId(m.id) >= 0) continue;
            insertSorted(m);
            if (!me.equals(m.senderId)) receivedNew = true;
        }
        if (messages.size() != before) {
            adapter.notifyDataSetChanged();
            renderEmpty();
            scrollToEnd();
        }
        if (receivedNew || !firstLoadDone) MessageRepository.get(this).markRead(conversationId);
    }

    /** Les messages confirmés restent avant ceux en attente d'envoi. */
    private void insertSorted(Message m) {
        int i = messages.size();
        while (i > 0 && (messages.get(i - 1).id < 0 || messages.get(i - 1).id > m.id)) i--;
        messages.add(i, m);
    }

    private int indexOfServerId(long id) {
        for (int i = 0; i < messages.size(); i++) if (messages.get(i).id == id) return i;
        return -1;
    }

    // ------------------------------------------------------------------ Envoi

    private void updateSendButton() {
        b.btnSend.setEnabled(!UiUtils.text(b.etMessage).isEmpty());
    }

    private void send() {
        String text = UiUtils.text(b.etMessage);
        if (text.isEmpty()) return;
        Message pending = new Message(nextLocalId--, text, me);
        messages.add(pending);
        adapter.notifyItemInserted(messages.size() - 1);
        if (messages.size() > 1) adapter.notifyItemChanged(messages.size() - 2);
        b.etMessage.setText("");
        b.groupDraft.setVisibility(View.GONE);
        renderEmpty();
        scrollToEnd();
        deliver(pending);
    }

    /** Toucher un message en échec : nouvel essai d'envoi. */
    private void retry(Message m) {
        m.state = Message.State.SENDING;
        notifyMessage(m);
        deliver(m);
    }

    private void deliver(Message pending) {
        MessageRepository.get(this).send(conversationId, pending.text, new ResultCallback<Message>() {
            @Override
            public void onSuccess(Message saved) {
                int index = messages.indexOf(pending);
                if (index < 0) return;
                if (indexOfServerId(saved.id) >= 0) {
                    // Le polling l'a déjà ramené entre-temps : on retire la copie locale.
                    messages.remove(index);
                    adapter.notifyDataSetChanged();
                    return;
                }
                pending.id = saved.id;
                pending.sentAt = saved.sentAt;
                pending.state = Message.State.SENT;
                messages.remove(index);
                insertSorted(pending);
                adapter.notifyDataSetChanged();
            }

            @Override
            public void onError(String message) {
                pending.state = Message.State.FAILED;
                notifyMessage(pending);
                UiUtils.snack(b.getRoot(), message);
            }
        });
    }

    private void notifyMessage(Message m) {
        int index = messages.indexOf(m);
        if (index >= 0) adapter.notifyItemChanged(index);
    }

    // ------------------------------------------------------------------ Affichage

    /** Brouillon local : seulement pour une conversation vide, une seule fois, une fois tout chargé. */
    private void maybeShowDraft() {
        if (draftShown || !firstLoadDone || !messages.isEmpty() || linked == null || other == null) return;
        if (!UiUtils.text(b.etMessage).isEmpty()) return;
        draftShown = true;
        fillingDraft = true;
        b.etMessage.setText(IntroMessageTemplate.build(this, linked, other));
        fillingDraft = false;
        b.groupDraft.setVisibility(View.VISIBLE);
        updateSendButton();
    }

    private void renderEmpty() {
        b.txtEmpty.setVisibility(firstLoadDone && messages.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void scrollToEnd() {
        if (messages.isEmpty()) return;
        b.list.post(() -> {
            if (!messages.isEmpty()) b.list.scrollToPosition(messages.size() - 1);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (poller != null) poller.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (poller != null) poller.stop();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_DRAFT_SHOWN, draftShown);
    }
}
