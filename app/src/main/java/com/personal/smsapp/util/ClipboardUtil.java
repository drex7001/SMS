package com.personal.smsapp.util;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.PersistableBundle;
import android.widget.Toast;

public final class ClipboardUtil {

    private ClipboardUtil() {}

    /**
     * Copies text to the clipboard. A sensitive clip (a one-time code) is hidden from the
     * clipboard preview on Android 13+. Android 13+ shows its own "copied" confirmation, so the
     * toast is only shown on older versions.
     */
    public static void copy(Context ctx, String label, String text, boolean sensitive, String toast) {
        ClipboardManager cm = ctx.getSystemService(ClipboardManager.class);
        if (cm == null || text == null) return;

        ClipData clip = ClipData.newPlainText(label, text);
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        cm.setPrimaryClip(clip);

        if (toast != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(ctx, toast, Toast.LENGTH_SHORT).show();
        }
    }
}
