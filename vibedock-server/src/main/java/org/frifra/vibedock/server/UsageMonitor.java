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
 * Reports the usage of every connected source to InfluxDB v2, the same way PlcDock reports its PLCs (see
 * {@code HealthMonitor} there): a point whenever a reading changes, and a heartbeat for an unchanged one, so Influx
 * draws clean curves without counting anything here. A source keeps its id as the tag, so a rename does not start a
 * new series. Settings in {@code influx.json} of the data directory; suspended sources are left out.
 * <p>Measurement {@code vibedock_usage}, tags {@code source} (the id), {@code type} and {@code name}, fields
 * {@code five_hour_percent}, {@code week_percent}, {@code status}, {@code period} and {@code changed}.
 */
@Service
public class UsageMonitor {
    private static final Logger LOG=LoggerFactory.getLogger(UsageMonitor.class);
    static final String MEASUREMENT="vibedock_usage";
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

    /** The last reported reading of a source and when it was reported, to report changes and heartbeats only. */
    private record Seen(String reading,long reportedAt) {}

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
        synchronized(seen){seen.clear();}
        LOG.info("Influx reporting {} (heartbeat every {} min)",next.enabled()?"on":"off",next.heartbeatMinutes());
    }

    /** Looks at every source once a minute: a changed reading becomes a point, an unchanged one after the heartbeat. */
    @Scheduled(fixedDelay=60_000,initialDelay=20_000)
    public void sample(){
        if(!settings.influx().enabled())return;
        collect(false);
    }

    /** Writes every source now, whether it changed or not (the Check now button). */
    public void runNow(){
        collect(true);
        flushPoints();
    }

    private void collect(boolean all){
        Config current=settings.influx();
        long heartbeat=Duration.ofMinutes(current.heartbeatMinutes()).toSeconds();
        var snapshot=usage.snapshot();
        long now=Instant.now().getEpochSecond();
        for(var account:settings.effective().accounts()){
            if(account.suspended())continue;
            var provider=snapshot.providers().get(account.id());
            if(provider==null)continue;
            String reading=fingerprint(provider);
            boolean changed;
            synchronized(seen){
                Seen last=seen.get(account.id());
                changed=last==null||!last.reading().equals(reading);
                if(!all&&!changed&&last!=null&&now-last.reportedAt()<heartbeat)continue;
                seen.put(account.id(),new Seen(reading,now));
            }
            queue(line(account,provider,changed));
        }
    }

    private static String fingerprint(UsageService.Provider p){
        return p.status()+"|"+percent(p.fiveHour())+"|"+percent(p.week())+"|"+(p.observedAt()==null?"":p.observedAt());
    }

    private static double percent(ProviderClient.Window window){
        return window==null?-1:window.usedPercent();
    }

    static String line(SettingsStore.Account account,UsageService.Provider p,boolean changed){
        StringBuilder out=new StringBuilder(MEASUREMENT)
                .append(",source=").append(tag(account.id()))
                .append(",type=").append(tag(account.type()))
                .append(",name=").append(tag(account.label()))
                .append(" status=\"").append(text(account.suspended()?"suspended":p.status())).append('"');
        if(p.fiveHour()!=null)out.append(",five_hour_percent=").append(p.fiveHour().usedPercent());
        if(p.week()!=null)out.append(",week_percent=").append(p.week().usedPercent());
        if(p.period()!=null&&!p.period().isBlank())out.append(",period=\"").append(text(p.period())).append('"');
        out.append(",changed=").append(changed);
        long time=p.observedAt()==null?Instant.now().getEpochSecond():p.observedAt();
        return out.append(' ').append(time*1_000_000_000L).toString();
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
