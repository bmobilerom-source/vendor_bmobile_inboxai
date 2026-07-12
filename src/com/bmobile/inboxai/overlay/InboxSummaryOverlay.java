/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.overlay;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.ingest.MessageNotificationListenerService;
import com.bmobile.inboxai.ui.InboxSummaryCardView;

public final class InboxSummaryOverlay {

    private static final String TAG = "InboxOverlay";
    private static final long AUTO_DISMISS_MS = 30_000L;
    private static InboxSummaryCardView sCard;
    private static WindowManager sWindowManager;
    private static final Handler sHandler = new Handler(Looper.getMainLooper());
    private static final Runnable sDismissRunnable = InboxSummaryOverlay::dismiss;

    private InboxSummaryOverlay() {}

    public static void show(Context context, MessageRecord record) {
        if (!InboxSettings.isOutputOverlay(context)) {
            if (InboxSettings.diagnostics(context)) {
                Log.d(TAG, "skip overlay: output disabled");
            }
            return;
        }
        if (!canDrawOverlays(context)) {
            if (InboxSettings.diagnostics(context)) {
                Log.d(TAG, "skip overlay: SYSTEM_ALERT_WINDOW not granted");
            }
            return;
        }
        if (InboxMediaGuard.shouldAvoidOverlay(context)) {
            if (InboxSettings.diagnostics(context)) {
                Log.d(TAG, "skip overlay: media playing, using fallback");
            }
            InboxSummaryFallback.showToastSummary(context, record);
            return;
        }
        if (record == null) {
            return;
        }
        Context app = context.getApplicationContext();
        sHandler.post(() -> showInternal(app, record));
    }

    private static void showInternal(Context context, MessageRecord record) {
        dismiss();
        sWindowManager = context.getSystemService(WindowManager.class);
        if (sWindowManager == null) {
            return;
        }
        sCard = new InboxSummaryCardView(wrapOverlayContext(context));
        sCard.bind(record);
        sCard.setStartExpanded(false);
        sCard.setCallback(InboxSummaryOverlay::dismiss);
        int type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        if (keyguard != null && keyguard.isKeyguardLocked()) {
            flags |= WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
        }
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        params.y = context.getResources().getDimensionPixelSize(R.dimen.inbox_overlay_margin_bottom);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0);
            params.setFitInsetsSides(0);
        }
        sCard.setClickable(true);
        sCard.setFocusable(false);
        sCard.setFocusableInTouchMode(false);
        sCard.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        try {
            sWindowManager.addView(sCard, params);
        } catch (WindowManager.BadTokenException | IllegalStateException e) {
            if (InboxSettings.diagnostics(context)) {
                Log.w(TAG, "overlay addView failed", e);
            }
            sCard = null;
            sWindowManager = null;
            return;
        }
        float slidePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 72f,
                context.getResources().getDisplayMetrics());
        sCard.setTranslationY(slidePx);
        sCard.setAlpha(0f);
        sCard.animate().translationY(0f).alpha(1f).setDuration(280L).start();
        if (InboxSettings.diagnostics(context)) {
            Log.i(TAG, "overlay shown id=" + record.id + " summary=" + record.summary);
        }
        sHandler.postDelayed(
                () -> MessageNotificationListenerService.cancelNotificationKey(
                        context, record.notificationKey, record.packageName),
                300L);
        sHandler.removeCallbacks(sDismissRunnable);
        sHandler.postDelayed(sDismissRunnable, AUTO_DISMISS_MS);
    }

    public static void dismiss() {
        sHandler.removeCallbacks(sDismissRunnable);
        if (sWindowManager != null && sCard != null) {
            try {
                sWindowManager.removeView(sCard);
            } catch (Exception ignored) {
            }
        }
        sCard = null;
        sWindowManager = null;
        InboxOverlayCoalescer.clearActive();
    }

    private static boolean canDrawOverlays(Context context) {
        return Settings.canDrawOverlays(context);
    }

    private static Context wrapOverlayContext(Context context) {
        int nightMode = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        int theme = nightMode == Configuration.UI_MODE_NIGHT_YES
                ? android.R.style.Theme_DeviceDefault
                : android.R.style.Theme_DeviceDefault_Light;
        return new ContextThemeWrapper(context, theme);
    }
}
