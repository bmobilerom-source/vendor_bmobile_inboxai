/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import com.bmobile.inboxai.InboxMessageActions;
import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.InboxSourceLabel;
import com.bmobile.inboxai.R;
import com.bmobile.inboxai.ReplySuggestions;
import com.bmobile.inboxai.UrgencyScorer;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;

import java.util.concurrent.TimeUnit;

public final class InboxSummaryCardView extends FrameLayout {

    public interface Callback {
        void onDismiss();
    }

    private static final long ANIM_MS = 320L;

    private View mUrgentStripe;
    private View mExpandedSection;
    private TextView mCollapsedTitle;
    private TextView mSenderHint;
    private TextView mSourceChip;
    private TextView mChevron;
    private TextView mClose;
    private TextView mOverflow;
    private TextView mTitle;
    private TextView mSummary;
    private TextView mBody;
    private TextView mReplyLabel;
    private View mReplyScroll;
    private LinearLayout mReplyChips;
    private LinearLayout mCallActions;
    private MessageRecord mRecord;
    private Callback mCallback;
    private boolean mIsExpanded;
    private long mBoundId = -1L;

    public InboxSummaryCardView(Context context) {
        super(context);
        init(context);
    }

    public InboxSummaryCardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        LayoutInflater.from(context).inflate(R.layout.inbox_summary_card, this, true);
        mUrgentStripe = findViewById(R.id.inbox_card_urgent_stripe);
        mExpandedSection = findViewById(R.id.inbox_card_expanded);
        mCollapsedTitle = findViewById(R.id.inbox_card_collapsed_title);
        mSenderHint = findViewById(R.id.inbox_card_sender_hint);
        mSourceChip = findViewById(R.id.inbox_card_source_chip);
        mChevron = findViewById(R.id.inbox_card_chevron);
        mClose = findViewById(R.id.inbox_card_close);
        mOverflow = findViewById(R.id.inbox_card_overflow);
        mTitle = findViewById(R.id.inbox_summary_title);
        mSummary = findViewById(R.id.inbox_summary_text);
        mBody = findViewById(R.id.inbox_summary_body);
        mReplyLabel = findViewById(R.id.inbox_reply_label);
        mReplyScroll = findViewById(R.id.inbox_reply_scroll);
        mReplyChips = findViewById(R.id.inbox_reply_chips);
        mCallActions = findViewById(R.id.inbox_call_actions);

        mCollapsedTitle.setOnClickListener(v -> InboxMessageActions.openSource(getContext(), mRecord));
        mChevron.setOnClickListener(v -> toggleExpanded(true));
        mClose.setOnClickListener(v -> dismissCard());
        mOverflow.setOnClickListener(this::showOverflowMenu);
        bindAction(R.id.inbox_copy_summary, v -> InboxCopyHelper.copySummary(getContext(), mRecord));
        bindAction(R.id.inbox_copy_message, v -> InboxCopyHelper.copyMessage(getContext(), mRecord));
        bindAction(R.id.inbox_open_app, v -> InboxMessageActions.openSource(getContext(), mRecord));
        bindAction(R.id.inbox_save_summary, v -> toggleSaved());
        bindAction(R.id.inbox_card_dismiss, v -> dismissCard());
        bindAction(R.id.inbox_call_back, v -> {
            Intent dial = InboxCallActions.dialIntent(mRecord);
            dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(dial);
        });
        bindAction(R.id.inbox_copy_number, v -> InboxCopyHelper.copyPhoneNumber(getContext(), mRecord));
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        setFocusable(false);
        setFocusableInTouchMode(false);
        disableFocusForOverlay(this);
    }

    /** Touchable controls must not take window focus (keeps media playing). */
    private static void disableFocusForOverlay(View view) {
        view.setFocusable(false);
        view.setFocusableInTouchMode(false);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                disableFocusForOverlay(group.getChildAt(i));
            }
        }
    }

    private void bindAction(int id, View.OnClickListener listener) {
        View view = findViewById(id);
        if (view != null) {
            view.setOnClickListener(listener);
        }
    }

    public void setCallback(Callback callback) {
        mCallback = callback;
    }

    public void bind(MessageRecord record) {
        mRecord = record;
        if (record == null) {
            return;
        }
        boolean newRecord = mBoundId != record.id;
        mBoundId = record.id;
        String header = !TextUtils.isEmpty(record.summary) ? record.summary
                : !TextUtils.isEmpty(record.title) ? record.title : "Message";
        if (UrgencyScorer.needsReply(record.urgency)
                && !header.regionMatches(true, 0, "Needs reply", 0, 11)) {
            // Keep summary text; stripe already signals action.
        }
        mCollapsedTitle.setText(header);
        String chip = InboxSourceLabel.chipLabel(record);
        if (UrgencyScorer.needsReply(record.urgency)) {
            chip = getContext().getString(R.string.inbox_ai_needs_reply) + " · " + chip;
        }
        mSourceChip.setText(chip);
        String sender = !TextUtils.isEmpty(record.sender) ? record.sender : record.title;
        if (!TextUtils.isEmpty(sender) && !sender.equals(header)) {
            mSenderHint.setText(sender);
            mSenderHint.setVisibility(VISIBLE);
        } else {
            mSenderHint.setVisibility(GONE);
        }
        mTitle.setText(sender);
        mSummary.setText(record.summary);
        String body = record.rawBody;
        if (InboxCallActions.isCallRecord(record) && record.timestamp > 0) {
            CharSequence rel = DateUtils.getRelativeTimeSpanString(record.timestamp);
            body = (TextUtils.isEmpty(body) ? "" : body + "\n") + rel;
        }
        mBody.setText(body);
        mCallActions.setVisibility(InboxCallActions.isCallRecord(record) ? VISIBLE : GONE);
        mUrgentStripe.setVisibility(record.urgency >= MessageRecord.URGENCY_ACTION
                ? VISIBLE : GONE);
        updateSaveLabel();
        if (newRecord) {
            clearReplyChips();
            if (mIsExpanded) {
                loadReplyChips();
            }
        }
    }

    private void showOverflowMenu(View anchor) {
        PopupMenu menu = new PopupMenu(getContext(), anchor);
        menu.getMenu().add(0, 1, 0, R.string.inbox_ai_snooze_15m);
        menu.getMenu().add(0, 2, 1, R.string.inbox_ai_snooze_1h);
        menu.getMenu().add(0, 3, 2, R.string.inbox_ai_snooze_tonight);
        menu.getMenu().add(0, 4, 3, R.string.inbox_ai_remind_1h);
        menu.getMenu().add(0, 5, 4, R.string.inbox_ai_mark_done);
        menu.setOnMenuItemClickListener(item -> {
            if (mRecord == null) {
                return true;
            }
            switch (item.getItemId()) {
                case 1:
                    InboxMessageActions.snooze(getContext(), mRecord,
                            TimeUnit.MINUTES.toMillis(15));
                    dismissCard();
                    return true;
                case 2:
                    InboxMessageActions.snooze(getContext(), mRecord,
                            TimeUnit.HOURS.toMillis(1));
                    dismissCard();
                    return true;
                case 3:
                    InboxMessageActions.snoozeTonight(getContext(), mRecord);
                    dismissCard();
                    return true;
                case 4:
                    InboxMessageActions.remindInOneHour(getContext(), mRecord);
                    dismissCard();
                    return true;
                case 5:
                    InboxMessageActions.markHandled(getContext(), mRecord);
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    public void setStartExpanded(boolean expanded) {
        mIsExpanded = expanded;
        if (expanded) {
            mExpandedSection.setVisibility(VISIBLE);
            mExpandedSection.setAlpha(1f);
            mChevron.setText("⌃");
            loadReplyChips();
        } else {
            mExpandedSection.setVisibility(GONE);
            mExpandedSection.setAlpha(0f);
            mChevron.setText("⌄");
        }
    }

    private void toggleExpanded(boolean animate) {
        if (mIsExpanded) {
            collapse(animate);
        } else {
            expand(animate);
        }
    }

    private void expand(boolean animate) {
        mIsExpanded = true;
        mExpandedSection.setVisibility(VISIBLE);
        mChevron.setText("⌃");
        loadReplyChips();
        if (!animate) {
            mExpandedSection.setAlpha(1f);
            return;
        }
        mExpandedSection.setAlpha(0f);
        ObjectAnimator anim = ObjectAnimator.ofFloat(mExpandedSection, View.ALPHA, 0f, 1f);
        anim.setDuration(ANIM_MS);
        anim.setInterpolator(new AccelerateDecelerateInterpolator());
        anim.start();
    }

    private void collapse(boolean animate) {
        mIsExpanded = false;
        mChevron.setText("⌄");
        if (!animate) {
            mExpandedSection.setVisibility(GONE);
            return;
        }
        ObjectAnimator anim = ObjectAnimator.ofFloat(mExpandedSection, View.ALPHA, 1f, 0f);
        anim.setDuration(ANIM_MS);
        anim.setInterpolator(new AccelerateDecelerateInterpolator());
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                mExpandedSection.setVisibility(GONE);
            }
        });
        anim.start();
    }

    private void loadReplyChips() {
        if (mRecord == null || mReplyChips == null) {
            return;
        }
        final long id = mRecord.id;
        ReplySuggestions.loadAsync(getContext(), mRecord, replies -> post(() -> {
            if (mRecord == null || mRecord.id != id || !mIsExpanded) {
                return;
            }
            renderReplyChips(replies);
        }));
    }

    private void clearReplyChips() {
        if (mReplyChips != null) {
            mReplyChips.removeAllViews();
        }
        if (mReplyLabel != null) {
            mReplyLabel.setVisibility(GONE);
        }
        if (mReplyScroll != null) {
            mReplyScroll.setVisibility(GONE);
        }
    }

    private void renderReplyChips(String[] replies) {
        if (mReplyChips == null) {
            return;
        }
        mReplyChips.removeAllViews();
        if (replies == null || replies.length == 0) {
            clearReplyChips();
            return;
        }
        mReplyLabel.setVisibility(VISIBLE);
        mReplyScroll.setVisibility(VISIBLE);
        for (int i = 0; i < replies.length; i++) {
            final String reply = replies[i];
            if (TextUtils.isEmpty(reply)) {
                continue;
            }
            TextView chip = new TextView(getContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                lp.setMarginStart(dp(8));
            }
            chip.setLayoutParams(lp);
            chip.setText(reply);
            chip.setPadding(dp(14), dp(10), dp(14), dp(10));
            chip.setBackgroundResource(R.drawable.inbox_overlay_action_pill);
            chip.setTextAppearance(R.style.InboxOverlayTextAction);
            chip.setClickable(true);
            chip.setFocusable(false);
            chip.setOnClickListener(v -> copyReply(reply));
            mReplyChips.addView(chip);
            disableFocusForOverlay(chip);
        }
    }

    private void copyReply(String reply) {
        ClipboardManager cm = getContext().getSystemService(ClipboardManager.class);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("reply", reply));
        }
        Toast.makeText(getContext(), R.string.inbox_ai_reply_copied, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void dismissCard() {
        if (mCallback != null) {
            mCallback.onDismiss();
        }
    }

    private void toggleSaved() {
        if (mRecord == null) {
            return;
        }
        MessageStore store = new MessageStore(getContext());
        boolean next = !mRecord.saved;
        store.setSaved(mRecord.id, next);
        mRecord.saved = next;
        updateSaveLabel();
        Toast.makeText(getContext(), next ? R.string.inbox_ai_saved : R.string.inbox_ai_unsaved,
                Toast.LENGTH_SHORT).show();
        getContext().sendBroadcast(new Intent(InboxSettings.ACTION_FEED_CHANGED)
                .setPackage(InboxSettings.PACKAGE_NAME));
    }

    private void updateSaveLabel() {
        TextView save = findViewById(R.id.inbox_save_summary);
        if (save == null || mRecord == null) {
            return;
        }
        save.setText(mRecord.saved ? R.string.inbox_ai_unsave : R.string.inbox_ai_save_summary);
    }
}
