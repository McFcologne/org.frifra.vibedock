package org.frifra.vibedock.server;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.Clock;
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
    /** providers and labels are keyed by data source id, in the order of the sources; labels are the display names. */
    public record Snapshot(int schemaVersion,long generatedAt,Map<String,Provider> providers,Map<String,String> labels) {
        public Snapshot { labels=labels==null?Map.of():labels; }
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
    @org.springframework.beans.factory.annotation.Autowired(required=false) private SignInRenewal renewal;
    /** DEMO_USAGE: sources need no sign-in, DemoUsage makes up their readings. */
    @org.springframework.beans.factory.annotation.Value("${vibedock.demo-usage:false}") private boolean demo;
    public UsageService(SettingsStore settings,ProviderClient client,DeviceSender devices,Clock clock) {
        this.settings=settings; this.client=client; this.devices=devices; this.clock=clock;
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
    private Snapshot snapshot(boolean cached) {
        Map<String,Provider> view=new LinkedHashMap<>();Map<String,String> labels=new LinkedHashMap<>(); long now=clock.instant().getEpochSecond();
        var s=settings.effective();
        for (var account:s.accounts()) {
            String name=account.id();var credential=account.manual();labels.put(name,account.label());
            Provider p=account.suspended() ? new Provider("suspended",null,null,null)
                    : credential.token().isBlank()&&!demo ? new Provider("unconfigured",null,null,null)
                    : collected(account) ? readings.getOrDefault(name,new Provider("waiting",null,null,null))
                    : new Provider("waiting",null,null,null);
            if (p.observedAt()!=null && now-p.observedAt()>staleAfter(name) && (p.status().equals("ok") || p.status().equals("partial")))
                p=new Provider("stale",p.observedAt(),null,null);
            var good=cached&&transientState(p.status())?lastGood.get(name):null;
            if (good!=null && now-good.observedAt()<=CACHE_SECONDS) {
                var five=current(good.fiveHour(),now);var week=current(good.week(),now);
                if (five!=null||week!=null) p=new Provider(good.status(),good.observedAt(),five,week);
            }
            view.put(name,p.withPeriod(period(account.type(),p)));
        }
        return new Snapshot(1,now,Collections.unmodifiableMap(view),Collections.unmodifiableMap(labels));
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
        pace.keySet().retainAll(configuration.accounts().stream().map(SettingsStore.Account::id).toList());
        lastGood.keySet().retainAll(configuration.accounts().stream().map(SettingsStore.Account::id).toList());
        if (!configuration.equals(settings.effective())) return;
        readings=Map.copyOf(next);
        collectedFor=configuration;
        devices.send(configuration.devices(),displayed());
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
