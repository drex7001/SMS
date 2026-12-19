package com.personal.smsapp.receiver;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.telephony.SmsManager;
import android.util.Log;
import android.widget.Toast;

import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.RemoteInput;

import com.personal.smsapp.R;
import com.personal.smsapp.data.local.SmsRepository;
import com.personal.smsapp.util.ClipboardUtil;

import java.util.ArrayList;

/** Handles the buttons on a message notification: copy code, reply and mark as read. */
public class NotificationActionReceiver extends BroadcastReceiver {

    private static final String TAG = "NotificationAction";

    public static final String KEY_REPLY = "reply_text";

    private static final String ACTION_COPY_CODE = "com.personal.smsapp.action.COPY_CODE";
    private static final String ACTION_REPLY     = "com.personal.smsapp.action.REPLY";
    private static final String ACTION_MARK_READ = "com.personal.smsapp.action.MARK_READ";

    private static final String EXTRA_NOTIFICATION_ID = "notification_id";
    private static final String EXTRA_CODE            = "code";
    private static final String EXTRA_ADDRESS         = "address";
    private static final String EXTRA_THREAD_ID       = "thread_id";

    public static PendingIntent copyCodeIntent(Context ctx, int notificationId, String code) {
        Intent i = base(ctx, ACTION_COPY_CODE, notificationId).putExtra(EXTRA_CODE, code);
        return PendingIntent.getBroadcast(ctx, notificationId, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static PendingIntent replyIntent(Context ctx, int notificationId, String address,
                                            long threadId) {
        Intent i = base(ctx, ACTION_REPLY, notificationId)
            .putExtra(EXTRA_ADDRESS, address)
            .putExtra(EXTRA_THREAD_ID, threadId);
        // Mutable: the system fills in the RemoteInput text.
        return PendingIntent.getBroadcast(ctx, notificationId, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
    }

    public static PendingIntent markReadIntent(Context ctx, int notificationId, long threadId) {
        Intent i = base(ctx, ACTION_MARK_READ, notificationId).putExtra(EXTRA_THREAD_ID, threadId);
        return PendingIntent.getBroadcast(ctx, notificationId, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Intent base(Context ctx, String action, int notificationId) {
        return new Intent(ctx, NotificationActionReceiver.class)
            .setAction(action)
            .putExtra(EXTRA_NOTIFICATION_ID, notificationId);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        int notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1);
        long threadId = intent.getLongExtra(EXTRA_THREAD_ID, 0);

        switch (action) {
            case ACTION_COPY_CODE: {
                String code = intent.getStringExtra(EXTRA_CODE);
                ClipboardUtil.copy(context, "Code", code, true,
                    context.getString(R.string.code_copied));
                break;
            }
            case ACTION_MARK_READ:
                if (threadId > 0) SmsRepository.getInstance(context).markThreadRead(threadId);
                cancel(context, notificationId);
                break;
            case ACTION_REPLY:
                reply(context, intent, notificationId, threadId);
                break;
            default:
                break;
        }
    }

    private void reply(Context context, Intent intent, int notificationId, long threadId) {
        Bundle results = RemoteInput.getResultsFromIntent(intent);
        CharSequence text = results != null ? results.getCharSequence(KEY_REPLY) : null;
        String address = intent.getStringExtra(EXTRA_ADDRESS);
        if (text == null || text.toString().trim().isEmpty() || address == null) {
            cancel(context, notificationId);
            return;
        }
        String body = text.toString().trim();
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                SmsManager sms = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    ? app.getSystemService(SmsManager.class)
                    : SmsManager.getDefault();
                ArrayList<String> parts = sms.divideMessage(body);
                sms.sendMultipartTextMessage(address, null, parts, null, null);
                SmsRepository repo = SmsRepository.getInstance(app);
                repo.sendMessage(address, body, threadId);
                if (threadId > 0) repo.markThreadRead(threadId);
            } catch (RuntimeException e) {
                Log.e(TAG, "Reply from notification failed", e);
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                    Toast.makeText(app, "Failed to send reply", Toast.LENGTH_SHORT).show());
            } finally {
                // Dismissing the notification also stops its "sending" spinner.
                cancel(app, notificationId);
                pending.finish();
            }
        }).start();
    }

    private static void cancel(Context ctx, int notificationId) {
        if (notificationId >= 0) NotificationManagerCompat.from(ctx).cancel(notificationId);
    }
}
