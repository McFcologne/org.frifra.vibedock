package org.frifra.vibedock.server;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** The curve learned from a device's own confirmed discharges: a weighted mean of the last four usable ones. */
class BatteryCurveTest {
    private static DischargeDetector.Discharge discharge(String boot,long startAt,double startMv,long endAt,double endMv,String endedBy){
        var points=new ArrayList<BatterySeries.Point>();
        int steps=10;
        for(int i=0;i<=steps;i++){
            double v=startMv+(endMv-startMv)*i/steps;
            points.add(new BatterySeries.Point(startAt+(endAt-startAt)*i/steps,boot,(int)Math.round(v),v,null,BatterySeries.FLAT));
        }
        return new DischargeDetector.Discharge(boot,startAt,startMv,endAt,endMv,endedBy,points);
    }
    @Test void noUsableDischargeMeansNoCurve() {
        assertNull(BatteryCurve.of(List.of()));
        // Too narrow (less than 0.3 V): taught nothing.
        assertNull(BatteryCurve.of(List.of(discharge("aaaa1111",0,3800,60_000,3700,DischargeDetector.LIMIT))));
    }
    @Test void theCurveOfOneDeviceFollowsItsOwnDischarge() throws Exception {
        var data=BatterySeriesTest.Fixture.load("epaper-154");
        var curve=BatteryCurve.of(DischargeDetector.find(data.samples,data.starts::get));
        assertNotNull(curve);assertEquals(DischargeDetector.FAILURE,curve.basis());
        assertEquals(100,curve.percent(4170));assertEquals(0,curve.percent(3290));
        int middle=curve.percent(3700);
        assertTrue(middle>20&&middle<80,"the middle of the fall: "+middle);
        for(int mv=3300;mv<4170;mv+=10)assertTrue(curve.percent(mv+10)>=curve.percent(mv),"monotone at "+mv);
    }
    @Test void confidenceCountsFailuresAmongTheDischargesUsed() {
        var limitOnly=discharge("aaaa1111",0,4100,3_600_000,3480,DischargeDetector.LIMIT);
        var oneFailure=discharge("bbbb2222",10_000_000,4100,13_600_000,3300,DischargeDetector.FAILURE);
        var twoFailures=discharge("cccc3333",20_000_000,4100,23_600_000,3300,DischargeDetector.FAILURE);
        var low=BatteryCurve.of(List.of(limitOnly));
        assertEquals("low",low.confidence());assertEquals(1,low.usedCount());assertEquals(0,low.failureCount());
        var medium=BatteryCurve.of(List.of(limitOnly,oneFailure));
        assertEquals("medium",medium.confidence());assertEquals(2,medium.usedCount());assertEquals(1,medium.failureCount());
        var high=BatteryCurve.of(List.of(limitOnly,oneFailure,twoFailures));
        assertEquals("high",high.confidence());assertEquals(3,high.usedCount());assertEquals(2,high.failureCount());
    }
    @Test void onlyTheNewestFourUsableDischargesCount() {
        var discharges=new ArrayList<DischargeDetector.Discharge>();
        for(int i=0;i<6;i++)discharges.add(discharge("boot"+i,i*10_000_000L,4100,i*10_000_000L+3_600_000,3300,DischargeDetector.FAILURE));
        var curve=BatteryCurve.of(discharges);
        assertEquals(4,curve.usedCount(),"older than the newest four are ignored");
    }
    @Test void aboveTheHighestCoveredVoltageIsFullAndBelowTheLowestIsZeroWithAFailure() {
        var d=discharge("aaaa1111",0,4000,3_600_000,3300,DischargeDetector.FAILURE);
        var curve=BatteryCurve.of(List.of(d));
        assertEquals(100,curve.percent(4200),"above what any used discharge covers");
        assertEquals(0,curve.percent(3000),"below the lowest, a used discharge ended in a failure");
    }
    @Test void belowTheLowestWithoutAFailureIsTheLowestMergedValueNotZero() {
        var d=discharge("aaaa1111",0,4000,3_600_000,3480,DischargeDetector.LIMIT);
        var curve=BatteryCurve.of(List.of(d));
        assertEquals(BatteryCurve.LIMIT_PERCENT,curve.percent(3480),10);
        assertNotEquals(0,curve.percent(3000),"no discharge used here ended in a failure");
    }
}
