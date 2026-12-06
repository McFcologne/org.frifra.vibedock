package org.frifra.vibedock.server;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.util.*;

/** The display design editor: one editor for the default design and every device override. */
@Controller
class DesignController {
    /** serverFooter: the device's firmware can show the weather/mood band anywhere; older firmware keeps it at the bottom. */
    record Target(String identifier,String name,String ip,boolean overridden,Design design,boolean serverFooter,String display,String previewCase,boolean web) {}
    record Catalog(Design defaults,List<Target> devices,List<SourceOption> providers,List<SchemeOption> schemes,List<DisplayOption> displays,List<ThemeIcons.Entry> icons) {}
    /** A display type: bandRoom (px for usage bands) and halfWidth tell the editor what the type shows of a design. */
    record DisplayOption(String id,String label,int width,int height,int bandRoom,boolean halfWidth) {}
    /** A data source the usage bands can show: id as stored in layouts, label as shown on the display. remote: a
     * bridge-mirrored, read-only source (see SettingsStore#devBridgeUrl); shown with a "· Remote" suffix where two
     * sources would otherwise share a label (most often a local and a mirrored source of the same provider type). */
    record SourceOption(String id,String label,boolean remote) {}
    record SchemeOption(String id,String label,boolean enabled,boolean builtin,String version,boolean missing) {}
    private final ClientRegistry registry;private final DesignService designs;private final UsageService usage;private final DevicePoke poke;
    private final ApplicationInfo info;private final ThemeSettings themes;private final SettingsStore settings;
    DesignController(ClientRegistry registry,DesignService designs,UsageService usage,DevicePoke poke,ApplicationInfo info,ThemeSettings themes,SettingsStore settings){
        this.themes=themes;
        this.info=info;
        this.registry=registry;this.designs=designs;this.usage=usage;this.poke=poke;this.settings=settings;
    }

    @GetMapping("/display.html") String editor(){return "design";}
    @GetMapping("/internal/designs") @ResponseBody Catalog catalog(){
        return new Catalog(registry.defaultDesign(),registry.views().stream()
                .map(v->new Target(v.identifier(),v.name(),v.ip(),v.overridden(),v.design(),v.serverFooter(),v.display().id(),v.board().previewCase(),v.web()!=null)).toList(),
                sourceOptions(),
                schemeOptions(),
                java.util.stream.Stream.concat(DisplayType.WEB.stream(),registry.views().stream().map(v->v.display()).filter(t->!DisplayType.WEB.contains(t)).distinct())  // own sizes devices reported
                        .map(t->new DisplayOption(t.id(),t.label(),t.width(),t.height(),t.bandRoom(),t.halfWidth())).toList(),designs.themeSnapshot().icons());
    }
    /** remote: appends "· Remote" to the label shown in the band source picker, so a mirrored source is never
     * mistaken for a local one of the same provider type with the same display name. */
    private List<SourceOption> sourceOptions(){
        var snapshot=usage.snapshot();var effective=settings.effective();
        return snapshot.providers().keySet().stream().map(id->{
            boolean remote=effective.account(id).map(SettingsStore.Account::remote).orElse(false);
            return new SourceOption(id,snapshot.label(id)+(remote?" · Remote":""),remote);
        }).toList();
    }
    private List<SchemeOption> schemeOptions(){
        var snapshot=designs.themeSnapshot();var options=new LinkedHashMap<String,SchemeOption>();
        snapshot.items().forEach((id,item)->options.put(id,new SchemeOption(id,item.scheme().label,themes.enabled(item.scheme()),item.builtin(),item.contents().manifest().version(),false)));
        var referenced=new ArrayList<Design>();referenced.add(registry.defaultDesign());registry.views().forEach(v->referenced.add(v.design()));
        for(var design:referenced){String id=design.scheme().id();options.putIfAbsent(id,new SchemeOption(id,id+" · unavailable",false,false,"",true));}
        return List.copyOf(options.values());
    }
    record Availability(boolean enabled) {}
    @PostMapping("/internal/themes/{id}") @ResponseBody List<SchemeOption> availability(@PathVariable String id,@RequestBody Availability input) throws IOException {
        themes.setEnabled(designs.themeSnapshot().catalog().find(id).orElseThrow(()->new IllegalArgumentException("Theme not found")),input.enabled());return schemeOptions();
    }
    @GetMapping(value="/internal/themes/{id}/preview.png",produces="image/png") @ResponseBody org.springframework.http.ResponseEntity<byte[]> themePreview(@PathVariable String id) throws IOException {
        return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(designs.themePreview(designs.themeSnapshot().catalog().find(id).orElseThrow(()->new IllegalArgumentException("Theme not found"))));
    }
    @GetMapping(value="/internal/themes/{theme}/icons/{icon}.png",produces="image/png")
    org.springframework.http.ResponseEntity<byte[]> icon(@PathVariable String theme,@PathVariable String icon){
        var image=designs.themeSnapshot().contents(theme).flatMap(contents->ThemeIcons.image(contents,icon,Twemoji.PICKER_SIZE));
        return ThemeIcons.png(image).map(bytes->org.springframework.http.ResponseEntity.ok()
                .cacheControl(org.springframework.http.CacheControl.noCache().cachePrivate()).eTag(ThemePackage.sha256(bytes)).body(bytes))
                .orElseGet(()->org.springframework.http.ResponseEntity.notFound().build());
    }
    @PostMapping("/internal/designs/default") @ResponseBody Design saveDefault(@RequestBody DesignService.Input input) throws IOException {
        if(input.inherit())throw new IllegalArgumentException("The default design cannot inherit");
        registry.configureDesign(designs.resolve(input,registry.defaultDesign()));poke.pullNow(registry.followingDefault());
        return registry.defaultDesign();
    }
    @PostMapping("/internal/designs/{identifier}") @ResponseBody Design saveDevice(@PathVariable String identifier,@RequestBody DesignService.Input input) throws IOException {
        var previous=registry.designFor(identifier);var next=input.inherit()?null:designs.resolve(input,previous);
        if(input.display()!=null)registry.setDisplay(identifier,input.display());
        registry.setDesign(identifier,next);
        poke.pullNow(List.of(registry.address(identifier)));return registry.designFor(identifier);
    }
    /** Same renderer, snapshot and effective settings as the device pull; nothing is saved. */
    @PostMapping(value="/internal/design-preview.png",produces="image/png") @ResponseBody byte[] preview(
            @RequestParam(defaultValue="default") String target,@RequestParam(required=false) String battery,@RequestBody DesignService.Input input) throws IOException {
        var simulated=simulatedBattery(battery);
        boolean defaults=target.equals("default");var previous=defaults?registry.defaultDesign():registry.designFor(target);
        var design=input.inherit()?registry.defaultDesign():designs.resolve(input,previous);
        if(defaults)return designs.render(design,"Preview",DisplayType.M1,target,1,simulated).png();
        var device=registry.get(target);var display=input.display()!=null?DisplayType.of(input.display()):device.display();
        String footer=device.web()!=null?WebDisplayController.footer(info):device.ip();
        return designs.render(DesignService.forDevice(design,device.serverFooter()),footer,display,target,1,simulated).png();
    }
    /** The preview's battery simulation: "unknown" (three dots) or a level 0 to 100; empty or missing keeps what the display reported. */
    static StatusImage.Battery simulatedBattery(String text){
        if(text==null||text.isBlank())return null;
        if(text.equals("unknown"))return new StatusImage.Battery(null);
        try{return new StatusImage.Battery(Integer.parseInt(text.trim()));}
        catch(IllegalArgumentException e){throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"battery: unknown or a level 0 to 100");}
    }
}
