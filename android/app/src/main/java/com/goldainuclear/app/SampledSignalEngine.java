package com.goldainuclear.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi-timeframe signal engine.
 *
 * A valid signal requires a fresh quote and at least two agreeing, fresh,
 * completed short-term frames. M1 is an execution-timing input, not a mandatory
 * veto over an otherwise aligned M5/M15 setup. Long frames and the analyst
 * council remain contextual evidence rather than an all-seven-frame lock.
 * A technical candidate is never actionable until the same-strategy outcome
 * journal has at least 50 resolved samples and its 95% Wilson lower bound is >=80%.
 */
final class SampledSignalEngine {
    private static final int REQUIRED_BARS = 35;
    private static final double MIN_FRAME_SCORE = 0.50;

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

    static Result consensus(List<XausSpotFeed.Candle> m1,
                            List<XausSpotFeed.Candle> m5,
                            List<XausSpotFeed.Candle> m15,
                            List<XausSpotFeed.Candle> m30,
                            List<XausSpotFeed.Candle> h1,
                            List<XausSpotFeed.Candle> h4,
                            List<XausSpotFeed.Candle> d1,
                            double livePrice, long quoteTime) {
        return waitFor("Bid/Ask والسبريد غير متاحة؛ لا يسمح هذا المسار القديم بإصدار توصية مباشرة.", "يلزم سعر تنفيذي Bid/Ask موثق.");
    }

    static Result consensus(List<XausSpotFeed.Candle> m1,
                            List<XausSpotFeed.Candle> m5,
                            List<XausSpotFeed.Candle> m15,
                            List<XausSpotFeed.Candle> m30,
                            List<XausSpotFeed.Candle> h1,
                            List<XausSpotFeed.Candle> h4,
                            List<XausSpotFeed.Candle> d1,
                            double livePrice, long quoteTime, int historicalWins, int historicalLosses) {
        return waitFor("Bid/Ask والسبريد غير متاحة؛ لا يسمح هذا المسار القديم بإصدار توصية مباشرة.", "يلزم سعر تنفيذي Bid/Ask موثق.");
    }

    /** Uses executable-side quote fields for informational entry estimates: BUY at ask, SELL at bid. */
    static Result consensus(List<XausSpotFeed.Candle> m1,
                            List<XausSpotFeed.Candle> m5,
                            List<XausSpotFeed.Candle> m15,
                            List<XausSpotFeed.Candle> m30,
                            List<XausSpotFeed.Candle> h1,
                            List<XausSpotFeed.Candle> h4,
                            List<XausSpotFeed.Candle> d1,
                            double liveBid,double liveAsk,double liveSpread,double livePrice,
                            long quoteTime,int historicalWins,int historicalLosses) {
        long now=System.currentTimeMillis()/1000L;
        Frame a=frame(m1,60,now), b=frame(m5,300,now), c=frame(m15,900,now);
        String diagnostic="شموع OHLC مكتملة متتالية: M1 "+a.validBars+"/35 • M5 "+b.validBars+
            "/35 • M15 "+c.validBars+"/35";
        if (quoteTime<=0 || now-quoteTime>120 || quoteTime>now)
            return waitFor("سعر Biquote غير حديث أو توقيته غير صالح؛ أوقفنا التوصية.",diagnostic);
        if(!finite(livePrice)||livePrice<=0||!finite(liveBid)||liveBid<=0
                ||!finite(liveAsk)||liveAsk<liveBid||!finite(liveSpread)||liveSpread<0
                ||Math.abs((liveAsk-liveBid)-liveSpread)>Math.max(0.00001,livePrice*0.000001))
            return waitFor("سعر Bid/Ask أو السبريد غير صالح أو غير متطابق؛ لا يمكن تقدير دخول مباشر موثوق.",diagnostic);

        int ready=0, up=0, down=0;
        double scoreSum=0, atrSum=0;
        if(a.ready){ready++;if(a.direction>0)up++;else down++;scoreSum+=a.score;atrSum+=a.atr;}
        if(b.ready){ready++;if(b.direction>0)up++;else down++;scoreSum+=b.score;atrSum+=b.atr;}
        if(c.ready){ready++;if(c.direction>0)up++;else down++;scoreSum+=c.score;atrSum+=c.atr;}
        if(ready<2) {
            String reason="يلزم إطاران قصيرا الأجل صالحان ومتفقان على الأقل. ";
            if(!a.ready)reason+="M1: "+a.reason+"؛ ";
            if(!b.ready)reason+="M5: "+b.reason+"؛ ";
            if(!c.ready)reason+="M15: "+c.reason;
            return waitFor(reason,diagnostic);
        }
        if(up>0&&down>0)
            return waitFor("تعارض اتجاهي بين الأطر القصيرة الصالحة؛ الانتظار أفضل من فرض صفقة.",diagnostic);
        String side=up>=2?"BUY":"SELL";
        double score=scoreSum/ready;
        if(score<MIN_FRAME_SCORE)
            return waitFor("قوة الإشارة المجمعة أقل من الحد الفني 50%.",diagnostic);
        
        // The 100-rule council and higher timeframes are additional context.
        // They are intentionally not a mandatory seven-frame veto.
        AnalystCouncil.Result council=AnalystCouncil.review(m1,m5,m15,m30,h1,h4,d1);
        TradeWinProbabilityGate.Result probability=TradeWinProbabilityGate.evaluate(
            Math.max(0,historicalWins),Math.max(0,historicalLosses));
        String calibration=probability.eligible
            ? "\nاجتازت المعايرة التاريخية شرط 80%: "+probability.samples+" نتيجة • الفوز "+probability.winRateText+
              " • الحد السفلي Wilson عند 95% "+probability.lowerBoundText+"."
            : "\nلم تجتز المعايرة شرط 80% بعد: "+probability.samples+
              "/50 نتيجة محسومة • الفوز المرصود "+probability.winRateText+
              " • الحد السفلي Wilson عند 95% "+probability.lowerBoundText+".";
        String context="\nمجلس التحليل الإضافي: "+council.summary()+
            "\nيُستخدم توافق الأطر الأطول لرفع/خفض الثقة، وليس لإلغاء فرصة قصيرة صالحة وحده.";
        // A BUY is opened on Ask; a SELL is opened on Bid. Mid is display-only.
        double entry="BUY".equals(side)?liveAsk:liveBid;
        double atrBase=c.ready?c.atr:(b.ready?b.atr:a.atr);
        double risk=Math.max(atrBase*1.5,entry*0.0008);
        if(!finite(risk)||risk<=0)
            return waitFor("تعذر حساب مستويات المخاطرة بصورة سليمة.",diagnostic);
        double stop="BUY".equals(side)?entry-risk:entry+risk;
        double target1="BUY".equals(side)?entry+risk:entry-risk;
        double target2="BUY".equals(side)?entry+2*risk:entry-2*risk;
        if(!probability.eligible) {
            String reason="توجد فرصة فنية مرشحة "+side+"، لكن لا توجد بعد أدلة تاريخية كافية لإثبات حد نجاح محافظ لا يقل عن 80%. تبقى WAIT وليست توصية دخول. "+calibration;
            return new Result("WAIT",reason,diagnostic+"\n"+council.report+"\n"+calibration,
                score,entry,stop,target1,target2,side);
        }
        if("BUY".equals(side))
            return new Result("BUY","اتفاق إطارين قصيرين صالحين على الأقل، مع سعر حي حديث ومستويات ATR إرشادية."+calibration+context,
                diagnostic+"\n"+council.report,score,entry,stop,target1,target2);
        return new Result("SELL","اتفاق إطارين قصيرين صالحين على الأقل، مع سعر حي حديث ومستويات ATR إرشادية."+calibration+context,
            diagnostic+"\n"+council.report,score,entry,stop,target1,target2);
    }

    private static Result waitFor(String reason,String diagnostics) {
        return new Result("WAIT",reason,diagnostics,0,0,0,0,0);
    }

    private static final class Frame {
        boolean ready;
        int direction, validBars;
        double score, atr;
        String reason="بيانات غير كافية";
    }

    private static Frame frame(List<XausSpotFeed.Candle> data,long seconds,long now) {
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
            if(!validCandle(x)) break;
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

    private static boolean validCandle(XausSpotFeed.Candle x) {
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
