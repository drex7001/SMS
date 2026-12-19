package com.personal.smsapp.ui;

import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.telephony.SmsManager;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.personal.smsapp.R;
import com.personal.smsapp.data.local.Message;
import com.personal.smsapp.databinding.ActivityMessageThreadBinding;
import com.personal.smsapp.util.ClipboardUtil;
import com.personal.smsapp.util.NotificationHelper;
import com.personal.smsapp.util.PhoneUtils;
import com.personal.smsapp.util.SmsTextParser;

import java.util.ArrayList;
import java.util.List;

public class MessageThreadActivity extends AppCompatActivity {

    public static final String EXTRA_THREAD_ID = "thread_id";
    public static final String EXTRA_ADDRESS   = "address";
    public static final String EXTRA_NAME      = "name";

    private ActivityMessageThreadBinding binding;
    private MessageThreadViewModel       viewModel;
    private MessageAdapter               adapter;

    private long   threadId;
    private String address;
    private String name;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        binding   = ActivityMessageThreadBinding.inflate(getLayoutInflater());
        viewModel = new ViewModelProvider(this).get(MessageThreadViewModel.class);
        setContentView(binding.getRoot());
        setSupportActionBar(binding.toolbar);

        threadId = getIntent().getLongExtra(EXTRA_THREAD_ID, -1);
        address  = getIntent().getStringExtra(EXTRA_ADDRESS);
        name     = getIntent().getStringExtra(EXTRA_NAME);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(name != null && !name.equals(address) ? name : address);
            if (address != null) getSupportActionBar().setSubtitle(address);
        }

        setupRecyclerView();
        setupSendButton();
        observeMessages();
        setupEdgeToEdge();

        // Mark thread as read when opened
        if (threadId > 0) {
            viewModel.markRead(threadId);
            NotificationHelper.cancelForSender(this, address != null ? address : "");
        }
    }

    private void setupRecyclerView() {
        adapter = new MessageAdapter();
        adapter.setCallbacks(new MessageAdapter.Callbacks() {
            @Override
            public void onLinkClick(SmsTextParser.Link link) {
                handleLinkClick(link);
            }

            @Override
            public void onCopyCode(String code) {
                ClipboardUtil.copy(MessageThreadActivity.this, "Code", code, true,
                    getString(R.string.code_copied));
            }

            @Override
            public void onMessageLongPress(Message msg, SmsTextParser.Otp otp,
                                           List<SmsTextParser.Link> links) {
                showMessageActions(msg, otp, links);
            }
        });
        LinearLayoutManager llm = new LinearLayoutManager(this);
        llm.setStackFromEnd(true); // newest at bottom
        binding.recyclerMessages.setLayoutManager(llm);
        binding.recyclerMessages.setAdapter(adapter);
    }

    // ── Message actions ──────────────────────────────────────────────────────

    private void handleLinkClick(SmsTextParser.Link link) {
        switch (link.kind) {
            case URL:
                open(new Intent(Intent.ACTION_VIEW, Uri.parse(link.target)));
                break;
            case EMAIL:
                showChoices(link.text, new String[]{
                    getString(R.string.action_send_email), getString(R.string.action_copy)
                }, which -> {
                    if (which == 0) {
                        open(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + link.target)));
                    } else {
                        copyText(link.target);
                    }
                });
                break;
            case PHONE:
                showChoices(link.text, new String[]{
                    getString(R.string.action_call),
                    getString(R.string.action_send_message),
                    getString(R.string.action_add_contact),
                    getString(R.string.action_copy)
                }, which -> {
                    if (which == 0) {
                        open(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + link.target)));
                    } else if (which == 1) {
                        open(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + link.target)));
                    } else if (which == 2) {
                        Intent add = new Intent(Intent.ACTION_INSERT_OR_EDIT);
                        add.setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE);
                        add.putExtra(ContactsContract.Intents.Insert.PHONE, link.target);
                        open(add);
                    } else {
                        copyText(link.target);
                    }
                });
                break;
        }
    }

    private void showMessageActions(Message msg, SmsTextParser.Otp otp,
                                    List<SmsTextParser.Link> links) {
        List<String>   labels  = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        String body = msg.body != null ? msg.body : "";

        if (otp != null) {
            labels.add(getString(R.string.copy_code_cd, otp.code));
            actions.add(() -> ClipboardUtil.copy(this, "Code", otp.code, true,
                getString(R.string.code_copied)));
        }
        labels.add(getString(R.string.action_copy_text));
        actions.add(() -> copyText(body));
        labels.add(getString(R.string.action_select_text));
        actions.add(() -> showSelectableText(body));
        for (SmsTextParser.Link link : links) {
            if (link.kind != SmsTextParser.Kind.URL) continue;
            labels.add(getString(R.string.action_copy_link, link.text));
            actions.add(() -> copyText(link.target));
        }
        labels.add(getString(R.string.action_forward));
        actions.add(() -> {
            Intent fwd = new Intent(this, ComposeActivity.class);
            fwd.putExtra(Intent.EXTRA_TEXT, body);
            startActivity(fwd);
        });
        labels.add(getString(R.string.action_share));
        actions.add(() -> {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_TEXT, body);
            open(Intent.createChooser(share, null));
        });
        labels.add(getString(R.string.action_delete));
        actions.add(() -> new MaterialAlertDialogBuilder(this)
            .setTitle("Delete message")
            .setMessage("Delete this message?")
            .setPositiveButton("Delete", (d, w) -> viewModel.deleteMessage(msg))
            .setNegativeButton("Cancel", null)
            .show());

        new MaterialAlertDialogBuilder(this)
            .setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run())
            .show();
    }

    private void showSelectableText(String body) {
        TextView tv = new TextView(this);
        tv.setText(body);
        tv.setTextIsSelectable(true);
        tv.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad / 2, pad, 0);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(tv);
        new MaterialAlertDialogBuilder(this)
            .setTitle(R.string.action_select_text)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok, null)
            .show();
    }

    private interface Choice { void on(int which); }

    private void showChoices(String title, String[] items, Choice choice) {
        new MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(items, (d, which) -> choice.on(which))
            .show();
    }

    private void copyText(String text) {
        ClipboardUtil.copy(this, "Message", text, false, getString(R.string.text_copied));
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show();
        }
    }

    private void setupSendButton() {
        binding.btnSend.setOnClickListener(v -> sendMessage());
        binding.etMessage.setOnEditorActionListener((tv, actionId, event) -> {
            sendMessage();
            return true;
        });
    }

    private void sendMessage() {
        String text = binding.etMessage.getText().toString().trim();
        if (text.isEmpty() || address == null) return;

        binding.etMessage.setText("");
        binding.btnSend.setEnabled(false);

        SmsManager smsManager = getSystemService(SmsManager.class);
        ArrayList<String> parts = smsManager.divideMessage(text);

        // Build sent intents on main thread (PendingIntent requires UI context)
        ArrayList<PendingIntent> sentIntents = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Intent si = new Intent("SMS_SENT");
            sentIntents.add(PendingIntent.getBroadcast(this, i, si,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }

        final String finalText = text;
        new Thread(() -> {
            try {
                smsManager.sendMultipartTextMessage(address, null, parts, sentIntents, null);
                runOnUiThread(() -> {
                    if (!isDestroyed()) {
                        viewModel.saveOutgoing(address, finalText, threadId);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isDestroyed()) {
                        Toast.makeText(this, "Failed to send: " + e.getMessage(),
                            Toast.LENGTH_SHORT).show();
                        binding.btnSend.setEnabled(true);
                    }
                });
                return;
            }
            runOnUiThread(() -> {
                if (!isDestroyed()) binding.btnSend.setEnabled(true);
            });
        }).start();
    }

    private void observeMessages() {
        if (threadId > 0) {
            loadMessagesForThread(threadId);
        } else if (address != null) {
            // Notification intent may not carry thread_id — resolve it from DB
            new Thread(() -> {
                long resolved = viewModel.getThreadIdForAddress(address);
                if (resolved > 0) {
                    runOnUiThread(() -> {
                        if (!isDestroyed()) {
                            threadId = resolved;
                            loadMessagesForThread(threadId);
                            viewModel.markRead(threadId);
                            NotificationHelper.cancelForSender(MessageThreadActivity.this,
                                    address != null ? address : "");
                        }
                    });
                }
            }).start();
        }
    }

    private void loadMessagesForThread(long tid) {
        viewModel.getMessages(tid).observe(this, messages -> {
            adapter.submitList(messages);
            if (messages != null && !messages.isEmpty()) {
                binding.recyclerMessages.scrollToPosition(messages.size() - 1);
            }
        });
    }

    private void setupEdgeToEdge() {
        // Extend input bar behind nav bar and add matching bottom padding
        ViewCompat.setOnApplyWindowInsetsListener(binding.inputBar, (v, insets) -> {
            int navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
            int padV = Math.round(10 * v.getResources().getDisplayMetrics().density);
            v.setPadding(v.getPaddingLeft(), padV, v.getPaddingRight(), padV + navBottom);
            return insets;
        });
        // Keep message list clear of the taller input bar + nav bar
        ViewCompat.setOnApplyWindowInsetsListener(binding.recyclerMessages, (v, insets) -> {
            int navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
            int px88 = Math.round(88 * v.getResources().getDisplayMetrics().density);
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(),
                    px88 + navBottom);
            return insets;
        });
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_thread, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        if (id == R.id.action_delete_thread) {
            new MaterialAlertDialogBuilder(this)
                .setTitle("Delete conversation")
                .setMessage("This will delete all messages in this thread.")
                .setPositiveButton("Delete", (d, w) -> {
                    viewModel.deleteConversation(threadId);
                    finish();
                })
                .setNegativeButton("Cancel", null)
                .show();
            return true;
        }
        if (id == R.id.action_call) {
            Intent call = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + address));
            startActivity(call);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
