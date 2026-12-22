package com.goldainuclear.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

final class CandleChartView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<BiquoteClient.Bar> bars = new ArrayList<>();\n    private MarketSnapshot snapshot;

    CandleChartView(Context context) { super(context); setBackgroundColor(0xFF101C2B); }

    void setSnapshot(MarketSnapshot value) { snapshot = value; postInvalidate(); }\n\n    void setBars(List<BiquoteClient.Bar> value) {
        bars = value == null ? new ArrayList<>() : new ArrayList<>(value);
        postInvalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        paint.setColor(0xFF9AA9B8); paint.setTextSize(32f);
        if (bars.isEmpty()) {
            canvas.drawText("Waiting for verified XAUUSD candles…", 24f, h / 2f, paint);
            return;
        }
        int start = Math.max(0, bars.size() - 90);
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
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
            min = Math.min(min, b.low); max = Math.max(max, b.high);
        }
        if (max <= min) return;
        float top = 24f, bottom = h - 24f;
        float step = w / (bars.size() - start);
        float bodyWidth = Math.max(3f, step * 0.58f);
        for (int i = start; i < bars.size(); i++) {
            BiquoteClient.Bar b = bars.get(i);
            float x = (i - start + 0.5f) * step;
            float yHigh = bottom - (float)((b.high - min) / (max - min)) * (bottom - top);
            float yLow = bottom - (float)((b.low - min) / (max - min)) * (bottom - top);
            float yOpen = bottom - (float)((b.open - min) / (max - min)) * (bottom - top);
            float yClose = bottom - (float)((b.close - min) / (max - min)) * (bottom - top);
            boolean up = b.close >= b.open;
            paint.setColor(up ? 0xFF28C89A : 0xFFFF6577);
            paint.setStrokeWidth(2f);
            canvas.drawLine(x, yHigh, x, yLow, paint);
            float y1 = Math.min(yOpen, yClose), y2 = Math.max(yOpen, yClose);
            if (y2 - y1 < 2f) y2 = y1 + 2f;
            canvas.drawRect(x - bodyWidth / 2f, y1, x + bodyWidth / 2f, y2, paint);
        }
        paint.setColor(0xFF9AA9B8); paint.setTextSize(24f);
        canvas.drawText(String.format(java.util.Locale.US, "H %.2f   L %.2f", max, min), 18f, 30f, paint);
    }
}
