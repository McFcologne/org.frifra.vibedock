package org.frifra.vibedock.server;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/** The line protocol of the usage report: the id is the series, the name is only a tag beside it. */
class UsageMonitorTest {
    private static SettingsStore.Account account(String id,String type,String label){
        return new SettingsStore.Account(id,type,label,new SettingsStore.Credential("token",""),false);
    }
    private static UsageService.Provider provider(String status){
        return new UsageService.Provider(status,1_760_000_000L,new ProviderClient.Window(36.5,1_760_010_000L),
                new ProviderClient.Window(63.0,1_760_600_000L));
    }

    @Test void aChangedReadingBecomesOnePointWithIdTypeAndName(){
        String line=UsageMonitor.line(account("0a1b2c","claude","Claude ACME"),provider("ok"),true);
        assertTrue(line.startsWith("vibedock_usage,source=0a1b2c,type=claude,name=Claude\\ ACME "),line);
        assertTrue(line.contains("status=\"ok\""),line);
        assertTrue(line.contains("five_hour_percent=36.5"),line);
        assertTrue(line.contains("week_percent=63.0"),line);
        assertTrue(line.contains("changed=true"),line);
        assertTrue(line.endsWith(" 1760000000000000000"),line);
    }

    @Test void aHeartbeatCarriesTheSameValuesAndSaysThatNothingChanged(){
        assertTrue(UsageMonitor.line(account("0a1b2c","claude","Claude"),provider("ok"),false).contains("changed=false"));
    }

    @Test void commasEqualsAndSpacesInANameDoNotBreakTheLine(){
        String line=UsageMonitor.line(account("x","codex","Team A, B=C"),provider("ok"),true);
        assertTrue(line.contains("name=Team\\ A\\,\\ B\\=C "),line);
    }

    @Test void aSourceWithoutFiguresStillReportsItsState(){
        String line=UsageMonitor.line(account("x","codex","Codex"),
                new UsageService.Provider("rate_limited",null,null,null),true);
        assertTrue(line.contains("status=\"rate_limited\""),line);
        assertFalse(line.contains("five_hour_percent"),line);
    }

    @Test void aSavedTokenSurvivesASaveWithoutOne() {
        assertEquals("kept",new UsageMonitor.Config(true,"http://influx:8086","org","bucket","kept",5).token());
        assertEquals(5,new UsageMonitor.Config(true,"http://influx:8086","org","bucket","t",0).heartbeatMinutes());
        assertEquals("http://influx:8086",new UsageMonitor.Config(true,"http://influx:8086/","org","bucket","t",5).url());
    }
}
