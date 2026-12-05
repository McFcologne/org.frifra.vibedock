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
    }

    @Test void aSavedTokenSurvivesASaveWithoutOne() {
        assertEquals("kept",new UsageMonitor.Config(true,"http://influx:8086","org","bucket","kept",5).token());
        assertEquals(5,new UsageMonitor.Config(true,"http://influx:8086","org","bucket","t",0).heartbeatMinutes());
        assertEquals("http://influx:8086",new UsageMonitor.Config(true,"http://influx:8086/","org","bucket","t",5).url());
    }
}
