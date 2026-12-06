package org.frifra.vibedock.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reports the usage of every connected source to InfluxDB v2. A quota point is written whenever a quota changes,
 * and at least once per heartbeat interval even when it has not: a chart whose time range is shorter than how long
 * a quota stays constant must still find a point in it. The separate heartbeat contains only whether the source is
 * signed in. The source id is the sole Influx tag and therefore the sole series identity; type and display name are
 * fields and may change without splitting a series. Settings in {@code influx.json} of the data directory; suspended
 * sources are left out.
 * <p>Measurement {@code vibedock_usage}: tag {@code source}, fields {@code five_hour_percent},
 * {@code week_percent} and {@code period}. Measurement {@code vibedock_source_heartbeat}: tag {@code source},
 * fields {@code signed_in}, {@code type} and {@code name}.
 */
@Service
public class UsageMonitor {
    private static final Logger LOG=LoggerFactory.getLogger(UsageMonitor.class);
    static final String MEASUREMENT="vibedock_usage";
    static final String HEARTBEAT_MEASUREMENT="vibedock_source_heartbeat";
    private static final int MAX_PENDING_POINTS=5000;

    /** The Influx target and how often an unchanged source is reported again. An empty token keeps the stored one. */
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown=true)
    public record Config(boolean enabled,String url,String org,String bucket,String token,int heartbeatMinutes) {
        public Config {
            url=url==null?"":url.trim().replaceAll("/+$","");
            org=org==null?"":org.trim();
            bucket=bucket==null?"":bucket.trim();
            token=token==null?"":token.trim();
            heartbeatMinutes=heartbeatMinutes<=0?5:heartbeatMinutes;
        }
        public static final Config DISABLED=new Config(false,"","","","",5);
    }

    /** Last quota observation (and when it was last (re-)written) plus the small, independent sign-in heartbeat of a source. */
    record Seen(String reading,boolean signedIn,long heartbeatAt,long quotaAt) {}

    /** A pure, testable write decision for one account's sample (no I/O, no scheduling). */
    record Decision(boolean writeUsage,boolean writeHeartbeat,Seen next) {}

    /** The result of the last write, for the settings page. */
    public record Delivery(boolean ok,String time,String error,int points,int status) {}

    private final SettingsStore settings;
    private final UsageService usage;
    private final HttpClient http=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5)).build();
    private final ArrayDeque<String> pendingPoints=new ArrayDeque<>();
    private final Map<String,Seen> seen=new HashMap<>();
    private volatile Delivery delivery;

    public UsageMonitor(SettingsStore settings,UsageService usage) {
        this.settings=settings; this.usage=usage;
    }

    public Config config(){return settings.influx();}
    public Delivery delivery(){return delivery;}

    /** Saves the settings; an empty token keeps the stored one, and the heartbeat starts again. */
    public synchronized void save(Config submitted) throws IOException {
        Config stored=settings.influx();
        Config next=new Config(submitted.enabled(),submitted.url(),submitted.org(),submitted.bucket(),
                submitted.token().isEmpty()?stored.token():submitted.token(),submitted.heartbeatMinutes());
        if(next.enabled()){
            if(!next.url().matches("https?://[^\\s/]+(/\\S*)?"))
                throw new IllegalArgumentException("InfluxDB URL: http:// or https:// address required");
            if(next.org().isEmpty()||next.bucket().isEmpty()||next.token().isEmpty())
                throw new IllegalArgumentException("InfluxDB: organization, bucket and token are required");
        }
        if(next.heartbeatMinutes()>1440)throw new IllegalArgumentException("Heartbeat: 1-1440 minutes");
        settings.saveInflux(next);
        // Recheck sign-in at once after a settings change, but never force a duplicate quota point for it.
        synchronized(seen){seen.replaceAll((id,s)->new Seen(s.reading(),s.signedIn(),0L,s.quotaAt()));}
        LOG.info("Influx reporting {} (heartbeat every {} min)",next.enabled()?"on":"off",next.heartbeatMinutes());
    }

    /** Looks at every source once a minute: quota changes become points, sign-in state gets its own heartbeat. */
    @Scheduled(fixedDelay=60_000,initialDelay=20_000)
    public void sample(){
        if(!settings.influx().enabled())return;
        collect(false);
    }

    /** Forces an immediate sign-in heartbeat per source; a quota point follows the same rule as a regular sample
     * (on change, or because its interval is due) - the Check now button must not force an extra one by itself. */
    public void runNow(){
        collect(true);
        flushPoints();
    }

    private void collect(boolean forceHeartbeat){
        Config current=settings.influx();
        long heartbeat=Duration.ofMinutes(current.heartbeatMinutes()).toSeconds();
        var snapshot=usage.snapshot();
        long now=Instant.now().getEpochSecond();
        for(var account:settings.effective().accounts()){
            // A bridge-mirrored source (see SettingsStore#devBridgeUrl) belongs to another instance's own report;
            // writing it here too would duplicate points under the same tags from a second writer.
            if(account.suspended()||account.remote())continue;
            var provider=snapshot.providers().get(account.id());
            if(provider==null)continue;
            String reading=fingerprint(provider);
            boolean signedIn=signedIn(provider);
            Decision decision;
            synchronized(seen){
                decision=decide(seen.get(account.id()),hasQuota(provider),reading,signedIn,now,heartbeat,forceHeartbeat);
                seen.put(account.id(),decision.next());
            }
            if(decision.writeUsage())queue(line(account,provider));
            if(decision.writeHeartbeat())queue(heartbeatLine(account,signedIn));
        }
    }

    /**
     * Whether this sample becomes a quota point, a heartbeat, both or neither. A quota point is written when the
     * reading changed from the last one seen, or its own interval (the same one as the heartbeat's) is due - never
     * forced by "Write now" or a settings save alone, so those cannot recreate a point ahead of its time. The
     * heartbeat may be forced (an explicit check, or a sign-in change), or is due again after its interval.
     */
    static Decision decide(Seen last,boolean hasQuota,String reading,boolean signedIn,long now,long heartbeatSeconds,boolean forceHeartbeat){
        boolean changed=last==null||!last.reading().equals(reading);
        boolean quotaDue=last!=null&&now-last.quotaAt()>=heartbeatSeconds;
        boolean writeUsage=hasQuota&&(changed||quotaDue);
        boolean writeHeartbeat=forceHeartbeat||last==null||last.signedIn()!=signedIn||now-last.heartbeatAt()>=heartbeatSeconds;
        long heartbeatAt=writeHeartbeat?now:last.heartbeatAt();
        long quotaAt=writeUsage?now:(last==null?now:last.quotaAt());
        return new Decision(writeUsage,writeHeartbeat,new Seen(reading,signedIn,heartbeatAt,quotaAt));
    }

    private static String fingerprint(UsageService.Provider p){
        return percent(p.fiveHour())+"|"+percent(p.week())+"|"+(p.period()==null?"":p.period());
    }

    /** Only a status that confirms the provider actually answered under this source's credentials counts as signed in. */
    static boolean signedIn(UsageService.Provider provider){
        return switch(provider.status()){case "ok","partial","rate_limited"->true;default->false;};
    }

    private static double percent(ProviderClient.Window window){
        return window==null?-1:window.usedPercent();
    }

    static boolean hasQuota(UsageService.Provider provider){
        return provider.fiveHour()!=null||provider.week()!=null;
    }

    static String line(SettingsStore.Account account,UsageService.Provider p){
        StringBuilder out=new StringBuilder(MEASUREMENT)
                .append(",source=").append(tag(account.id()));
        char sep=' ';
        if(p.fiveHour()!=null){out.append(sep).append("five_hour_percent=").append(p.fiveHour().usedPercent());sep=',';}
        if(p.week()!=null){out.append(sep).append("week_percent=").append(p.week().usedPercent());sep=',';}
        if(p.period()!=null&&!p.period().isBlank()){out.append(sep).append("period=\"").append(text(p.period())).append('"');sep=',';}
        long time=p.observedAt()==null?Instant.now().getEpochSecond():p.observedAt();
        return out.append(' ').append(time*1_000_000_000L).toString();
    }

    static String heartbeatLine(SettingsStore.Account account,boolean signedIn){
        return HEARTBEAT_MEASUREMENT+",source="+tag(account.id())+" signed_in="+signedIn
                +",type=\""+text(account.type())+"\",name=\""+text(account.label())+'"'
                +" "+Instant.now().getEpochSecond()*1_000_000_000L;
    }

    /** A ready-to-paste Flux query: ids group the data, the latest heartbeat supplies display names only. */
    static String fluxScript(String bucket){
        String quoted=bucket.replace("\\","\\\\").replace("\"","\\\"");
        return """
                names = from(bucket: "%s")
                  |> range(start: 0, stop: v.timeRangeStop)
                  |> filter(fn: (r) => r._measurement == "vibedock_source_heartbeat" and r._field == "name")
                  |> group(columns: ["source"])
                  |> last()
                  |> keep(columns: ["source", "_value"])
                  |> rename(columns: {_value: "name"})

                usage = from(bucket: "%s")
                  |> range(start: v.timeRangeStart, stop: v.timeRangeStop)
                  |> filter(fn: (r) => r._measurement == "vibedock_usage")
                  |> filter(fn: (r) => r._field == "five_hour_percent" or r._field == "week_percent")
                  |> group(columns: ["source", "_field"])

                join(tables: {usage: usage, names: names}, on: ["source"])
                  |> map(fn: (r) => ({r with _value: 100.0 - r._value,
                    _field: r.name + " · " + (if r._field == "five_hour_percent" then "5 h free" else "Week free")}))
                  |> keep(columns: ["_time", "_value", "_field"])
                  |> group(columns: ["_field"])
                  |> sort(columns: ["_time"])
                  |> yield(name: "remaining")
                """.formatted(quoted,quoted);
    }

    private void queue(String line){
        synchronized(pendingPoints){
            if(pendingPoints.size()>=MAX_PENDING_POINTS)pendingPoints.removeFirst();
            pendingPoints.addLast(line);
        }
    }

    /** Sends what has piled up; on a failure the points go back into the queue and the next run tries again. */
    @Scheduled(fixedDelay=5_000)
    public void flushPoints(){
        Config current=settings.influx();
        List<String> batch;
        synchronized(pendingPoints){
            if(pendingPoints.isEmpty())return;
            if(!current.enabled()){pendingPoints.clear();return;}
            batch=new ArrayList<>(pendingPoints);
            pendingPoints.clear();
        }
        Delivery result=post(current,String.join("\n",batch)+"\n");
        delivery=result;
        if(!result.ok())synchronized(pendingPoints){
            for(int i=batch.size()-1;i>=0&&pendingPoints.size()<MAX_PENDING_POINTS;i--)pendingPoints.addFirst(batch.get(i));
        }
    }

    private Delivery post(Config target,String body){
        String time=Instant.now().toString();
        if(body.isBlank())return new Delivery(true,time,"",0,0);
        int points=(int)body.lines().filter(line->!line.isBlank()).count();
        try{
            URI uri=URI.create(target.url()+"/api/v2/write?precision=ns&org="
                    +URLEncoder.encode(target.org(),StandardCharsets.UTF_8)+"&bucket="
                    +URLEncoder.encode(target.bucket(),StandardCharsets.UTF_8));
            HttpResponse<String> response=http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8))
                    .header("Authorization","Token "+target.token())
                    .header("Content-Type","text/plain; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body,StandardCharsets.UTF_8)).build(),
                    HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()/100==2){
                LOG.info("Influx write: {} point(s) to {} (org {}, bucket {}), HTTP {}",points,target.url(),
                        target.org(),target.bucket(),response.statusCode());
                return new Delivery(true,time,"",points,response.statusCode());
            }
            String answer=response.body()==null?"":response.body().strip();
            String error="HTTP "+response.statusCode()
                    +(answer.isEmpty()?"":": "+answer.substring(0,Math.min(200,answer.length())));
            LOG.warn("Influx write failed: {}",error);
            return new Delivery(false,time,error,points,response.statusCode());
        }catch(IOException|RuntimeException failure){
            LOG.warn("Influx write failed: {}",failure.getMessage());
            return new Delivery(false,time,String.valueOf(failure.getMessage()),points,0);
        }catch(InterruptedException interrupted){
            Thread.currentThread().interrupt();
            return new Delivery(false,time,"interrupted",points,0);
        }
    }

    private static String tag(String value){
        return value.replace("\\","\\\\").replace(",","\\,").replace(" ","\\ ").replace("=","\\=")
                .replaceAll("[\\r\\n]+"," ");
    }

    private static String text(String value){
        return value.replace("\\","\\\\").replace("\"","\\\"").replaceAll("[\\r\\n]+"," ");
    }
}
