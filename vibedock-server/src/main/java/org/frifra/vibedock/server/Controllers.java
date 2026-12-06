package org.frifra.vibedock.server;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;

/**
 * The administration pages: Overview (read only), Devices, Data sources and Server. The design editor is
 * {@link DesignController}. Each page shows and saves only its own settings.
 */
@Controller
class Controllers {
    private final SettingsStore store;
    private final UsageService usage;
    private final DeviceSender devices;
    private final ClientRegistry clients;
    private final ServerAddresses addresses;
    private final StorageErrors storage;
    private final String dataDir,logDir;
    private final Firmware firmware;
    private final ApplicationInfo info;
    private final AdminAccount admin;
    Controllers(SettingsStore store,UsageService usage,DeviceSender devices,ClientRegistry clients,ServerAddresses addresses,StorageErrors storage,
                Firmware firmware,ApplicationInfo info,AdminAccount admin,@Value("${vibedock.data-dir}") String dataDir,@Value("${vibedock.log-dir}") String logDir) {
        this.store=store; this.usage=usage; this.devices=devices;this.clients=clients;this.addresses=addresses;
        this.storage=storage;this.firmware=firmware;this.info=info;this.admin=admin;this.dataDir=dataDir;this.logDir=logDir;
    }
    @org.springframework.beans.factory.annotation.Autowired private UsageMonitor monitor;
    @org.springframework.beans.factory.annotation.Autowired private DesignService designs;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private BatteryLevels batteryLevels;
    @org.springframework.beans.factory.annotation.Autowired private ImageColorSettings imageColors;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private DeviceDiagnostics diagnostics;
    @org.springframework.beans.factory.annotation.Value("${vibedock.admin-auth:password}") private String auth;
    @org.springframework.beans.factory.annotation.Value("${vibedock.demo-usage:false}") private boolean demo;
    /** Without sign-in (ADMIN_AUTH=none) the login page, e.g. a bookmark or after "Sign out", leads to the administration. */
    @GetMapping("/login") String login() { return "none".equals(auth) ? "redirect:/index.html" : "login"; }
    /** The address of the administration port alone, e.g. a bookmark, opens the overview instead of a 404 page. */
    @GetMapping("/") String root() { return "redirect:/index.html"; }
    /** Read only, authenticated bootstrap for writes from a page whose servlet session has expired. */
    @GetMapping("/internal/csrf") @ResponseBody
    Map<String,String> csrf(org.springframework.security.web.csrf.CsrfToken token){
        return Map.of("token",token.getToken(),"headerName",token.getHeaderName(),"parameterName",token.getParameterName());
    }
    @GetMapping("/api/v1/usage") @ResponseBody
    UsageService.Snapshot api() { return usage.snapshot(); }
    /** The user manual, opened in the browser's PDF viewer. */
    @GetMapping("/docs/manual/vibedock-manual.pdf") ResponseEntity<Resource> manual(){
        var file=info.manual().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,"inline; filename=\"vibedock-manual-"+info.getVersion().replace("-dirty","-snapshot")+".pdf\"")
                .body(new FileSystemResource(file));
    }
    /** The project README inside the administration (the Docker image carries it), like the manual's footer link. */
    @GetMapping("/readme.html") String readme(){
        if(info.readmeDir().isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return "readme";
    }
    /** The documents and the pictures they show, below the README directory only. */
    @GetMapping("/internal/readme/files/{*path}") ResponseEntity<Resource> readmeFile(@PathVariable String path){
        var dir=info.readmeDir().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND)).toAbsolutePath().normalize();
        var file=dir.resolve(path.replaceFirst("^/+","")).normalize();
        if(!file.startsWith(dir)||!java.nio.file.Files.isRegularFile(file))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var name=file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        var type=name.endsWith(".png")?MediaType.IMAGE_PNG:name.endsWith(".svg")?MediaType.parseMediaType("image/svg+xml")
                :name.endsWith(".md")||name.equals("license")||name.equals("notice")?MediaType.parseMediaType("text/plain;charset=UTF-8"):null;
        if(type==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.ok().contentType(type).header("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'")
                .header("X-Content-Type-Options","nosniff").body(new FileSystemResource(file));
    }
    @ModelAttribute("storageProblem") String storageProblem(){return storage.writeProblem();}

    @GetMapping("/index.html") String overview(Model model) {
        var snapshot=usage.snapshot();
        model.addAttribute("snapshot",snapshot);
        Map<String,String> figures=new LinkedHashMap<>();
        snapshot.providers().forEach((id,p)->figures.put(id,figures(p)));
        model.addAttribute("figures",figures);
        model.addAttribute("badges",badges(snapshot.providers()));model.addAttribute("reasons",reasons(snapshot.providers()));
        var effective=store.effective();
        Map<String,String> sourceDetails=new LinkedHashMap<>();
        for(var account:effective.accounts()){
            boolean configured=!account.manual().token().isBlank();
            sourceDetails.put(account.id(),account.remote()?SettingsStore.Account.typeLabel(account.type())+" · remote, "+store.devBridgeUrl()
                    :SettingsStore.Account.typeLabel(account.type())+" · "+(configured?"credentials stored":"not connected"));
        }
        model.addAttribute("sourceDetails",sourceDetails);
        Map<String,String> sourceTypes=new LinkedHashMap<>();
        for(var account:effective.accounts())sourceTypes.put(account.id(),account.type());
        model.addAttribute("sourceTypes",sourceTypes);
        Map<String,Boolean> sourceRemote=new LinkedHashMap<>();
        for(var account:effective.accounts())sourceRemote.put(account.id(),account.remote());
        model.addAttribute("sourceRemote",sourceRemote);
        model.addAttribute("bridgeUrl",store.devBridgeUrl());
        model.addAttribute("bridgeVersion",usage.lastBridgeTest()==null?"":usage.lastBridgeTest().remoteVersion());
        model.addAttribute("defaultScheme",designs.effectiveScheme(clients.defaultDesign().scheme()).label);
        model.addAttribute("deviceStatus",devices.status());
        var views=clients.views();
        model.addAttribute("clients",views);model.addAttribute("networks",networks());
        long following=views.stream().filter(c->!c.overridden()).count();
        model.addAttribute("defaultUsers",views.isEmpty()?null:following==0?(views.size()==1?"The display has its own design":"All "+views.size()+" displays have their own design")
                :following==views.size()?"Used by all "+views.size()+(views.size()==1?" display":" displays"):"Used by "+following+" of "+views.size()+" displays");
        model.addAttribute("firmwareVersions",firmware.versions());
        return "admin";
    }
    /** Remaining share per window as on the display, e.g. "5h 80 % · Week 74 % left"; empty without values. */
    /** The badge text of a source's state, as the overview and the data sources page show it. */
    static String badge(UsageService.Provider p){
        return switch(p.status()){
            case "ok"->"Current";case "suspended"->"Paused";case "partial"->"Partial";case "waiting"->"Waiting";
            case "unconfigured"->"Not connected";case "authentication_required"->"Sign-in required";case "rate_limited"->"Rate limited";
            case "upstream_error"->"Provider error";case "invalid_response"->"Invalid answer";case "unavailable"->"Unavailable";case "stale"->"Stale";
            default->{String text=p.status().replace('_',' ');yield text.isEmpty()?text:Character.toUpperCase(text.charAt(0))+text.substring(1);}
        };
    }
    /** Why a source shows no current figures, below its badge; empty while it is current, paused or waiting. */
    String reason(String id,UsageService.Provider p){
        String detail=usage.reason(id);
        String text=switch(p.status()){
            case "ok","suspended","waiting"->"";
            case "unconfigured"->"Not signed in yet";
            case "authentication_required"->"Sign in again under Manage"+(detail.isEmpty()?"":" ("+detail+")");
            case "partial"->"The provider reports only one of the two windows";
            default->detail.isEmpty()?(p.status().equals("unavailable")?"The provider answered without usage figures":""):detail;
        };
        return text.isEmpty()?text:Character.toUpperCase(text.charAt(0))+text.substring(1);
    }
    private Map<String,String> badges(Map<String,UsageService.Provider> providers){
        Map<String,String> out=new LinkedHashMap<>();providers.forEach((id,p)->out.put(id,badge(p)));return out;
    }
    private Map<String,String> reasons(Map<String,UsageService.Provider> providers){
        Map<String,String> out=new LinkedHashMap<>();providers.forEach((id,p)->out.put(id,reason(id,p)));return out;
    }
    /** Current state of every source, for the pages to update their badges while a collection is pending. */
    @GetMapping(value="/internal/sources/state.json",produces="application/json") @ResponseBody Map<String,Map<String,String>> sourceState(){
        Map<String,Map<String,String>> out=new LinkedHashMap<>();
        usage.snapshot().providers().forEach((id,p)->out.put(id,Map.of("status",p.status(),"badge",badge(p),"figures",figures(p),"reason",reason(id,p))));
        return out;
    }
    static String figures(UsageService.Provider p){
        List<String> parts=new ArrayList<>();
        if(p.period()==null&&p.fiveHour()!=null)parts.add("5h "+left(p.fiveHour()));
        if(p.week()!=null)parts.add((p.period()==null?"Week":p.period())+" "+left(p.week()));
        return parts.isEmpty()?"":String.join(" · ",parts)+" left";
    }
    private static String left(ProviderClient.Window w){return String.format(Locale.ROOT,"%.0f %%",Math.max(0,Math.min(100,100-w.usedPercent())));}
    /** Wi-Fi, signal and the address the last pull used, per display (as far as known since the server started). */
    private Map<String,DeviceDiagnostics.Network> networks(){
        var networks=new java.util.HashMap<String,DeviceDiagnostics.Network>();
        for(var c:clients.views()){
            var n=diagnostics==null?null:diagnostics.network(c.identifier());
            if(n==null&&demo)n=DemoUsage.network(c.identifier());  // DEMO_USAGE: real values always come first
            if(n!=null)networks.put(c.identifier(),n);
        }
        return networks;
    }
    @GetMapping("/devices.html") String devices(Model model,HttpServletRequest request) {
        model.addAttribute("clients",clients.views());
        var batteryOn=new HashSet<String>();var batteryText=new HashMap<String,String>();var batteryState=new HashMap<String,String>();
        if(batteryLevels!=null)for(var view:clients.views())if(view.web()==null&&view.board().batteryPowerSaving()){
            var level=batteryLevels.level(view.identifier());
            if(batteryLevels.enabled(view.identifier()))batteryOn.add(view.identifier());
            batteryText.put(view.identifier(),BatteryLevels.describe(level));
            batteryState.put(view.identifier(),level.state());
        }
        model.addAttribute("batteryOn",batteryOn);model.addAttribute("batteryText",batteryText);model.addAttribute("batteryState",batteryState);
        model.addAttribute("networks",networks());
        // The preview's link changes with the design and with the photo a slideshow shows now, so the card follows it.
        var previews=new java.util.HashMap<String,String>();
        for(var c:clients.views())previews.put(c.identifier(),c.design().hashCode()+designs.currentPhoto(c.design(),c.identifier()).map(p->"-"+p).orElse(""));
        model.addAttribute("previewVersions",previews);
        // What makes the whole picture new (the preview then builds up like the device): the theme or the photo.
        var looks=new java.util.HashMap<String,String>();
        for(var c:clients.views())looks.put(c.identifier(),designs.currentPhoto(c.design(),c.identifier()).orElse(c.design().scheme().id()));
        model.addAttribute("previewLooks",looks);
        var versions=firmware.versions();  // per board: an uploaded build has its own version
        model.addAttribute("firmwareVersions",versions);model.addAttribute("boards",Board.INVENTORY);
        model.addAttribute("updatable",clients.views().stream().filter(c->c.ota()&&!c.updating()&&versions.containsKey(c.board().id())
                &&FirmwareVersion.offered(versions.get(c.board().id()),c.firmware())).count());
        model.addAttribute("announced",addresses.announced(request));
        model.addAttribute("internalLoopback",addresses.internalIsLoopback(request));
        // Web displays: the server address of their links per display, and the choices for a new one.
        var bases=new java.util.HashMap<String,String>();
        for(var c:clients.views())if(c.web()!=null)bases.put(c.identifier(),WebDisplayController.base(c,addresses,request));
        model.addAttribute("webBases",bases);model.addAttribute("externalSet",!addresses.external().isBlank());
        model.addAttribute("displayTypes",DisplayType.INVENTORY);model.addAttribute("webDisplayTypes",DisplayType.WEB);
        return "devices";
    }
    /** A data source as the page shows it; the token itself never leaves the server. remote: a bridge-mirrored, read-only tile. */
    record SourceView(String id,String type,String typeLabel,String label,boolean configured,String accountId,boolean suspended,boolean remote) {}
    @GetMapping("/sources.html") String sources(Model model,jakarta.servlet.http.HttpSession session) {
        model.addAttribute("importEntries",SourceTransferController.pendingEntries(session,store));
        var effective=store.effective();
        model.addAttribute("sources",effective.accounts().stream().map(a->new SourceView(a.id(),a.type(),SettingsStore.Account.typeLabel(a.type()),
                a.label(),a.remote()||!a.manual().token().isBlank(),a.manual().accountId(),a.suspended(),a.remote())).toList());
        model.addAttribute("types",SettingsStore.Account.TYPES);
        model.addAttribute("devBridgeUrl",store.devBridgeUrl());
        model.addAttribute("bridgeUrl",store.devBridgeUrl());
        model.addAttribute("bridgeVersion",usage.lastBridgeTest()==null?"":usage.lastBridgeTest().remoteVersion());
        var states=usage.snapshot().providers();
        model.addAttribute("sourceStates",states);model.addAttribute("badges",badges(states));model.addAttribute("reasons",reasons(states));
        model.addAttribute("polling",store.polling());
        var intervals=new java.util.HashMap<String,Integer>();
        for(var a:store.get().accounts()){var minutes=usage.interval(a.id());if(minutes!=null)intervals.put(a.id(),minutes);}
        model.addAttribute("intervals",intervals);
        return "sources";
    }
    /** Update interval of the sources: fixed or dynamic between the shortest and the longest interval. */
    @PostMapping("/internal/sources/polling") String polling(@RequestParam(defaultValue="dynamic") String mode,@RequestParam int minMinutes,
            @RequestParam int maxMinutes,RedirectAttributes flash) throws Exception {
        try{
            store.savePolling(new SettingsStore.UsagePolling(!"fixed".equals(mode),minMinutes,maxMinutes));usage.pollingChanged();
            flash.addFlashAttribute("pollingMessage","Saved. The sources keep their current interval within the new limits.");
        }catch(IllegalArgumentException e){flash.addFlashAttribute("pollingError",e.getMessage());}
        return "redirect:/sources.html#update-interval";
    }
    @PostMapping("/internal/sources/add") String addSource(@RequestParam String type,@RequestParam String label,RedirectAttributes flash) throws Exception {
        try{
            var old=store.get();
            var accounts=new ArrayList<>(old.accounts());accounts.add(SettingsStore.Account.create(type,label));
            store.save(old.withAccounts(accounts));usage.configurationChanged();
            return "redirect:/sources.html?saved";
        }catch(IllegalArgumentException e){flash.addFlashAttribute("sourceCreateError",e.getMessage());return "redirect:/sources.html";}
    }
    /** Renames a source (pen next to its name); answers the stored name. Its values stay. */
    record Order(List<String> ids) {}
    /** Order of the data sources after dragging one by its grip; the overview and the editor follow it. */
    @PostMapping(value="/internal/sources/order",produces="application/json") @ResponseBody Map<String,Object> orderSources(@RequestBody Order order) throws Exception {
        var old=store.get();
        store.save(old.withAccounts(ClientRegistry.ordered(old.accounts(),order.ids(),SettingsStore.Account::id)));
        usage.suspensionChanged();  // keeps the readings and their time; only the order changed
        return Map.of("ids",store.get().accounts().stream().map(SettingsStore.Account::id).toList());
    }
    @PostMapping(value="/internal/sources/{id}/rename",produces="application/json") @ResponseBody ResponseEntity<Map<String,String>> renameSource(
            @PathVariable String id,@RequestParam String name) throws Exception {
        var old=store.get();
        if(old.account(id).isEmpty())return ResponseEntity.notFound().build();
        try{
            store.save(old.withAccounts(old.accounts().stream().map(a->a.id().equals(id)?new SettingsStore.Account(a.id(),a.type(),name,a.manual(),a.suspended()):a).toList()));
        }catch(IllegalArgumentException e){return ResponseEntity.badRequest().body(Map.of("error","A name of 1 to 24 characters"));}
        usage.suspensionChanged();  // keeps the readings; the display picks up the new name
        return ResponseEntity.ok(Map.of("name",store.get().account(id).orElseThrow().label()));
    }
    /** Pauses or resumes a source: a paused one keeps its sign-in but is not polled; the display shows it as paused. */
    @PostMapping("/internal/sources/{id}/suspend") String suspendSource(@PathVariable String id,@RequestParam boolean suspend,RedirectAttributes flash) throws Exception {
        var old=store.get();
        if(old.account(id).isEmpty()){flash.addFlashAttribute("error","The data source was already removed.");return "redirect:/sources.html";}
        store.save(old.withAccounts(old.accounts().stream().map(a->a.id().equals(id)?a.withSuspended(suspend):a).toList()));
        usage.suspensionChanged();
        return "redirect:/sources.html#source-"+id;
    }
    /** Removes the source and its stored sign-in; designs that show it display it as not configured. */
    @PostMapping("/internal/sources/{id}/remove") String removeSource(@PathVariable String id,RedirectAttributes flash) throws Exception {
        var old=store.get();var account=old.account(id);
        if(account.isEmpty()){flash.addFlashAttribute("error","The data source was already removed.");return "redirect:/sources.html";}
        store.save(old.withAccounts(old.accounts().stream().filter(a->!a.id().equals(id)).toList()));
        store.recordRemoved(id);
        store.forgetSignIn(account.get());usage.configurationChanged();
        return "redirect:/sources.html?saved";
    }
    @GetMapping("/settings.html") String server(Model model,HttpServletRequest request) {
        model.addAttribute("imageColorRules",imageColors.get().rules());
        model.addAttribute("imageColorMapping",imageColors.get());
        var settings=store.get();
        model.addAttribute("internalUrl",clients.internalUrl());
        model.addAttribute("externalUrl",clients.externalUrl());
        model.addAttribute("pollSeconds",clients.pollSeconds());
        model.addAttribute("derivedInternal",addresses.derivedInternal(request));
        model.addAttribute("allowedIps",String.join("\n",settings.allowedIps()));
        model.addAttribute("peerIp",request.getRemoteAddr());
        model.addAttribute("devices",settings.devices());
        model.addAttribute("dataDir",dataDir);model.addAttribute("logDir",logDir);
        model.addAttribute("adminUser",admin.name());model.addAttribute("ownPassword",admin.overridden());
        model.addAttribute("retention",store.retention());model.addAttribute("retentionMin",SettingsStore.Retention.MIN_DAYS);model.addAttribute("retentionMax",SettingsStore.Retention.MAX_DAYS);
        model.addAttribute("influx",monitor.config());model.addAttribute("influxDelivery",monitor.delivery());
        model.addAttribute("influxFlux",UsageMonitor.fluxScript(monitor.config().bucket().isBlank()?"vibedock":monitor.config().bucket()));
        model.addAttribute("devBridgeUrl",store.devBridgeUrl());
        model.addAttribute("demoRemoteUsage",store.demoRemoteUsage());
        model.addAttribute("bridgeTest",usage.lastBridgeTest());
        return "server";
    }
    /**
     * Developer mode: mirrors another already-running instance's usage data as additional read-only sources (see
     * {@link SettingsStore#saveDevBridgeUrl}); an empty address turns it off again. demoRemoteUsage (see
     * {@link SettingsStore#saveDemoRemoteUsage}) shows made-up usage for those mirrored sources instead, so they can
     * be tried out without the remote actually needing real provider data of its own.
     */
    @PostMapping("/internal/server/usage-bridge") String usageBridge(@RequestParam(defaultValue="") String devBridgeUrl,
            @RequestParam(defaultValue="false") boolean demoRemoteUsage,RedirectAttributes flash) throws Exception {
        try{
            store.saveDevBridgeUrl(devBridgeUrl);
            store.saveDemoRemoteUsage(demoRemoteUsage);
            flash.addFlashAttribute("devBridgeMessage",devBridgeUrl.isBlank()?"Saved. Developer mode is off.":"Saved. Mirrored sources appear within a few seconds.");
        }catch(IllegalArgumentException e){flash.addFlashAttribute("devBridgeError",e.getMessage());}
        return "redirect:/settings.html#developer";
    }
    /** Tries the address now, without saving it, and shows exactly what came back (or why not). */
    @PostMapping("/internal/server/usage-bridge/test") String usageBridgeTest(@RequestParam(defaultValue="") String devBridgeUrl,RedirectAttributes flash) {
        var result=usage.testBridge(devBridgeUrl);
        flash.addFlashAttribute("bridgeTest",result);
        return "redirect:/settings.html#developer";
    }
    /** The usage report to InfluxDB; an empty token keeps the stored one. */
    @PostMapping("/internal/server/influx") String influx(@RequestParam(defaultValue="false") boolean enabled,
            @RequestParam String url,@RequestParam String org,@RequestParam String bucket,@RequestParam String token,
            @RequestParam int heartbeatMinutes,RedirectAttributes flash) throws Exception {
        try{
            monitor.save(new UsageMonitor.Config(enabled,url,org,bucket,token,heartbeatMinutes));
            flash.addFlashAttribute("influxMessage",enabled?"Saved. Quota points are written on a change; the heartbeat reports sign-in state.":"Saved. The report is off.");
        }catch(IllegalArgumentException e){flash.addFlashAttribute("influxError",e.getMessage());}
        return "redirect:/settings.html#influx";
    }
    /** Writes every source to InfluxDB now, to try the settings out. */
    @PostMapping("/internal/server/influx/run") String influxRun(RedirectAttributes flash) {
        monitor.runNow();
        var result=monitor.delivery();
        if(result==null)flash.addFlashAttribute("influxMessage","Nothing to report yet.");
        else if(result.ok())flash.addFlashAttribute("influxMessage",result.points()+" point(s) written.");
        else flash.addFlashAttribute("influxError",result.error());
        return "redirect:/settings.html#influx";
    }
    @PostMapping("/internal/server/retention") String retention(@RequestParam int metricsDays,@RequestParam int logDays,RedirectAttributes flash) throws Exception {
        try{
            store.saveRetention(new SettingsStore.Retention(metricsDays,logDays));
            flash.addFlashAttribute("retentionMessage","Saved. Data older than this is removed with the next sample or log of a display.");
        }catch(IllegalArgumentException e){flash.addFlashAttribute("retentionError",e.getMessage());}
        return "redirect:/settings.html#retention";
    }
    @PostMapping("/internal/server/image-colors") String imageColors(@RequestParam(required=false) List<Integer> maxWidth,
            @RequestParam(required=false) List<Integer> maxHeight,@RequestParam(required=false) List<Integer> colors,
            @RequestParam(defaultValue="false") boolean adaptive,
            @RequestParam(defaultValue="false") boolean reset,RedirectAttributes flash) throws Exception {
        try{
            if(reset)imageColors.save(ImageColorSettings.DEFAULT);
            else{
                var widths=maxWidth==null?List.<Integer>of():maxWidth;
                if((maxHeight==null?0:maxHeight.size())!=widths.size()||(colors==null?0:colors.size())!=widths.size())throw new IllegalArgumentException("Incomplete color rule");
                if(widths.stream().anyMatch(Objects::isNull)||(maxHeight!=null&&maxHeight.stream().anyMatch(Objects::isNull))||(colors!=null&&colors.stream().anyMatch(Objects::isNull)))throw new IllegalArgumentException("Complete every color rule");
                var rules=new ArrayList<ImageColorSettings.Rule>();
                for(int i=0;i<widths.size();i++)rules.add(new ImageColorSettings.Rule(widths.get(i),maxHeight.get(i),colors.get(i)));
                imageColors.save(new ImageColorSettings.Mapping(rules,adaptive));
            }
            flash.addFlashAttribute("imageColorMessage","Saved. Compatible hardware displays use these rules on their next image pull.");
        }catch(IllegalArgumentException e){flash.addFlashAttribute("imageColorError",e.getMessage());}
        return "redirect:/settings.html#image-colors";
    }
    /**
     * Saves the provider credentials (Data sources) or the API access and legacy devices (Server). Fields that the
     * submitting page does not contain keep their stored values.
     */
    @PostMapping("/internal/settings") String save(@RequestParam Map<String,String> form,RedirectAttributes flash) throws Exception {
        String page="server".equals(form.get("page"))?"server":"sources";
        String target="server".equals(page)?"/settings.html":"/sources.html";
        try {
            var old=store.get();
            List<String> ips=!form.containsKey("allowedIps")?old.allowedIps():form.get("allowedIps").lines().map(String::trim)
                    .filter(s -> !s.isBlank()).distinct().toList();
            var accounts=old.accounts().stream().map(a->new SettingsStore.Account(a.id(),a.type(),form.getOrDefault("label_"+a.id(),a.label()),
                    new SettingsStore.Credential(secret(form,"token_"+a.id(),a.manual().token()),form.getOrDefault("accountId_"+a.id(),a.manual().accountId())),a.suspended())).toList();
            List<SettingsStore.Device> targets=form.containsKey("device0Url")?legacyDevices(form,old):old.devices();
            store.save(new SettingsStore.Settings(ips,accounts,targets));
            usage.credentialsChanged();
            return "redirect:"+target+"?saved";
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("error",e.getMessage());return "redirect:"+target;
        }
    }
    /** Sets the administration password (replaces ADMIN_PASSWORD) or, with reset, returns to ADMIN_PASSWORD. */
    @PostMapping("/internal/password") String password(@RequestParam(required=false) String current,@RequestParam(defaultValue="") String password,
            @RequestParam(defaultValue="") String repeat,@RequestParam(required=false) String reset,RedirectAttributes flash) throws Exception {
        try{
            // The settings form sends only the new password (the administrator is signed in); a request that also
            // sends the current password is still checked against it.
            if(reset!=null){if(current!=null)admin.reset(current);else admin.reset();}
            else if(current!=null)admin.change(current,password,repeat);else admin.change(password);
            flash.addFlashAttribute("passwordMessage",reset!=null?"The password from ADMIN_PASSWORD applies again. Sign in with it.":"Password changed. Sign in with the new password.");
            return "redirect:/login?expired";
        }catch(IllegalArgumentException e){flash.addFlashAttribute("passwordError",e.getMessage());}
        return "redirect:/settings.html#sign-in";
    }
    private static List<SettingsStore.Device> legacyDevices(Map<String,String> form,SettingsStore.Settings old){
        List<SettingsStore.Device> targets=new ArrayList<>();
        for (int i=0;i<3;i++) {
            String prefix="device"+i;
            String url=form.getOrDefault(prefix+"Url","").trim();
            if (url.isBlank()) continue;
            String previous=i<old.devices().size() && old.devices().get(i).url().equals(url)
                    ? old.devices().get(i).token():"";
            targets.add(new SettingsStore.Device(form.getOrDefault(prefix+"Name","VibeDock "+(i+1)).trim(),url,
                    secret(form,prefix+"Token",previous),form.containsKey(prefix+"Enabled")));
        }
        return targets;
    }
    private static String secret(Map<String,String> form,String key,String previous) {
        if (form.containsKey(key+"Clear")) return "";
        String submitted=form.getOrDefault(key,"").trim(); return submitted.isEmpty()?previous:submitted;
    }
    @PostMapping("/internal/refresh") String refresh() { usage.refresh();return "redirect:/index.html"; }
}
