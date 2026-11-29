package org.frifra.vibedock.server;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import java.nio.file.*;
import java.util.Optional;

/** Build metadata shared by all administration pages. */
@ControllerAdvice
class ApplicationInfo {
    private final BuildProperties build;
    private final Path manual,readme;
    ApplicationInfo(ObjectProvider<BuildProperties> build,@Value("${vibedock.manual-file}") String manual,@Value("${vibedock.readme-dir}") String readme){
        this.build=build.getIfAvailable();this.manual=Path.of(manual);this.readme=Path.of(readme);
    }
    @ModelAttribute("appVersion") public String getVersion(){return build==null?"development":version(build.getVersion(),build.get("git.describe"));}
    /**
     * The version passed to the build (the Docker build's VIBEDOCK_VERSION from the Git tag); without it, the Git
     * description of the checkout it was built from, in the form of scripts/version.sh.
     */
    static String version(String built,String describe){
        if(built!=null&&!built.endsWith("-SNAPSHOT"))return built;
        if(describe==null||describe.isBlank()||describe.equals("none")||describe.startsWith("${"))return built;
        if(describe.matches("[0-9a-f]{7,40}(-dirty)?"))return "0.0.0-g"+describe;
        return describe.startsWith("v")?describe.substring(1):describe;
    }
    /** The user manual as PDF, if this installation has one (the Docker image does; a local Maven run does not). */
    Optional<Path> manual(){return Files.isRegularFile(manual)?Optional.of(manual):Optional.empty();}
    @ModelAttribute("manualAvailable") public boolean getManualAvailable(){return manual().isPresent();}
    @org.springframework.beans.factory.annotation.Value("${vibedock.admin-auth:password}") private String auth;
    @org.springframework.beans.factory.annotation.Value("${vibedock.demo-usage:false}") private boolean demo;
    /** Test modes, shown as a banner: no sign-in (ADMIN_AUTH=none), made-up usage (DEMO_USAGE). */
    @ModelAttribute("testMode") public String getTestMode(){
        var parts=new java.util.ArrayList<String>();
        if("none".equals(auth))parts.add("no sign-in");if(demo)parts.add("made-up usage");
        return parts.isEmpty()?null:"Test mode: "+String.join(", ",parts);
    }
    /** The README and its pictures as the Docker image carries them; a local run has none and links GitHub. */
    Optional<Path> readmeDir(){return Files.isRegularFile(readme.resolve("README.md"))?Optional.of(readme):Optional.empty();}
    @ModelAttribute("readmeUrl") public String getReadmeUrl(){return readmeDir().isPresent()?"/admin/readme":"https://github.com/McFcologne/org.frifra.vibedock#readme";}
    @ModelAttribute("readmeLocal") public boolean getReadmeLocal(){return readmeDir().isPresent();}
}
