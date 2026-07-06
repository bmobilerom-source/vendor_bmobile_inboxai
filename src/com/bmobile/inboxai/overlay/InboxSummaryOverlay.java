/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.overlay;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.WindowManager;

import com.bmobile.inboxai.InboxSettings;
import com.bmobile.inboxai.R;
import com.bmobile.inboxai.database.MessageRecord;
import com.bmobile.inboxai.overlay.InboxOverlayCoalescer;
import com.bmobile.inboxai.ui.InboxSummaryCardView;

public final class InboxSummaryOverlay {

    private static final long AUTO_DISMISS_MS = 30_000L;
    private static InboxSummaryCardView sCard;
    private static WindowManager sWindowManager;
    private static final Handler sHandler = new Handler(Looper.getMainLooper());
    private static final Runnable sDismissRunnable = InboxSummaryOverlay::dismiss;

    private InboxSummaryOverlay() {}

    public static void show(Context context, MessageRecord record) {
        if (!InboxSettings.isOutputOverlay(context) || !canDrawOverlays(context) || record == null) {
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
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        params.y = context.getResources().getDimensionPixelSize(R.dimen.inbox_overlay_margin_bottom);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0);
            params.setFitInsetsSides(0);
        }
        sCard.setClickable(true);
        sCard.setFocusable(true);
        sWindowManager.addView(sCard, params);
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
        return new ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault_Light);
    }
}
