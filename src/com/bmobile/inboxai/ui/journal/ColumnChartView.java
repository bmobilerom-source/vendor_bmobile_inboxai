/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui.journal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.bmobile.inboxai.R;

import java.util.ArrayList;
import java.util.List;

/** Reef-inspired tappable column chart for journal volume. */
public final class ColumnChartView extends View {

    public interface OnColumnClickListener {
        void onColumnClick(int index);
    }

    private final Paint mBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSelectedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mAxisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Float> mValues = new ArrayList<>();
    private final List<String> mLabels = new ArrayList<>();
    private int mSelected = -1;
    private OnColumnClickListener mListener;

    public ColumnChartView(Context context) {
        super(context);
        init();
    }

    public ColumnChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        mBarPaint.setColor(resolveColor(R.color.inbox_journal_primary, 0xFF6750A4));
        mSelectedPaint.setColor(resolveColor(R.color.inbox_journal_accent_soft, 0xFFEFB8C8));
        mLabelPaint.setColor(resolveColor(R.color.inbox_journal_on_surface_variant, 0xFF49454F));
        mLabelPaint.setTextAlign(Paint.Align.CENTER);
        mLabelPaint.setTextSize(sp(11));
        mAxisPaint.setColor(resolveColor(R.color.inbox_journal_axis, 0x3349454F));
        mAxisPaint.setStrokeWidth(dp(1));
        setMinimumHeight((int) dp(160));
        setContentDescription("Usage chart");
    }

    private int resolveColor(int resId, int fallback) {
        try {
            return getContext().getColor(resId);
        } catch (Exception e) {
            return fallback;
        }
    }

    public void setData(List<Float> values, List<String> labels) {
        mValues.clear();
        mLabels.clear();
        if (values != null) {
            mValues.addAll(values);
        }
        if (labels != null) {
            mLabels.addAll(labels);
        }
        invalidate();
    }

    public void setSelectedIndex(int index) {
        mSelected = index;
        invalidate();
    }

    public void setOnColumnClickListener(OnColumnClickListener listener) {
        mListener = listener;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int n = mValues.size();
        if (n == 0) {
            return;
        }
        float max = 1f;
        for (Float v : mValues) {
            if (v != null && v > max) {
                max = v;
            }
        }
        float padL = dp(8);
        float padR = dp(8);
        float padT = dp(12);
        float padB = dp(28);
        float w = getWidth() - padL - padR;
        float h = getHeight() - padT - padB;
        float gap = dp(10);
        float barW = Math.max(dp(12), (w - gap * (n - 1)) / n);
        canvas.drawLine(padL, padT + h, padL + w, padT + h, mAxisPaint);
        for (int i = 0; i < n; i++) {
            float v = mValues.get(i) == null ? 0f : mValues.get(i);
            float bh = h * (v / max);
            float left = padL + i * (barW + gap);
            float top = padT + h - bh;
            RectF rect = new RectF(left, top, left + barW, padT + h);
            canvas.drawRoundRect(rect, dp(10), dp(10), i == mSelected ? mSelectedPaint : mBarPaint);
            if (i < mLabels.size()) {
                canvas.drawText(mLabels.get(i), left + barW / 2f, getHeight() - dp(8), mLabelPaint);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() != MotionEvent.ACTION_UP || mValues.isEmpty()) {
            return true;
        }
        int n = mValues.size();
        float padL = dp(8);
        float padR = dp(8);
        float w = getWidth() - padL - padR;
        float gap = dp(10);
        float barW = Math.max(dp(12), (w - gap * (n - 1)) / n);
        float x = event.getX();
        int index = (int) ((x - padL) / (barW + gap));
        if (index >= 0 && index < n) {
            if (mSelected == index) {
                mSelected = -1;
            } else {
                mSelected = index;
            }
            invalidate();
            if (mListener != null) {
                mListener.onColumnClick(mSelected);
            }
            performClick();
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float sp(float v) {
        return v * getResources().getDisplayMetrics().scaledDensity;
    }
}
