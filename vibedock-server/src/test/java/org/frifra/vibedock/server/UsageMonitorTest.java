package org.frifra.vibedock.server;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/** The line protocol of the usage report: the id alone identifies quota series; names are display fields. */
class UsageMonitorTest {
    private static SettingsStore.Account account(String id,String type,String label){
        return new SettingsStore.Account(id,type,label,new SettingsStore.Credential("token",""),false);
    }
    private static UsageService.Provider provider(String status){
        return new UsageService.Provider(status,1_760_000_000L,new ProviderClient.Window(36.5,1_760_010_000L),
                new ProviderClient.Window(63.0,1_760_600_000L));
    }

    @Test void aChangedReadingBecomesOneQuotaPointWithTheIdAsItsOnlyTag(){
        String line=UsageMonitor.line(account("0a1b2c","claude","Claude ACME"),provider("ok"));
        assertTrue(line.startsWith("vibedock_usage,source=0a1b2c "),line);
        assertFalse(line.contains("name="),line);
        assertFalse(line.contains("type="),line);
        assertTrue(line.contains("five_hour_percent=36.5"),line);
        assertTrue(line.contains("week_percent=63.0"),line);
        assertTrue(line.endsWith(" 1760000000000000000"),line);
    }

    @Test void aHeartbeatCarriesOnlySignInAndDisplayFields(){
        String line=UsageMonitor.heartbeatLine(account("0a1b2c","claude","Claude ACME"),true);
        assertTrue(line.startsWith("vibedock_source_heartbeat,source=0a1b2c signed_in=true,type=\"claude\",name=\"Claude ACME\" "),line);
        assertFalse(line.contains("five_hour_percent"),line);
    }

    @Test void commasEqualsAndSpacesInANameDoNotBreakTheHeartbeatLine(){
        String line=UsageMonitor.heartbeatLine(account("x","codex","Team A, B=C"),true);
        assertTrue(line.contains("name=\"Team A, B=C\""),line);
    }

    @Test void aSourceWithoutFiguresDoesNotProduceAnInvalidQuotaLine(){
        assertFalse(UsageMonitor.hasQuota(new UsageService.Provider("rate_limited",null,null,null)));
    }

    @Test void generatedFluxGroupsBySourceAndUsesTheHeartbeatNameOnlyForDisplay(){
        String script=UsageMonitor.fluxScript("vibedock");
        assertTrue(script.contains("group(columns: [\"source\", \"_field\"])"),script);
        assertTrue(script.contains("vibedock_source_heartbeat"),script);
        assertTrue(script.contains("r.name + \" · \""),script);
        assertFalse(script.contains("interpolate"),script);
        assertTrue(script.contains("sort(columns: [\"_time\"])"),script);  // regrouping by _field alone does not keep rows time-ordered
    }

    @Test void aSavedTokenSurvivesASaveWithoutOne() {
        assertEquals("kept",new UsageMonitor.Config(true,"http://influx:8086","org","bucket","kept",5).token());
        assertEquals(5,new UsageMonitor.Config(true,"http://influx:8086","org","bucket","t",0).heartbeatMinutes());
        assertEquals("http://influx:8086",new UsageMonitor.Config(true,"http://influx:8086/","org","bucket","t",5).url());
    }

    @Test void onlyAConfirmedAnswerCountsAsSignedIn(){
        for(String ok:new String[]{"ok","partial","rate_limited"})
            assertTrue(UsageMonitor.signedIn(new UsageService.Provider(ok,null,null,null)),ok);
        for(String notSignedIn:new String[]{"waiting","unavailable","upstream_error","invalid_response","stale",
                "authentication_required","unconfigured","suspended"})
            assertFalse(UsageMonitor.signedIn(new UsageService.Provider(notSignedIn,null,null,null)),notSignedIn);
    }

    @Test void aFirstSampleWritesBothTheQuotaPointAndTheHeartbeat(){
        var decision=UsageMonitor.decide(null,true,"36.5|63.0|",true,1_000L,300L,false);
        assertTrue(decision.writeUsage());assertTrue(decision.writeHeartbeat());
        assertEquals(new UsageMonitor.Seen("36.5|63.0|",true,1_000L,1_000L),decision.next());
    }

    @Test void anUnchangedReadingDoesNotBecomeAnotherQuotaPointBeforeItsIntervalEvenWhenForced(){
        var last=new UsageMonitor.Seen("36.5|63.0|",true,1_000L,1_000L);
        // "Write now" (forceHeartbeat=true) must not recreate a point ahead of its own interval.
        var decision=UsageMonitor.decide(last,true,"36.5|63.0|",true,1_010L,300L,true);
        assertFalse(decision.writeUsage());
        assertTrue(decision.writeHeartbeat(),"the forced check still refreshes the heartbeat");
    }

    @Test void anUnchangedReadingBecomesAnotherQuotaPointOnceItsIntervalIsDue(){
        // A series whose reading never changes must still get a point now and then, or it drops out of any chart
        // whose time range is shorter than that - this is what distinguishes it from a chart with no data at all.
        var last=new UsageMonitor.Seen("36.5|63.0|",true,1_000L,1_000L);
        var tooSoon=UsageMonitor.decide(last,true,"36.5|63.0|",true,1_010L,300L,false);
        assertFalse(tooSoon.writeUsage());
        assertEquals(1_000L,tooSoon.next().quotaAt(),"not written, so the timestamp does not move");
        var dueNow=UsageMonitor.decide(last,true,"36.5|63.0|",true,1_300L,300L,false);
        assertTrue(dueNow.writeUsage());
        assertEquals(1_300L,dueNow.next().quotaAt());
    }

    @Test void aChangedReadingAlwaysBecomesAQuotaPoint(){
        var last=new UsageMonitor.Seen("36.5|63.0|",true,1_000L,1_000L);
        var decision=UsageMonitor.decide(last,true,"40.0|63.0|",true,1_010L,300L,false);
        assertTrue(decision.writeUsage());
        assertEquals(1_010L,decision.next().quotaAt(),"a change resets the interval too");
    }

    @Test void theHeartbeatWaitsForItsIntervalWhenNothingChanged(){
        var last=new UsageMonitor.Seen("36.5|63.0|",true,1_000L,1_000L);
        var tooSoon=UsageMonitor.decide(last,true,"36.5|63.0|",true,1_010L,300L,false);
        assertFalse(tooSoon.writeHeartbeat());
        var dueNow=UsageMonitor.decide(last,true,"36.5|63.0|",true,1_300L,300L,false);
        assertTrue(dueNow.writeHeartbeat());
    }

    @Test void aSignInChangeForcesAnImmediateHeartbeatBeforeTheInterval(){
        var last=new UsageMonitor.Seen("36.5|63.0|",false,1_000L,1_000L);
        var decision=UsageMonitor.decide(last,true,"36.5|63.0|",true,1_010L,300L,false);
        assertTrue(decision.writeHeartbeat(),"signed-in flipped from false to true");
    }
}
