package com.personal.smsapp.ui;

import android.graphics.Typeface;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.personal.smsapp.R;
import com.personal.smsapp.data.local.Message;
import com.personal.smsapp.util.PhoneUtils;
import com.personal.smsapp.util.SmsTextParser;

import java.util.List;

public class MessageAdapter extends ListAdapter<Message, MessageAdapter.ViewHolder> {

    private static final int VIEW_TYPE_INCOMING = 0;
    private static final int VIEW_TYPE_OUTGOING = 1;

    /** What the thread screen does when the user interacts with a message. */
    public interface Callbacks {
        /** A link, e-mail address or phone number in the body was tapped. */
        void onLinkClick(SmsTextParser.Link link);
        /** The "copy code" button was tapped. */
        void onCopyCode(String code);
        /** The message was long-pressed: show its actions. */
        void onMessageLongPress(Message message, SmsTextParser.Otp otp, List<SmsTextParser.Link> links);
    }

    private Callbacks callbacks;

    public void setCallbacks(Callbacks callbacks) {
        this.callbacks = callbacks;
    }

    public MessageAdapter() {
        super(DIFF);
    }

    @Override
    public int getItemViewType(int position) {
        return getItem(position).isIncoming() ? VIEW_TYPE_INCOMING : VIEW_TYPE_OUTGOING;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        int layout = viewType == VIEW_TYPE_INCOMING
            ? R.layout.item_message_incoming
            : R.layout.item_message_outgoing;
        View view = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(getItem(position), callbacks);
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvBody;
        private final TextView tvTime;
        private final Chip     chipTag;
        private final View     importantIndicator;
        private final View     btnCopyCode;

        ViewHolder(View itemView) {
            super(itemView);
            tvBody             = itemView.findViewById(R.id.tv_message_body);
            tvTime             = itemView.findViewById(R.id.tv_message_time);
            chipTag            = itemView.findViewById(R.id.chip_message_tag);
            importantIndicator = itemView.findViewById(R.id.view_important_indicator);
            btnCopyCode        = itemView.findViewById(R.id.btn_copy_code);
            tvBody.setMovementMethod(TapOnlyLinkMovementMethod.INSTANCE);
        }

        void bind(Message msg, Callbacks callbacks) {
            String body = msg.body != null ? msg.body : "";
            List<SmsTextParser.Link> links = SmsTextParser.findLinks(body);
            // Only incoming messages carry codes meant for this user.
            SmsTextParser.Otp otp = msg.isIncoming() ? SmsTextParser.findOtp(body) : null;

            tvBody.setText(buildBody(body, links, otp, callbacks), TextView.BufferType.SPANNABLE);
            tvTime.setText(PhoneUtils.formatFullTimestamp(msg.date));

            View.OnLongClickListener longPress = v -> {
                if (callbacks != null) callbacks.onMessageLongPress(msg, otp, links);
                return true;
            };
            itemView.setOnLongClickListener(longPress);
            tvBody.setOnLongClickListener(longPress);

            if (btnCopyCode instanceof MaterialButton) {
                MaterialButton btn = (MaterialButton) btnCopyCode;
                if (otp != null) {
                    btn.setVisibility(View.VISIBLE);
                    btn.setText(btn.getContext().getString(R.string.copy_code_button, otp.code));
                    btn.setContentDescription(btn.getContext().getString(R.string.copy_code_cd, otp.code));
                    btn.setOnClickListener(v -> {
                        if (callbacks != null) callbacks.onCopyCode(otp.code);
                    });
                } else {
                    btn.setVisibility(View.GONE);
                    btn.setOnClickListener(null);
                }
            }

            if (chipTag != null) {
                if (msg.hasTag()) {
                    chipTag.setVisibility(View.VISIBLE);
                    chipTag.setText(msg.apiTag);
                } else {
                    chipTag.setVisibility(View.GONE);
                }
            }

            if (importantIndicator != null) {
                importantIndicator.setVisibility(msg.isImportant ? View.VISIBLE : View.GONE);
            }
        }

        private static CharSequence buildBody(String body, List<SmsTextParser.Link> links,
                                              SmsTextParser.Otp otp, Callbacks callbacks) {
            if (links.isEmpty() && otp == null) return body;
            SpannableString s = new SpannableString(body);
            for (SmsTextParser.Link link : links) {
                s.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(@NonNull View widget) {
                        if (callbacks != null) callbacks.onLinkClick(link);
                    }
                }, link.start, link.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (otp != null) {
                s.setSpan(new StyleSpan(Typeface.BOLD), otp.start, otp.end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                // Tapping the code in the text copies it too.
                s.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(@NonNull View widget) {
                        if (callbacks != null) callbacks.onCopyCode(otp.code);
                    }
                    @Override
                    public void updateDrawState(@NonNull TextPaint ds) {
                        // Keep the body colour: bold is enough, it isn't a link.
                    }
                }, otp.start, otp.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                s.setSpan(new UnderlineSpan(), otp.start, otp.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return s;
        }
    }

    /**
     * Opens links on a tap, but not when the touch was a long press: that shows the message's
     * actions instead, and the link must not open as well when the finger lifts.
     */
    static final class TapOnlyLinkMovementMethod extends LinkMovementMethod {
        static final TapOnlyLinkMovementMethod INSTANCE = new TapOnlyLinkMovementMethod();

        @Override
        public boolean onTouchEvent(TextView widget, Spannable buffer, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP) {
                long held = event.getEventTime() - event.getDownTime();
                if (held >= ViewConfiguration.getLongPressTimeout()) {
                    return true;
                }
                // Only consume the tap when it lands on a span; otherwise let it fall through.
                if (spanAt(widget, buffer, event) == null) return false;
            } else if (action == MotionEvent.ACTION_DOWN && spanAt(widget, buffer, event) == null) {
                return false;
            }
            return super.onTouchEvent(widget, buffer, event);
        }

        private static ClickableSpan spanAt(TextView widget, Spannable buffer, MotionEvent event) {
            Layout layout = widget.getLayout();
            if (layout == null) return null;
            int x = (int) event.getX() - widget.getTotalPaddingLeft() + widget.getScrollX();
            int y = (int) event.getY() - widget.getTotalPaddingTop() + widget.getScrollY();
            int line = layout.getLineForVertical(y);
            if (x < layout.getLineLeft(line) || x > layout.getLineRight(line)) return null;
            int off = layout.getOffsetForHorizontal(line, x);
            ClickableSpan[] spans = buffer.getSpans(off, off, ClickableSpan.class);
            return spans.length > 0 ? spans[0] : null;
        }
    }

    private static final DiffUtil.ItemCallback<Message> DIFF =
        new DiffUtil.ItemCallback<Message>() {
            @Override
            public boolean areItemsTheSame(@NonNull Message a, @NonNull Message b) {
                return a.id == b.id;
            }
            @Override
            public boolean areContentsTheSame(@NonNull Message a, @NonNull Message b) {
                return a.body.equals(b.body)
                    && a.read == b.read
                    && a.apiTag.equals(b.apiTag)
                    && a.isImportant == b.isImportant;
            }
        };
}
