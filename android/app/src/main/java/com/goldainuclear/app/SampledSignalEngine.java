package com.goldainuclear.app;

import java.util.List;

/** Conservative deterministic consensus over observed XAUS spot samples. */
final class SampledSignalEngine {
    static final class Result {
        final String direction, detail;
        final double confidence, entry, stop, target1, target2;
        Result(String direction, String detail, double confidence, double entry,
               double stop, double target1, double target2) {
            this.direction=direction; this.detail=detail; this.confidence=confidence;
            this.entry=entry; this.stop=stop; this.target1=target1; this.target2=target2;
        }
    }

    static Result consensus(List<XausSpotFeed.Candle> m1,
                            List<XausSpotFeed.Candle> m5,
                            List<XausSpotFeed.Candle> m15,
                            double livePrice, long quoteTime) {
        long now = System.currentTimeMillis()/1000L;
        if (quoteTime <= 0 || now-quoteTime > 120 || quoteTime > now)
            return waitFor("سعر الذهب غير حديث؛ أوقفنا التوصية.");
        Frame a=frame(m1,60,now,2), b=frame(m5,300,now,1), c=frame(m15,900,now,2);
        if (!a.ready || !b.ready || !c.ready)
            return waitFor("نجمع عينات السعر الحقيقية. نحتاج 35 شمعة مكتملة على M1 وM5 وM15 قبل قرار متعدد الأطر.");
        if (a.direction==0 || b.direction==0 || c.direction==0 || a.direction!=b.direction || b.direction!=c.direction)
            return waitFor("اتجاهات M1 وM5 وM15 غير متفقة؛ لا توجد توصية.");
        double score=Math.min(a.score,Math.min(b.score,c.score));
        if (score < 0.70) return waitFor("قوة توافق الأطر أقل من 70%؛ الانتظار أكثر أماناً.");
        double entry=livePrice;
        double risk=Math.max(c.atr*1.5, entry*0.0008);
        if (!finite(entry) || entry<=0 || !finite(risk) || risk<=0) return waitFor("تعذر حساب مستويات المخاطرة.");
        if (a.direction>0)
            return new Result("BUY","توافق اتجاهي M1 + M5 + M15؛ مستويات إرشادية من ATR لعينات السعر.",score,entry,entry-risk,entry+risk,entry+2*risk);
        return new Result("SELL","توافق اتجاهي M1 + M5 + M15؛ مستويات إرشادية من ATR لعينات السعر.",score,entry,entry+risk,entry-risk,entry-2*risk);
    }

    private static Result waitFor(String reason) {
        return new Result("WAIT",reason,0,0,0,0,0);
    }

    private static final class Frame {
        boolean ready; int direction; double score, atr;
    }

    private static Frame frame(List<XausSpotFeed.Candle> data, long seconds, long now, int minSamples) {
        Frame out=new Frame();
        if(data==null || data.size()<35) return out;
        // Exclude the newest forming bucket: signals may only use completed bars.
        int n=data.size()-1;
        if (n < 35) return out;
        List<XausSpotFeed.Candle> closed=data.subList(0,n);
        for(int i=n-35;i<n;i++) {
            XausSpotFeed.Candle x=closed.get(i);
            if (!finite(x.open)||!finite(x.high)||!finite(x.low)||!finite(x.close) ||
                x.low<=0 || x.high<x.low || x.open<x.low || x.open>x.high ||
                x.close<x.low || x.close>x.high || x.samples<minSamples) return out;
            if(i>n-8 && closed.get(i).timestamp-closed.get(i-1).timestamp>seconds*2) return out;
        }
        XausSpotFeed.Candle last=closed.get(n-1);
        if(now-last.timestamp>seconds*2 || last.timestamp>now) return out;
        double[] closes=new double[n];
        for(int i=0;i<n;i++) closes[i]=closed.get(i).close;
        double fast=ema(closes,9), slow=ema(closes,21), rsi=rsi(closes,14), atr=atr(closed,14);
        if(!finite(fast)||!finite(slow)||!finite(rsi)||!finite(atr)||atr<=0) return out;
        double longScore=0, shortScore=0;
        if(fast>slow) longScore+=0.35; else if(fast<slow) shortScore+=0.35;
        if(last.close>fast) longScore+=0.20; else if(last.close<fast) shortScore+=0.20;
        if(rsi>=52 && rsi<=68) longScore+=0.25;
        else if(rsi>=32 && rsi<=48) shortScore+=0.25;
        double range=last.high-last.low;
        if(range>0 && last.close>=last.low+0.75*range) longScore+=0.10;
        else if(range>0 && last.close<=last.low+0.25*range) shortScore+=0.10;
        if(Math.abs(longScore-shortScore)<0.25) return out;
        out.direction=longScore>shortScore?1:-1;
        out.score=Math.max(longScore,shortScore);
        out.atr=atr; out.ready=true;
        return out;
    }

    private static double ema(double[] x,int p) {
        if(x.length<p) return Double.NaN;
        double v=0; for(int i=0;i<p;i++) v+=x[i]; v/=p;
        double alpha=2.0/(p+1);
        for(int i=p;i<x.length;i++) v=alpha*x[i]+(1-alpha)*v;
        return v;
    }
    private static double rsi(double[] x,int p) {
        if(x.length<p+1) return Double.NaN;
        double g=0,l=0;
        for(int i=1;i<=p;i++){double d=x[i]-x[i-1];g+=Math.max(d,0);l+=Math.max(-d,0);}
        g/=p;l/=p;
        for(int i=p+1;i<x.length;i++){double d=x[i]-x[i-1];g=(g*(p-1)+Math.max(d,0))/p;l=(l*(p-1)+Math.max(-d,0))/p;}
        if(l==0) return g>0?100:50;
        return 100-(100/(1+g/l));
    }
    private static double atr(List<XausSpotFeed.Candle> x,int p) {
        if(x.size()<p+1) return Double.NaN;
        double v=0;
        for(int i=1;i<=p;i++){XausSpotFeed.Candle c=x.get(i),q=x.get(i-1);v+=Math.max(c.high-c.low,Math.max(Math.abs(c.high-q.close),Math.abs(c.low-q.close)));}
        v/=p;
        for(int i=p+1;i<x.size();i++){XausSpotFeed.Candle c=x.get(i),q=x.get(i-1);double tr=Math.max(c.high-c.low,Math.max(Math.abs(c.high-q.close),Math.abs(c.low-q.close)));v=((p-1)*v+tr)/p;}
        return v;
    }
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    private SampledSignalEngine(){}
}
