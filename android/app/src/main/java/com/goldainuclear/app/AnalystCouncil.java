package com.goldainuclear.app;

import java.util.List;

/**
 * 100 transparent, locally computed technical reviewers.
 * Ten strategy families x ten parameter sets, distributed across M1/M5/M15.
 * These are not 100 human experts or independent AI models.
 */
final class AnalystCouncil {
    static final int TOTAL=100;
    static final class Result {
        final int buy,sell,neutral;
        final int[] frameBuy,frameSell,frameNeutral;
        final String direction;
        Result(int b,int s,int n,int[] fb,int[] fs,int[] fn){
            buy=b;sell=s;neutral=n;frameBuy=fb;frameSell=fs;frameNeutral=fn;
            direction=b>=65?"BUY":s>=65?"SELL":"WAIT";
        }
        String summary(){
            return "مجلس 100 محلل رقمي: شراء "+buy+"/100 • بيع "+sell+
                "/100 • محايد "+neutral+"/100. شرط الإجماع 65 صوتاً. "+
                "M1("+frameBuy[0]+" شراء/"+frameSell[0]+" بيع) • "+
                "M5("+frameBuy[1]+" شراء/"+frameSell[1]+" بيع) • "+
                "M15("+frameBuy[2]+" شراء/"+frameSell[2]+" بيع).";
        }
    }
    static Result review(List<XausSpotFeed.Candle> m1,List<XausSpotFeed.Candle> m5,List<XausSpotFeed.Candle> m15){
        @SuppressWarnings("unchecked") List<XausSpotFeed.Candle>[] frames=new List[]{m1,m5,m15};
        int buy=0,sell=0,neutral=0;int[] fb=new int[3],fs=new int[3],fn=new int[3];
        for(int id=0;id<TOTAL;id++){
            int family=id%10,variant=id/10,frame=id%3;
            int v=vote(frames[frame],family,variant);
            if(v>0){buy++;fb[frame]++;}else if(v<0){sell++;fs[frame]++;}else{neutral++;fn[frame]++;}
        }
        return new Result(buy,sell,neutral,fb,fs,fn);
    }
    private static int vote(List<XausSpotFeed.Candle> bars,int family,int v){
        if(bars==null||bars.size()<42)return 0;
        int end=bars.size()-1,n=Math.min(100,end);if(n<35)return 0;
        double[] c=new double[n],h=new double[n],l=new double[n];
        for(int i=0;i<n;i++){
            XausSpotFeed.Candle x=bars.get(end-n+i);
            if(x==null||!x.fullOhlc||!finite(x.open)||!finite(x.high)||!finite(x.low)||!finite(x.close)||
                x.low<=0||x.high<x.low||x.open<x.low||x.open>x.high||x.close<x.low||x.close>x.high)return 0;
            c[i]=x.close;h[i]=x.high;l[i]=x.low;
        }
        int p=new int[]{5,7,9,12,14,18,21,26,30,34}[v];
        switch(family){
            case 0: { int q=new int[]{13,16,18,21,24,28,34,40,45,50}[v];return sign(ema(c,p)-ema(c,q)); }
            case 1: { double r=rsi(c,p);return r>new int[]{52,53,54,55,56,57,58,59,60,62}[v]&&r<75?1:r<new int[]{48,47,46,45,44,43,42,41,40,38}[v]&&r>25?-1:0; }
            case 2: return sign(c[n-1]-c[n-1-p]);
            case 3: {
                double hi=-Double.MAX_VALUE,lo=Double.MAX_VALUE;
                for(int i=n-p-1;i<n-1;i++){hi=Math.max(hi,h[i]);lo=Math.min(lo,l[i]);}
                return c[n-1]>hi?1:c[n-1]<lo?-1:0;
            }
            case 4: {
                double range=h[n-1]-l[n-1];if(range<=0)return 0;
                double pos=(c[n-1]-l[n-1])/range;
                double threshold=.60+v*.025;return pos>threshold?1:pos<(1-threshold)?-1:0;
            }
            case 5: {
                double mean=mean(c,n-p,p),sd=std(c,n-p,p,mean);if(sd<=0)return 0;
                double z=(c[n-1]-mean)/sd;return z>1.0+v*.1?1:z<-(1.0+v*.1)?-1:0;
            }
            case 6: {
                int q=new int[]{20,21,22,24,26,28,30,34,38,42}[v];
                double macd=ema(c,p)-ema(c,q),prior=ema(slice(c,n-2),p)-ema(slice(c,n-2),q);
                return sign(macd-prior);
            }
            case 7: {
                double k=stochastic(c,h,l,p);
                double low=10+v*2.5,high=100-low;
                return k<low?1:k>high?-1:0;
            }
            case 8: {
                int q=Math.min(n-2,3+v);return sign(ema(c,p)-ema(slice(c,n-q),p));
            }
            case 9: {
                double up=0,down=0;for(int i=n-p;i<n;i++){double d=c[i]-c[i-1];up+=Math.max(0,d);down+=Math.max(0,-d);}
                double total=up+down;if(total<=0)return 0;double pressure=(up-down)/total;
                double threshold=.10+v*.035;return pressure>threshold?1:pressure< -threshold?-1:0;
            }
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