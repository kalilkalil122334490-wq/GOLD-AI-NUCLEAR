package com.goldainuclear.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Analytical pending setups only; never submits broker orders. */
final class PendingSignalEngine {
    static final class Signal {
        final String type, direction, rationale;
        final double entry, stop, tp1, tp2, tp3;
        final long issuedAt, expiresAt;
        String status = "PENDING";
        Signal(String type, String direction, double entry, double stop,
               double tp1, double tp2, double tp3, long issuedAt,
               long expiresAt, String rationale) {
            this.type=type; this.direction=direction; this.entry=entry;
            this.stop=stop; this.tp1=tp1; this.tp2=tp2; this.tp3=tp3;
            this.issuedAt=issuedAt; this.expiresAt=expiresAt; this.rationale=rationale;
        }
        String display(long now) {
            long left = Math.max(0L, (expiresAt-now)/1000L);
            return String.format(Locale.US,
                "%s • %s • %s\nدخول %.2f | وقف %.2f\nالأهداف %.2f / %.2f / %.2f\n%s | المتبقي %02d:%02d",
                type, direction, status, entry, stop, tp1, tp2, tp3, rationale,
                left/3600L, (left%3600L)/60L);
        }
    }

    static List<Signal> propose(List<BiquoteClient.Bar> bars, String bias,
                                double reference, long now) {
        List<Signal> out = new ArrayList<>();
        if (bars == null || bars.size() < 35 ||
                !("BUY".equals(bias) || "SELL".equals(bias)) ||
                !Double.isFinite(reference) || reference <= 0 || now <= 0) return out;
        for (int i=0;i<bars.size();i++) {
            BiquoteClient.Bar b=bars.get(i);
            if (b.open<=0 || b.close<=0 || b.low<=0 || b.high<b.low ||
                    b.low>Math.min(b.open,b.close) || b.high<Math.max(b.open,b.close) ||
                    (i>0 && b.time<=bars.get(i-1).time)) return out;
        }
        double atr=atr(bars,14);
        if (!Double.isFinite(atr) || atr<=0) return out;
        int n=bars.size();
        double high=Double.NEGATIVE_INFINITY, low=Double.POSITIVE_INFINITY;
        double retestHigh=Double.NEGATIVE_INFINITY, retestLow=Double.POSITIVE_INFINITY;
        for(int i=n-20;i<n-1;i++){ high=Math.max(high,bars.get(i).high); low=Math.min(low,bars.get(i).low); }
        for(int i=n-6;i<n-1;i++){ retestHigh=Math.max(retestHigh,bars.get(i).high); retestLow=Math.min(retestLow,bars.get(i).low); }
        double buffer=Math.max(atr*.10, reference*.00005);
        long expiry=now+60L*60L*1000L;
        if ("BUY".equals(bias)) {
            add(out,"BUY_STOP","BUY",Math.max(high,reference)+buffer,reference,atr,now,expiry,
                "اختراق قمة النطاق؛ ينتظر تأكيد السعر.");
            add(out,"BUY_LIMIT","BUY",retestLow+atr*.15,reference,atr,now,expiry,
                "إعادة اختبار دعم محتمل؛ لا يتفعل قبل وصول السعر.");
        } else {
            add(out,"SELL_STOP","SELL",Math.min(low,reference)-buffer,reference,atr,now,expiry,
                "كسر قاع النطاق؛ ينتظر تأكيد السعر.");
            add(out,"SELL_LIMIT","SELL",retestHigh-atr*.15,reference,atr,now,expiry,
                "إعادة اختبار مقاومة محتملة؛ لا يتفعل قبل وصول السعر.");
        }
        return out;
    }

    private static void add(List<Signal> out,String type,String direction,double entry,
                            double reference,double atr,long now,long expiry,String why) {
        if (!Double.isFinite(entry) || entry<=0) return;
        if ("BUY_STOP".equals(type) && entry<=reference) return;
        if ("BUY_LIMIT".equals(type) && entry>=reference) return;
        if ("SELL_STOP".equals(type) && entry>=reference) return;
        if ("SELL_LIMIT".equals(type) && entry<=reference) return;
        double distance=Math.abs(entry-reference);
        if(distance<atr*.05 || distance>atr*3.0) return;
        double risk=Math.max(atr*1.25,Math.abs(entry)*.0003);
        boolean buy="BUY".equals(direction);
        out.add(new Signal(type,direction,entry,buy?entry-risk:entry+risk,
            buy?entry+risk:entry-risk,buy?entry+2*risk:entry-2*risk,
            buy?entry+3*risk:entry-3*risk,now,expiry,why));
    }

    private static double atr(List<BiquoteClient.Bar> bars,int period) {
        if(bars.size()<period+1) return 0;
        double sum=0;
        for(int i=bars.size()-period;i<bars.size();i++) {
            BiquoteClient.Bar b=bars.get(i), p=bars.get(i-1);
            sum+=Math.max(b.high-b.low,Math.max(Math.abs(b.high-p.close),Math.abs(b.low-p.close)));
        }
        return sum/period;
    }

    /** Returns true only on the first transition into TRIGGERED. */
    static boolean update(Signal s,double bid,double ask,long now) {
        if(!"PENDING".equals(s.status)) return false;
        if(now>=s.expiresAt){s.status="EXPIRED";return false;}
        if(!Double.isFinite(bid)||!Double.isFinite(ask)||bid<=0||ask<bid||now<s.issuedAt){
            s.status="CANCELLED";return false;
        }
        if("BUY".equals(s.direction)&&bid<=s.stop){s.status="CANCELLED";return false;}
        if("SELL".equals(s.direction)&&ask>=s.stop){s.status="CANCELLED";return false;}
        boolean hit=("BUY_STOP".equals(s.type)&&ask>=s.entry)||
            ("BUY_LIMIT".equals(s.type)&&bid<=s.entry)||
            ("SELL_STOP".equals(s.type)&&bid<=s.entry)||
            ("SELL_LIMIT".equals(s.type)&&ask>=s.entry);
        if(hit){s.status="TRIGGERED";return true;}
        return false;
    }
}
