package com.goldainuclear.app;

import java.util.List;

/**
 * A committee of 100 deterministic specialist reviewers. Ten domains have ten
 * parameter variants each; each reviewer examines up to 400 completed OHLC bars. They are transparent algorithms, not human experts
 * or independently trained AI models.
 */
final class AnalystCouncil {
    static final int TOTAL=100, DOMAINS=10;
    private static final String[] NAMES={
        "الاتجاه والمتوسطات","الزخم وRSI","سرعة تغير السعر","الاختراقات والبنية",
        "الشموع ومكان الإغلاق","التذبذب والانحراف","تقارب MACD","التشبع وStochastic",
        "تغير الاتجاه قصير الأجل","ضغط الشراء والبيع"
    };
    static final class Result {
        final int buy,sell,neutral,agreeBuy,agreeSell;
        final int[] frameBuy,frameSell,frameNeutral,domainBuy,domainSell,domainNeutral;
        final String direction,report;
        Result(int b,int s,int n,int ab,int as,int[] fb,int[] fs,int[] fn,int[] db,int[] ds,int[] dn){
            buy=b;sell=s;neutral=n;agreeBuy=ab;agreeSell=as;frameBuy=fb;frameSell=fs;frameNeutral=fn;
            domainBuy=db;domainSell=ds;domainNeutral=dn;
            // Require both broad numerical support and at least 7/10 specialist domains.
            direction=(b>=65&&ab>=7&&allFramesAgree(fb,fs,fn))?"BUY":
                (s>=65&&as>=7&&allFramesAgree(fs,fb,fn))?"SELL":"WAIT";
            report=buildReport();
        }
        String summary(){
            return "مجلس 100 إعداد تصويتي خوارزمي: شراء "+buy+"/100 • بيع "+sell+
                "/100 • محايد "+neutral+"/100. المجالات المؤيدة: شراء "+agreeBuy+"/10، بيع "+
                agreeSell+"/10. الأطر السبعة قرائن سياقية؛ لا يُشترط اتفاقها جميعاً لإشارة المحرك القصير.";
        }
        private String buildReport(){
            String[] labels={"M1","M5","M15","M30","H1","H4","D1"};
            StringBuilder out=new StringBuilder(summary()).append("\nتقارير التخصصات:");
            for(int i=0;i<DOMAINS;i++){
                String side=domainBuy[i]>=7?"يميل للشراء":domainSell[i]>=7?"يميل للبيع":"محايد/متضارب";
                out.append("\n• ").append(NAMES[i]).append(": ").append(side)
                   .append(" (").append(domainBuy[i]).append(" شراء، ")
                   .append(domainSell[i]).append(" بيع، ").append(domainNeutral[i]).append(" محايد من 10)");
            }
            out.append("\nتوافق الأطر:");
            for(int i=0;i<labels.length;i++) out.append(" ").append(labels[i]).append(" ")
                .append(frameBuy[i]).append(" شراء/").append(frameSell[i]).append(" بيع؛");
            return out.toString();
        }
    }
    static Result review(List<XausSpotFeed.Candle> m1,List<XausSpotFeed.Candle> m5,List<XausSpotFeed.Candle> m15,
                         List<XausSpotFeed.Candle> m30,List<XausSpotFeed.Candle> h1,List<XausSpotFeed.Candle> h4,
                         List<XausSpotFeed.Candle> d1){
        @SuppressWarnings("unchecked") List<XausSpotFeed.Candle>[] frames=new List[]{m1,m5,m15,m30,h1,h4,d1};
        int buy=0,sell=0,neutral=0,agreeBuy=0,agreeSell=0;
        int[] fb=new int[7],fs=new int[7],fn=new int[7],db=new int[10],ds=new int[10],dn=new int[10];
        for(int id=0;id<TOTAL;id++){
            int domain=id%DOMAINS,variant=id/DOMAINS,frame=variant%7;
            int vote=vote(frames[frame],domain,variant,frame);
            if(vote>0){buy++;fb[frame]++;db[domain]++;}
            else if(vote<0){sell++;fs[frame]++;ds[domain]++;}
            else{neutral++;fn[frame]++;dn[domain]++;}
        }
        for(int i=0;i<DOMAINS;i++){if(db[i]>=7)agreeBuy++;if(ds[i]>=7)agreeSell++;}
        return new Result(buy,sell,neutral,agreeBuy,agreeSell,fb,fs,fn,db,ds,dn);
    }
    private static boolean allFramesAgree(int[] wanted,int[] opposite,int[] neutral){
        if(wanted==null||opposite==null||neutral==null||wanted.length!=7||opposite.length!=7||neutral.length!=7)return false;
        for(int i=0;i<7;i++){
            int total=wanted[i]+opposite[i]+neutral[i];
            if(total==0||wanted[i]<=opposite[i]||wanted[i]<Math.ceil(total*0.60))return false;
        }
        return true;
    }
    private static boolean hasContinuousHistory(List<XausSpotFeed.Candle> bars,int frame,int end){
        long interval=new long[]{60,300,900,1800,3600,14400,86400}[frame];
        long maxGap=frame==6?interval*4:frame==5?interval*13:interval*2;
        long maxAge=maxGap,now=System.currentTimeMillis()/1000L;
        int checked=0;long newer=-1;
        for(int i=end-1;i>=0&&checked<35;i--){
            XausSpotFeed.Candle x=bars.get(i);
            if(x==null||!x.fullOhlc||!finite(x.open)||!finite(x.high)||!finite(x.low)||!finite(x.close)||
                x.low<=0||x.high<x.low||x.open<x.low||x.open>x.high||x.close<x.low||x.close>x.high)return false;
            if(checked==0&&(x.timestamp>now||now-x.timestamp>maxAge))return false;
            if(newer!=-1){
                long gap=newer-x.timestamp;
                if(gap<=0||gap>maxGap)return false;
            }
            newer=x.timestamp;checked++;
        }
        return checked==35;
    }
    private static int vote(List<XausSpotFeed.Candle> bars,int family,int variant,int frame){
        if(bars==null||bars.size()<42)return 0;
        int end=bars.size()-1,n=Math.min(400,end);if(n<35)return 0;
        if(!hasContinuousHistory(bars,frame,end))return 0;
        double[] c=new double[n],h=new double[n],l=new double[n];
        for(int i=0;i<n;i++){
            XausSpotFeed.Candle x=bars.get(end-n+i);
            if(x==null||!x.fullOhlc||!finite(x.open)||!finite(x.high)||!finite(x.low)||!finite(x.close)||
                x.low<=0||x.high<x.low||x.open<x.low||x.open>x.high||x.close<x.low||x.close>x.high)return 0;
            c[i]=x.close;h[i]=x.high;l[i]=x.low;
        }
        int p=new int[]{5,7,9,12,14,18,21,26,30,34}[variant];
        switch(family){
            case 0:{int q=new int[]{13,16,18,21,24,28,34,40,45,50}[variant];return sign(ema(c,p)-ema(c,q));}
            case 1:{double r=rsi(c,p);return r>new int[]{52,53,54,55,56,57,58,59,60,62}[variant]&&r<75?1:r<new int[]{48,47,46,45,44,43,42,41,40,38}[variant]&&r>25?-1:0;}
            case 2:return sign(c[n-1]-c[n-1-p]);
            case 3:{double hi=-Double.MAX_VALUE,lo=Double.MAX_VALUE;for(int i=n-p-1;i<n-1;i++){hi=Math.max(hi,h[i]);lo=Math.min(lo,l[i]);}return c[n-1]>hi?1:c[n-1]<lo?-1:0;}
            case 4:{double range=h[n-1]-l[n-1];if(range<=0)return 0;double pos=(c[n-1]-l[n-1])/range;double threshold=.60+variant*.025;return pos>threshold?1:pos<(1-threshold)?-1:0;}
            case 5:{double mean=mean(c,n-p,p),sd=std(c,n-p,p,mean);if(sd<=0)return 0;double z=(c[n-1]-mean)/sd;return z>1.0+variant*.1?1:z<-(1.0+variant*.1)?-1:0;}
            case 6:{int q=new int[]{20,21,22,24,26,28,30,34,38,42}[variant];double macd=ema(c,p)-ema(c,q),prior=ema(slice(c,n-2),p)-ema(slice(c,n-2),q);return sign(macd-prior);}
            case 7:{double k=stochastic(c,h,l,p);double low=10+variant*2.5,high=100-low;return k<low?1:k>high?-1:0;}
            case 8:{int q=Math.min(n-2,3+variant);return sign(ema(c,p)-ema(slice(c,n-q),p));}
            case 9:{double up=0,down=0;for(int i=n-p;i<n;i++){double d=c[i]-c[i-1];up+=Math.max(0,d);down+=Math.max(0,-d);}double total=up+down;if(total<=0)return 0;double pressure=(up-down)/total;double threshold=.10+variant*.035;return pressure>threshold?1:pressure< -threshold?-1:0;}
            default:return 0;
        }
    }
    private static double ema(double[] x,int p){if(x.length<p)return Double.NaN;double v=0;for(int i=0;i<p;i++)v+=x[i];v/=p;double a=2.0/(p+1);for(int i=p;i<x.length;i++)v=a*x[i]+(1-a)*v;return v;}
    private static double rsi(double[] x,int p){if(x.length<=p)return 50;double g=0,l=0;for(int i=x.length-p;i<x.length;i++){double d=x[i]-x[i-1];g+=Math.max(0,d);l+=Math.max(0,-d);}if(l==0)return g>0?100:50;return 100-100/(1+g/l);}
    private static double stochastic(double[] c,double[] h,double[] l,int p){double hi=-Double.MAX_VALUE,lo=Double.MAX_VALUE;for(int i=c.length-p;i<c.length;i++){hi=Math.max(hi,h[i]);lo=Math.min(lo,l[i]);}return hi<=lo?50:100*(c[c.length-1]-lo)/(hi-lo);}
    private static double mean(double[] x,int start,int len){double s=0;for(int i=start;i<start+len;i++)s+=x[i];return s/len;}
    private static double std(double[] x,int start,int len,double m){double s=0;for(int i=start;i<start+len;i++){double d=x[i]-m;s+=d*d;}return Math.sqrt(s/len);}
    private static double[] slice(double[] x,int n){double[] y=new double[n];System.arraycopy(x,0,y,0,n);return y;}
    private static int sign(double x){return !finite(x)||Math.abs(x)<1e-10?0:x>0?1:-1;}
    private static boolean finite(double x){return !Double.isNaN(x)&&!Double.isInfinite(x);}
    private AnalystCouncil(){}
}