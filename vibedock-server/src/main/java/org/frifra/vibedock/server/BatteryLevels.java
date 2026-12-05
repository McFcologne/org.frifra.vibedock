package org.frifra.vibedock.server;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.file.*;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The battery level of displays as the server learned it (docs/design/battery-learning.md). Off for every device until
 * an administrator switches it on; then "learning" until at least one usable discharge is confirmed (DischargeDetector,
 * BatteryCurve), "established" from then on, from the curve of that device alone, marked "learned". Everything is
 * derived from the device's own stored metrics; the only thing kept per device is whether it is switched on and an
 * optional reset cut-off (battery-level.json).
 */
@Component
class BatteryLevels {
    private static final Logger log=LoggerFactory.getLogger(BatteryLevels.class);
    /** No sample for this long: the contact is lost. */
    static final long CONTACT_LOST_MILLIS=3L*DeviceMetrics.INTERVAL_SECONDS*1000L;
    private static final long CACHE_MILLIS=5*60_000L;

    /**
     * state: off, learning (switched on, no usable discharge yet), established (a curve exists), external-power,
     * offline (last value with its age) or contact-lost (0 %, the cell is empty). confidence and usedCount are set
     * only once a curve exists (established, offline or contact-lost): low with only limit-range discharges, medium
     * with one that ended in a failure, high with two or more; usedCount is how many usable discharges (up to four)
     * the curve rests on.
     */
    record Level(String state,Integer percent,String confidence,int usedCount,String origin,long ageSeconds,Integer millivolts) {
        static Level of(String state){return new Level(state,null,null,0,null,0,null);}
    }
    private record Learned(long at,List<DischargeDetector.Discharge> discharges) {}
    /** Per device: switched on or not, and an optional reset cut-off (epoch milliseconds; discharges before it are ignored). */
    private record Setting(boolean enabled,Long resetAt) {}

    private final DeviceMetrics metrics;private final DeviceDiagnostics diagnostics;private final Clock clock;
    private final Path file;private final ObjectMapper json;
    private final Map<String,Setting> settings=new ConcurrentHashMap<>();
    private final Map<String,Learned> cache=new ConcurrentHashMap<>();
    BatteryLevels(@Value("${vibedock.data-dir}") String dataDir,ObjectMapper json,DeviceMetrics metrics,DeviceDiagnostics diagnostics,Clock clock){
        this.file=Path.of(dataDir).resolve("battery-level.json");this.json=json;this.metrics=metrics;this.diagnostics=diagnostics;this.clock=clock;
        try{
            if(Files.isRegularFile(file)){
                JsonNode node=json.readTree(file.toFile());
                if(node.isArray())for(var e:node)settings.put(e.asText(),new Setting(true,null)); // pre-reset format: a plain list of enabled identifiers
                else for(var e:node.properties()){
                    var s=e.getValue();
                    settings.put(e.getKey(),new Setting(s.path("enabled").asBoolean(true),s.path("resetAt").isMissingNode()?null:s.path("resetAt").asLong()));
                }
            }
        }catch(RuntimeException e){log.warn("Unreadable {}: {}",file,e.toString());}
    }
    /** The line under the switch on the device card; empty while the level is off. */
    static String describe(Level level){
        return switch(level.state()){
            case "established"->level.percent()+" % · "+capitalize(level.confidence())+" confidence · learned from this display · "
                    +level.usedCount()+" confirmed discharge"+(level.usedCount()==1?"":"s")+" ("+level.millivolts()+" mV)";
            case "learning"->"Learning: the level appears after the first confirmed discharge down to the limit range.";
            case "external-power"->"On external power: no voltage while charging or on USB is used.";
            case "offline"->level.percent()==null?"No measurement in the last 6 hours.":"Last level "+level.percent()+" % ("
                    +capitalize(level.confidence())+" confidence), no contact for "+minutes(level.ageSeconds())+".";
            case "contact-lost"->"0 %: no contact for "+minutes(level.ageSeconds())+" after the voltage fell into the limit range.";
            default->"";
        };
    }
    private static String minutes(long seconds){return seconds>=7200?seconds/3600+" h":seconds/60+" min";}
    private static String capitalize(String s){return s==null||s.isEmpty()?"":Character.toUpperCase(s.charAt(0))+s.substring(1);}
    boolean enabled(String identifier){var s=settings.get(identifier);return s!=null&&s.enabled();}
    private Long resetAt(String identifier){var s=settings.get(identifier);return s==null?null:s.resetAt();}
    synchronized void enable(String identifier,boolean on) throws IOException {
        var current=settings.get(identifier);
        if(current!=null&&current.enabled()==on)return;
        settings.put(identifier,new Setting(on,current==null?null:current.resetAt()));
        persist();
    }
    /** Starts over: discharges before now are ignored from here on (kept measurements are not deleted). */
    synchronized void reset(String identifier) throws IOException {
        var current=settings.get(identifier);
        settings.put(identifier,new Setting(current!=null&&current.enabled(),clock.millis()));
        persist();
    }
    private void persist() throws IOException {
        Files.createDirectories(file.getParent());
        json.writeValue(file.toFile(),new TreeMap<>(settings));
    }
    /** The confirmed discharges of a device in its kept metrics, oldest first (kept for a few minutes). */
    List<DischargeDetector.Discharge> discharges(String identifier){
        long now=clock.millis();var known=cache.get(identifier);
        if(known!=null&&now-known.at()<CACHE_MILLIS)return known.discharges();
        var kinds=new HashMap<String,String>();
        try{for(var s:diagnostics.starts(identifier))kinds.put(s.bootId(),s.kind());}catch(IOException e){log.debug("No starts of {}: {}",identifier,e.toString());}
        var found=DischargeDetector.find(metrics.samples(identifier,now-metrics.keepDays()*86_400_000L,now+1),kinds::get);
        cache.put(identifier,new Learned(now,found));
        return found;
    }
    /** The device's confirmed discharges after its reset cut-off, if any (applied before the curve picks the last four). */
    private List<DischargeDetector.Discharge> afterReset(String identifier){
        var all=discharges(identifier);Long cutoff=resetAt(identifier);
        return cutoff==null?all:all.stream().filter(d->d.endAt()>=cutoff).toList();
    }
    Level level(String identifier){
        if(!enabled(identifier))return Level.of("off");
        long now=clock.millis();
        var curve=BatteryCurve.of(afterReset(identifier));
        if(curve==null)return Level.of("learning");
        var samples=metrics.samples(identifier,now-6*3_600_000L,now+1);
        if(samples.isEmpty())return Level.of("offline");
        var points=BatterySeries.of(samples);
        var newest=samples.get(samples.size()-1);
        long age=(now-newest.at())/1000;
        BatterySeries.Point last=null;
        for(int i=points.size()-1;i>=0;i--)if(points.get(i).smoothed()!=null){last=points.get(i);break;}
        if(last==null)return Level.of(newest.millivolts()==null?"external-power":"learning");
        if(now-newest.at()>CONTACT_LOST_MILLIS){
            if(last.smoothed()<DischargeDetector.LIMIT_MV)
                return new Level("contact-lost",0,curve.confidence(),curve.usedCount(),BatteryCurve.LEARNED,age,last.raw());
            return new Level("offline",curve.percent(last.smoothed()),curve.confidence(),curve.usedCount(),BatteryCurve.LEARNED,age,last.raw());
        }
        if(newest.millivolts()==null)return Level.of("external-power");
        return new Level("established",curve.percent(last.smoothed()),curve.confidence(),curve.usedCount(),BatteryCurve.LEARNED,age,newest.millivolts());
    }
    /**
     * The display's own learned percentage, only while the estimate is established and current (not offline): used for
     * its image's battery icon instead of the firmware's 20 % steps. Empty otherwise (off, learning, external power,
     * offline or no measurement).
     */
    Optional<Integer> currentPercent(String identifier){
        var level=level(identifier);
        return switch(level.state()){
            case "established","contact-lost"->Optional.ofNullable(level.percent());
            default->Optional.empty();
        };
    }
    /** The marked time ranges (start, end, milliseconds) of the discharges the device's current curve rests on. */
    List<long[]> markedDischarges(String identifier){
        var chosen=afterReset(identifier).stream().filter(BatteryCurve::usable)
                .sorted(Comparator.comparingLong(DischargeDetector.Discharge::endAt).reversed())
                .limit(BatteryCurve.MAX_DISCHARGES).toList();
        var ranges=new ArrayList<long[]>();
        for(var d:chosen)ranges.add(new long[]{d.startAt(),d.endAt()});
        return ranges;
    }
}
