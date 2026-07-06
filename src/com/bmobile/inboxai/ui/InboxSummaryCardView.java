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
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.database.MessageStore;

/**
 * ShareButton-inspired expandable summary card — collapsed pill header, tap to expand
 * actions (copy, save, call back). Animation ported to platform ObjectAnimator.
 */
public final class InboxSummaryCardView extends FrameLayout {

    public interface Callback {
        void onDismiss();
    }

    private static final long ANIM_MS = 480L;

    private View mHeader;
    private View mExpandedSection;
    private TextView mCollapsedTitle;
    private TextView mChevron;
    private TextView mClose;
    private TextView mTitle;
    private TextView mSummary;
    private TextView mBody;
    private LinearLayout mCallActions;
    private Button mCallBack;
    private Button mCopyNumber;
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
        mHeader = findViewById(R.id.inbox_card_header);
        mExpandedSection = findViewById(R.id.inbox_card_expanded);
        mCollapsedTitle = findViewById(R.id.inbox_card_collapsed_title);
        mChevron = findViewById(R.id.inbox_card_chevron);
        mClose = findViewById(R.id.inbox_card_close);
        mTitle = findViewById(R.id.inbox_summary_title);
        mSummary = findViewById(R.id.inbox_summary_text);
        mBody = findViewById(R.id.inbox_summary_body);
        mCallActions = findViewById(R.id.inbox_call_actions);
        mCallBack = findViewById(R.id.inbox_call_back);
        mCopyNumber = findViewById(R.id.inbox_copy_number);
        Button copySummary = findViewById(R.id.inbox_copy_summary);
        Button copyMessage = findViewById(R.id.inbox_copy_message);
        Button openApp = findViewById(R.id.inbox_open_app);
        Button save = findViewById(R.id.inbox_save_summary);
        Button dismiss = findViewById(R.id.inbox_card_dismiss);

        mHeader.setOnClickListener(v -> toggleExpanded(true));
        mClose.setOnClickListener(v -> {
            if (mCallback != null) {
                mCallback.onDismiss();
            }
        });
        copySummary.setOnClickListener(v -> InboxCopyHelper.copySummary(getContext(), mRecord));
        copyMessage.setOnClickListener(v -> InboxCopyHelper.copyMessage(getContext(), mRecord));
        openApp.setOnClickListener(v -> openSourceApp());
        save.setOnClickListener(v -> toggleSaved());
        dismiss.setOnClickListener(v -> {
            if (mCallback != null) {
                mCallback.onDismiss();
            }
        });
        mCallBack.setOnClickListener(v -> {
            Intent dial = InboxCallActions.dialIntent(mRecord);
            dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(dial);
        });
        mCopyNumber.setOnClickListener(v -> InboxCopyHelper.copyPhoneNumber(getContext(), mRecord));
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
        mTitle.setText(record.title);
        mSummary.setText(record.summary);
        mBody.setText(record.rawBody);
        if (InboxCallActions.isCallRecord(record)) {
            mCallActions.setVisibility(VISIBLE);
        } else {
            mCallActions.setVisibility(GONE);
        }
        updateSaveLabel();
    }

    public void setStartExpanded(boolean expanded) {
        mIsExpanded = expanded;
        if (expanded) {
            mExpandedSection.setVisibility(VISIBLE);
            mExpandedSection.setAlpha(1f);
            mChevron.setText("▲");
        } else {
            mExpandedSection.setVisibility(GONE);
            mExpandedSection.setAlpha(0f);
            mChevron.setText("▼");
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
        mChevron.setText("▲");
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
        mChevron.setText("▼");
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

    private void openSourceApp() {
        if (mRecord == null) {
            return;
        }
        if (InboxCallActions.isCallRecord(mRecord)) {
            Intent dial = InboxCallActions.dialIntent(mRecord);
            dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(dial);
            return;
        }
        if (TextUtils.isEmpty(mRecord.packageName) || "sms".equals(mRecord.packageName)) {
            Intent dial = new Intent(Intent.ACTION_DIAL);
            dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(dial);
            return;
        }
        Intent launch = getContext().getPackageManager()
                .getLaunchIntentForPackage(mRecord.packageName);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(launch);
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
        Button save = findViewById(R.id.inbox_save_summary);
        if (save == null || mRecord == null) {
            return;
        }
        save.setText(mRecord.saved ? R.string.inbox_ai_unsave : R.string.inbox_ai_save_summary);
    }
}
