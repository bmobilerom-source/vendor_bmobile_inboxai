/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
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
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;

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
    private LinearLayout mCallActions;
    private MessageRecord mRecord;
    private Callback mCallback;
    private boolean mIsExpanded;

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
        String header = !TextUtils.isEmpty(record.summary) ? record.summary
                : !TextUtils.isEmpty(record.title) ? record.title : "Message";
        mCollapsedTitle.setText(header);
        mSourceChip.setText(InboxSourceLabel.chipLabel(record));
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
    }

    private void showOverflowMenu(View anchor) {
        PopupMenu menu = new PopupMenu(getContext(), anchor);
        menu.getMenu().add(0, 1, 0, R.string.inbox_ai_snooze_1h);
        menu.getMenu().add(0, 2, 1, R.string.inbox_ai_remind_1h);
        menu.getMenu().add(0, 3, 2, R.string.inbox_ai_mark_done);
        menu.setOnMenuItemClickListener(item -> {
            if (mRecord == null) {
                return true;
            }
            switch (item.getItemId()) {
                case 1:
                    InboxMessageActions.snooze(getContext(), mRecord,
                            java.util.concurrent.TimeUnit.HOURS.toMillis(1));
                    dismissCard();
                    return true;
                case 2:
                    InboxMessageActions.remindInOneHour(getContext(), mRecord);
                    dismissCard();
                    return true;
                case 3:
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
