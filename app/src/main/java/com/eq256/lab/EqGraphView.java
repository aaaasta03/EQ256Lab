package com.eq256.lab;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

final class EqGraphView extends View {
    interface OnBandChangedListener { void onBandChanged(int index, float gainDb, boolean finished); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float[] gains = new float[Eq256Engine.BAND_COUNT];
    private int selected = 127;
    private OnBandChangedListener listener;
    private final float density;
    private float topPad;
    private float bottomPad;

    EqGraphView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        topPad = 16f * density;
        bottomPad = 34f * density;
        setMinimumHeight((int) (220f * density));
    }

    void setListener(OnBandChangedListener listener) { this.listener = listener; }
    void setValues(float[] values) {
        if (values != null && values.length == Eq256Engine.BAND_COUNT) gains = values.clone();
        invalidate();
    }
    int getSelectedIndex() { return selected; }
    void setSelectedIndex(int index) { selected = Math.max(0, Math.min(Eq256Engine.BAND_COUNT - 1, index)); invalidate(); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float graphBottom = h - bottomPad;
        float graphTop = topPad;
        float center = (graphTop + graphBottom) / 2f;
        float graphHeight = graphBottom - graphTop;

        canvas.drawColor(0xFF10151D);
        paint.setColor(0xFF263241);
        paint.setStrokeWidth(1f * density);
        for (int db = -12; db <= 12; db += 6) {
            float y = center - (db / 12f) * (graphHeight * 0.46f);
            canvas.drawLine(0, y, w, y, paint);
        }
        paint.setColor(0xFF97A6B8);
        paint.setTextSize(10f * density);
        canvas.drawText("+12", 4f * density, graphTop + 10f * density, paint);
        canvas.drawText("0", 4f * density, center - 4f * density, paint);
        canvas.drawText("-12 dB", 4f * density, graphBottom - 3f * density, paint);

        float col = w / Eq256Engine.BAND_COUNT;
        float barW = Math.max(1f, col * 0.72f);
        for (int i = 0; i < Eq256Engine.BAND_COUNT; i++) {
            float value = EqPrefs.clamp(gains[i], -12f, 12f);
            float y = center - (value / 12f) * (graphHeight * 0.46f);
            float x = i * col + (col - barW) / 2f;
            paint.setColor(i == selected ? 0xFFFFFFFF : (value >= 0f ? 0xFF54D6B0 : 0xFF64A5F8));
            RectF bar = new RectF(x, Math.min(center, y), x + barW, Math.max(center, y));
            canvas.drawRect(bar, paint);
        }

        paint.setColor(0xFFB8C4D2);
        paint.setTextSize(10f * density);
        String[] labels = {"20", "100", "1k", "10k", "20k Hz"};
        float[] positions = {0f, 0.233f, 0.5f, 0.833f, 0.99f};
        for (int i = 0; i < labels.length; i++) {
            float x = Math.max(2f * density, Math.min(w - 44f * density, w * positions[i]));
            canvas.drawText(labels[i], x, h - 8f * density, paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN || event.getAction() == MotionEvent.ACTION_MOVE) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float x = Math.max(0f, Math.min(getWidth() - 1f, event.getX()));
            selected = Math.min(Eq256Engine.BAND_COUNT - 1,
                    Math.max(0, (int) (x / Math.max(1f, getWidth()) * Eq256Engine.BAND_COUNT)));
            float graphTop = topPad;
            float graphBottom = getHeight() - bottomPad;
            float center = (graphTop + graphBottom) / 2f;
            float normalized = (center - event.getY()) / ((graphBottom - graphTop) * 0.46f);
            float gain = EqPrefs.clamp(normalized * 12f, -12f, 12f);
            gains[selected] = gain;
            invalidate();
            if (listener != null) listener.onBandChanged(selected, gain, event.getAction() == MotionEvent.ACTION_UP);
            return true;
        }
        if (event.getAction() == MotionEvent.ACTION_UP) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            performClick();
            return true;
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
}
