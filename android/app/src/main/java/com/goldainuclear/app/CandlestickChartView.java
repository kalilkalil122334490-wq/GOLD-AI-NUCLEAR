package com.goldainuclear.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import java.util.List;

/** Lightweight OHLC renderer; quote marker uses the exact snapshot quote shown above the chart. */
final class CandlestickChartView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<XausSpotFeed.Candle> candles;
    private double quotePrice = Double.NaN;
    private String timeframe = "M1";
    private final ScaleGestureDetector scaleDetector;
    private float zoom = 1f;
    private float lastTouchX;
    private int panOffset = 0;
    private boolean dragging = false;
    private final int up = 0xFF22C55E;
    private final int down = 0xFFEF5350;
    private final int grid = 0xFF26364A;
    private final int ink = 0xFFCBD5E1;

    CandlestickChartView(Context context) {
        super(context);
        setBackgroundColor(0xFF0B1422);
        setWillNotDraw(false);
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                zoom = Math.max(0.11f, Math.min(5.5f, zoom * detector.getScaleFactor()));
                clampPan();
                invalidate();
                return true;
            }
        });
        setFocusable(true);
    }

    private int visibleCount() {
        // Default shows 220 readable bars; zooming out can reveal up to 1,000 real provider candles.
        return Math.max(20, Math.min(1000, Math.round(220f / zoom)));
    }

    private void clampPan() {
        int size = candles == null ? 0 : candles.size();
        panOffset = Math.max(0, Math.min(Math.max(0, size - visibleCount()), panOffset));
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastTouchX = event.getX();
                dragging = true;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging && !scaleDetector.isInProgress() && candles != null && candles.size() > 1) {
                    float dx = event.getX() - lastTouchX;
                    float plotWidth = Math.max(1f, getWidth() - dp(82));
                    int step = Math.round(Math.abs(dx) / (plotWidth / visibleCount()));
                    if (step > 0) {
                        panOffset += dx > 0 ? step : -step;
                        clampPan();
                        lastTouchX = event.getX();
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                performClick();
                return true;
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private int dp(float value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }

    void setMarketData(List<XausSpotFeed.Candle> value, double lastPrice) {
        setMarketData(value, lastPrice, timeframe);
    }

    void setMarketData(List<XausSpotFeed.Candle> value, double lastPrice, String selectedTimeframe) {
        // Take a defensive copy: feed/database refreshes must never mutate a list
        // while Canvas is drawing it.
        candles = value == null ? java.util.Collections.emptyList()
            : new java.util.ArrayList<>(value);
        quotePrice = lastPrice;
        String nextTimeframe = selectedTimeframe == null ? "M1" : selectedTimeframe;
        if (!nextTimeframe.equals(timeframe)) {
            timeframe = nextTimeframe;
            panOffset = 0;
            zoom = 1f;
        }
        clampPan();
        requestLayout();
        postInvalidateOnAnimation();
    }

    void zoomIn() { zoom = Math.min(5.5f, zoom * 1.25f); clampPan(); invalidate(); }
    void zoomOut() { zoom = Math.max(0.11f, zoom / 1.25f); clampPan(); invalidate(); }
    void resetZoom() { zoom = 1f; panOffset = 0; clampPan(); invalidate(); }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        postInvalidateOnAnimation();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float left = 14f, right = w - 68f, top = 16f, bottom = h - 22f;
        if (right <= left || bottom <= top) return;

        paint.setStrokeWidth(1f);
        paint.setColor(grid);
        for (int i = 0; i <= 4; i++) {
            float y = top + (bottom - top) * i / 4f;
            canvas.drawLine(left, y, right, y, paint);
        }
        List<XausSpotFeed.Candle> drawCandles = candles;
        boolean provisional = drawCandles == null || drawCandles.isEmpty();
        if (provisional) {
            if (!Double.isNaN(quotePrice) && quotePrice > 0) {
                // Display a clearly labelled single quote marker until enough samples form bars.
                drawCandles = java.util.Collections.singletonList(
                    new XausSpotFeed.Candle(System.currentTimeMillis()/1000L,
                        quotePrice, quotePrice, quotePrice, quotePrice, 1));
            } else {
                paint.setColor(ink);
                paint.setTextSize(dp(14));
                canvas.drawText("لا توجد شموع محفوظة حالياً", left + 8f, (top + bottom) / 2f - dp(8), paint);
                paint.setTextSize(dp(11));
                canvas.drawText("تحقق من اتصال الإنترنت ومصدر بيانات الذهب", left + 8f, (top + bottom) / 2f + dp(16), paint);
                return;
            }
        }

        int count = Math.min(visibleCount(), drawCandles.size());
        int end = Math.max(count, drawCandles.size() - panOffset);
        int start = Math.max(0, end - count);
        count = end - start;
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (int i = start; i < end; i++) {
            XausSpotFeed.Candle c = drawCandles.get(i);
            min = Math.min(min, c.low);
            max = Math.max(max, c.high);
        }
        if (panOffset == 0 && !Double.isNaN(quotePrice) && quotePrice > 0) {
            min = Math.min(min, quotePrice);
            max = Math.max(max, quotePrice);
        }
        double span = Math.max(max - min, Math.max(max * 0.0005, 0.01));
        min -= span * 0.08;
        max += span * 0.08;
        final double low = min, range = max - min;
        for (int i = 0; i <= 4; i++) {
            double p = max - range * i / 4.0;
            paint.setColor(ink);
            paint.setTextSize(10f);
            canvas.drawText(String.format(java.util.Locale.US, "%.2f", p), right + 5f,
                top + (bottom - top) * i / 4f + 4f, paint);
        }

        float slot = (right - left) / count;
        float body = Math.max(dp(3), Math.min(dp(10), slot * 0.62f));
        paint.setColor(ink);
        paint.setTextSize(dp(10));
        canvas.drawText((provisional ? "سعر مباشر • بانتظار تكوّن الشمعة" : "شموع "+timeframe+" • "+count+" شمعة OHLC من المصدر"),
            left + 3f, top + dp(12), paint);
        for (int i = 0; i < count; i++) {
            XausSpotFeed.Candle c = drawCandles.get(start + i);
            float x = left + slot * (i + 0.5f);
            float yHigh = bottom - (float)((c.high - low) / range) * (bottom - top);
            float yLow = bottom - (float)((c.low - low) / range) * (bottom - top);
            float yOpen = bottom - (float)((c.open - low) / range) * (bottom - top);
            float yClose = bottom - (float)((c.close - low) / range) * (bottom - top);
            paint.setColor(c.close >= c.open ? up : down);
            paint.setStrokeWidth(1.3f);
            if (Math.abs(yHigh-yLow) < dp(2)) {
                canvas.drawLine(x, yHigh-dp(1), x, yLow+dp(1), paint);
            } else {
                canvas.drawLine(x, yHigh, x, yLow, paint);
            }
            float y1 = Math.min(yOpen, yClose), y2 = Math.max(yOpen, yClose);
            if (y2 - y1 < dp(3)) {
                // A zero-height Canvas line can be invisible with the default BUTT cap.
                // Draw a minimum-height body so flat/low-volatility sampled candles remain visible.
                float mid=(y1+y2)/2f;
                float half=Math.max(dp(2),body)/2f;
                canvas.drawRect(new RectF(x-body/2f,mid-half,x+body/2f,mid+half),paint);
            } else {
                canvas.drawRect(new RectF(x - body / 2f, y1, x + body / 2f, y2), paint);
            }
        }

        // Mark the nearest confirmed local swing support/resistance from visible OHLC only.
        if (!Double.isNaN(quotePrice) && quotePrice > 0 && count >= 7) {
            double support = Double.NaN, resistance = Double.NaN;
            for (int i = start + 2; i < end - 2; i++) {
                XausSpotFeed.Candle p = drawCandles.get(i);
                boolean pivotLow = true, pivotHigh = true;
                for (int j = i - 2; j <= i + 2; j++) {
                    if (j == i) continue;
                    XausSpotFeed.Candle q = drawCandles.get(j);
                    if (q.low <= p.low) pivotLow = false;
                    if (q.high >= p.high) pivotHigh = false;
                }
                if (pivotLow && p.low < quotePrice &&
                    (Double.isNaN(support) || p.low > support)) support = p.low;
                if (pivotHigh && p.high > quotePrice &&
                    (Double.isNaN(resistance) || p.high < resistance)) resistance = p.high;
            }
            paint.setStrokeWidth(1.2f);
            paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{3f,5f},0));
            paint.setTextSize(10f);
            if (!Double.isNaN(resistance)) {
                float y = bottom - (float)((resistance - low) / range) * (bottom - top);
                paint.setColor(0xFFE05252);
                canvas.drawLine(left, y, right, y, paint);
                canvas.drawText(String.format(java.util.Locale.US, "R %.2f", resistance),
                    left + 4f, Math.max(top + 10f, y - 3f), paint);
            }
            if (!Double.isNaN(support)) {
                float y = bottom - (float)((support - low) / range) * (bottom - top);
                paint.setColor(0xFF15966A);
                canvas.drawLine(left, y, right, y, paint);
                canvas.drawText(String.format(java.util.Locale.US, "S %.2f", support),
                    left + 4f, Math.min(bottom - 3f, y - 3f), paint);
            }
            paint.setPathEffect(null);

            // Confirmed swing trendlines: each pivot has two bars on its right.
            int lowA=-1, lowB=-1, highA=-1, highB=-1;
            for (int i=start+2;i<end-2;i++) {
                XausSpotFeed.Candle p=drawCandles.get(i);
                boolean pl=true, ph=true;
                for(int j=i-2;j<=i+2;j++) if(j!=i) {
                    XausSpotFeed.Candle q=drawCandles.get(j);
                    if(q.low<=p.low) pl=false;
                    if(q.high>=p.high) ph=false;
                }
                if(pl){lowA=lowB;lowB=i;}
                if(ph){highA=highB;highB=i;}
            }
            paint.setPathEffect(null);
            paint.setStrokeWidth(2f);
            if(lowA>=start && lowB>lowA) {
                XausSpotFeed.Candle a=drawCandles.get(lowA), b=drawCandles.get(lowB);
                if(b.low>a.low) {
                    float x1=left+slot*(lowA-start+0.5f), x2=left+slot*(lowB-start+0.5f);
                    float y1=bottom-(float)((a.low-low)/range)*(bottom-top);
                    float y2=bottom-(float)((b.low-low)/range)*(bottom-top);
                    float slope=(y2-y1)/Math.max(1f,x2-x1);
                    paint.setColor(0xFF2475C7);
                    canvas.drawLine(x1,y1,right,y2+slope*(right-x2),paint);
                    paint.setTextSize(10f);
                    canvas.drawText("اتجاه صاعد",Math.min(right-62,x2+4),Math.max(top+12,y2-5),paint);
                }
            }
            if(highA>=start && highB>highA) {
                XausSpotFeed.Candle a=drawCandles.get(highA), b=drawCandles.get(highB);
                if(b.high<a.high) {
                    float x1=left+slot*(highA-start+0.5f), x2=left+slot*(highB-start+0.5f);
                    float y1=bottom-(float)((a.high-low)/range)*(bottom-top);
                    float y2=bottom-(float)((b.high-low)/range)*(bottom-top);
                    float slope=(y2-y1)/Math.max(1f,x2-x1);
                    paint.setColor(0xFFB06A22);
                    canvas.drawLine(x1,y1,right,y2+slope*(right-x2),paint);
                    paint.setTextSize(10f);
                    canvas.drawText("اتجاه هابط",Math.min(right-62,x2+4),Math.max(top+12,y2-5),paint);
                }
            }

            // Fibonacci retracement levels from the latest confirmed visible swing.
            int lastPivotLow=-1, lastPivotHigh=-1;
            for(int i=start+2;i<end-2;i++) {
                XausSpotFeed.Candle p=drawCandles.get(i);
                boolean pl=true, ph=true;
                for(int j=i-2;j<=i+2;j++) if(j!=i) {
                    XausSpotFeed.Candle q=drawCandles.get(j);
                    if(q.low<=p.low) pl=false;
                    if(q.high>=p.high) ph=false;
                }
                if(pl) lastPivotLow=i;
                if(ph) lastPivotHigh=i;
            }
            double swingLow=Double.NaN, swingHigh=Double.NaN;
            if(lastPivotLow>=start && lastPivotHigh>lastPivotLow) {
                swingLow=drawCandles.get(lastPivotLow).low;
                swingHigh=drawCandles.get(lastPivotHigh).high;
            } else if(lastPivotHigh>=start && lastPivotLow>lastPivotHigh) {
                swingHigh=drawCandles.get(lastPivotHigh).high;
                swingLow=drawCandles.get(lastPivotLow).low;
            }
            if(!Double.isNaN(swingLow)&&!Double.isNaN(swingHigh)&&swingHigh>swingLow) {
                double swing=swingHigh-swingLow;
                double[] levels={0.236,0.382,0.500,0.618,0.786};
                paint.setColor(0xFF9A7B35);
                paint.setStrokeWidth(1f);
                paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{2f,4f},0));
                paint.setTextSize(9f);
                for(double level:levels) {
                    double fibPrice=lastPivotLow<lastPivotHigh
                        ? swingHigh-swing*level : swingLow+swing*level;
                    float y=bottom-(float)((fibPrice-low)/range)*(bottom-top);
                    if(y>=top && y<=bottom) {
                        canvas.drawLine(left,y,right,y,paint);
                        canvas.drawText(String.format(java.util.Locale.US,"F %.1f%% %.2f",level*100,fibPrice),
                            left+4f,Math.max(top+9f,Math.min(bottom-2f,y-3f)),paint);
                    }
                }
                // Fibonacci extensions project beyond the confirmed swing endpoint.
                double[] extensions={1.272,1.618,2.000,2.618};
                for(double ext:extensions) {
                    double projected=lastPivotLow<lastPivotHigh
                        ? swingLow+swing*ext : swingHigh-swing*ext;
                    float ey=bottom-(float)((projected-low)/range)*(bottom-top);
                    if(ey>=top && ey<=bottom) {
                        paint.setColor(0xFFB58A42);
                        canvas.drawLine(left,ey,right,ey,paint);
                        canvas.drawText(String.format(java.util.Locale.US,"EXT %.3f %.2f",ext,projected),
                            left+4f,Math.max(top+9f,Math.min(bottom-2f,ey-3f)),paint);
                    }
                }
                paint.setPathEffect(null);
            }

            // Pattern labels are only shown when enough quote samples formed each bar.
            for(int i=Math.max(start+1,end-18);i<end;i++) {
                XausSpotFeed.Candle p=drawCandles.get(i);
                XausSpotFeed.Candle prev=drawCandles.get(i-1);
                if(!p.fullOhlc && !prev.fullOhlc && (p.samples<4 || prev.samples<4)) continue;
                double bodySize=Math.abs(p.close-p.open), r=p.high-p.low;
                if(r<=0) continue;
                double upper=p.high-Math.max(p.open,p.close);
                double lower=Math.min(p.open,p.close)-p.low;
                String pattern=null; int color=ink;
                if(bodySize<=r*0.10){pattern="دوجي";color=0xFF7B61A8;}
                else if(lower>=bodySize*2.0 && upper<=bodySize){pattern="مطرقة";color=up;}
                else if(upper>=bodySize*2.0 && lower<=bodySize){pattern="شهاب";color=down;}
                else if(prev.close<prev.open && p.close>p.open && p.open<=prev.close && p.close>=prev.open){pattern="ابتلاع صاعد";color=up;}
                else if(prev.close>prev.open && p.close<p.open && p.open>=prev.close && p.close<=prev.open){pattern="ابتلاع هابط";color=down;}
                if(pattern!=null) {
                    float x=left+slot*(i-start+0.5f);
                    float y=bottom-(float)((p.high-low)/range)*(bottom-top)-dp(5);
                    paint.setColor(color);paint.setTextSize(9f);
                    canvas.drawText(pattern,Math.max(left,Math.min(right-52,x-18)),Math.max(top+10,y),paint);
                }
            }
        }

        // Overlay standard EMA 20/50/200 using the full available history for stable values.
        drawMovingAverages(canvas, drawCandles, start, end, left, right, top, bottom, low, range);
        drawConsolidationZone(canvas, drawCandles, start, end, left, right, top, bottom, low, range);

        if (panOffset == 0 && !Double.isNaN(quotePrice) && quotePrice > 0) {
            float yQuote = bottom - (float)((quotePrice - low) / range) * (bottom - top);
            paint.setColor(0xFF2475C7);
            paint.setStrokeWidth(1.5f);
            paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{5f,4f},0));
            canvas.drawLine(left, yQuote, right, yQuote, paint);
            paint.setPathEffect(null);
            paint.setTextSize(10f);
            canvas.drawText(String.format(java.util.Locale.US, "SPOT %.2f", quotePrice),
                left + 4f, Math.max(top + 11f, yQuote - 5f), paint);
        }
    }

    private void drawMovingAverages(Canvas canvas, List<XausSpotFeed.Candle> data,
            int start, int end, float left, float right, float top, float bottom,
            double minPrice, double priceRange) {
        int[] periods = {20, 50, 200};
        int[] colors = {0xFFFFD166, 0xFF38BDF8, 0xFFC084FC};
        for (int k = 0; k < periods.length; k++) {
            int period = periods[k];
            if (end - start < 3 || data.size() < period) continue;
            double alpha = 2.0 / (period + 1.0);
            double ema = data.get(0).close;
            android.graphics.Path path = new android.graphics.Path();
            boolean begun = false;
            float slot = (right - left) / Math.max(1, end - start);
            for (int i = 1; i < end; i++) {
                ema = data.get(i).close * alpha + ema * (1.0 - alpha);
                if (i < start) continue;
                float x = left + slot * (i - start + 0.5f);
                float y = bottom - (float)((ema - minPrice) / priceRange) * (bottom - top);
                if (!begun) { path.moveTo(x, y); begun = true; }
                else path.lineTo(x, y);
            }
            if (begun) {
                paint.setColor(colors[k]);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.4f));
                paint.setPathEffect(null);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
        paint.setTextSize(dp(9));
        paint.setColor(0xFFFFD166); canvas.drawText("EMA20", left + dp(4), bottom - dp(7), paint);
        paint.setColor(0xFF38BDF8); canvas.drawText("EMA50", left + dp(48), bottom - dp(7), paint);
        paint.setColor(0xFFC084FC); canvas.drawText("EMA200", left + dp(92), bottom - dp(7), paint);
    }

    private void drawConsolidationZone(Canvas canvas, List<XausSpotFeed.Candle> data,
            int start, int end, float left, float right, float top, float bottom,
            double minPrice, double priceRange) {
        int n = end - start;
        if (n < 20) return;
        int first = end - 20;
        double zoneHigh = -Double.MAX_VALUE, zoneLow = Double.MAX_VALUE, atrSum = 0;
        for (int i = first; i < end; i++) {
            XausSpotFeed.Candle candle = data.get(i);
            zoneHigh = Math.max(zoneHigh, candle.high);
            zoneLow = Math.min(zoneLow, candle.low);
            atrSum += candle.high - candle.low;
        }
        double averageRange = atrSum / 20.0;
        // Only label a compact 20-bar range as consolidation; avoid drawing a box on broad trends.
        if (zoneHigh - zoneLow > averageRange * 3.2) return;
        float slot = (right - left) / n;
        float x1 = left + slot * (first - start);
        float x2 = right;
        float y1 = bottom - (float)((zoneHigh - minPrice) / priceRange) * (bottom - top);
        float y2 = bottom - (float)((zoneLow - minPrice) / priceRange) * (bottom - top);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x2638BDF8);
        canvas.drawRect(new RectF(x1, y1, x2, y2), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        paint.setColor(0xFF38BDF8);
        canvas.drawRect(new RectF(x1, y1, x2, y2), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(dp(9));
        canvas.drawText("منطقة تماسك", x1 + dp(3), Math.max(top + dp(10), y1 - dp(3)), paint);
    }
}
