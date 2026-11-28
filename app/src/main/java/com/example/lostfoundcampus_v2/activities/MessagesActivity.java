package com.example.lostfoundcampus_v2.activities;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.lostfoundcampus_v2.R;
import com.example.lostfoundcampus_v2.adapters.ConversationAdapter;
import com.example.lostfoundcampus_v2.database.MessageRepository;
import com.example.lostfoundcampus_v2.database.ResultCallback;
import com.example.lostfoundcampus_v2.databinding.ActivityMessagesBinding;
import com.example.lostfoundcampus_v2.databinding.ContentMessagesBinding;
import com.example.lostfoundcampus_v2.models.Conversation;
import com.example.lostfoundcampus_v2.utils.BottomNav;
import com.example.lostfoundcampus_v2.utils.InsetsUtil;
import com.example.lostfoundcampus_v2.utils.Poller;
import com.example.lostfoundcampus_v2.utils.UiUtils;

import java.util.List;

/**
 * Activity 8 : liste de mes conversations, actualisée toutes les 15 s quand l'écran est visible,
 * et filtrable par nom ou par annonce.
 */
public class MessagesActivity extends AppCompatActivity {

    private static final long SEARCH_DEBOUNCE_MS = 400;

    private ActivityMessagesBinding root;
    private ContentMessagesBinding b;
    private ConversationAdapter adapter;
    private Poller poller;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean loadedOnce;
    private int requestId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiUtils.edgeToEdge(this, false);
        root = ActivityMessagesBinding.inflate(getLayoutInflater());
        setContentView(root.getRoot());
        b = root.content;
        BottomNav.setup(this, root.bottomNav, R.id.tabMessages);

        poller = new Poller(getResources().getInteger(R.integer.lf_poll_list_ms),
                getResources().getInteger(R.integer.lf_poll_max_ms), this::refresh);

        InsetsUtil.applyTop(b.top);
        // Toucher une conversation : Intent explicite vers ChatActivity avec ses identifiants.
        adapter = new ConversationAdapter(c ->
                startActivity(ChatActivity.newIntent(this, c.id, c.otherUserId, c.announcementId)));
        LinearLayoutManager lm = new LinearLayoutManager(this);
        b.list.setLayoutManager(lm);
        b.list.addItemDecoration(new DividerItemDecoration(this, lm.getOrientation()));
        b.list.setAdapter(adapter);
        b.list.setVisibility(View.GONE);
        b.empty.getRoot().setVisibility(View.GONE);
        b.etSearch.addTextChangedListener(UiUtils.afterTextChanged(s -> {
            handler.removeCallbacksAndMessages(null);
            handler.postDelayed(poller::now, SEARCH_DEBOUNCE_MS);
        }));
    }

    private void refresh(Poller p) {
        Poller.Done done = p.token();
        final String query = UiUtils.text(b.etSearch);
        final int myRequest = ++requestId;
        MessageRepository.get(this).myConversations(query, new ResultCallback<List<Conversation>>() {
            @Override
            public void onSuccess(List<Conversation> data) {
                done.done(true);
                if (myRequest != requestId) return;
                loadedOnce = true;
                adapter.submit(data);
                render(data.isEmpty(), !query.isEmpty(), null);
            }

            @Override
            public void onError(String message) {
                done.done(false);
                if (myRequest != requestId) return;
                if (!loadedOnce) render(true, false, message);
            }
        });
    }

    private void render(boolean empty, boolean searching, @Nullable String error) {
        b.list.setVisibility(empty ? View.GONE : View.VISIBLE);
        b.empty.getRoot().setVisibility(empty ? View.VISIBLE : View.GONE);
        if (!empty) return;
        b.empty.btnEmptyAction.setVisibility(View.VISIBLE);
        if (error != null) {
            b.empty.imgEmpty.setImageResource(R.drawable.ic_map_off);
            b.empty.txtEmptyTitle.setText(R.string.state_error_title);
            b.empty.txtEmptyBody.setText(error);
            b.empty.btnEmptyAction.setText(R.string.action_retry);
            b.empty.btnEmptyAction.setOnClickListener(v -> poller.now());
            return;
        }
        b.empty.imgEmpty.setImageResource(searching ? R.drawable.ic_search_off : R.drawable.ic_chat);
        b.empty.txtEmptyTitle.setText(searching ? R.string.home_empty_title : R.string.messages_empty_title);
        b.empty.txtEmptyBody.setText(R.string.messages_empty_body);
        b.empty.btnEmptyAction.setText(R.string.messages_empty_action);
        b.empty.btnEmptyAction.setOnClickListener(v -> BottomNav.open(this, R.id.tabHome, R.id.tabMessages));
    }

    @Override
    protected void onResume() {
        super.onResume();
        poller.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        poller.stop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}
