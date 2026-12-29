package com.goldainuclear.app;

import java.util.List;

/** Conservative multi-timeframe consensus over provider OHLC bars with strict completeness and continuity checks. */
final class SampledSignalEngine {
    private static final int REQUIRED_BARS = 35;

    static final class Result {
        final String direction, detail, diagnostics, candidateDirection;
        final double confidence, entry, stop, target1, target2, target3, target4, target5, target6;
        Result(String direction, String detail, String diagnostics, double confidence,
               double entry, double stop, double target1, double target2) {
            this(direction,detail,diagnostics,confidence,entry,stop,target1,target2,
                 ("BUY".equals(direction)||"SELL".equals(direction))?direction:null);
        }
        Result(String direction,String detail,String diagnostics,double confidence,
               double entry,double stop,double target1,double target2,String candidateDirection) {
            this.direction=direction;this.detail=detail;this.diagnostics=diagnostics;
            this.confidence=confidence;this.entry=entry;this.stop=stop;
            this.target1=target1;this.target2=target2;
            String side=("BUY".equals(direction)||"SELL".equals(direction))?direction:candidateDirection;
            double step=target2>0?Math.abs(target2-target1):Math.abs(target1-entry);
            double base=target2>0?target2:target1;
            this.target3=step>0?base+("BUY".equals(side)?step:-step):0;
            this.target4=step>0?base+("BUY".equals(side)?2*step:-2*step):0;
            this.target5=step>0?base+("BUY".equals(side)?3*step:-3*step):0;
            this.target6=step>0?base+("BUY".equals(side)?4*step:-4*step):0;
            this.candidateDirection=candidateDirection;
        }
    }

    // Background workers that have no access to the app's local outcome journal
    // must fail closed: zero verified outcomes means WAIT, never a guessed probability.
    static Result consensus(List<XausSpotFeed.Candle> m1,
                            List<XausSpotFeed.Candle> m5,
                            List<XausSpotFeed.Candle> m15,
                            List<XausSpotFeed.Candle> m30,
                            List<XausSpotFeed.Candle> h1,
                            List<XausSpotFeed.Candle> h4,
                            List<XausSpotFeed.Candle> d1,
                            double livePrice, long quoteTime) {
        return consensus(m1,m5,m15,m30,h1,h4,d1,livePrice,quoteTime,0,0);
    }

    static Result consensus(List<XausSpotFeed.Candle> m1,
                            List<XausSpotFeed.Candle> m5,
                            List<XausSpotFeed.Candle> m15,
                            List<XausSpotFeed.Candle> m30,
                            List<XausSpotFeed.Candle> h1,
                            List<XausSpotFeed.Candle> h4,
                            List<XausSpotFeed.Candle> d1,
                            double livePrice, long quoteTime, int historicalWins, int historicalLosses) {
        long now=System.currentTimeMillis()/1000L;
        Frame a=frame(m1,60,now,2), b=frame(m5,300,now,1), c=frame(m15,900,now,2);
        String diagnostic="شموع OHLC مكتملة متتالية: M1 "+a.validBars+"/35 • M5 "+b.validBars+
            "/35 • M15 "+c.validBars+"/35";
        if (quoteTime<=0 || now-quoteTime>120 || quoteTime>now)
            return waitFor("سعر Biquote غير حديث أو توقيته غير صالح؛ أوقفنا التوصية.",diagnostic);
        if (!a.ready || !b.ready || !c.ready) {
            String reason="سبب الانتظار: "+(!a.ready?"M1: "+a.reason+"؛ ":"")+
                (!b.ready?"M5: "+b.reason+"؛ ":"")+
                (!c.ready?"M15: "+c.reason:"");
            return waitFor(reason,diagnostic);
        }
        if(a.direction==0 || b.direction==0 || c.direction==0 ||
           a.direction!=b.direction || b.direction!=c.direction)
            return waitFor("اتجاهات M1 وM5 وM15 غير متفقة؛ لا توجد توصية.",diagnostic);
        double score=Math.min(a.score,Math.min(b.score,c.score));
        if(score<0.70) return waitFor("قوة توافق الأطر أقل من 70%؛ الانتظار أكثر أماناً.",diagnostic);
        double entry=livePrice;
        double risk=Math.max(c.atr*1.5,entry*0.0008);
        if(!finite(entry)||entry<=0||!finite(risk)||risk<=0)
            return waitFor("تعذر حساب مستويات المخاطرة بصورة سليمة.",diagnostic);
        AnalystCouncil.Result council=AnalystCouncil.review(m1,m5,m15,m30,h1,h4,d1);
        String councilText=council.report;
        if(!council.direction.equals(a.direction>0?"BUY":"SELL"))
            return waitFor("محرك M1/M5/M15 متفق، لكن مجلس المحللين لم يؤكد الاتجاه عبر الأطر السبعة M1/M5/M15/M30/H1/H4/D1؛ لا دخول.",diagnostic+"\n"+councilText);
        TradeWinProbabilityGate.Result probability=TradeWinProbabilityGate.evaluate(historicalWins,historicalLosses);
        if(!probability.eligible) {
            String candidate=a.direction>0?"BUY":"SELL";
            double candidateStop=a.direction>0?entry-risk:entry+risk;
            double candidateTarget=a.direction>0?entry+risk:entry-risk;
            return waitForCandidate(candidate,
                "بوابة نجاح 80%: WAIT. نجمع نتائج مرشحة دون عرضها كتوصيات. النتائج المؤهلة "+
                probability.samples+"، نسبة الفوز "+probability.winRateText+
                "، الحد الأدنى لفاصل الثقة 95% "+probability.lowerBoundText+".",
                diagnostic+"\n"+councilText,entry,candidateStop,candidateTarget);
        }
        String probabilityText="\nاحتمال الفوز التاريخي للاستراتيجية: "+probability.winRateText+
            " • الحد الأدنى لفاصل الثقة 95%: "+probability.lowerBoundText+
            " • العينة: "+probability.samples+" صفقة مكتملة (TP1 قبل SL). هذه إحصاءات تاريخية وليست ضماناً.";
        if(a.direction>0)
            return new Result("BUY","توافق اتجاهي M1 + M5 + M15، مع إجماع مجلس المحللين."+probabilityText+" المستويات إرشادية من OHLC.",diagnostic+"\n"+councilText,score,entry,entry-risk,entry+risk,entry+2*risk);
        return new Result("SELL","توافق اتجاهي M1 + M5 + M15، مع إجماع مجلس المحللين."+probabilityText+" المستويات إرشادية من ATR.",diagnostic+"\n"+councilText,score,entry,entry+risk,entry-risk,entry-2*risk);
    }

    private static Result waitFor(String reason,String diagnostics) {
        return new Result("WAIT",reason,diagnostics,0,0,0,0,0);
    }
    private static Result waitForCandidate(String candidate,String reason,String diagnostics,
                                           double entry,double stop,double target) {
        return new Result("WAIT",reason,diagnostics,0,entry,stop,target,0,candidate);
    }

    private static final class Frame {
        boolean ready;
        int direction, validBars;
        double score, atr;
        String reason="بيانات غير كافية";
    }

    private static Frame frame(List<XausSpotFeed.Candle> data,long seconds,long now,int minSamples) {
        Frame out=new Frame();
        if(data==null || data.isEmpty()) return out;
        // The newest bucket may still be forming; never use it for a signal.
        int n=data.size()-1;
        if(n<=0) return out;
        List<XausSpotFeed.Candle> closed=data.subList(0,n);
        int run=0;
        long expectedPrevious=-1;
        for(int i=n-1;i>=0;i--) {
            XausSpotFeed.Candle x=closed.get(i);
            if(!validCandle(x,minSamples)) break;
            if(expectedPrevious!=-1 && expectedPrevious-x.timestamp!=seconds) break;
            run++;
            expectedPrevious=x.timestamp;
            if(run>=REQUIRED_BARS) break;
        }
        out.validBars=run;
        if(run<REQUIRED_BARS) {
            out.reason="المتوفر "+run+" شمعة مكتملة متتالية فقط؛ يلزم 35 شمعة بلا فجوات";
            return out;
        }
        int start=n-REQUIRED_BARS;
        List<XausSpotFeed.Candle> window=closed.subList(start,n);
        XausSpotFeed.Candle last=window.get(window.size()-1);
        if(now-last.timestamp>seconds*2 || last.timestamp>now) {
            out.reason="آخر شمعة مكتملة قديمة أو توقيتها غير صحيح";
            return out;
        }
        double[] closes=new double[window.size()];
        for(int i=0;i<window.size();i++) closes[i]=window.get(i).close;
        double fast=ema(closes,9),slow=ema(closes,21),rsi=rsi(closes,14),atr=atr(window,14);
        if(!finite(fast)||!finite(slow)||!finite(rsi)||!finite(atr)||atr<=0) {
            out.reason="تعذر حساب المؤشرات من شموع OHLC المكتملة";
            return out;
        }
        double longScore=0,shortScore=0;
        if(fast>slow) longScore+=0.35; else if(fast<slow) shortScore+=0.35;
        if(last.close>fast) longScore+=0.20; else if(last.close<fast) shortScore+=0.20;
        if(rsi>=52&&rsi<=68) longScore+=0.25;
        else if(rsi>=32&&rsi<=48) shortScore+=0.25;
        double range=last.high-last.low;
        if(range>0&&last.close>=last.low+0.75*range) longScore+=0.10;
        else if(range>0&&last.close<=last.low+0.25*range) shortScore+=0.10;
        if(Math.abs(longScore-shortScore)<0.25) {
            out.reason="الأدلة الاتجاهية داخل الإطار غير حاسمة";
            return out;
        }
        out.direction=longScore>shortScore?1:-1;
        out.score=Math.max(longScore,shortScore);
        out.atr=atr;out.ready=true;out.reason="جاهز";
        return out;
    }

    private static boolean validCandle(XausSpotFeed.Candle x,int minSamples) {
        return x!=null && finite(x.open)&&finite(x.high)&&finite(x.low)&&finite(x.close)&&
            x.low>0&&x.high>=x.low&&x.open>=x.low&&x.open<=x.high&&
            x.close>=x.low&&x.close<=x.high&&x.fullOhlc;
    }
    private static double ema(double[] x,int p) {
        if(x.length<p)return Double.NaN;
        double v=0;for(int i=0;i<p;i++)v+=x[i];v/=p;
        double alpha=2.0/(p+1);
        for(int i=p;i<x.length;i++)v=alpha*x[i]+(1-alpha)*v;
        return v;
    }
    private static double rsi(double[] x,int p) {
        if(x.length<p+1)return Double.NaN;
        double g=0,l=0;
        for(int i=1;i<=p;i++){double d=x[i]-x[i-1];g+=Math.max(d,0);l+=Math.max(-d,0);}
        g/=p;l/=p;
        for(int i=p+1;i<x.length;i++){double d=x[i]-x[i-1];g=(g*(p-1)+Math.max(d,0))/p;l=(l*(p-1)+Math.max(-d,0))/p;}
        if(l==0)return g>0?100:50;
        return 100-(100/(1+g/l));
    }
    private static double atr(List<XausSpotFeed.Candle> x,int p) {
        if(x.size()<p+1)return Double.NaN;
        double v=0;
        for(int i=1;i<=p;i++){XausSpotFeed.Candle c=x.get(i),q=x.get(i-1);v+=Math.max(c.high-c.low,Math.max(Math.abs(c.high-q.close),Math.abs(c.low-q.close)));}
        v/=p;
        for(int i=p+1;i<x.size();i++){XausSpotFeed.Candle c=x.get(i),q=x.get(i-1);double tr=Math.max(c.high-c.low,Math.max(Math.abs(c.high-q.close),Math.abs(c.low-q.close)));v=((p-1)*v+tr)/p;}
        return v;
    }
    private static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    private SampledSignalEngine(){}
}
