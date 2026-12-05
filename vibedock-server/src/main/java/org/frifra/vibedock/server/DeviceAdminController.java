package org.frifra.vibedock.server;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.io.IOException;
import java.util.List;

/** Pairing, removal and previews of devices, and the settings announced to them. */
@Controller
class DeviceAdminController {
    private static final Logger log=LoggerFactory.getLogger(DeviceAdminController.class);
    private final ClientRegistry registry;private final ClientPairing pairing;private final DesignService designs;private final ServerAddresses addresses;private final DevicePoke poke;
    private final Firmware firmware;private final ApplicationInfo info;private final DeviceLogs logs;private final AdminEvents events;private final DeviceDiagnostics diagnostics;private final DeviceMetrics metrics;
    DeviceAdminController(ClientRegistry registry,ClientPairing pairing,DesignService designs,ServerAddresses addresses,DevicePoke poke,Firmware firmware,ApplicationInfo info,DeviceLogs logs,AdminEvents events,
                          DeviceDiagnostics diagnostics,DeviceMetrics metrics){
        this.metrics=metrics;this.info=info;this.logs=logs;this.events=events;this.diagnostics=diagnostics;
        this.registry=registry;this.pairing=pairing;this.designs=designs;this.addresses=addresses;this.poke=poke;this.firmware=firmware;
    }
    @PostMapping("/internal/clients/invite") String invite(@RequestParam String ip,@RequestParam(defaultValue="80") int port,
            @RequestParam String code,@RequestParam(defaultValue="") String name,@RequestParam(defaultValue="") String board,@RequestParam(defaultValue="false") boolean omitTlsPin,HttpServletRequest request,RedirectAttributes flash) {
        try{
            var invitation=pairing.invite(ip,port,code,name,board,addresses.announced(request),!omitTlsPin);var view=invitation.view();
            log.info("Paired {} ({}) at {}:{}; announced {}{}",view.name(),view.identifier(),ip,port,addresses.announced(request),
                    invitation.warnings().isEmpty()?"":"; warning: "+String.join("; ",invitation.warnings()));
            flash.addFlashAttribute("clientMessage","Paired "+view.name()+" ("+view.identifier()+").");
            if(!invitation.warnings().isEmpty())flash.addFlashAttribute("clientWarning",String.join("; ",invitation.warnings())+".");
        }catch(InterruptedException e){Thread.currentThread().interrupt();flash.addFlashAttribute("pairingError","Pairing interrupted");}
        catch(IllegalArgumentException e){log.warn("Pairing with {}:{} failed: {}",ip,port,e.getMessage());flash.addFlashAttribute("pairingError",e.getMessage());}
        catch(Exception e){log.warn("Pairing with {}:{} failed: {}",ip,port,e.toString());flash.addFlashAttribute("pairingError","Pairing failed");}
        return "redirect:/devices.html";
    }
    @PostMapping("/internal/clients/settings") String settings(@RequestParam(defaultValue="") String internalUrl,
            @RequestParam(defaultValue="") String externalUrl,@RequestParam(defaultValue="30") int pollSeconds,RedirectAttributes flash) throws IOException {
        try{registry.configure(internalUrl,externalUrl,pollSeconds);flash.addFlashAttribute("settingsMessage","Saved. Paired devices pick up the poll interval with their next pull; new addresses apply when a device is invited again.");}
        catch(IllegalArgumentException e){flash.addFlashAttribute("settingsError",e.getMessage());}
        return "redirect:/settings.html";
    }
    @PostMapping("/internal/clients/{identifier}/remove") String remove(@PathVariable String identifier,RedirectAttributes flash) throws IOException {
        try{registry.remove(identifier);logs.deleteAll(identifier);diagnostics.forget(identifier);metrics.forget(identifier);}
        catch(IllegalArgumentException e){flash.addFlashAttribute("deviceRemovalError","The device was already removed.");}
        return "redirect:/devices.html";
    }

    // ---- troubleshooting: logs read from a display, over USB (any board) or the network ----
    /**
     * A paired display on the troubleshooting page: its saved logs, whether it can send one over the network, its
     * newest log (when the server received it, how, from which firmware) and whether that firmware differs from
     * what the display reports now, the state of the last log request and the display's current start.
     */
    record LogTarget(ClientRegistry.View device,int logs,boolean network,DeviceLogs.Entry latest,boolean firmwareDiffers,String age,String received,
                     DeviceLogs.RequestState request,DevicePoke.Reach reach,DeviceDiagnostics.Live live,DeviceDiagnostics.Start start) {
        /** The current start: "Up 3 h 12 min · free memory 21000 B (min 18000) · -61 dBm"; null without one. */
        public String liveSummary(){
            if(live==null)return null;
            return "Up "+duration(live.uptimeSeconds())+(live.heapFree()!=null?" · free memory "+live.heapFree()+" B"+(live.heapMin()!=null?" (min "+live.heapMin()+")":""):"")
                    +(live.rssi()!=null?" · "+live.rssi()+" dBm":"")+(live.wifiDrops()!=null&&live.wifiDrops()>0?" · Wi-Fi lost "+live.wifiDrops()+"×":"");
        }
        /** The newest log's firmware and start: "firmware 0.2.0-20 · start 1a2b3c4d, up 33 min". */
        public String logSummary(){
            if(latest==null)return null;
            return "firmware "+(latest.firmware()==null?"unknown":latest.firmware())+(latest.bootId()!=null?" · start "+latest.bootId():"")
                    +(latest.uptimeSeconds()!=null?", up "+duration(latest.uptimeSeconds()):"");
        }
        /** "up 3 h 12 min" from seconds. */
        static String duration(Long seconds){
            if(seconds==null)return null;long s=seconds;
            return s<120?s+" s":s<7200?(s/60)+" min":s<172800?(s/3600)+" h "+(s%3600/60)+" min":(s/86400)+" days "+(s%86400/3600)+" h";
        }
    }
    LogTarget target(ClientRegistry.View c) throws IOException {
        var entries=logs.list(c.identifier());var latest=entries.isEmpty()?null:entries.get(0);
        boolean differs=latest!=null&&latest.firmware()!=null&&c.firmware()!=null&&!latest.firmware().equals(c.firmware());
        var starts=diagnostics.starts(c.identifier());
        return new LogTarget(c,entries.size(),sendsLog(c.firmware()),latest,differs,latest==null?null:age(latest.savedAt()),
                latest==null?null:java.time.format.DateTimeFormatter.ofPattern("dd.MM. HH:mm").withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.ofEpochMilli(latest.savedAt())),
                logs.requestState(c.identifier()),logs.lastRequest(c.identifier()).map(DeviceLogs.RequestStatus::reach).orElse(null),
                diagnostics.live(c.identifier()).orElse(null),starts.isEmpty()?null:starts.get(0));
    }
    /** How long ago, in server time: "33 min ago". */
    static String age(long millis){
        long s=Math.max(0,(System.currentTimeMillis()-millis)/1000);
        return s<90?s+" s ago":s<5400?(s/60)+" min ago":s<172800?(s/3600)+" h ago":(s/86400)+" days ago";
    }
    @GetMapping("/troubleshooting.html") String troubleshooting(org.springframework.ui.Model model) throws IOException {
        var targets=new java.util.ArrayList<LogTarget>();
        for(var c:registry.views())if(c.web()==null)targets.add(target(c));
        model.addAttribute("targets",targets);model.addAttribute("keepDays",logs.days());model.addAttribute("displays",registry.views());
        // The board names for the port choice (serial-console.js), which shows each display by what it reports over USB.
        var boards=new java.util.ArrayList<java.util.Map<String,Object>>();
        for(var b:Board.INVENTORY)boards.add(java.util.Map.of("id",b.id(),"label",b.label(),"chip",b.chip()));
        try{model.addAttribute("boardLabels",new tools.jackson.databind.json.JsonMapper().writeValueAsString(boards));}
        catch(tools.jackson.core.JacksonException e){model.addAttribute("boardLabels","[]");}
        return "troubleshooting";
    }
    record LogUpload(String firmware,String board,List<String> lines) {}
    @PostMapping(value="/internal/clients/{identifier}/logs",produces="application/json") @ResponseBody
    org.springframework.http.ResponseEntity<java.util.Map<String,Object>> saveLog(@PathVariable String identifier,@RequestBody LogUpload upload) throws IOException {
        try{
            var entry=logs.save(identifier,"usb",upload.firmware(),upload.board(),upload.lines());
            log.info("Saved the USB log of {} ({} lines)",identifier,entry.lines());events.logSaved(identifier);
            return org.springframework.http.ResponseEntity.ok(java.util.Map.of("name",entry.name(),"count",logs.count(identifier),"keepDays",logs.days()));
        }catch(IllegalArgumentException e){return org.springframework.http.ResponseEntity.badRequest().body(java.util.Map.of("error",e.getMessage()));}
    }
    /**
     * "Request current logs" for every display that can send its log over the network: the existing request per
     * display, each asked to pull now. The answer (and GET .../log-requests while waiting) says per display whether
     * the log arrived, is still awaited (also when the display could not be reached at once: it then sends it with its
     * next pull), timed out, or can only be read over USB. Saved logs stay.
     */
    @PostMapping(value="/internal/support/request-logs",produces="application/json") @ResponseBody
    java.util.List<java.util.Map<String,Object>> requestLogs(){
        for(var c:registry.views()){
            if(c.web()!=null||!sendsLog(c.firmware()))continue;
            String id=c.identifier();logs.request(id);
            long at=logs.lastRequest(id).map(DeviceLogs.RequestStatus::requestedAt).orElse(0L);
            poke.pullNow(registry.address(id)).thenAccept(reach->logs.reached(id,at,reach));
        }
        log.info("Requested the logs of all displays");
        return logRequests();
    }
    @GetMapping(value="/internal/support/log-requests",produces="application/json") @ResponseBody
    java.util.List<java.util.Map<String,Object>> logRequests(){
        var states=new java.util.ArrayList<java.util.Map<String,Object>>();
        for(var c:registry.views()){
            if(c.web()!=null)continue;
            var row=new java.util.LinkedHashMap<String,Object>();row.put("identifier",c.identifier());row.put("name",c.name());
            try{
                if(!sendsLog(c.firmware()))row.put("state","USB_ONLY");
                else{
                    row.put("state",logs.requestState(c.identifier()).name());
                    logs.lastRequest(c.identifier()).ifPresent(r->{row.put("requestedAt",r.requestedAt());row.put("until",r.until());if(r.reach()!=null)row.put("reach",r.reach().name());});
                }
            }catch(IOException e){row.put("state","ERROR");}
            states.add(row);
        }
        return states;
    }
    /** Firmware that sends its log over the network when asked; older firmware only over USB. */
    static boolean sendsLog(String firmware){return FirmwareVersion.knownNewer(firmware,"0.1.1");}
    /** Asks the display to send its log: with its next pull, right away when the server may ask it to pull now. */
    @PostMapping("/internal/clients/{identifier}/logs/request") String requestLog(@PathVariable String identifier,RedirectAttributes flash) {
        String page="redirect:/device-logs.html?device="+java.net.URLEncoder.encode(identifier,java.nio.charset.StandardCharsets.UTF_8);
        try{
            var view=registry.get(identifier);
            if(view.web()!=null||!sendsLog(view.firmware())){flash.addFlashAttribute("logMessage","This display can send its log only over USB. Update its firmware to read it over the network.");return page;}
            logs.request(identifier);long at=logs.lastRequest(identifier).map(DeviceLogs.RequestStatus::requestedAt).orElse(0L);
            var asked=poke.pullNow(registry.address(identifier)).thenAccept(reach->logs.reached(identifier,at,reach));
            // The page names right away whether the display pulls now or with its next pull (the poke gives up after 3 s).
            try{asked.get(4,java.util.concurrent.TimeUnit.SECONDS);}
            catch(java.util.concurrent.TimeoutException|java.util.concurrent.ExecutionException ignored){ /* shown as not reached */ }
            catch(InterruptedException e){Thread.currentThread().interrupt();}
        }catch(IllegalArgumentException e){flash.addFlashAttribute("logMessage","The device was already removed.");}
        return page;
    }
    @GetMapping("/device-logs.html") String logs(@RequestParam("device") String identifier,org.springframework.ui.Model model) throws IOException {
        java.util.List<java.util.Map<String,Object>> entries=new java.util.ArrayList<>();
        try{
            var saved=new java.util.ArrayList<DeviceLogs.Log>();
            for(var entry:logs.list(identifier))logs.read(identifier,entry.name()).ifPresent(saved::add);
            for(int i=0;i<saved.size();i++){
                var log=saved.get(i);
                // Logs are newest first: the one after this is the one before it.
                var next=i+1<saved.size()?saved.get(i+1):null;
                var before=next==null?null:DeviceLogTimeline.figures(next.lines(),DeviceLogTimeline.samplesOf(metrics,identifier,next.lines(),next.entry().savedAt()));
                var figures=DeviceLogTimeline.figures(log.lines(),DeviceLogTimeline.samplesOf(metrics,identifier,log.lines(),log.entry().savedAt()));
                var item=new java.util.HashMap<String,Object>();
                item.put("entry",log.entry());item.put("text",String.join("\n",log.lines()));
                var merged=DeviceLogTimeline.merge(log.lines(),log.entry().savedAt(),log.serverLines()==null?List.of():log.serverLines());
                item.put("lines",merged);
                // The switch for the server lines only where there are some.
                item.put("serverLines",merged.stream().anyMatch(l->"server".equals(l.source())));
                item.put("cells",DeviceLogTimeline.cells(figures,before));
                entries.add(item);
            }
        }catch(IllegalArgumentException e){throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND);}
        String name=identifier;
        boolean paired=false,network=false;
        try{var view=registry.get(identifier);name=view.name();paired=view.web()==null;network=paired&&sendsLog(view.firmware());}
        catch(IllegalArgumentException notPaired){ /* logs of a display that is not paired */ }
        model.addAttribute("identifier",identifier);model.addAttribute("deviceName",name);
        model.addAttribute("paired",paired);model.addAttribute("networkLog",network);
        model.addAttribute("logRequested",logs.pendingRequest(identifier).isPresent());
        // An open request: when it was made, until when the display may answer, whether it was asked to pull now, and
        // when its next pull is due (the announced one, otherwise the last pull plus the fallback poll interval).
        var request=logs.lastRequest(identifier).filter(r->logs.pendingRequest(identifier).isPresent());
        if(request.isPresent()){
            Long next=null,last=null;
            try{
                var view=registry.get(identifier);last=view.lastPullAt();
                next=registry.expectedPull(identifier).orElse(last==null?null:last+registry.pollSeconds());
            }catch(IllegalArgumentException notPaired){ /* nothing to expect */ }
            var r=request.get();
            model.addAttribute("request",java.util.Map.of("requestedAt",r.requestedAt(),"until",r.until(),
                    "reach",r.reach()==null?"":r.reach().name(),"nextPullAt",next==null?0L:next*1000,"lastPullAt",last==null?0L:last*1000,
                    "pollSeconds",registry.pollSeconds()));
        }
        model.addAttribute("entries",entries);model.addAttribute("keepDays",logs.days());
        return "device-logs";
    }
    @GetMapping(value="/internal/clients/{identifier}/logs/{name}.txt",produces="text/plain;charset=UTF-8") @ResponseBody
    org.springframework.http.ResponseEntity<String> downloadLog(@PathVariable String identifier,@PathVariable String name,
            @RequestParam(defaultValue="false") boolean server) throws IOException {
        java.util.Optional<DeviceLogs.Log> found;
        try{found=logs.read(identifier,name+".json");}catch(IllegalArgumentException e){found=java.util.Optional.empty();}
        if(found.isEmpty())return org.springframework.http.ResponseEntity.notFound().build();
        var entry=found.get().entry();
        String text="VibeDock device log of "+identifier+"\nRead: "+java.time.Instant.ofEpochMilli(entry.savedAt())+" over "+("usb".equals(entry.source())?"USB":"the network")
                +"\nFirmware: "+entry.firmware()+" · board: "+entry.board()+"\n\n";
        if(!server)text+=String.join("\n",found.get().lines())+"\n";
        else{
            // With the server's lines about the display in the same time, marked "server", in server time.
            var lines=found.get().lines();
            var merged=DeviceLogTimeline.merge(lines,entry.savedAt(),found.get().serverLines()==null?List.of():found.get().serverLines());
            var out=new StringBuilder("Display lines and server lines, times in "+java.time.ZoneId.systemDefault().getId()+"\n");
            for(var line:merged)out.append(line.time().isEmpty()?"        ":line.time()).append("  ").append("server".equals(line.source())?"server ":"display").append("  ").append(line.text()).append('\n');
            text+=out;
        }
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition","attachment; filename=\"vibedock-log-"+identifier.replace(':','-')+"-"+name+(server?"-with-server":"")+".txt\"").body(text);
    }
    @PostMapping("/internal/clients/{identifier}/logs/{name}/delete") String deleteLog(@PathVariable String identifier,@PathVariable String name) throws IOException {
        try{logs.delete(identifier,name+".json");}catch(IllegalArgumentException ignored){ /* nothing to delete */ }
        return "redirect:/device-logs.html?device="+java.net.URLEncoder.encode(identifier,java.nio.charset.StandardCharsets.UTF_8);
    }
    /** Redraws the device screen now: the next pull ignores the ETag, and the device is asked to pull immediately. */
    @PostMapping("/internal/clients/{identifier}/refresh") String refresh(@PathVariable String identifier,RedirectAttributes flash) {
        try{
            registry.forceRefresh(identifier);var view=registry.get(identifier);poke.pullNow(List.of(registry.address(identifier)));
            flash.addFlashAttribute("clientMessage","Asked "+view.name()+" to redraw its screen. If it is not reachable directly, it redraws at its next poll.");
            return "redirect:/devices.html#device-"+view.identifier();
        }catch(IllegalArgumentException e){flash.addFlashAttribute("deviceRemovalError","The device was already removed.");}
        return "redirect:/devices.html";
    }
    /**
     * Update over Wi-Fi: the device learns it with its next pull (asked to pull right away), downloads the signed
     * firmware and installs it. {identifier} "all" updates every device that can and runs another version.
     */
    @PostMapping("/internal/clients/{identifier}/update") String update(@PathVariable String identifier,@RequestParam(defaultValue="") String back,RedirectAttributes flash) {
        var versions=firmware.versions();  // per board: an uploaded build has its own version
        if(versions.isEmpty()){flash.addFlashAttribute("deviceRemovalError","No firmware in this installation.");return back(back,identifier,"redirect:/devices.html");}
        try{
            List<ClientRegistry.View> targets="all".equals(identifier)?registry.views():List.of(registry.get(identifier));
            List<ClientRegistry.Address> started=new java.util.ArrayList<>();List<String> names=new java.util.ArrayList<>();
            for(var view:targets){
                String version=versions.get(view.board().id());
                if(version!=null&&registry.requestUpdate(view.identifier(),version)){started.add(registry.address(view.identifier()));names.add(view.name()+" ("+version+")");}
            }
            poke.pullNow(started);
            log.info("Update over Wi-Fi requested for {}",names);
            flash.addFlashAttribute(started.isEmpty()?"deviceRemovalError":"clientMessage",started.isEmpty()
                    ?"No device to update over Wi-Fi: a device needs firmware with updates over Wi-Fi and a pairing that gave it this server's signing key."
                    :"Updating "+String.join(", ",names)+". Each display shows the progress and restarts; this takes about a minute.");
            return back(back,identifier,"redirect:/devices.html"+("all".equals(identifier)?"":"#device-"+identifier));
        }catch(IllegalArgumentException e){flash.addFlashAttribute("deviceRemovalError","The device was already removed.");}
        return "redirect:/devices.html";
    }
    /** The page an update was started from: the overview, the firmware page of the device's board, or the device list. */
    private String back(String back,String identifier,String devices){
        if("overview".equals(back))return "redirect:/index.html";
        if("firmware".equals(back)){
            try{return "redirect:/firmware.html?board="+registry.get(identifier).board().id();}catch(IllegalArgumentException e){return "redirect:/firmware.html";}
        }
        return devices;
    }
    /** Adds a web display: a page and an image link with a new secret, shown on its card. */
    @PostMapping("/internal/clients/web") String addWeb(@RequestParam(defaultValue="") String name,@RequestParam(defaultValue="") String display,
            @RequestParam(defaultValue="30") int reloadSeconds,RedirectAttributes flash) throws IOException {
        try{var view=registry.addWeb(name,display,reloadSeconds);
            flash.addFlashAttribute("clientMessage","Added web display "+view.name()+". Open its page or use the image link below.");
            return "redirect:/devices.html#device-"+view.identifier();}
        catch(IllegalArgumentException e){flash.addFlashAttribute("webError",e.getMessage().equals("Invalid client")?"A name of 1 to 40 characters":e.getMessage());}
        return "redirect:/devices.html";
    }
    /** New links for a web display; the old links stop working. */
    @PostMapping("/internal/clients/{identifier}/web/renew") String renewWeb(@PathVariable String identifier,RedirectAttributes flash) throws IOException {
        try{registry.renewWeb(identifier);flash.addFlashAttribute("clientMessage","New links for "+registry.get(identifier).name()+"; the old links no longer work.");
            return "redirect:/devices.html#device-"+identifier;}
        catch(IllegalArgumentException e){flash.addFlashAttribute("deviceRemovalError","The web display was already removed.");}
        return "redirect:/devices.html";
    }
    /** Internal or external server address for the links of a web display. */
    @PostMapping("/internal/clients/{identifier}/web/external") String webExternal(@PathVariable String identifier,
            @RequestParam(defaultValue="false") boolean external,RedirectAttributes flash) throws IOException {
        try{registry.setWebExternal(identifier,external);return "redirect:/devices.html#device-"+identifier;}
        catch(IllegalArgumentException e){flash.addFlashAttribute("deviceRemovalError","The web display was already removed.");}
        return "redirect:/devices.html";
    }
    /** The same for the switch on the card: answers the new links, so the page swaps them in place. */
    @PostMapping(value="/internal/clients/{identifier}/web/external",produces="application/json") @ResponseBody org.springframework.http.ResponseEntity<java.util.Map<String,String>> webExternalLinks(
            @PathVariable String identifier,@RequestParam(defaultValue="false") boolean external,HttpServletRequest request) throws IOException {
        try{registry.setWebExternal(identifier,external);var view=registry.get(identifier);
            String page=WebDisplayController.base(view,addresses,request)+"/web/"+view.web().secret();
            return org.springframework.http.ResponseEntity.ok(java.util.Map.of("page",page,"image",page+"/image.png"));}
        catch(IllegalArgumentException e){return org.springframework.http.ResponseEntity.badRequest().body(java.util.Map.of("error","The web display was already removed."));}
    }
    /**
     * The orientation on the card: "rotation" turns the picture clockwise (0, 90, 180, 270; 90 and 270 on square panels),
     * "flipped" (the earlier switch) by 180 degrees or back. The device is asked to pull right away.
     */
    @PostMapping(value="/internal/clients/{identifier}/flip",produces="application/json") @ResponseBody org.springframework.http.ResponseEntity<java.util.Map<String,Object>> flip(
            @PathVariable String identifier,@RequestParam(defaultValue="false") boolean flipped,@RequestParam(required=false) Integer rotation) throws IOException {
        try{registry.get(identifier);}catch(IllegalArgumentException e){return org.springframework.http.ResponseEntity.badRequest().body(java.util.Map.of("error","The device was already removed."));}
        try{
            if(rotation!=null)registry.setRotation(identifier,rotation);else registry.setFlipped(identifier,flipped);
            try{poke.pullNow(List.of(registry.address(identifier)));}catch(IllegalArgumentException ignored){ /* learns it at its next poll */ }
            return org.springframework.http.ResponseEntity.ok(java.util.Map.of("flipped",registry.flipped(identifier),"rotation",registry.rotation(identifier)));}
        catch(IllegalArgumentException e){return org.springframework.http.ResponseEntity.badRequest().body(java.util.Map.of("error",e.getMessage()));}
    }
    /** The experimental battery power saving switch on the card; the device is asked to pull right away. */
    @PostMapping(value="/internal/clients/{identifier}/power-saving",produces="application/json") @ResponseBody org.springframework.http.ResponseEntity<java.util.Map<String,Object>> powerSaving(
            @PathVariable String identifier,@RequestParam(defaultValue="false") boolean enabled) throws IOException {
        try{
            registry.setPowerSaving(identifier,enabled);
            try{poke.pullNow(List.of(registry.address(identifier)));}catch(IllegalArgumentException ignored){ /* learns it at its next poll */ }
            return org.springframework.http.ResponseEntity.ok(java.util.Map.of("enabled",registry.get(identifier).powerSaving()));}
        catch(IllegalArgumentException e){return org.springframework.http.ResponseEntity.badRequest().body(java.util.Map.of("error",e.getMessage()));}
    }
    @org.springframework.beans.factory.annotation.Autowired(required=false) private BatteryLevels batteryLevels;
    /**
     * Switches the learned battery level of a device on or off (off by default, see docs/design/battery-learning.md). Only
     * displays that measure their battery have it.
     */
    @PostMapping(value="/internal/clients/{identifier}/battery-level",produces="application/json") @ResponseBody org.springframework.http.ResponseEntity<java.util.Map<String,Object>> batteryLevel(
            @PathVariable String identifier,@RequestParam(defaultValue="false") boolean enabled) throws IOException {
        try{
            var device=registry.get(identifier);
            if(batteryLevels==null||device.web()!=null||!device.board().batteryPowerSaving())throw new IllegalArgumentException("This display does not measure its battery");
            batteryLevels.enable(identifier,enabled);
            return org.springframework.http.ResponseEntity.ok(java.util.Map.of("enabled",batteryLevels.enabled(identifier)));}
        catch(IllegalArgumentException e){return org.springframework.http.ResponseEntity.badRequest().body(java.util.Map.of("error",e.getMessage()));}
    }
    /** Starts the learned battery level over: discharges from before now no longer count (nothing measured is deleted). */
    @PostMapping("/internal/clients/{identifier}/battery-level/reset") String batteryLevelReset(@PathVariable String identifier,RedirectAttributes flash) throws IOException {
        try{
            var device=registry.get(identifier);
            if(batteryLevels==null||device.web()!=null||!device.board().batteryPowerSaving())throw new IllegalArgumentException("This display does not measure its battery");
            batteryLevels.reset(identifier);
        }catch(IllegalArgumentException e){flash.addFlashAttribute("failedClient",identifier);flash.addFlashAttribute("failedClientMessage",e.getMessage());}
        return "redirect:/devices.html#device-"+identifier;
    }
    record Order(List<String> ids) {}
    /** Order of the device cards after dragging one by its grip. */
    @PostMapping(value="/internal/clients/order",produces="application/json") @ResponseBody java.util.Map<String,Object> order(@RequestBody Order order) throws IOException {
        registry.reorder(order.ids());return java.util.Map.of("ids",registry.views().stream().map(ClientRegistry.View::identifier).toList());
    }
    /** Renames a device (pen next to its name); answers the stored name. */
    @PostMapping(value="/internal/clients/{identifier}/rename",produces="application/json") @ResponseBody org.springframework.http.ResponseEntity<java.util.Map<String,String>> rename(
            @PathVariable String identifier,@RequestParam String name) throws IOException {
        try{registry.rename(identifier,name);return org.springframework.http.ResponseEntity.ok(java.util.Map.of("name",registry.get(identifier).name()));}
        catch(IllegalArgumentException e){return org.springframework.http.ResponseEntity.badRequest().body(java.util.Map.of("error","A name of 1 to 40 characters"));}
    }
    /** Firmware, update and connection state of every device, for the device list to follow a running update. */
    @GetMapping(value="/internal/clients/state.json",produces="application/json") @ResponseBody java.util.Map<String,java.util.Map<String,Object>> state(){
        java.util.Map<String,java.util.Map<String,Object>> out=new java.util.LinkedHashMap<>();
        for(var v:registry.views())out.put(v.identifier(),java.util.Map.of("firmware",v.firmware()==null?"":v.firmware(),"updating",v.updating(),
                "updateError",v.updateError()==null?"":v.updateError(),"status",v.status()));
        return out;
    }
    /**
     * Kept briefly by the browser (private, 10 s, then shown while it fetches the next): reloading the page shows the
     * previews at once instead of empty while they load (the default no-store made them flicker).
     */
    @GetMapping(value="/internal/clients/{identifier}/preview.png",produces="image/png") @ResponseBody org.springframework.http.ResponseEntity<byte[]> preview(@PathVariable String identifier) throws IOException {
        var client=registry.get(identifier);
        String footer=client.web()!=null?WebDisplayController.footer(info):client.ip();
        byte[] png=designs.render(DesignService.forDevice(client.design(),client.serverFooter()),footer,client.display(),identifier).png();
        return org.springframework.http.ResponseEntity.ok().contentType(org.springframework.http.MediaType.IMAGE_PNG)
                .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofSeconds(10)).cachePrivate().staleWhileRevalidate(java.time.Duration.ofMinutes(5)))
                .body(png);
    }
    /** The default design as a device would show it; the IP is a placeholder. */
    @GetMapping(value="/internal/preview.png",produces="image/png") @ResponseBody byte[] statusPreview() throws IOException {
        return designs.render(registry.defaultDesign(),"Preview",DisplayType.M1,"default").png();
    }
}
