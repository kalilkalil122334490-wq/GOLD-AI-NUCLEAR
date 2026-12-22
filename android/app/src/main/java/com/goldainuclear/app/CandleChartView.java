package com.goldainuclear.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

final class CandleChartView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<BiquoteClient.Bar> bars = new ArrayList<>();
    private MarketSnapshot snapshot;

    CandleChartView(Context context) {
        super(context);
        setBackgroundColor(0xFF101C2B);
    }

    void setSnapshot(MarketSnapshot value) {
        snapshot = value;
        postInvalidate();
    }

    void setBars(List<BiquoteClient.Bar> value) {
        bars = value == null ? new ArrayList<>() : new ArrayList<>(value);
        postInvalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        paint.setColor(0xFF9AA9B8);
        paint.setTextSize(28f);
        if (bars.isEmpty()) {
            canvas.drawText("Waiting for verified XAUUSD candles…", 18f, h / 2f, paint);
            return;
        }

        int start = Math.max(0, bars.size() - 90);
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (int i = start; i < bars.size(); i++) {
            BiquoteClient.Bar b = bars.get(i);
            min = Math.min(min, b.low);
            max = Math.max(max, b.high);
        }
        if (max <= min) return;
        float top = 28f, bottom = h - 24f;
        float step = w / (bars.size() - start);
        float bodyWidth = Math.max(3f, step * 0.58f);

        if (snapshot != null) {
            drawLevel(canvas, snapshot.resistance, min, max, top, bottom, 0xFFFF6577, "R");
            drawLevel(canvas, snapshot.support, min, max, top, bottom, 0xFF28C89A, "S");
            double span = max - min;
            drawLevel(canvas, max - span * 0.382, min, max, top, bottom, 0xFF7D8FA5, "38.2");
            drawLevel(canvas, max - span * 0.500, min, max, top, bottom, 0xFF7D8FA5, "50");
            drawLevel(canvas, max - span * 0.618, min, max, top, bottom, 0xFF7D8FA5, "61.8");
        }

        for (int i = start; i < bars.size(); i++) {
            BiquoteClient.Bar b = bars.get(i);
            float x = (i - start + 0.5f) * step;
            float yHigh = bottom - (float)((b.high - min) / (max - min)) * (bottom - top);
            float yLow = bottom - (float)((b.low - min) / (max - min)) * (bottom - top);
            float yOpen = bottom - (float)((b.open - min) / (max - min)) * (bottom - top);
            float yClose = bottom - (float)((b.close - min) / (max - min)) * (bottom - top);
            paint.setColor(b.close >= b.open ? 0xFF28C89A : 0xFFFF6577);
            paint.setStrokeWidth(2f);
            canvas.drawLine(x, yHigh, x, yLow, paint);
            float y1 = Math.min(yOpen, yClose), y2 = Math.max(yOpen, yClose);
            if (y2 - y1 < 2f) y2 = y1 + 2f;
            canvas.drawRect(x - bodyWidth / 2f, y1, x + bodyWidth / 2f, y2, paint);
        }
        paint.setColor(0xFF9AA9B8);
        paint.setTextSize(22f);
        canvas.drawText(String.format(java.util.Locale.US, "H %.2f   L %.2f", max, min), 12f, 24f, paint);
    }

    private void drawLevel(Canvas canvas, double value, double min, double max,
                           float top, float bottom, int color, String label) {
        if (value < min || value > max || max <= min) return;
        float y = bottom - (float)((value - min) / (max - min)) * (bottom - top);
        paint.setColor(color);
        paint.setStrokeWidth(1.5f);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(0, y, getWidth(), y, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(18f);
        canvas.drawText(label + " " + String.format(java.util.Locale.US, "%.2f", value), 10f, y - 4f, paint);
    }
}
