package com.personal.smsapp.util;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import android.util.Log;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.RemoteInput;

import com.personal.smsapp.R;
import com.personal.smsapp.receiver.NotificationActionReceiver;
import com.personal.smsapp.ui.MessageThreadActivity;

public class NotificationHelper {

    private static final String CHANNEL_MESSAGES = "messages";
    private static final int    BASE_ID           = 1000;

    public static void createChannels(Context ctx) {
        NotificationChannel ch = new NotificationChannel(
            CHANNEL_MESSAGES,
            "Messages",
            NotificationManager.IMPORTANCE_HIGH
        );
        ch.setDescription("Incoming SMS notifications");
        ch.enableVibration(true);
        ch.setShowBadge(true);

        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(ch);
    }

    public static void showIncoming(Context ctx, String sender, String body, long threadId) {
        if (!Prefs.areNotificationsEnabled(ctx)) return;

        Intent tapIntent = new Intent(ctx, MessageThreadActivity.class);
        tapIntent.putExtra(MessageThreadActivity.EXTRA_ADDRESS, sender);
        tapIntent.putExtra(MessageThreadActivity.EXTRA_THREAD_ID, threadId);
        tapIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pi = PendingIntent.getActivity(ctx,
            sender.hashCode(), tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        int notificationId = notificationId(sender);
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_sms)
            .setContentTitle(sender)
            .setContentText(body)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pi)
            .setAutoCancel(true);

        // One-time code: copy it straight from the notification.
        SmsTextParser.Otp otp = SmsTextParser.findOtp(body);
        if (otp != null) {
            b.addAction(new NotificationCompat.Action.Builder(R.drawable.ic_copy,
                    ctx.getString(R.string.notif_action_copy_code, otp.code),
                    NotificationActionReceiver.copyCodeIntent(ctx, notificationId, otp.code))
                .setShowsUserInterface(false)
                .build());
        }

        // Reply inline, only to senders that can receive a reply (not "BANK" or "Uber").
        if (PhoneUtils.isReplyable(sender)) {
            RemoteInput input = new RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY)
                .setLabel(ctx.getString(R.string.notif_reply_hint))
                .build();
            b.addAction(new NotificationCompat.Action.Builder(R.drawable.ic_send,
                    ctx.getString(R.string.notif_action_reply),
                    NotificationActionReceiver.replyIntent(ctx, notificationId, sender, threadId))
                .addRemoteInput(input)
                .setAllowGeneratedReplies(true)
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                .setShowsUserInterface(false)
                .build());
        }

        b.addAction(new NotificationCompat.Action.Builder(0,
                ctx.getString(R.string.notif_action_mark_read),
                NotificationActionReceiver.markReadIntent(ctx, notificationId, threadId))
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false)
            .build());

        try {
            NotificationManagerCompat.from(ctx).notify(notificationId, b.build());
        } catch (SecurityException e) {
            Log.w("NotificationHelper", "POST_NOTIFICATIONS permission not granted — skipping notification", e);
        }
    }

    public static void cancelForSender(Context ctx, String sender) {
        NotificationManagerCompat.from(ctx).cancel(notificationId(sender));
    }

    static int notificationId(String sender) {
        return BASE_ID + Math.abs(sender.hashCode() % 1000);
    }
}
