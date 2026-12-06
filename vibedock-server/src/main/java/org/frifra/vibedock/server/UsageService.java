package org.frifra.vibedock.server;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.Clock;
import java.time.Duration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class UsageService {
    /**
     * The reading of one source. period is null for the usual 5-hour and weekly windows; sources with a single
     * longer window (Cursor: the billing month) name it there and use only week.
     */
    public record Provider(String status,Long observedAt,ProviderClient.Window fiveHour,ProviderClient.Window week,String period) {
        public Provider(String status,Long observedAt,ProviderClient.Window fiveHour,ProviderClient.Window week){this(status,observedAt,fiveHour,week,null);}
        Provider withPeriod(String next){return new Provider(status,observedAt,fiveHour,week,next);}
    }
    /**
     * The name of a source's single window, or null for the usual 5-hour and weekly windows: Cursor bills by month,
     * and some Codex plans only have a window of about a month.
     */
    static String period(String type,Provider p){
        if(type.equals("cursor"))return "Month";
        if(type.equals("gemini"))return "Day";
        if(type.equals("grok"))return p!=null&&p.week()!=null&&p.week().seconds()>=20L*86400?"Month":"Week";
        if(p!=null&&p.fiveHour()==null&&p.week()!=null&&p.week().seconds()>=20L*86400)return "Month";
        return null;
    }
    /**
     * providers, labels, types and intervals are keyed by data source id, in the order of the sources; labels are the
     * display names, types the provider type (for icons, e.g. by another instance bridging to this one), intervals
     * the current polling interval in minutes where known (absent for a source never polled yet, e.g. a remote one
     * before its first fetch, or one this instance itself mirrors from a bridge).
     */
    public record Snapshot(int schemaVersion,long generatedAt,Map<String,Provider> providers,Map<String,String> labels,Map<String,String> types,Map<String,Integer> intervals,String appVersion) {
        public Snapshot { labels=labels==null?Map.of():labels; types=types==null?Map.of():types; intervals=intervals==null?Map.of():intervals; appVersion=appVersion==null?"":appVersion; }
        public Snapshot(int schemaVersion,long generatedAt,Map<String,Provider> providers,Map<String,String> labels,Map<String,String> types,Map<String,Integer> intervals){this(schemaVersion,generatedAt,providers,labels,types,intervals,"");}
        public Snapshot(int schemaVersion,long generatedAt,Map<String,Provider> providers,Map<String,String> labels){this(schemaVersion,generatedAt,providers,labels,Map.of(),Map.of());}
        public Snapshot(int schemaVersion,long generatedAt,Map<String,Provider> providers){this(schemaVersion,generatedAt,providers,Map.of());}
        /** Display name of a source; ids without a label are capitalised. */
        public String label(String id){
            String label=labels.get(id);if(label!=null)return label;
            return id.equals("codex")?"Codex":id.equals("claude")?"Claude":id.isEmpty()?id:id.substring(0,1).toUpperCase(Locale.ROOT)+id.substring(1);
        }
    }
    private final SettingsStore settings;
    private final ProviderClient client;
    private final DeviceSender devices;
    private final Clock clock;
    private final ApplicationInfo info;
    private volatile Map<String,Provider> readings=Map.of();
    /** How long the displays keep a source's last good reading while a poll gives no usable answer. */
    static final long CACHE_SECONDS=30*60L;
    /** The last reading with figures of each source (ok or partial), kept across waiting, errors and sign-in changes. */
    private final Map<String,Provider> lastGood=new ConcurrentHashMap<>();
    private volatile SettingsStore.Settings collectedFor;
    private final Map<String,PollPace> pace=new ConcurrentHashMap<>();
    /** Sources asked in the running collection whose readings are not published yet (displays then wait for them). */
    private final java.util.Set<String> unpublished=ConcurrentHashMap.newKeySet();
    /** Start of the running collection (epoch seconds, 0 when none) and how long collections take, smoothed. */
    private volatile long collectingSince;
    private volatile double collectSeconds=2;
    private static final Logger log=LoggerFactory.getLogger(UsageService.class);
    private final Map<String,String> logged=new ConcurrentHashMap<>();
    /** Logs a provider only when its status changes, so a steady state does not fill the log. */
    private void report(SettingsStore.Account account,String status,String detail){
        report(account.label()+" ("+account.typeLabel(account.type())+")",account.id(),status,detail);
    }
    private final Map<String,String> reasons=new ConcurrentHashMap<>();
    /** What the provider's last answer lacked, e.g. "HTTP 401"; for the administration only, never in the API. */
    public String reason(String id){return reasons.getOrDefault(id,"");}
    private void report(String name,String key,String status,String detail){
        reasons.put(key,status.equals("ok")||detail==null?"":detail);
        String line=status+(detail==null||detail.isEmpty()?"":" ("+detail+")");
        if(line.equals(logged.put(key,line)))return;
        if(status.equals("ok")||status.equals("partial"))log.info("{} usage: {}",name,line);
        else log.warn("{} usage: {}",name,line);
    }
    @Value("${vibedock.polling:true}") private boolean polling=true;
    /**
     * Developer mode ({@link SettingsStore#devBridgeUrl()}): mirrors another already-running instance's own
     * {@code /api/v1/usage} (e.g. one already signed in inside Docker) as additional, read-only sources, so a local
     * development instance can be exercised with real data without polling providers under its own sign-ins (two
     * processes refreshing the same provider's token can otherwise invalidate each other). Purely additive: this
     * instance's own configured sources keep polling, pacing and sign-in renewal exactly as without a bridge; the
     * mirrored sources are merged in by {@link SettingsStore#effective()} and never touch the real, persisted account
     * list. Fetched on its own schedule, paced by the remote's own reported interval where known.
     */
    private static final tools.jackson.databind.ObjectMapper BRIDGE_JSON=JsonCompatibility.mapper();
    private final HttpClient bridgeHttp=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    /** The bridge-mirrored sources' own readings, kept apart from {@link #readings} (which stays local-only). */
    private volatile Map<String,Provider> remoteReadings=Map.of();
    /** Earliest epoch second the bridge may be asked again; paced by the remote's own shortest reported interval. */
    private volatile long nextBridgeAt;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private SignInRenewal renewal;
    /** DEMO_USAGE: sources need no sign-in, DemoUsage makes up their readings. */
    @org.springframework.beans.factory.annotation.Value("${vibedock.demo-usage:false}") private boolean demo;
    public UsageService(SettingsStore settings,ProviderClient client,DeviceSender devices,Clock clock,ApplicationInfo info) {
        this.settings=settings; this.client=client; this.devices=devices; this.clock=clock; this.info=info;
    }
    /** The true state of every source (administration, support file). */
    public Snapshot snapshot() { return snapshot(false); }
    /**
     * What the displays get: a source that waits, is unavailable, failed or went stale keeps its last reading with
     * figures (and its observation time) for CACHE_SECONDS. Sign-in problems, rate limits and pauses are shown as they are.
     */
    public Snapshot displayed() { return snapshot(true); }
    private static boolean transientState(String status){
        return switch(status){case "waiting","unavailable","upstream_error","invalid_response","stale"->true;default->false;};
    }
    /**
     * Made-up usage for a mirrored source, shown instead of what the bridge actually reports while
     * {@link SettingsStore#demoRemoteUsage()} is on: lets the UI be tried out with a bridge configured but not
     * actually reachable or carrying real provider data. Same formula as {@link DemoUsage}, keyed on the source id.
     */
    private static Provider demoRemoteReading(String id,long now){
        long five=5*3600,week=7*86400;int seed=Math.floorMod(id.hashCode(),1000);
        long fiveStart=now-Math.floorMod(now+seed*37L,five),weekStart=now-Math.floorMod(now+seed*611L,week);
        double fiveUsed=Math.min(100,seed%35+(now-fiveStart)*70.0/five),weekUsed=Math.min(100,seed%25+(now-weekStart)*60.0/week);
        return new Provider("ok",now,new ProviderClient.Window(fiveUsed,fiveStart+five,five),new ProviderClient.Window(weekUsed,weekStart+week,week));
    }
    private Snapshot snapshot(boolean cached) {
        Map<String,Provider> view=new LinkedHashMap<>();Map<String,String> labels=new LinkedHashMap<>();
        Map<String,String> types=new LinkedHashMap<>();Map<String,Integer> intervals=new LinkedHashMap<>();
        long now=clock.instant().getEpochSecond();
        var s=settings.effective();
        for (var account:s.accounts()) {
            String name=account.id();var credential=account.manual();labels.put(name,account.label());types.put(name,account.type());
            Provider p=account.remote() ? (settings.demoRemoteUsage() ? demoRemoteReading(name,now) : remoteReadings.getOrDefault(name,new Provider("waiting",null,null,null)))
                    : account.suspended() ? new Provider("suspended",null,null,null)
                    : credential.token().isBlank()&&!demo ? new Provider("unconfigured",null,null,null)
                    : collected(account) ? readings.getOrDefault(name,new Provider("waiting",null,null,null))
                    : new Provider("waiting",null,null,null);
            if (!account.remote() && p.observedAt()!=null && now-p.observedAt()>staleAfter(name) && (p.status().equals("ok") || p.status().equals("partial")))
                p=new Provider("stale",p.observedAt(),null,null);
            var good=cached&&transientState(p.status())?lastGood.get(name):null;
            if (good!=null && now-good.observedAt()<=CACHE_SECONDS) {
                var five=current(good.fiveHour(),now);var week=current(good.week(),now);
                if (five!=null||week!=null) p=new Provider(good.status(),good.observedAt(),five,week);
            }
            view.put(name,p.withPeriod(period(account.type(),p)));
            var interval=interval(name);if(interval!=null)intervals.put(name,interval);
        }
        return new Snapshot(1,now,Collections.unmodifiableMap(view),Collections.unmodifiableMap(labels),
                Collections.unmodifiableMap(types),Collections.unmodifiableMap(intervals),info.getVersion());
    }
    private long staleAfter(String name) {
        var p=pace.get(name);return p==null?settings.polling().minMinutes()*60L+PollPace.GRACE:p.staleAfterSeconds();
    }
    /**
     * When the readings of some sources can change next (epoch seconds): the earliest next poll plus the time a
     * collection takes and two seconds, or the moment a reading turns stale. Pending while one of them is due or asked
     * but not yet published; the time is then when the running collection should be done. Long.MAX_VALUE when none of
     * them is polled (not configured, paused, polling off).
     */
    public record Schedule(long at,boolean pending) {}
    public Schedule schedule(java.util.Collection<String> ids) {
        long now=clock.instant().getEpochSecond();int settle=(int)Math.ceil(collectSeconds)+2;
        long at=Long.MAX_VALUE;boolean pending=false;
        for (String id:ids) {
            var p=pace.get(id);
            if (unpublished.contains(id)||p!=null&&p.nextAt()<=now) { pending=true; continue; }
            if (p==null) continue;
            at=Math.min(at,p.nextAt()+settle);
            var r=readings.get(id);
            // A reading that is stale already changes nothing more until the next poll (e.g. after the interval was
            // shortened while the next poll stays): only a stale moment still to come counts.
            long stale=r==null||r.observedAt()==null?0:r.observedAt()+p.staleAfterSeconds()+1;
            if (stale>now&&(r.status().equals("ok")||r.status().equals("partial"))) at=Math.min(at,stale);
        }
        if (!pending) return new Schedule(at,false);
        long since=collectingSince;
        return new Schedule(Math.max(now+2,(since>0?since:now)+settle),true);
    }
    /** The current update interval of a source in minutes; null before its first poll. */
    public Integer interval(String id) {
        var p=pace.get(id);return p==null?null:p.minutes();
    }
    /** First values right after start; the full-minute schedule takes over from there. */
    @EventListener(ApplicationReadyEvent.class)
    public void started() {
        if (!polling) { firstCollection.complete(null); return; }
        Thread.ofVirtual().name("usage-first-poll").start(()->{
            try { collect(false); } finally { firstCollection.complete(null); }
        });
    }
    private final java.util.concurrent.CompletableFuture<Void> firstCollection=new java.util.concurrent.CompletableFuture<>();
    /** Completes once the readings collected right after start are available (or collection is off). */
    java.util.concurrent.CompletableFuture<Void> firstCollection() { return firstCollection; }
    private void pollNow() { if (polling) Thread.ofVirtual().name("usage-first-poll").start(()->collect(false)); }
    /**
     * While rate limited, the last values stay visible with a hint on the display. A window whose reset time has
     * passed is dropped, because its value no longer applies.
     */
    private Provider rateLimited(Provider last,long now) {
        if (last==null) return new Provider("rate_limited",null,null,null);
        return new Provider("rate_limited",last.observedAt(),current(last.fiveHour(),now),current(last.week(),now));
    }
    private static ProviderClient.Window current(ProviderClient.Window w,long now) { return w!=null&&(w.resetsAt()<=0||w.resetsAt()>now)?w:null; }
    /** Scheduled poll on every full minute; each provider is only asked when its pace says so. */
    @Scheduled(cron="0 * * * * *")
    public void scheduled() { collect(false); }
    /** Manual refresh from the administration; still respects a rate-limit back-off. */
    public void refresh() { collect(true); }
    private synchronized void collect(boolean manual) {
        long started=System.nanoTime();collectingSince=clock.instant().getEpochSecond();
        try { collectNow(manual); }
        finally {
            if (!unpublished.isEmpty()) collectSeconds=.7*collectSeconds+.3*Math.min(60,(System.nanoTime()-started)/1e9);
            unpublished.clear();collectingSince=0;
        }
    }
    private void collectNow(boolean manual) {
        // Grok, Gemini and Claude sign-ins are renewed by their CLI shortly before they expire.
        if (renewal!=null&&!demo) for (var a:settings.get().accounts())
            if (a.manual().token().isBlank()&&!a.suspended()) renewal.renewIfDue(a,settings.authDirectory(a));
        var configuration=settings.effective(); Map<String,Provider> next=new LinkedHashMap<>();
        for (var account:configuration.accounts()) {
            String name=account.id();var credential=account.manual();
            // Bridge-mirrored sources are collected on their own schedule (collectBridge); nothing to do for them here.
            if (account.remote()) continue;
            if (account.suspended()) { pace.remove(name); next.put(name,new Provider("suspended",null,null,null)); continue; }
            if (credential.token().isBlank()&&!demo) { pace.remove(name); next.put(name,new Provider("unconfigured",null,null,null)); continue; }
            var last=readings.get(name);Long previous=last==null?null:last.observedAt();
            var polling=settings.polling();
            var p=pace.computeIfAbsent(name,k->new PollPace(polling));p.configure(polling);
            long now=clock.instant().getEpochSecond();int before=p.minutes();
            // A sign-in that changed since the last collection is asked at once (not only when its pace says so).
            if (!p.due(now,manual||!collected(account))) {
                next.put(name,p.limited()?rateLimited(last,now):last!=null?last:new Provider("waiting",null,null,null));
                continue;
            }
            unpublished.add(name);
            try {
                var r=client.fetch(account.type(),credential);
                boolean single=period(account.type(),new Provider("ok",null,r.fiveHour(),r.week()))!=null;
                String status=r.fiveHour()==null && r.week()==null ? "unavailable"
                        : !single && (r.fiveHour()==null || r.week()==null) ? "partial":"ok";
                p.success(now);report(account,status,"");interval(account,before,p,"no HTTP 429 for a while, trying a shorter one");
                var fresh=new Provider(status,clock.instant().getEpochSecond(),r.fiveHour(),r.week());
                next.put(name,fresh);if(!status.equals("unavailable"))lastGood.put(name,fresh);
            } catch (ProviderClient.Failure e) {
                if (e.status.equals("rate_limited")) { p.rateLimited(now,e.retryAt); next.put(name,rateLimited(last,now)); }
                report(account,e.status,e.detail+(e.status.equals("rate_limited")?", next try in "+p.waitMinutes(now)+" min":""));
                if (e.status.equals("rate_limited")) interval(account,before,p,"after HTTP 429");
                else { p.failed(now); next.put(name,new Provider(e.status,previous,null,null)); }
            }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            catch (Exception e) { p.failed(now); report(account,"upstream_error",e.toString()); reasons.put(name,"no answer from the provider"); next.put(name,new Provider("upstream_error",previous,null,null)); }
        }
        pace.keySet().retainAll(configuration.accounts().stream().filter(a->!a.remote()).map(SettingsStore.Account::id).toList());
        lastGood.keySet().retainAll(configuration.accounts().stream().map(SettingsStore.Account::id).toList());
        if (!configuration.equals(settings.effective())) return;
        readings=Map.copyOf(next);
        collectedFor=configuration;
        devices.send(configuration.devices(),displayed());
    }
    /**
     * Developer mode: refetches the bridge's {@code /api/v1/usage} and republishes its accounts as this instance's
     * mirrored, read-only sources (see {@link SettingsStore#updateRemoteAccounts}) — entirely independent of the
     * regular per-minute collection above, so the instance's own real sources are never affected by it, including
     * while the bridge is unreachable. Paced by the remote's own shortest reported interval (falling back to one
     * minute before it is known), never faster than every ten seconds nor slower than every ten minutes.
     */
    @Scheduled(fixedDelay=5000,initialDelay=5000)
    void collectBridge() {
        String url=settings.devBridgeUrl();
        if (url.isBlank()) { if(!remoteReadings.isEmpty())remoteReadings=Map.of(); return; }
        long now=clock.instant().getEpochSecond();
        if (now<nextBridgeAt) return;
        var result=fetchBridge(url);
        lastBridgeTest=result;
        nextBridgeAt=now+(result.ok()?result.pollSeconds():60);
        if (!result.ok()) { log.warn("Usage bridge {}: {}",url,result.error()); return; }
        devices.send(settings.get().devices(),displayed());
    }
    /**
     * The most common cause of an empty developer mode is not reachability but the remote's own {@code Allowed IPs}
     * (Settings → Network on that instance): {@code /api/v1/usage} answers 403 to a peer it does not list, silently
     * as far as this instance's UI is concerned otherwise. This result is what the "Test" button on the Developer
     * settings shows, so that is visible without reading the log.
     */
    public record BridgeTest(boolean ok,int httpStatus,String error,Map<String,String> labels,long pollSeconds,String remoteVersion) {}
    /** One synchronous bridge fetch, outside the regular schedule. On success it also publishes the mirrored sources
     * at once, so "Test" doubles as "refresh now" instead of waiting for the next scheduled tick. */
    public BridgeTest testBridge(String url) {
        var result=fetchBridge(url);
        lastBridgeTest=result;
        if (result.ok()) devices.send(settings.get().devices(),displayed());
        return result;
    }
    /** The outcome of the last bridge fetch (scheduled or manual "Test"), or null before the first one. */
    public BridgeTest lastBridgeTest() { return lastBridgeTest; }
    private volatile BridgeTest lastBridgeTest;
    /**
     * The remote's {@code /api/v1/usage} address, built from the configured address's own components rather than
     * by patching its path with a regex (CodeQL: a crafted trailing-slash run could make that regex slow). The
     * address itself is an address the admin typed into this instance's own Settings, on purpose, to name another
     * instance to mirror -- usually one on the same machine, LAN or Docker network -- so, unlike a URL taken from
     * a request, it is deliberately not restricted to public, non-local targets.
     */
    private static URI bridgeUsageUri(String rawUrl) {
        var base=URI.create(rawUrl.trim());
        String scheme=base.getScheme();
        if (scheme==null||!(scheme.equalsIgnoreCase("http")||scheme.equalsIgnoreCase("https")))
            throw new IllegalArgumentException("Only http:// or https:// addresses are allowed.");
        if (base.getHost()==null||base.getHost().isBlank())
            throw new IllegalArgumentException("Address must include a host name.");
        if (base.getUserInfo()!=null)
            throw new IllegalArgumentException("User info in address is not allowed.");
        try {
            return new URI(base.getScheme(),null,base.getHost(),base.getPort(),"/api/v1/usage",null,null);
        } catch (java.net.URISyntaxException e) { throw new IllegalArgumentException("Invalid address",e); }
    }
    private BridgeTest fetchBridge(String url) {
        if (url==null||url.isBlank()) return new BridgeTest(false,0,"No address set",Map.of(),60,"");
        Snapshot remote;int status;
        try {
            var uri=bridgeUsageUri(url);
            var response=bridgeHttp.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            status=response.statusCode();
            if (status!=200) {
                String why=status==403?"rejected (403) — add this instance's address to the remote's own Allowed IPs, under its Settings → Network"
                        :status==404?"no such address (404) — check the remote's own address and API port (not its administration port)"
                        :"HTTP "+status;
                return new BridgeTest(false,status,why,Map.of(),60,"");
            }
            remote=BRIDGE_JSON.readValue(response.body(),Snapshot.class);
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); return new BridgeTest(false,0,"Interrupted",Map.of(),60,""); }
        catch (java.net.ConnectException|java.net.http.HttpConnectTimeoutException e) { return new BridgeTest(false,0,"Could not connect: "+e.getMessage(),Map.of(),60,""); }
        catch (Exception e) { return new BridgeTest(false,0,"No usable answer ("+e.getClass().getSimpleName()+"): "+e.getMessage(),Map.of(),60,""); }
        Map<String,Provider> next=new LinkedHashMap<>();List<SettingsStore.Account> accounts=new ArrayList<>();
        Map<String,String> labels=new LinkedHashMap<>();
        int shortest=Integer.MAX_VALUE;
        for (var id:remote.providers().keySet()) {
            var p=remote.providers().get(id);String type=remote.types().getOrDefault(id,"");
            next.put(id,p.withPeriod(period(type,p)));
            if (p.status().equals("ok")||p.status().equals("partial")) lastGood.put(id,p);
            accounts.add(new SettingsStore.Account(id,type,remote.label(id),null,false,true));
            labels.put(id,remote.label(id)+" ("+p.status()+")");
            Integer interval=remote.intervals().get(id);if(interval!=null)shortest=Math.min(shortest,interval);
        }
        remoteReadings=Map.copyOf(next);
        settings.updateRemoteAccounts(accounts);
        long pollSeconds=Math.min(600,Math.max(10,(shortest==Integer.MAX_VALUE?60:shortest*60)));
        // Visible proof of what was actually fetched and published, without needing the "Test" button: a dropped id
        // (an id a local source already uses) is logged separately, by SettingsStore#effective, whenever it is next merged.
        log.info("Usage bridge {}: {} source(s) published: {}",url,accounts.size(),labels);
        return new BridgeTest(true,200,remote.providers().isEmpty()?"Reached, but the remote has no data source configured":null,labels,pollSeconds,remote.appVersion());
    }
    /**
     * Sources were paused, resumed, renamed or reordered: every source keeps its values, their time and its polling
     * pace (configurationChanged would show all of them as waiting until the next collection); a resumed one is
     * polled right away.
     */
    public synchronized void suspensionChanged() {
        var configuration=settings.effective();Map<String,Provider> next=new LinkedHashMap<>(readings);
        for (var account:configuration.accounts()) {
            var last=readings.get(account.id());
            if (account.suspended()) { pace.remove(account.id()); next.put(account.id(),new Provider("suspended",null,null,null)); }
            else if (last!=null && last.status().equals("suspended")) next.remove(account.id());
        }
        readings=Map.copyOf(next);collectedFor=configuration;
        devices.send(configuration.devices(),displayed());
        pollNow();
    }
    /** Changed sources are polled again at once; each keeps the interval it learned (unless it waits for a 429). */
    public synchronized void configurationChanged() { readings=Map.of(); collectedFor=null; pace.values().forEach(PollPace::restart); pollNow(); }
    /**
     * A source form or browser sign-in was saved. Keep every current reading and pacing decision: collectNow compares
     * the new effective credentials with collectedFor and asks only a source whose type or credential changed.
     */
    public synchronized void credentialsChanged() { pollNow(); }
    /**
     * Whether the last collection used this source as it is now (same type and sign-in). A sign-in that changed (a
     * renewed token, another account) makes only this source wait for a new reading; the others keep theirs.
     * Before, any change of any sign-in file showed every source as waiting ("not ready" on the displays) until the
     * next full minute.
     */
    private volatile long lastSignInCollection;
    private boolean collected(SettingsStore.Account account) {
        var last=collectedFor;if(last==null)return false;
        var before=last.account(account.id());
        return before.isPresent()&&before.get().type().equals(account.type())&&before.get().manual().equals(account.manual());
    }
    /** Looks every few seconds whether a sign-in changed and collects at once, so a renewed token costs seconds, not a minute. */
    @Scheduled(fixedDelay=5000,initialDelay=30000)
    void watchSignIns() {
        if (!polling||collectedFor==null) return;
        long now=clock.instant().getEpochSecond();
        if (now-lastSignInCollection<30) return; // never more often than every 30 s, whatever the files do
        var changed=settings.effective().accounts().stream().filter(a->!a.suspended()&&!(a.manual().token().isBlank()&&!demo)&&!collected(a)).map(SettingsStore.Account::label).toList();
        if (changed.isEmpty()) return;
        lastSignInCollection=now;
        log.info("Sign-in of {} changed; collecting at once",String.join(", ",changed));
        collect(false);
    }
    /** Tests: every source starts without a learned interval or back-off. */
    synchronized void forgetPacing() { pace.clear(); }
    /** New update interval settings: every source keeps its interval within the new bounds. */
    public synchronized void pollingChanged() { var polling=settings.polling(); pace.values().forEach(p->p.configure(polling)); }
    /** Dynamic intervals: every change goes to the log, so one can follow how a source settles. */
    private void interval(SettingsStore.Account account,int before,PollPace p,String why){
        if(p.dynamic()&&p.minutes()!=before)
            log.info("{} ({}) usage: interval {} → {} min ({})",account.label(),account.typeLabel(account.type()),before,p.minutes(),why);
    }
}
