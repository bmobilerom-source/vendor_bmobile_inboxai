/*
 * Copyright (C) 2026 BMobile
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 */
package com.bmobile.inboxai.ui.journal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import com.bmobile.inboxai.R;

import java.util.ArrayList;
import java.util.List;

/** Area line chart for 30-day journal trends. */
public final class LineChartView extends View {

    private final Paint mLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mAxisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Float> mValues = new ArrayList<>();

    public LineChartView(Context context) {
        super(context);
        init();
    }

    public LineChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        int primary = resolveColor(R.color.inbox_journal_primary, 0xFF6750A4);
        mLinePaint.setColor(primary);
        mLinePaint.setStyle(Paint.Style.STROKE);
        mLinePaint.setStrokeWidth(dp(3));
        mFillPaint.setColor((primary & 0x00FFFFFF) | 0x66000000);
        mFillPaint.setStyle(Paint.Style.FILL);
        mAxisPaint.setColor(resolveColor(R.color.inbox_journal_axis, 0x3349454F));
        mAxisPaint.setStrokeWidth(dp(1));
        setMinimumHeight((int) dp(160));
        setContentDescription("Trend chart");
    }

    private int resolveColor(int resId, int fallback) {
        try {
            return getContext().getColor(resId);
        } catch (Exception e) {
            return fallback;
        }
    }

    public void setData(List<Float> values) {
        mValues.clear();
        if (values != null) {
            mValues.addAll(values);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int n = mValues.size();
        if (n < 2) {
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
        float padB = dp(16);
        float w = getWidth() - padL - padR;
        float h = getHeight() - padT - padB;
        canvas.drawLine(padL, padT + h, padL + w, padT + h, mAxisPaint);
        Path line = new Path();
        Path area = new Path();
        for (int i = 0; i < n; i++) {
            float v = mValues.get(i) == null ? 0f : mValues.get(i);
            float x = padL + (w * i / (n - 1f));
            float y = padT + h - (h * (v / max));
            if (i == 0) {
                line.moveTo(x, y);
                area.moveTo(x, padT + h);
                area.lineTo(x, y);
            } else {
                line.lineTo(x, y);
                area.lineTo(x, y);
            }
            if (i == n - 1) {
                area.lineTo(x, padT + h);
                area.close();
            }
        }
        canvas.drawPath(area, mFillPaint);
        canvas.drawPath(line, mLinePaint);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
