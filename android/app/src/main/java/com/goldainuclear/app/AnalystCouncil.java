package com.goldainuclear.app;

import java.util.List;

/** Forty distinct parameterized technical reviewers operating locally on completed OHLC candles. */
final class AnalystCouncil {
    static final int TOTAL=40;
    static final class Result {
        final int buy,sell,neutral;
        final String direction;
        Result(int b,int s,int n){buy=b;sell=s;neutral=n;direction=b>=28?"BUY":s>=28?"SELL":"WAIT";}
        String summary(){
            return "مجلس 40 محللاً فنياً: شراء "+buy+"/40 • بيع "+sell+"/40 • محايد "+neutral+
                "/40 • شرط الإجماع: 28 صوتاً على الأقل.";
        }
    }
    static Result review(List<XausSpotFeed.Candle> m1,List<XausSpotFeed.Candle> m5,List<XausSpotFeed.Candle> m15){
        @SuppressWarnings("unchecked")
        List<XausSpotFeed.Candle>[] frames=new List[]{m1,m5,m15};
        int buy=0,sell=0,neutral=0;
        for(int analyst=0;analyst<TOTAL;analyst++){
            int frame=analyst%3;
            int strategy=analyst/3;
            int vote=vote(frames[frame],strategy);
            if(vote>0)buy++;else if(vote<0)sell++;else neutral++;
        }
        return new Result(buy,sell,neutral);
    }
    private static int vote(List<XausSpotFeed.Candle> bars,int id){
        if(bars==null||bars.size()<42)return 0;
        int end=bars.size()-1; // newest candle may still be forming
        int n=Math.min(100,end);
        if(n<35)return 0;
        double[] c=new double[n],h=new double[n],l=new double[n];
        for(int i=0;i<n;i++){
            XausSpotFeed.Candle x=bars.get(end-n+i);
            if(x==null||!x.fullOhlc||!finite(x.open)||!finite(x.high)||!finite(x.low)||!finite(x.close)||x.high<x.low||x.low<=0)return 0;
            c[i]=x.close;h[i]=x.high;l[i]=x.low;
        }
        int variant=id%4;
        switch(id){
            case 0: case 1: case 2: case 3: {
                int fast=new int[]{5,7,9,12}[variant], slow=new int[]{13,18,21,26}[variant];
                return sign(ema(c,fast)-ema(c,slow));
            }
            case 4: case 5: case 6: case 7: {
                int p=new int[]{7,10,14,21}[variant];double r=rsi(c,p);
                return r>54&&r<72?1:r<46&&r>28?-1:0;
            }
            case 8: case 9: case 10: case 11: {
                int p=new int[]{3,5,8,13}[variant];
                return sign(c[n-1]-c[n-1-p]);
            }
            case 12: case 13: case 14: case 15: {
                int p=new int[]{10,15,20,30}[variant];double hi=-Double.MAX_VALUE,lo=Double.MAX_VALUE;
                for(int i=n-p-1;i<n-1;i++){hi=Math.max(hi,h[i]);lo=Math.min(lo,l[i]);}
                return c[n-1]>hi?1:c[n-1]<lo?-1:0;
            }
            case 16: case 17: case 18: case 19: {
                double range=h[n-1]-l[n-1];if(range<=0)return 0;
                double location=(c[n-1]-l[n-1])/range;
                return location>new double[]{.65,.72,.78,.85}[variant]?1:
                       location<new double[]{.35,.28,.22,.15}[variant]?-1:0;
            }
            case 20: case 21: case 22: case 23: {
                int p=new int[]{10,14,20,30}[variant];double mean=mean(c,n-p,p),sd=std(c,n-p,p,mean);
                if(sd<=0)return 0;double z=(c[n-1]-mean)/sd;
                return z>1.4?1:z< -1.4?-1:0;
            }
            case 24: case 25: case 26: case 27: {
                int fast=new int[]{8,10,12,15}[variant],slow=new int[]{17,21,26,30}[variant];
                double macd=ema(c,fast)-ema(c,slow);
                double prior=ema(slice(c,n-2),fast)-ema(slice(c,n-2),slow);
                return sign(macd-prior);
            }
            case 28: case 29: case 30: case 31: {
                int p=new int[]{7,9,14,21}[variant];double k=stochastic(c,h,l,p);
                return k<25?1:k>75?-1:0;
            }
            case 32: case 33: case 34: case 35: {
                int p=new int[]{5,8,13,21}[variant];double slope=ema(c,p)-ema(slice(c,n-4),p);
                return sign(slope);
            }
            case 36: case 37: case 38: case 39: {
                int p=new int[]{8,13,21,34}[variant];
                double up=0,down=0;
                for(int i=n-p;i<n;i++){double d=c[i]-c[i-1];up+=Math.max(0,d);down+=Math.max(0,-d);}
                double total=up+down;if(total<=0)return 0;
                double pressure=(up-down)/total;
                return pressure>.22?1:pressure<-.22?-1:0;
            }
            default:return 0;
        }
    }
    private static double ema(double[] x,int p){
        if(x.length<p)return Double.NaN;double v=0;for(int i=0;i<p;i++)v+=x[i];v/=p;
        double a=2.0/(p+1);for(int i=p;i<x.length;i++)v=a*x[i]+(1-a)*v;return v;
    }
    private static double rsi(double[] x,int p){
        if(x.length<=p)return 50;double g=0,l=0;
        for(int i=x.length-p;i<x.length;i++){double d=x[i]-x[i-1];g+=Math.max(0,d);l+=Math.max(0,-d);}
        if(l==0)return g>0?100:50;return 100-100/(1+g/l);
    }
    private static double stochastic(double[] c,double[] h,double[] l,int p){
        double hi=-Double.MAX_VALUE,lo=Double.MAX_VALUE;
        for(int i=c.length-p;i<c.length;i++){hi=Math.max(hi,h[i]);lo=Math.min(lo,l[i]);}
        return hi<=lo?50:100*(c[c.length-1]-lo)/(hi-lo);
    }
    private static double mean(double[] x,int start,int len){double s=0;for(int i=start;i<start+len;i++)s+=x[i];return s/len;}
    private static double std(double[] x,int start,int len,double m){double s=0;for(int i=start;i<start+len;i++){double d=x[i]-m;s+=d*d;}return Math.sqrt(s/len);}
    private static double[] slice(double[] x,int n){double[] y=new double[n];System.arraycopy(x,0,y,0,n);return y;}
    private static int sign(double x){return !finite(x)||Math.abs(x)<1e-10?0:x>0?1:-1;}
    private static boolean finite(double x){return !Double.isNaN(x)&&!Double.isInfinite(x);}
    private AnalystCouncil(){}
}