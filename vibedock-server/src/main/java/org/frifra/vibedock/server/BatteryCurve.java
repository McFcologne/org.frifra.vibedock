package org.frifra.vibedock.server;

import java.util.*;

/**
 * What a device learned about its own cell: the percentage that belongs to a smoothed voltage, merged from its usable
 * confirmed discharges (docs/design/battery-learning.md). A discharge is usable when it spans at least
 * {@value #MIN_SPAN_MV} mV; narrower ones teach too little and are skipped, not counted. The curve is the weighted mean
 * of the last {@value #MAX_DISCHARGES} usable discharges, newest first, weighted {@code 4, 3, 2, 1}; older ones are
 * ignored.
 * <p>
 * One curve per discharge first (100 % at the start, 0 % at a failure, {@value #LIMIT_PERCENT} % at the end of a
 * discharge that only reached the limit range, made monotone), each interpolated on a common {@value #GRID_MV} mV
 * grid. At each grid voltage: the weighted mean over the curves that cover it (weights renormalised; no extrapolation
 * per curve); a gap no curve covers takes the mean of its covered neighbours. Above the highest voltage any used
 * discharge covers the percentage is 100 %; below the lowest it is 0 % if a used discharge ended in a failure, else
 * the lowest merged value. Monotone once more, read by interpolation. Never taken from another device.
 */
final class BatteryCurve {
    /** What is left when only the limit range was reached and the run went on. */
    static final int LIMIT_PERCENT=10;
    static final String LEARNED="learned";
    /** A discharge spanning less than this is skipped: it teaches too little to count. */
    static final double MIN_SPAN_MV=300;
    /** The grid the per-discharge curves are merged on. */
    static final int GRID_MV=10;
    /** Older usable discharges than this are ignored. */
    static final int MAX_DISCHARGES=4;
    private static final int[] WEIGHTS={4,3,2,1};

    private final double[] volts,percents;// descending voltage, covered range only
    private final String basis;
    private final int usedCount,failureCount;
    private BatteryCurve(double[] volts,double[] percents,String basis,int usedCount,int failureCount){
        this.volts=volts;this.percents=percents;this.basis=basis;this.usedCount=usedCount;this.failureCount=failureCount;
    }

    /** A confirmed discharge teaches the curve only once it spans at least {@value #MIN_SPAN_MV} mV. */
    static boolean usable(DischargeDetector.Discharge d){return Math.abs(d.startMv()-d.endMv())>=MIN_SPAN_MV;}

    /** The merged curve of the usable discharges among those given (any order); null when none are usable. */
    static BatteryCurve of(List<DischargeDetector.Discharge> discharges){
        var chosen=discharges.stream().filter(BatteryCurve::usable)
                .sorted(Comparator.comparingLong(DischargeDetector.Discharge::endAt).reversed())
                .limit(MAX_DISCHARGES).toList();
        var singles=new ArrayList<Single>();var weights=new ArrayList<Integer>();
        int failureCount=0;
        for(int i=0;i<chosen.size();i++){
            var single=single(chosen.get(i));
            if(single==null)continue;
            singles.add(single);weights.add(WEIGHTS[i]);
            if(single.failure())failureCount++;
        }
        if(singles.isEmpty())return null;
        boolean anyFailure=failureCount>0;
        double highest=singles.stream().mapToDouble(s->s.v()[0]).max().orElseThrow();
        double lowest=singles.stream().mapToDouble(s->s.v()[s.v().length-1]).min().orElseThrow();
        int top=(int)(Math.ceil(highest/GRID_MV)*GRID_MV);
        int bottom=(int)(Math.floor(lowest/GRID_MV)*GRID_MV);
        if(top<=bottom)top=bottom+GRID_MV;
        var gridP=new double[(top-bottom)/GRID_MV+1];Arrays.fill(gridP,Double.NaN);
        for(int i=0;i<gridP.length;i++){
            int mv=top-i*GRID_MV;double sumW=0,sumWP=0;
            for(int s=0;s<singles.size();s++){
                var single=singles.get(s);
                if(mv>single.v()[0]||mv<single.v()[single.v().length-1])continue;
                double p=interpolate(single.v(),single.p(),mv);
                sumW+=weights.get(s);sumWP+=weights.get(s)*p;
            }
            if(sumW>0)gridP[i]=sumWP/sumW;
        }
        // A grid point no curve covers (a gap between discharges of different range): the mean of its covered neighbours.
        for(int i=0;i<gridP.length;i++)if(Double.isNaN(gridP[i])){
            int before=i-1;while(before>=0&&Double.isNaN(gridP[before]))before--;
            int after=i+1;while(after<gridP.length&&Double.isNaN(gridP[after]))after++;
            if(before>=0&&after<gridP.length)gridP[i]=(gridP[before]+gridP[after])/2;
            else gridP[i]=before>=0?gridP[before]:gridP[after];
        }
        // Monotone: percentage never falls as the voltage rises (index runs from the highest voltage down).
        for(int i=1;i<gridP.length;i++)gridP[i]=Math.min(gridP[i],gridP[i-1]);
        var gridV=new double[gridP.length];for(int i=0;i<gridV.length;i++)gridV[i]=top-i*GRID_MV;
        return new BatteryCurve(gridV,gridP,anyFailure?DischargeDetector.FAILURE:DischargeDetector.LIMIT,singles.size(),failureCount);
    }
    /** The curve of one discharge: voltage (descending, deduped) to percentage, monotone; null when too short. */
    private static Single single(DischargeDetector.Discharge d){
        double bottom=d.endedBy().equals(DischargeDetector.FAILURE)?0:LIMIT_PERCENT;
        var points=d.points();long span=d.endAt()-d.startAt();
        if(points.size()<2||span<=0)return null;
        var v=new ArrayList<Double>();var p=new ArrayList<Double>();
        double floor=Double.MAX_VALUE;
        for(var point:points){
            double volt=Math.min(floor,point.smoothed());floor=volt;
            double percent=100-(100-bottom)*(point.at()-d.startAt())/span;
            if(!v.isEmpty()&&volt==v.get(v.size()-1)){p.set(p.size()-1,(p.get(p.size()-1)+percent)/2);continue;}
            v.add(volt);p.add(percent);
        }
        if(v.size()<2)return null;
        return new Single(v.stream().mapToDouble(Double::doubleValue).toArray(),p.stream().mapToDouble(Double::doubleValue).toArray(),
                d.endedBy().equals(DischargeDetector.FAILURE));
    }
    private record Single(double[] v,double[] p,boolean failure){}
    private static double interpolate(double[] v,double[] p,double mv){
        if(mv>=v[0])return p[0];
        if(mv<=v[v.length-1])return p[p.length-1];
        int i=0;while(i+1<v.length&&v[i+1]>mv)i++;
        double high=v[i],low=v[i+1];
        return p[i]+(p[i+1]-p[i])*(high-mv)/(high-low);
    }

    /** The percentage for a smoothed voltage, 0 to 100. */
    int percent(double millivolts){
        double result;
        if(millivolts>=volts[0])result=100;
        else if(millivolts<=volts[volts.length-1])result=failureCount>0?0:percents[percents.length-1];
        else result=interpolate(volts,percents,millivolts);
        return (int)Math.max(0,Math.min(100,Math.round(result)));
    }
    /** "failure" or "limit": what the lower end of the curve rests on. */
    String basis(){return basis;}
    /** How many usable discharges (up to 4, newest first) the curve was built from. */
    int usedCount(){return usedCount;}
    /** Among the used discharges, how many ended in a failure (the cell was confirmed empty). */
    int failureCount(){return failureCount;}
    /** Low with only limit-range discharges, medium with one that ended in a failure, high with two or more. */
    String confidence(){return failureCount==0?"low":failureCount==1?"medium":"high";}
}
