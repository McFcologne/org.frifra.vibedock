package org.frifra.vibedock.server;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.nio.file.Files;
import java.util.List;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties={"vibedock.admin-password=test-password-123","vibedock.polling=false","vibedock.log-dir=target/test-logs"})
@AutoConfigureMockMvc
class AccessTest {
    static java.nio.file.Path licenseInventory;
    @DynamicPropertySource static void directory(DynamicPropertyRegistry r) throws Exception {
        var dir=Files.createTempDirectory("vibedock-test-");r.add("vibedock.data-dir",dir::toString);
        licenseInventory=dir.resolve("components.json");r.add("vibedock.license-inventory",licenseInventory::toString);
        var firmware=Files.createDirectories(dir.resolve("firmware"));
        Files.write(firmware.resolve("vibedock-firmware.bin"),new byte[]{(byte)0xe9,3,2,0x40});Files.writeString(firmware.resolve("version"),"0.2.0\n");
        Files.writeString(firmware.resolve("esptool.js"),"export class ESPLoader{}");
        var cyd=Files.createDirectories(firmware.resolve("esp32-cyd"));
        Files.write(cyd.resolve("flash.bin"),new byte[]{(byte)0xff,1});Files.write(cyd.resolve("firmware.bin"),new byte[]{(byte)0xe9,7,7,7,7});
        r.add("vibedock.firmware-dir",firmware::toString);
        var manual=Files.writeString(dir.resolve("manual.pdf"),"%PDF-1.7 test");r.add("vibedock.manual-file",manual::toString);
        var readme=Files.createDirectories(dir.resolve("readme"));Files.writeString(readme.resolve("README.md"),"# VibeDock test readme");Files.createDirectories(readme.resolve("sub"));Files.writeString(readme.resolve("sub/GUIDE.md"),"# Guide");Files.writeString(readme.resolve("sub/run.sh"),"echo");
        Files.writeString(dir.resolve("secret.md"),"secret");r.add("vibedock.readme-dir",readme::toString);
    }
    @Autowired MockMvc mvc;
    @Autowired SettingsStore store;
    @Autowired UsageService usage;
    @Autowired ThemeSettings themes;
    @Autowired ImageColorSettings imageColors;
    @Autowired PhotoLibrary photoLibrary;
    @Autowired ClientRegistry registry;
    @Autowired ClientRegistry clients;
    @Autowired OtaSigning otaSigning;
    @Autowired DeviceLogs deviceLogs;
    @MockitoBean ProviderClient providers;
    @MockitoBean BrowserLogin login;
    @BeforeEach void resetSettings() throws Exception {
        imageColors.save(ImageColorSettings.DEFAULT);
        themes.setDark(false);
        for(var scheme:ThemeCatalog.builtins().all())themes.setEnabled(scheme,true);
        store.save(new SettingsStore.Settings(List.of("127.0.0.1/32"),new SettingsStore.Credential("",""),new SettingsStore.Credential("",""),List.of()));
        usage.forgetPacing();usage.configurationChanged();
    }
    @Test void paletteIsNegotiatedAndMappingNeverReducesPreviewOrLegacyImages() throws Exception {
        String key="ef".repeat(32),id="vibedock-palette-test",path="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Palette",key,"192.168.1.20",80);
        imageColors.save(new ImageColorSettings.Mapping(ImageColorSettings.DEFAULT.rules(),false));
        var legacy=mvc.perform(get(path).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Image-Format","rgb565-be-240x240")).andReturn().getResponse();
        var packed=mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Palette","1").with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Image-Format",org.hamcrest.Matchers.matchesPattern("indexed[1-8]-rgb565-be-240x240"))).andReturn().getResponse();
        Assertions.assertTrue(packed.getContentAsByteArray().length<legacy.getContentAsByteArray().length);
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Palette","1").header("If-None-Match",packed.getHeader("ETag")).with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isNotModified());
        var preview=mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Palette","1").header("X-VibeDock-Preview","1").with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Image-Format","rgb565-be-240x240")).andReturn().getResponse();
        Assertions.assertArrayEquals(legacy.getContentAsByteArray(),preview.getContentAsByteArray());
        mvc.perform(post("/internal/server/image-colors").with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN"))
                .param("maxWidth","240").param("maxHeight","240").param("colors","32")).andExpect(status().isForbidden());
        mvc.perform(post("/internal/server/image-colors").with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN")).with(csrf())
                .param("maxWidth","240").param("maxHeight","240").param("colors","32")).andExpect(status().is3xxRedirection());
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Palette","1").with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(header().string("X-VibeDock-Image-Format",org.hamcrest.Matchers.matchesPattern("indexed[1-8]-rgb565-be-240x240")));
        mvc.perform(get("/settings.html").with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Hardware display colors")));
        clients.remove(id);
    }
    @Test void retentionIsSavedOnTheSettingsPageAndRejectedOutsideItsRange() throws Exception {
        var admin=user("admin").roles("ADMIN");
        mvc.perform(post("/internal/server/retention").with(r->{r.setLocalPort(10001);return r;}).with(admin).param("metricsDays","120").param("logDays","60"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/internal/server/retention").with(r->{r.setLocalPort(10001);return r;}).with(admin).with(csrf()).param("metricsDays","120").param("logDays","60"))
                .andExpect(redirectedUrl("/settings.html#retention")).andExpect(flash().attributeExists("retentionMessage"));
        Assertions.assertEquals(new SettingsStore.Retention(120,60),store.retention());
        mvc.perform(post("/internal/server/retention").with(r->{r.setLocalPort(10001);return r;}).with(admin).with(csrf()).param("metricsDays","3").param("logDays","60"))
                .andExpect(flash().attributeExists("retentionError"));
        Assertions.assertEquals(new SettingsStore.Retention(120,60),store.retention());
        mvc.perform(get("/settings.html").with(r->{r.setLocalPort(10001);return r;}).with(admin))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Retention")));
        store.saveRetention(SettingsStore.Retention.DEFAULT);
    }
    @Test void photosGetTheLargestPaletteWhateverTheSizeRuleSaysAndWebDisplaysStayFullColor() throws Exception {
        String key="f0".repeat(32),id="vibedock-photo-palette",path="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Photo",key,"192.168.1.21",80);
        var noise=new java.awt.image.BufferedImage(600,600,java.awt.image.BufferedImage.TYPE_INT_RGB);var random=new java.util.Random(7);
        for(int y=0;y<600;y++)for(int x=0;x<600;x++)noise.setRGB(x,y,random.nextInt(0x1000000));
        var png=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(noise,"png",png);
        var photo=photoLibrary.add(png.toByteArray());var old=clients.defaultDesign();
        try{
            imageColors.save(new ImageColorSettings.Mapping(List.of(new ImageColorSettings.Rule(420,420,32)),false));
            var view=mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Palette","1").with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isOk()).andReturn().getResponse();
            Assertions.assertEquals("indexed5-rgb565-be-240x240",view.getHeader("X-VibeDock-Image-Format"),"usage monitor follows the 32 color rule");
            clients.configureDesign(new Design(old.scheme(),old.mood(),null,old.layout(),new Design.Photos(List.of(photo.id()),60,false,null,null)));
            var shown=mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Palette","1").with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isOk()).andReturn().getResponse();
            Assertions.assertEquals("indexed8-rgb565-be-240x240",shown.getHeader("X-VibeDock-Image-Format"),"a photo uses up to 256 colors");
            // A photo with few colors keeps exactly those colors and needs only as many bits as they require.
            var flat=new java.awt.image.BufferedImage(600,600,java.awt.image.BufferedImage.TYPE_INT_RGB);
            for(int y=0;y<600;y++)for(int x=0;x<600;x++)flat.setRGB(x,y,x<200?0xff0000:x<400?0x00ff00:0x0000ff);
            var flatPng=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(flat,"png",flatPng);var simple=photoLibrary.add(flatPng.toByteArray());
            try{
                clients.configureDesign(new Design(old.scheme(),old.mood(),null,old.layout(),new Design.Photos(List.of(simple.id()),60,false,null,null)));
                mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Palette","1").with(r->{r.setLocalPort(8080);return r;}))
                        .andExpect(header().string("X-VibeDock-Image-Format",org.hamcrest.Matchers.matchesPattern("indexed[1-4]-rgb565-be-240x240")));
            }finally{photoLibrary.delete(simple.id());}
            var legacy=mvc.perform(get(path).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Image-Format","rgb565-be-240x240")).andReturn().getResponse();
            Assertions.assertTrue(shown.getContentAsByteArray().length<legacy.getContentAsByteArray().length);
        }finally{clients.configureDesign(old);photoLibrary.delete(photo.id());clients.remove(id);}
    }
    @Test void liveColorComparisonUsesTheActualCodecAndRemainsAdminOnly() throws Exception {
        mvc.perform(get("/color-preview.html").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(get("/color-preview.html").with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Live color comparison")));
        mvc.perform(get("/internal/color-preview/data").param("source","reference").param("mode","32").param("fallback","false")
                .with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cards.length()").value(45))
                .andExpect(jsonPath("$.cards[?(@.id == 'handheld')].used").value(org.hamcrest.Matchers.hasItem(4)))
                .andExpect(jsonPath("$.cards[?(@.id == 'handheld')].bits").value(org.hamcrest.Matchers.hasItem(2)))
                .andExpect(jsonPath("$.cards[?(@.id == 'handheld')].payloadBytes").value(org.hamcrest.Matchers.hasItem(14410)));
        mvc.perform(get("/internal/color-preview/data").param("display","web").param("mode","32").param("fallback","false")
                .with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cards[0].width").value(480)).andExpect(jsonPath("$.cards[0].changed").value(0));
        mvc.perform(get("/internal/color-preview/data").param("mode","16").with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN"))).andExpect(status().isBadRequest());
    }
    @Test void deviceWebAppearanceFollowsServerOnFullAndUnchangedImages() throws Exception {
        String key="ab".repeat(32),id="vibedock-ui-theme",path="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Appearance",key,"192.168.1.20",80);
        mvc.perform(post("/internal/ui-theme").with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN")).param("dark","true")).andExpect(status().isForbidden());
        var base=mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-UI","1")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;}))
                .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-UI","light")).andReturn().getResponse();
        mvc.perform(post("/internal/ui-theme").with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN")).with(csrf()).param("dark","true")).andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-UI","1").header("If-None-Match",base.getHeader("ETag"))
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;}))
                .andExpect(status().isNotModified()).andExpect(header().string("X-VibeDock-UI","dark"));
        mvc.perform(get(path).header("Authorization","Bearer "+key)
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;}))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("X-VibeDock-UI"));
        mvc.perform(get("/index.html").with(r->{r.setLocalPort(10001);return r;}).with(user("admin").roles("ADMIN"))).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"vibedock-ui-theme\" content=\"dark\"")));
    }
    @Test @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void deltaTransfersReconstructTheFullImageAndKeepLegacyPreviewAndRedrawPaths(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        String key="cd".repeat(32),id="vibedock-delta-test",path="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Delta",key,"192.168.1.20",80);
        var base=mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Delta","1")
                .header("X-VibeDock-Display","240x240").header("X-VibeDock-Footer","server")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;}))
                .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Image-Format","rgb565-be-240x240")).andReturn().getResponse();
        String tag=base.getHeader("ETag");
        // The reported IP changes just the footer. A legacy client still receives the complete image.
        var full=mvc.perform(get(path).header("Authorization","Bearer "+key).header("If-None-Match",tag).header("X-VibeDock-Footer","server")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.21");return r;}))
                .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Image-Format","rgb565-be-240x240")).andReturn().getResponse();
        var patch=mvc.perform(get(path).header("Authorization","Bearer "+key).header("If-None-Match",tag)
                .header("X-VibeDock-Delta","1").header("X-VibeDock-Display","240x240").header("X-VibeDock-Footer","server")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.21");return r;}))
                .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Image-Format","rgb565-delta-be-240x240"))
                .andExpect(header().string("X-VibeDock-Base",tag)).andReturn().getResponse();
        Assertions.assertArrayEquals(full.getContentAsByteArray(),ImageDeltaTest.apply(base.getContentAsByteArray(),patch.getContentAsByteArray(),240));
        Assertions.assertEquals(full.getHeader("ETag"),patch.getHeader("ETag"));
        Assertions.assertTrue(output.getOut().contains("delta, full=115200 bytes, payload="+patch.getContentAsByteArray().length+" bytes, saved="));
        // The new image was cut off after row 100: the display names both images and gets only what is still missing.
        byte[] shown=base.getContentAsByteArray().clone();System.arraycopy(full.getContentAsByteArray(),0,shown,0,2*240*100);
        String resume=patch.getHeader("ETag")+";rows=100;base="+tag;
        var rest=mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Resume",resume)
                .header("X-VibeDock-Delta","1").header("X-VibeDock-Display","240x240").header("X-VibeDock-Footer","server")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.21");return r;}))
                .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Image-Format","rgb565-delta-be-240x240"))
                .andExpect(header().string("X-VibeDock-Base",resume)).andReturn().getResponse();
        Assertions.assertArrayEquals(full.getContentAsByteArray(),ImageDeltaTest.apply(shown,rest.getContentAsByteArray(),240));
        Assertions.assertTrue(output.getOut().contains("delta resumed, full=115200 bytes"));
        for(String mode:List.of("preview","wrong-size","unknown-base","unsupported")){
            var req=get(path).header("Authorization","Bearer "+key).header("If-None-Match",mode.equals("unknown-base")?"\"missing\"":tag)
                    .header("X-VibeDock-Footer","server").header("X-VibeDock-Display",mode.equals("wrong-size")?"9999x240":"240x240")
                    .header("X-VibeDock-Delta",mode.equals("unsupported")?"2":"1");
            if(mode.equals("preview"))req.header("X-VibeDock-Preview","1");
            mvc.perform(req.with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.21");return r;}))
                    .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Image-Format","rgb565-be-240x240"))
                    .andExpect(header().doesNotExist("X-VibeDock-Base"));
        }
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("If-None-Match",patch.getHeader("ETag"))
                .header("X-VibeDock-Delta","1").header("X-VibeDock-Footer","server")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.21");return r;})).andExpect(status().isNotModified());
        clients.forceRefresh(id);
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("If-None-Match",patch.getHeader("ETag"))
                .header("X-VibeDock-Delta","1").header("X-VibeDock-Display","240x240").header("X-VibeDock-Footer","server")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.21");return r;}))
                .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Redraw","1"))
                .andExpect(header().string("X-VibeDock-Image-Format","rgb565-be-240x240")).andExpect(header().doesNotExist("ETag"));
        Assertions.assertTrue(output.getOut().contains("full=115200 bytes, payload=115200 bytes, saved=0 bytes (0.0%), next="));
        Assertions.assertTrue(output.getOut().matches("(?s).*delta, full=115200 bytes, payload=\\d+ bytes, saved=\\d+ bytes \\([0-9.]+%\\), next=\\d+ s \\((current|pending)\\).*"));
        Assertions.assertFalse(output.getOut().contains("unchanged (304)"),"304 only at debug level");
    }
    @Test void everyAnswerAnnouncesTheNextPullAlsoA304() throws Exception {
        String key="ef".repeat(32),id="vibedock-next-pull",path="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Next",key,"192.168.1.20",80);
        try{
            var first=mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Schedule","1")
                    .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;}))
                    .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Next-Pull",org.hamcrest.Matchers.matchesPattern("\\d+; state=(current|pending)")))
                    .andReturn().getResponse();
            mvc.perform(get(path).header("Authorization","Bearer "+key).header("If-None-Match",first.getHeader("ETag")).header("X-VibeDock-Schedule","1")
                    .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;}))
                    .andExpect(status().isNotModified()).andExpect(header().exists("X-VibeDock-Next-Pull"));
            // Never reached by an immediate pull: at most two minutes between pulls.
            int seconds=Integer.parseInt(first.getHeader("X-VibeDock-Next-Pull").split(";")[0]);
            Assertions.assertTrue(seconds>=2&&seconds<=PullSchedule.UNREACHABLE_SECONDS,"seconds "+seconds);
            Assertions.assertEquals("Connected",clients.get(id).status());
        }finally{clients.remove(id);}
    }
    @Test void quotaMetadataRequiresAudioOptInAndSurvives304ButNotPreview() throws Exception {
        String key="ab".repeat(32),id="vibedock-audio-test",path="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Audio",key,"192.168.1.20",80);
        var first=mvc.perform(get(path).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("X-VibeDock-Quota")).andReturn();
        String etag=first.getResponse().getHeader("ETag");
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Audio","1")
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Quota","v1"));
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Audio","1").header("If-None-Match",etag)
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotModified()).andExpect(header().string("X-VibeDock-Quota","v1"));
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Audio","1").header("X-VibeDock-Preview","1")
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk()).andExpect(header().doesNotExist("X-VibeDock-Quota"));
    }
    @Test void footerAndLicensePageUseGeneratedBuildInformation() throws Exception {
        mvc.perform(get("/index.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Licenses &amp; notices")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/readme.html")));
        mvc.perform(get("/licenses.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("spring-boot")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Apache License 2.0")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("junit-jupiter"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("License report unavailable"))));
        mvc.perform(get("/licenses.html").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/licenses.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isNotFound());
    }
    @Test void footerLinksTheManualOnlyForSignedInAdministrators() throws Exception {
        mvc.perform(get("/index.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/docs/manual/vibedock-manual.pdf")));
        mvc.perform(get("/docs/manual/vibedock-manual.pdf").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.startsWith("inline;")))
                .andExpect(content().string("%PDF-1.7 test"));
        mvc.perform(get("/docs/manual/vibedock-manual.pdf").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/docs/manual/vibedock-manual.pdf").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10002);return r;}))
                .andExpect(status().isNotFound());
    }
    @Test void readmeIsShownInsideTheAdministrationAndStaysInItsFolder() throws Exception {
        mvc.perform(get("/index.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("href=\"/readme.html\"")));
        mvc.perform(get("/readme.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk());
        mvc.perform(get("/internal/readme/files/README.md").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string("# VibeDock test readme"));
        mvc.perform(get("/internal/readme/files/sub/GUIDE.md").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string("# Guide"));
        mvc.perform(get("/internal/readme/files/sub/run.sh").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isNotFound());
        mvc.perform(get("/internal/readme/files/../secret.md").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().is4xxClientError());
        mvc.perform(get("/internal/readme/files/README.md").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isUnauthorized());
    }
    @Test void generatedContainerNoticesAreEscapedAndAvailableAsPlainText() throws Exception {
        Files.writeString(licenseInventory,"""
                [{"name":"Example <script>","version":"1.2.3","license":"MIT","text":"Bundled license text"}]
                """);
        try{
            mvc.perform(get("/licenses.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Example &lt;script&gt;")))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("1.2.3")));
            mvc.perform(get("/internal/licenses/components/0.txt").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("text/plain"))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("Bundled license text")));
            mvc.perform(get("/internal/licenses/components/1.txt").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(status().isNotFound());
            mvc.perform(get("/internal/licenses/components/0.txt").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        }finally{Files.deleteIfExists(licenseInventory);}
    }
    @Test void apiIsAnonymousReadOnlyAndNeverExposesTokens() throws Exception {
        mvc.perform(get("/api/v1/usage").with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andExpect(jsonPath("$.providers.codex.status").value("unconfigured"))
                .andExpect(jsonPath("$.providers.codex.token").doesNotExist());
        mvc.perform(post("/api/v1/usage").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isMethodNotAllowed());
    }
    @Test void apiAnswersMatchThePublishedSchemaAlsoWithAPausedSource() throws Exception {
        store.save(store.get().withAccounts(List.of(
                new SettingsStore.Account("codex","codex","Codex",new SettingsStore.Credential("codex-token","")),
                new SettingsStore.Account("claude","claude","Claude",new SettingsStore.Credential("claude-token","")).withSuspended(true))));
        when(providers.fetch(any(),any())).thenReturn(new ProviderClient.Reading(new ProviderClient.Window(40,1900000000),new ProviderClient.Window(10,1900000000)));
        usage.configurationChanged();usage.refresh();
        String body=mvc.perform(get("/api/v1/usage").with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andExpect(jsonPath("$.providers.claude.status").value("suspended"))
                .andExpect(jsonPath("$.providers.codex.status").value("ok")).andReturn().getResponse().getContentAsString();
        var schema=com.networknt.schema.SchemaRegistry.withDefaultDialect(com.networknt.schema.SpecificationVersion.DRAFT_2020_12)
                .getSchema(Files.readString(java.nio.file.Path.of("usage.schema.json")));
        Assertions.assertEquals(List.of(),schema.validate(body,com.networknt.schema.InputFormat.JSON));
    }
    @Test void spoofedForwardedHeaderDoesNotBypassIpAllowlist() throws Exception {
        mvc.perform(get("/api/v1/usage").header("X-Forwarded-For","127.0.0.1")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("203.0.113.50");return r;})).andExpect(status().isForbidden());
        store.save(new SettingsStore.Settings(List.of(),store.get().codex(),store.get().claude(),List.of()));
        mvc.perform(get("/api/v1/usage").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isForbidden());
    }
    @Test void loginPageAndAssetsAreOnlyOnTheAdminPort() throws Exception {
        mvc.perform(get("/login").with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Sign in")));
        mvc.perform(get("/app.css").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk());
        mvc.perform(get("/favicon.ico").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk());
        mvc.perform(get("/login").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/app.css").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
    }
    @Test void adminNeedsAuthenticationAndItsDedicatedPort() throws Exception {
        mvc.perform(get("/index.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isNotFound());
        mvc.perform(get("/index.html").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/index.html").with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk());
        for(var path:List.of("/index.html","/devices.html","/display.html","/sources.html","/settings.html","/firmware.html","/readme.html","/licenses.html")){
            mvc.perform(get(path).with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk());
        }
        mvc.perform(get("/index.html").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(get("/index.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/usage").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isNotFound());
    }
    @Test void signOutWorksByLinkAndWithAnExpiredForm() throws Exception {
        // Opening /logout and a form whose CSRF token expired (server restart) sign out instead of showing a 403.
        mvc.perform(get("/logout").header("Accept","text/html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/login?logout"));
        mvc.perform(post("/logout").header("Accept","text/html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/login?logout"));
    }
    @Test void loginShowsWhyAPasswordChangeSignedYouOut() throws Exception {
        mvc.perform(get("/login").param("expired","").flashAttr("passwordMessage","Password changed. Sign in with the new password.")
                .with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Password changed. Sign in with the new password.")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Your session has expired"))));
        mvc.perform(get("/login").param("expired","").with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Your session has expired")));
    }
    @Test void signedInAdministratorSetsAndResetsThePasswordWithoutTheOldOne() throws Exception {
        var admin=user("admin").roles("ADMIN");
        try{
            mvc.perform(post("/internal/password").param("password","short")
                    .with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(redirectedUrl("/settings.html#sign-in")).andExpect(flash().attributeExists("passwordError"));
            mvc.perform(post("/internal/password").param("password","only-the-new-one")
                    .with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(flash().attributeExists("passwordMessage"));
            mvc.perform(post("/login").param("username","admin").param("password","only-the-new-one").with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(redirectedUrl("/index.html"));
            mvc.perform(post("/internal/password").param("reset","1")
                    .with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(flash().attributeExists("passwordMessage"));
            mvc.perform(post("/login").param("username","admin").param("password","test-password-123").with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(redirectedUrl("/index.html"));
        }finally{store.saveAdminPasswordHash(null);}
    }
    @Test void ownPasswordReplacesTheConfiguredOneUntilReset() throws Exception {
        var admin=user("admin").roles("ADMIN");
        try{
            mvc.perform(post("/internal/password").param("current","wrong").param("password","new-password-1").param("repeat","new-password-1")
                    .with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(redirectedUrl("/settings.html#sign-in")).andExpect(flash().attribute("passwordError","The current password is wrong."));
            mvc.perform(post("/internal/password").param("current","test-password-123").param("password","new-password-1").param("repeat","new-password-1")
                    .with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(flash().attributeExists("passwordMessage"));
            Assertions.assertTrue(store.adminPasswordHash().isPresent());
            mvc.perform(post("/login").param("username","admin").param("password","test-password-123").with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(redirectedUrl("/login?error"));
            mvc.perform(post("/login").param("username","admin").param("password","new-password-1").with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(redirectedUrl("/index.html"));
            mvc.perform(post("/internal/password").param("current","new-password-1").param("reset","1")
                    .with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(flash().attributeExists("passwordMessage"));
            mvc.perform(post("/login").param("username","admin").param("password","test-password-123").with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(redirectedUrl("/index.html"));
        }finally{store.saveAdminPasswordHash(null);}
    }
    @Test void errorsShowTheOwnPageWithoutDetails() throws Exception {
        mvc.perform(get("/error").requestAttr("jakarta.servlet.error.status_code",403).header("Accept","text/html")
                .with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Back to the administration")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Whitelabel"))));
    }
    @Test void theAddressAloneOpensTheOverviewAndUnknownPagesLeadBackToIt() throws Exception {
        for(var path:List.of("/"))
            mvc.perform(get(path).with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/index.html"));
        mvc.perform(get("/").header("Accept","text/html").with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/error").requestAttr("jakarta.servlet.error.status_code",404).header("Accept","text/html")
                .with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<meta http-equiv=\"refresh\" content=\"3;url=/index.html\">")));
        mvc.perform(get("/error").requestAttr("jakarta.servlet.error.status_code",403).header("Accept","text/html")
                .with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("http-equiv=\"refresh\""))));
    }
    @Test void everyAdministrationPageRendersAndSavesOnlyItsOwnSettings() throws Exception {
        for(String page:List.of("/index.html","/devices.html","/display.html","/sources.html","/settings.html"))
            mvc.perform(get(page).with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("aria-current=\"page\"")));
        store.save(new SettingsStore.Settings(List.of("10.0.0.0/8"),new SettingsStore.Credential("codex-secret","acct"),new SettingsStore.Credential("",""),List.of()));
        mvc.perform(post("/internal/settings").param("page","sources").param("codexToken","").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/sources.html?saved"));
        Assertions.assertEquals(List.of("10.0.0.0/8"),store.get().allowedIps());Assertions.assertEquals("codex-secret",store.get().codex().token());
        Assertions.assertEquals("acct",store.get().codex().accountId());
        mvc.perform(post("/internal/settings").param("page","server").param("allowedIps","192.168.0.0/16").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/settings.html?saved"));
        Assertions.assertEquals(List.of("192.168.0.0/16"),store.get().allowedIps());Assertions.assertEquals("codex-secret",store.get().codex().token());
    }
    @Test void theDeviceCardShowsWifiSignalAndTheAddressOfTheLastPull() throws Exception {
        String key="fa".repeat(32),id="vibedock-wifi-card",path="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Wi-Fi card",key,"192.168.1.20",80);
        String internal=clients.internalUrl(),external=clients.externalUrl();int poll=clients.pollSeconds();
        clients.configure("http://192.168.1.10:10002","https://home.example.org:10002",poll);
        try{
            mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Diag","boot=0000abcd;up=5;rssi=-80;ssid=Home%20Wi-Fi")
                    .header("X-Forwarded-Host","home.example.org:10002").with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;}))
                    .andExpect(status().isOk());
            var html=mvc.perform(get("/devices.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            var card=html.substring(html.indexOf("data-device=\""+id+"\""));card=card.substring(0,card.indexOf("</section>"));
            Assertions.assertTrue(card.contains("Home Wi-Fi")&&card.contains("−80 dBm")&&card.contains("weak-signal"),card);
            // −80 dBm: one of the four bars of USB pairing.
            Assertions.assertTrue(card.contains("class=\"net-bars\"")&&card.split("class=\"off\"",-1).length-1==3,card);
            Assertions.assertTrue(card.contains("route-chip external")&&card.contains("Last pull over home.example.org:10002"),card);
            // The overview lists the same line per display, and how many displays follow the default design.
            var overview=mvc.perform(get("/index.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            var row=overview.substring(overview.indexOf("data-device=\""+id+"\""));row=row.substring(0,row.indexOf("</li>"));
            Assertions.assertTrue(row.contains("Home Wi-Fi")&&row.contains("−80 dBm")&&row.contains("route-chip external"),row);
            Assertions.assertTrue(overview.matches("(?s).*(Used by (all \\d+ displays?|\\d+ of \\d+ displays)|have their own design|has its own design).*"),overview);
        }finally{clients.configure(internal,external,poll);clients.remove(id);}
    }
    @Test void removalErrorsDoNotOpenPairingButPairingErrorsDo() throws Exception {
        var removed=mvc.perform(post("/internal/clients/vibedock-missing/remove").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/devices.html"))
                .andExpect(flash().attributeExists("deviceRemovalError")).andExpect(flash().attributeCount(1)).andReturn();
        mvc.perform(get("/devices.html").flashAttrs(removed.getFlashMap()).with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(result -> assertCreatePanel(result,"invite",false))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("The device was already removed.")));
        var paired=mvc.perform(post("/internal/clients/invite").param("ip","not-an-ip").param("code","123456")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/devices.html")).andExpect(flash().attributeExists("pairingError"))
                .andExpect(flash().attributeCount(1)).andReturn();
        mvc.perform(get("/devices.html").flashAttrs(paired.getFlashMap()).with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(result -> assertCreatePanel(result,"invite",true));
    }
    @Test void sourcesAreExportedAndImportedAfterReview() throws Exception {
        mvc.perform(post("/internal/sources/export").param("password","long enough pw").param("confirm","long enough pw").with(csrf())
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        var mismatch=mvc.perform(post("/internal/sources/export").param("password","long enough pw").param("confirm","other password")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isSeeOther()).andExpect(flash().attribute("exportError","The passwords do not match")).andReturn();
        mvc.perform(get("/sources.html").flashAttrs(mismatch.getFlashMap()).with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(result -> assertCreatePanel(result,"export-sources",true));
        String file=mvc.perform(post("/internal/sources/export").param("password","long enough pw").param("confirm","long enough pw")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.startsWith("attachment")))
                .andReturn().getResponse().getContentAsString();
        var session=new org.springframework.mock.web.MockHttpSession();
        mvc.perform(post("/internal/sources/import").param("content",file).param("password","wrong password").session(session)
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/sources.html")).andExpect(flash().attribute("importError","Wrong password or damaged file"));
        mvc.perform(post("/internal/sources/import").param("content",file).param("password","long enough pw").session(session)
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/sources.html#import-review"));
        mvc.perform(get("/sources.html").session(session).with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Replace all current sources")));
        var ids=store.get().accounts().stream().map(SettingsStore.Account::id).toList();
        mvc.perform(post("/internal/sources/import/apply").param("mode","add").param("source",ids.get(0)).session(session)
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/sources.html")).andExpect(flash().attribute("importMessage","Imported 1 data source."));
        Assertions.assertEquals(ids.size()+1,store.get().accounts().size());
        mvc.perform(post("/internal/sources/import/apply").param("mode","add").param("source",ids.get(0)).session(session)
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(flash().attribute("importError","The import expired. Upload the file again."));
    }
    @Test void updateIntervalIsSavedAndValidated() throws Exception {
        try{
            mvc.perform(post("/internal/sources/polling").param("mode","fixed").param("minMinutes","2").param("maxMinutes","5")
                    .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(redirectedUrl("/sources.html#update-interval")).andExpect(flash().attributeExists("pollingMessage"));
            Assertions.assertEquals(new SettingsStore.UsagePolling(false,2,5),store.polling());
            mvc.perform(post("/internal/sources/polling").param("mode","dynamic").param("minMinutes","6").param("maxMinutes","5")
                    .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(flash().attributeExists("pollingError"));
            Assertions.assertEquals(new SettingsStore.UsagePolling(false,2,5),store.polling());
            mvc.perform(get("/sources.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"update-interval\"")))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("<option value=\"fixed\" selected")));
            // Only the administration sets it; the public port does not know the address.
            mvc.perform(post("/internal/sources/polling").param("minMinutes","1").param("maxMinutes","2")
                    .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isNotFound());
        }finally{store.savePolling(SettingsStore.UsagePolling.DEFAULT);usage.pollingChanged();}
    }
    @Test void onlySourceCreationErrorsOpenTheAddSourcePanel() throws Exception {
        var added=mvc.perform(post("/internal/sources/add").param("type","missing").param("label","Test")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/sources.html")).andExpect(flash().attributeExists("sourceCreateError"))
                .andExpect(flash().attributeCount(1)).andReturn();
        mvc.perform(get("/sources.html").flashAttrs(added.getFlashMap()).with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(result -> assertCreatePanel(result,"add-source",true));
        String id=store.get().accounts().getFirst().id();
        var saved=mvc.perform(post("/internal/settings").param("page","sources").param("label_"+id,"")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/sources.html")).andExpect(flash().attributeExists("error"))
                .andExpect(flash().attributeCount(1)).andReturn();
        mvc.perform(get("/sources.html").flashAttrs(saved.getFlashMap()).with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(result -> assertCreatePanel(result,"add-source",false));
    }
    private static void assertCreatePanel(org.springframework.test.web.servlet.MvcResult result,String id,boolean open) throws Exception {
        String html=result.getResponse().getContentAsString();
        int start=html.indexOf("id=\""+id+"\"");
        Assertions.assertTrue(start>=0,"Creation panel exists");
        String panel=html.substring(start,html.indexOf("</section>",start));
        Assertions.assertTrue(panel.contains("data-create-error=\""+open+"\""));
        Assertions.assertEquals(open,panel.contains("role=\"alert\""),"Only a creation error belongs inside the panel");
    }
    @Test void dataSourcesCanBeAddedRenamedAndRemoved() throws Exception {
        mvc.perform(post("/internal/sources/add").param("type","claude").param("label","Claude business").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/sources.html?saved"));
        String id=store.get().accounts().stream().filter(x->x.label().equals("Claude business")).findFirst().orElseThrow().id();
        Assertions.assertTrue(SettingsStore.Account.randomId(id));
        mvc.perform(get("/sources.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-provider=\""+id+"\"")));
        mvc.perform(post("/internal/settings").param("page","sources").param("label_"+id,"Work").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/sources.html?saved"));
        Assertions.assertEquals("Work",store.get().account(id).orElseThrow().label());
        Assertions.assertEquals("Work",usage.snapshot().label(id));
        mvc.perform(post("/internal/sources/"+id+"/rename").param("name","Business").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(jsonPath("$.name").value("Business"));
        Assertions.assertEquals("Business",usage.snapshot().label(id));
        mvc.perform(post("/internal/sources/"+id+"/rename").param("name"," ").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isBadRequest());
        // The remove-token checkbox the page renders must clear the stored token when submitted.
        mvc.perform(post("/internal/settings").param("page","sources").param("token_"+id,"synthetic-manual-token").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/sources.html?saved"));
        Assertions.assertEquals("synthetic-manual-token",store.get().account(id).orElseThrow().manual().token());
        String page=mvc.perform(get("/sources.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andReturn().getResponse().getContentAsString();
        var clear=java.util.regex.Pattern.compile("type=\"checkbox\" name=\"([^\"]*"+java.util.regex.Pattern.quote(id)+"[^\"]*)\"").matcher(page);
        Assertions.assertTrue(clear.find(),"remove-token checkbox rendered");
        mvc.perform(post("/internal/settings").param("page","sources").param(clear.group(1),"on").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/sources.html?saved"));
        Assertions.assertEquals("",store.get().account(id).orElseThrow().manual().token());
        // Pausing keeps the source with its settings, stops polling it and survives saving the page.
        mvc.perform(post("/internal/sources/"+id+"/suspend").param("suspend","true").with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        mvc.perform(post("/internal/sources/"+id+"/suspend").param("suspend","true").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/sources.html#source-"+id));
        Assertions.assertTrue(store.get().account(id).orElseThrow().suspended());
        Assertions.assertEquals("suspended",usage.snapshot().providers().get(id).status());
        mvc.perform(post("/internal/settings").param("page","sources").param("label_"+id,"Work").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/sources.html?saved"));
        Assertions.assertTrue(store.get().account(id).orElseThrow().suspended());
        mvc.perform(get("/sources.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Resume data source")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("source-tile tile-claude")));
        mvc.perform(get("/index.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(">Paused<")));
        mvc.perform(get("/internal/sources/state.json").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(jsonPath("$['"+id+"'].status").value("suspended")).andExpect(jsonPath("$['"+id+"'].badge").value("Paused"));
        mvc.perform(get("/internal/sources/state.json").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/sources/"+id+"/suspend").param("suspend","false").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;}));
        Assertions.assertFalse(store.get().account(id).orElseThrow().suspended());
        mvc.perform(post("/internal/sources/"+id+"/remove").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/sources.html?saved"));
        Assertions.assertTrue(store.get().account(id).isEmpty());
        mvc.perform(post("/internal/sources/add").param("type","antigravity").param("label","Gemini").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/sources.html"));
    }
    @Test void configurationWritesNeedCsrfAndPersistRules() throws Exception {
        mvc.perform(post("/internal/settings").with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;}).param("allowedIps","10.0.0.0/8")).andExpect(status().isForbidden());
        mvc.perform(post("/internal/settings").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;}).param("allowedIps","10.0.0.0/8"))
                .andExpect(status().is3xxRedirection());
        Assertions.assertEquals(List.of("10.0.0.0/8"),store.get().allowedIps());
    }
    @Test void oneFailedProviderDoesNotHideTheOther() throws Exception {
        store.save(new SettingsStore.Settings(List.of("127.0.0.1"),new SettingsStore.Credential("codex-secret",""),
                new SettingsStore.Credential("claude-secret",""),List.of()));
        when(providers.fetch(eq("codex"),any())).thenReturn(new ProviderClient.Reading(new ProviderClient.Window(12,1900000000),null));
        when(providers.fetch(eq("claude"),any())).thenThrow(new ProviderClient.Failure("authentication_required"));
        usage.refresh();
        mvc.perform(get("/api/v1/usage").with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andExpect(jsonPath("$.providers.codex.fiveHour.usedPercent").value(12.0))
                .andExpect(jsonPath("$.providers.claude.status").value("authentication_required"))
                .andExpect(jsonPath("$.providers.claude.fiveHour").isEmpty());
    }
    @Test void aSourceWithoutFiguresNamesTheReasonOnlyInTheAdministration() throws Exception {
        store.save(new SettingsStore.Settings(List.of("127.0.0.1"),new SettingsStore.Credential("codex-secret",""),
                new SettingsStore.Credential("claude-secret",""),List.of()));
        when(providers.fetch(eq("codex"),any())).thenReturn(new ProviderClient.Reading(new ProviderClient.Window(12,1900000000),new ProviderClient.Window(30,1900500000)));
        when(providers.fetch(eq("claude"),any())).thenThrow(new ProviderClient.Failure("unavailable",0,"no Code Assist project; open the Gemini CLI once with this account"));
        usage.refresh();
        for(var page:List.of("/index.html","/sources.html"))
            mvc.perform(get(page).with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString(">Unavailable</span>")))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("No Code Assist project; open the Gemini CLI once with this account")));
        mvc.perform(get("/internal/sources/state.json").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(jsonPath("$.claude.badge").value("Unavailable")).andExpect(jsonPath("$.codex.reason").value(""));
        mvc.perform(get("/api/v1/usage").with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Code Assist"))));
    }
    @Test void rateLimitCooldownAlsoAppliesToManualRefresh() throws Exception {
        store.save(new SettingsStore.Settings(List.of(),new SettingsStore.Credential("test-token",""),new SettingsStore.Credential("",""),List.of()));
        when(providers.fetch(eq("codex"),any())).thenThrow(new ProviderClient.Failure("rate_limited",java.time.Instant.now().getEpochSecond()+300));
        usage.refresh();usage.refresh();
        verify(providers,times(1)).fetch(eq("codex"),any());
        Assertions.assertEquals("rate_limited",usage.snapshot().providers().get("codex").status());
    }
    @Test void loginButtonsRequireAdminPortAuthenticationAndCsrf() throws Exception {
        mvc.perform(get("/internal/login/codex").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/internal/login/codex").header("Accept","application/json")
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/login/codex/start").with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        when(login.start("codex")).thenReturn(new BrowserLogin.View("test-id","starting",null,null,false,"Start"));
        mvc.perform(post("/internal/login/codex/start").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("test-id"));
        verify(login,times(1)).start("codex");
        mvc.perform(get("/sources.html").with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Sign in with Codex")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Sign in with Claude")));
    }
    @Test void pairedDevicesPullWithTheirKeyAndRemovalIsProtected() throws Exception {
        String key="ab".repeat(32);
        clients.paired("vibedock-access-test","Test",key,"192.168.1.10",80);
        String path="/api/v1/clients/vibedock-access-test/image";
        var pull=mvc.perform(get(path).header("Authorization","Bearer "+key)
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isOk())
                .andExpect(header().string("X-VibeDock-Image-Format","rgb565-be-240x240"))
                .andExpect(header().string("X-VibeDock-Poll-Seconds","30")).andReturn();
        Assertions.assertEquals(115200,pull.getResponse().getContentAsByteArray().length);
        String etag=pull.getResponse().getHeader("ETag");Assertions.assertNotNull(etag);
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("If-None-Match",etag)
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isNotModified());
        mvc.perform(post("/internal/clients/vibedock-access-test/refresh").with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        mvc.perform(post("/internal/clients/vibedock-access-test/refresh").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(post("/internal/clients/vibedock-access-test/refresh").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/devices.html#device-vibedock-access-test"));
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Preview","1")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isOk()).andExpect(header().doesNotExist("X-VibeDock-Redraw"));
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("If-None-Match",etag)
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isOk())
                .andExpect(header().string("X-VibeDock-Redraw","1")).andExpect(header().doesNotExist("ETag"));
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("If-None-Match",etag)
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isNotModified());
        Assertions.assertEquals("192.168.1.20",clients.get("vibedock-access-test").ip());
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Device-IP","192.168.1.170")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.65.1");return r;})).andExpect(status().isOk());
        Assertions.assertEquals("192.168.1.170",clients.get("vibedock-access-test").ip());
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Device-IP","not-an-ip")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.21");return r;})).andExpect(status().isOk());
        Assertions.assertEquals("192.168.1.21",clients.get("vibedock-access-test").ip());
        mvc.perform(get(path).header("Authorization","Bearer "+"cd".repeat(32)).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isUnauthorized());
        // Without a whole key (a display out of memory cuts its headers) 400: displays forget their pairing only on 401.
        mvc.perform(get(path).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isBadRequest());
        mvc.perform(get(path).header("Authorization","Bearer "+key.substring(0,40)).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/clients/vibedock-unknown-1/image").header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(post(path).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isMethodNotAllowed());
        mvc.perform(get(path).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/clients/register").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/internal/clients/vibedock-access-test/preview.png").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/internal/preview.png").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/internal/preview.png").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/preview.png").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        mvc.perform(post("/internal/clients/vibedock-access-test/remove").with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        mvc.perform(post("/internal/clients/vibedock-access-test/remove").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().is3xxRedirection());
        mvc.perform(get(path).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isUnauthorized());
    }
    @Test void usbLogsAreSavedShownDownloadedAndRemovedWithTheDevice() throws Exception {
        String id="vibedock-log-access",body="{\"firmware\":\"0.1.1\",\"board\":\"vibedock-m1\",\"lines\":[\"Start\",\"Wi-Fi Home: 192.168.1.20\"]}";
        var admin=user("admin").roles("ADMIN");
        clients.paired(id,"Log desk","d".repeat(64),"192.168.1.20",80);
        mvc.perform(post("/internal/clients/"+id+"/logs").contentType("application/json").content(body).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/internal/clients/"+id+"/logs").contentType("application/json").content(body).with(admin)
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        mvc.perform(post("/internal/clients/"+id+"/logs").contentType("application/json").content(body).with(admin).with(csrf())
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        var saved=mvc.perform(post("/internal/clients/"+id+"/logs").contentType("application/json").content(body).with(admin).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk()).andExpect(jsonPath("$.count").value(1)).andReturn();
        String name=JsonCompatibility.mapper().readTree(saved.getResponse().getContentAsString()).path("name").asText().replace(".json","");
        mvc.perform(post("/internal/clients/../logs").contentType("application/json").content(body).with(admin).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().is4xxClientError());
        mvc.perform(get("/troubleshooting.html").with(admin).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Read log over USB")));
        mvc.perform(get("/device-logs.html").param("device",id).with(admin).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Wi-Fi Home: 192.168.1.20")));
        mvc.perform(get("/internal/clients/"+id+"/logs/"+name+".txt").with(admin).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Firmware: 0.1.1")));
        mvc.perform(get("/internal/clients/"+id+"/logs/"+name+".txt").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/clients/"+id+"/remove").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/internal/clients/"+id+"/logs/"+name+".txt").with(admin).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isNotFound());
    }
    @Test void displaysSendTheirLogOnceWhenAskedOverTheNetwork() throws Exception {
        String key="ef".repeat(32),id="vibedock-log-network",image="/api/v1/clients/"+id+"/image",upload="/api/v1/clients/"+id+"/log";
        var admin=user("admin").roles("ADMIN");
        clients.paired(id,"Shelf",key,"192.168.1.31",80);
        try{
            // Firmware 0.1.0 cannot send its log: no request, a hint instead.
            mvc.perform(get(image).header("Authorization","Bearer "+key).header("X-VibeDock-Firmware","0.1.0")
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk()).andExpect(header().doesNotExist("X-VibeDock-Send-Log"));
            mvc.perform(post("/internal/clients/"+id+"/logs/request").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(flash().attribute("logMessage",org.hamcrest.Matchers.containsString("only over USB")));
            Assertions.assertTrue(deviceLogs.pendingRequest(id).isEmpty());
            // Newer firmware: the request reaches the display with its next image, also on a 304.
            var pull=mvc.perform(get(image).header("Authorization","Bearer "+key).header("X-VibeDock-Firmware","0.2.0")
                    .with(r->{r.setLocalPort(8080);return r;})).andReturn();
            mvc.perform(post("/internal/clients/"+id+"/logs/request").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(flash().attributeCount(0));
            // With a display that sends its log over the network the table offers to ask all of them at once.
            mvc.perform(get("/troubleshooting.html").with(admin).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("Read all over the network")));
            // The log page names the open request with its times and the next pull it waits for.
            mvc.perform(get("/device-logs.html").param("device",id).with(admin).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("data-log-request")))
                    .andExpect(content().string(org.hamcrest.Matchers.matchesPattern("(?s).*data-next-pull=\"[1-9]\\d{12}\".*")));
            String request=mvc.perform(get(image).header("Authorization","Bearer "+key).header("X-VibeDock-Firmware","0.2.0")
                    .header("If-None-Match",pull.getResponse().getHeader("ETag")).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isNotModified()).andReturn().getResponse().getHeader("X-VibeDock-Send-Log");
            Assertions.assertTrue(request!=null&&request.matches("[0-9a-f]{32}"),String.valueOf(request));
            String body="+5s Start\n+9s Wi-Fi Home: 192.168.1.31\nBearer "+key+"\n";
            // Wrong key, wrong request, admin port, GET and too large are refused; nothing is saved.
            mvc.perform(post(upload).header("Authorization","Bearer "+"0".repeat(64)).header("X-VibeDock-Log-Request",request).content(body)
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isUnauthorized());
            mvc.perform(post(upload).header("Authorization","Bearer "+key).header("X-VibeDock-Log-Request","1".repeat(32)).content(body)
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isConflict());
            mvc.perform(post(upload).header("Authorization","Bearer "+key).header("X-VibeDock-Log-Request",request).content(body)
                    .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isNotFound());
            mvc.perform(get(upload).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isMethodNotAllowed());
            mvc.perform(post(upload).header("Authorization","Bearer "+key).header("X-VibeDock-Log-Request",request).content("x".repeat(DeviceLogs.MAX_BYTES+1))
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isPayloadTooLarge());
            Assertions.assertEquals(0,deviceLogs.count(id));
            // The right one is saved once, without the key; the request is used up.
            mvc.perform(post(upload).header("Authorization","Bearer "+key).header("X-VibeDock-Log-Request",request)
                    .header("X-VibeDock-Firmware","0.2.0").header("X-VibeDock-Board","vibedock-m1").content(body)
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNoContent());
            mvc.perform(post(upload).header("Authorization","Bearer "+key).header("X-VibeDock-Log-Request",request).content(body)
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isConflict());
            var saved=deviceLogs.list(id);
            Assertions.assertEquals(1,saved.size());Assertions.assertEquals("net",saved.getFirst().source());Assertions.assertEquals("0.2.0",saved.getFirst().firmware());
            var lines=deviceLogs.read(id,saved.getFirst().name()).orElseThrow().lines();
            Assertions.assertEquals(3,lines.size());Assertions.assertFalse(String.join("\n",lines).contains(key));
            mvc.perform(get(image).header("Authorization","Bearer "+key).header("X-VibeDock-Firmware","0.2.0").with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(header().doesNotExist("X-VibeDock-Send-Log"));
            mvc.perform(get("/device-logs.html").param("device",id).with(admin).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("Read log over the network")))
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("Network")));
        }finally{clients.remove(id);deviceLogs.deleteAll(id);}
    }
    @Test void touchDisplaysSwipeThroughTheColourSchemes() throws Exception {
        String key="cd".repeat(32),id="vibedock-touch",image="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Desk",key,"192.168.1.32",80);
        try{
            var start=clients.defaultDesign().scheme();
            var first=mvc.perform(get(image).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
            Assertions.assertFalse(clients.views().stream().filter(v->v.identifier().equals(id)).findFirst().orElseThrow().overridden());
            // Next: a new image right away, and the device keeps its own design from then on.
            mvc.perform(get(image).header("Authorization","Bearer "+key).header("X-VibeDock-Gesture","scheme-next").header("If-None-Match",first)
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk());
            Assertions.assertEquals(start.shifted(1),clients.designFor(id).scheme());
            Assertions.assertTrue(clients.views().stream().filter(v->v.identifier().equals(id)).findFirst().orElseThrow().overridden());
            Assertions.assertEquals(start,clients.defaultDesign().scheme());
            // Previous goes back; the first scheme wraps around to the last; unknown gestures change nothing.
            mvc.perform(get(image).header("Authorization","Bearer "+key).header("X-VibeDock-Gesture","scheme-previous")
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk());
            Assertions.assertEquals(start,clients.designFor(id).scheme());
            Assertions.assertEquals(ThemeCatalog.builtins().all().getLast(),ThemeCatalog.builtins().all().getFirst().shifted(-1));
            mvc.perform(get(image).header("Authorization","Bearer "+key).header("X-VibeDock-Gesture","reboot")
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk());
            Assertions.assertEquals(start,clients.designFor(id).scheme());
            // Without the key nothing changes.
            mvc.perform(get(image).header("Authorization","Bearer "+"0".repeat(64)).header("X-VibeDock-Gesture","scheme-next")
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isUnauthorized());
            Assertions.assertEquals(start,clients.designFor(id).scheme());
        }finally{clients.remove(id);}
    }
    @Test void flipImageTurnsEveryBoardButTheVibeTvM1() throws Exception {
        String key="ef".repeat(32),id="vibedock-flip",image="/api/v1/clients/"+id+"/image",flip="/internal/clients/"+id+"/flip";
        clients.paired(id,"Shelf",key,"192.168.1.33",80,"waveshare-s3-touch-lcd-147");
        try{
            mvc.perform(get(image).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isOk()).andExpect(header().string("X-VibeDock-Orientation","upright"));
            mvc.perform(post(flip).param("flipped","true").header("Accept","application/json").with(user("admin").roles("ADMIN")).with(csrf())
                    .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk()).andExpect(jsonPath("$.flipped").value(true));
            // Also the 304 carries it: the device turns without a new image.
            var tag=mvc.perform(get(image).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(header().string("X-VibeDock-Orientation","flipped")).andReturn().getResponse().getHeader("ETag");
            mvc.perform(get(image).header("Authorization","Bearer "+key).header("If-None-Match",tag).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isNotModified()).andExpect(header().string("X-VibeDock-Orientation","flipped"));
            // The VibeTV M1 stands as its case decides: no switch, no header.
            clients.setBoard(id,"vibedock-m1");
            Assertions.assertFalse(clients.flipped(id));
            mvc.perform(get(image).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(header().doesNotExist("X-VibeDock-Orientation"));
            clients.setFlipped(id,true);Assertions.assertFalse(clients.get(id).flipped());
        }finally{clients.remove(id);}
    }
    @Test void anEpaperDisplayOnItsBatteryMaySleepUntilItsNextPullUnlessSomethingWaitsForIt() throws Exception {
        String key="ef".repeat(32),id="vibedock-sleep",image="/api/v1/clients/"+id+"/image",admin="/internal/clients/"+id+"/power-saving";
        clients.paired(id,"Shelf",key,"192.168.1.36",80,"waveshare-s3-epaper-154");
        try{
            java.util.function.Function<String,org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder> pull=power->{
                var r=get(image).header("Authorization","Bearer "+key).with(x->{x.setLocalPort(8080);return x;});
                return power==null?r:r.header("X-VibeDock-Power",power);};
            // Power saving off: never.
            mvc.perform(pull.apply("battery")).andExpect(header().doesNotExist("X-VibeDock-Sleep"));
            mvc.perform(post(admin).param("enabled","true").header("Accept","application/json").with(user("admin").roles("ADMIN")).with(csrf())
                    .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk());
            // On USB (no battery reported): no. On its battery: yes.
            mvc.perform(pull.apply(null)).andExpect(header().doesNotExist("X-VibeDock-Sleep"));
            mvc.perform(pull.apply("battery")).andExpect(header().string("X-VibeDock-Sleep","1"));
            // The status page's copy never counts.
            mvc.perform(pull.apply("battery").header("X-VibeDock-Preview","1")).andExpect(header().doesNotExist("X-VibeDock-Sleep"));
            // A board with a backlight does not sleep: its picture would go dark.
            clients.setBoard(id,"waveshare-s3-touch-lcd-154");
            clients.setPowerSaving(id,true);
            mvc.perform(pull.apply("battery")).andExpect(header().doesNotExist("X-VibeDock-Sleep"));
        }finally{clients.remove(id);}
    }
    @Test void batteryPowerSavingIsAnExperimentalSwitchOfTheBoardsWithABattery() throws Exception {
        String key="ef".repeat(32),id="vibedock-power",image="/api/v1/clients/"+id+"/image",admin="/internal/clients/"+id+"/power-saving";
        clients.paired(id,"Kitchen",key,"192.168.1.35",80,"waveshare-s3-touch-lcd-154");
        try{
            var pull=get(image).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;});
            var toggle=(java.util.function.Function<String,org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder>)enabled->post(admin).param("enabled",enabled)
                    .header("Accept","application/json").with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;});
            // Off until switched on; the device learns it with every pull, also with a 304.
            mvc.perform(pull).andExpect(header().string("X-VibeDock-Power-Saving","off"));
            mvc.perform(toggle.apply("true")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));
            Assertions.assertTrue(clients.get(id).powerSaving());
            var tag=mvc.perform(pull).andExpect(header().string("X-VibeDock-Power-Saving","battery")).andReturn().getResponse().getHeader("ETag");
            mvc.perform(get(image).header("Authorization","Bearer "+key).header("If-None-Match",tag).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isNotModified()).andExpect(header().string("X-VibeDock-Power-Saving","battery"));
            // On its battery the display reports it; its image gets the battery icon (another image), on USB it goes again.
            String usb=mvc.perform(pull).andReturn().getResponse().getHeader("ETag");
            String onBattery=mvc.perform(get(image).header("Authorization","Bearer "+key).header("X-VibeDock-Power","battery;level=60")
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
            Assertions.assertNotEquals(usb,onBattery);
            Assertions.assertEquals(usb,mvc.perform(pull).andReturn().getResponse().getHeader("ETag"));
            // Malformed power reports are ignored; the ordinary image and its conditional response stay available.
            for(String report:new String[]{";",";;"," ; ; "})
                mvc.perform(get(image).header("Authorization","Bearer "+key).header("X-VibeDock-Power",report)
                        .header("If-None-Match",usb).with(r->{r.setLocalPort(8080);return r;}))
                        .andExpect(status().isNotModified()).andExpect(header().string("ETag",usb));
            // Pairing again keeps it.
            clients.paired(id,"Kitchen",key,"192.168.1.35",80,"waveshare-s3-touch-lcd-154");
            Assertions.assertTrue(clients.get(id).powerSaving());
            mvc.perform(toggle.apply("false")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
            mvc.perform(pull).andExpect(header().string("X-VibeDock-Power-Saving","off"));
            // The other boards with a battery have it too; boards without (or without USB host sensing) neither switch nor header.
            clients.setBoard(id,"waveshare-c6-touch-lcd-169");
            mvc.perform(toggle.apply("true")).andExpect(status().isOk());
            mvc.perform(pull).andExpect(header().string("X-VibeDock-Power-Saving","battery"));
            mvc.perform(toggle.apply("false")).andExpect(status().isOk());
            clients.setBoard(id,"lilygo-t-display");
            mvc.perform(toggle.apply("true")).andExpect(status().isBadRequest());
            mvc.perform(pull).andExpect(header().doesNotExist("X-VibeDock-Power-Saving"));
            Assertions.assertFalse(clients.get(id).powerSaving());
        }finally{clients.remove(id);}
        mvc.perform(post("/internal/clients/missing/power-saving").param("enabled","true").header("Accept","application/json")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isBadRequest());
    }
    @Test void theLearnedBatteryLevelIsOffUntilSwitchedOnPerDisplayAndOnlyForBoardsThatMeasure() throws Exception {
        String key="ef".repeat(32),id="vibedock-level",admin="/internal/clients/"+id+"/battery-level";
        clients.paired(id,"Kitchen",key,"192.168.1.36",80,"waveshare-s3-epaper-154");
        var toggle=(java.util.function.Function<String,org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder>)enabled->post(admin).param("enabled",enabled)
                .header("Accept","application/json").with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;});
        var page=get("/devices.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;});
        try{
            String off=mvc.perform(page).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            Assertions.assertTrue(off.contains("Battery level (learned)")&&!off.contains("Learning: the level appears"),"off by default, no status line");
            mvc.perform(toggle.apply("true")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));
            String on=mvc.perform(page).andReturn().getResponse().getContentAsString();
            Assertions.assertTrue(on.contains("Learning: the level appears after the first confirmed discharge"),"switched on but nothing learned yet");
            mvc.perform(toggle.apply("false")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
            clients.setBoard(id,"lilygo-t-display");
            mvc.perform(toggle.apply("true")).andExpect(status().isBadRequest());
        }finally{clients.remove(id);}
        mvc.perform(post("/internal/clients/missing/battery-level").param("enabled","true").header("Accept","application/json")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isBadRequest());
    }
    @Test void squarePanelsTurnInQuarterStepsAndOlderFilesStayFlipped() throws Exception {
        String key="ef".repeat(32),id="vibedock-turn",image="/api/v1/clients/"+id+"/image",flip="/internal/clients/"+id+"/flip";
        clients.paired(id,"Desk",key,"192.168.1.34",80,"waveshare-s3-touch-lcd-154");
        try{
            var admin=(java.util.function.Function<String,org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder>)degrees->post(flip).param("rotation",degrees)
                    .header("Accept","application/json").with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;});
            mvc.perform(admin.apply("90")).andExpect(status().isOk()).andExpect(jsonPath("$.rotation").value(90)).andExpect(jsonPath("$.flipped").value(false));
            mvc.perform(get(image).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;})).andExpect(header().string("X-VibeDock-Orientation","rotated-90"));
            mvc.perform(admin.apply("270")).andExpect(status().isOk());
            mvc.perform(get(image).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;})).andExpect(header().string("X-VibeDock-Orientation","rotated-270"));
            // 180 degrees is the flip of before, also for an older server reading the file.
            mvc.perform(admin.apply("180")).andExpect(status().isOk()).andExpect(jsonPath("$.flipped").value(true));
            Assertions.assertTrue(clients.get(id).flipped());
            mvc.perform(admin.apply("45")).andExpect(status().isBadRequest());
            // The earlier switch still works and turns back upright.
            mvc.perform(post(flip).param("flipped","false").header("Accept","application/json").with(user("admin").roles("ADMIN")).with(csrf())
                    .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk()).andExpect(jsonPath("$.rotation").value(0));
            // A rectangular panel only flips; a quarter turn saved before a change of board shows upright there.
            mvc.perform(admin.apply("90")).andExpect(status().isOk());
            clients.setBoard(id,"waveshare-c6-touch-lcd-169");
            Assertions.assertEquals(0,clients.rotation(id));
            mvc.perform(get(image).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;})).andExpect(header().string("X-VibeDock-Orientation","upright"));
            mvc.perform(admin.apply("90")).andExpect(status().isBadRequest());
        }finally{clients.remove(id);}
    }
    @Test void aCircleGestureTurnsThePictureAndTheSamePullAnswersWithIt() throws Exception {
        String key="fa".repeat(32),id="vibedock-circle",image="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Desk",key,"192.168.1.35",80,"waveshare-s3-touch-lcd-154");
        try{
            var circle=(java.util.function.Function<String,org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder>)gesture->get(image)
                    .header("Authorization","Bearer "+key).header("X-VibeDock-Gesture",gesture).with(r->{r.setLocalPort(8080);return r;});
            mvc.perform(circle.apply("turn-clockwise")).andExpect(header().string("X-VibeDock-Orientation","rotated-90"));
            mvc.perform(circle.apply("turn-clockwise")).andExpect(header().string("X-VibeDock-Orientation","flipped"));
            Assertions.assertTrue(clients.get(id).flipped());
            mvc.perform(circle.apply("turn-counterclockwise")).andExpect(header().string("X-VibeDock-Orientation","rotated-90"));
            mvc.perform(circle.apply("turn-counterclockwise")).andExpect(header().string("X-VibeDock-Orientation","upright"));
            mvc.perform(circle.apply("turn-counterclockwise")).andExpect(header().string("X-VibeDock-Orientation","rotated-270"));
            // A rectangular panel only flips, in either direction.
            clients.setBoard(id,"waveshare-s3-touch-lcd-147");
            mvc.perform(circle.apply("turn-clockwise")).andExpect(header().string("X-VibeDock-Orientation","flipped"));
            mvc.perform(circle.apply("turn-counterclockwise")).andExpect(header().string("X-VibeDock-Orientation","upright"));
            // The VibeTV M1 has neither touch nor a turn; the gesture changes nothing.
            clients.setBoard(id,"vibedock-m1");
            mvc.perform(circle.apply("turn-clockwise")).andExpect(status().isOk()).andExpect(header().doesNotExist("X-VibeDock-Orientation"));
            Assertions.assertEquals(0,clients.rotation(id));
        }finally{clients.remove(id);}
    }
    @Test void devicesSavedAsFlippedBeforeQuarterTurnsStayTurned() {
        var device=new ClientRegistry.Device("id","name","hash","192.168.1.2",80,0,null,null,null,false,null,null,null,"waveshare-s3-touch-lcd-154",null,true);
        Assertions.assertEquals(180,device.degrees());
        Assertions.assertEquals(90,device.withRotation(90).degrees());Assertions.assertFalse(device.withRotation(90).flipped());
        Assertions.assertTrue(device.withRotation(180).flipped());
    }
    @Test void theFirmwarePageShowsTheSourcesAndChecksOnRequestOnlyForTheAdministration() throws Exception {
        var admin=user("admin").roles("ADMIN");
        mvc.perform(get("/firmware.html").with(admin).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Firmware sources")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("McFcologne/org.frifra.vibedock")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Check now")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Nothing has been downloaded for this board yet.")));
        // The page follows a running check by itself: it marks the section and asks this answer until the check is over.
        mvc.perform(get("/firmware.html").with(admin).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-sources-state=\"/internal/firmware/sources/state\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/firmware-sources.js")));
        mvc.perform(get("/internal/firmware/sources/state").with(admin).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"running\":false}"));
        mvc.perform(get("/internal/firmware/sources/state").with(admin).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(post("/internal/firmware/sources/check").with(admin).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        mvc.perform(post("/internal/firmware/sources/check").with(admin).with(csrf()).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        // Sources are added, trusted only with the confirmation, switched off and removed from the page; only on the admin port, with a token.
        for(var action:new String[]{"add","alt-firmware/remove","alt-firmware/enabled","alt-firmware/trusted"}){
            mvc.perform(post("/internal/firmware/sources/"+action).with(admin).with(r->{r.setLocalPort(10001);return r;}).param("repo","someone/alt-firmware").param("on","true")).andExpect(status().isForbidden());
            mvc.perform(post("/internal/firmware/sources/"+action).with(admin).with(csrf()).with(r->{r.setLocalPort(8080);return r;}).param("repo","someone/alt-firmware").param("on","true")).andExpect(status().isNotFound());
        }
        mvc.perform(post("/internal/firmware/sources/add").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}).param("repo","https://github.com/someone/alt-firmware").param("tagPrefix","fw-"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/firmware.html").with(admin).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("someone/alt-firmware")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("USB only")));
        mvc.perform(post("/internal/firmware/sources/add").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}).param("repo","someone/alt-firmware").param("tagPrefix","fw-"))
                .andExpect(flash().attribute("sourceError",org.hamcrest.Matchers.containsString("in the list already")));
        mvc.perform(post("/internal/firmware/sources/alt-firmware/trusted").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}).param("on","true"))
                .andExpect(flash().attribute("sourceError",org.hamcrest.Matchers.containsString("Confirm")));
        mvc.perform(post("/internal/firmware/sources/alt-firmware/trusted").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}).param("on","true").param("confirm","yes"))
                .andExpect(flash().attributeCount(0));
        mvc.perform(post("/internal/firmware/sources/vibedock/remove").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(flash().attribute("sourceError",org.hamcrest.Matchers.containsString("official")));
        mvc.perform(post("/internal/firmware/sources/alt-firmware/enabled").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}).param("on","false"))
                .andExpect(flash().attributeCount(0));
        mvc.perform(post("/internal/firmware/sources/alt-firmware/remove").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(flash().attributeCount(0));
        mvc.perform(get("/firmware.html").with(admin).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("someone/alt-firmware"))));
        mvc.perform(post("/internal/firmware/pin").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}).param("board","esp32-cyd").param("version","vibedock|9.9.9"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/internal/firmware/pin").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}).param("board","esp32-cyd").param("version","nonsense"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/internal/firmware/unpin").with(admin).with(csrf()).with(r->{r.setLocalPort(10001);return r;}).param("board","esp32-cyd"))
                .andExpect(status().is3xxRedirection());
    }
    @Test void firmwareIsOfferedForDownloadAndDevicesReportTheirVersion() throws Exception {
        String key="ab".repeat(32);
        for(var client:clients.views())clients.remove(client.identifier());
        clients.paired("vibedock-firmware-test","Desk",key,"192.168.1.10",80);
        mvc.perform(get("/firmware.html").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(get("/firmware.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/firmware.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("vibedock-m1-0.2.0.bin")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-esptool=\"/internal/firmware/esptool.js\"")));
        mvc.perform(get("/internal/firmware/vibedock-m1-0.2.0.bin").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().bytes(new byte[]{(byte)0xe9,3,2,0x40}))
                .andExpect(header().string("Content-Disposition","attachment; filename=\"vibedock-m1-0.2.0.bin\""));
        mvc.perform(get("/internal/firmware/vibedock-m1-0.1.0.bin").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/internal/firmware/vibedock-m1-0.2.0.bin").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/internal/firmware/esptool.js").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("text/javascript"));
        // An older firmware sends no version: it is offered the update, as is a device with another version.
        String path="/api/v1/clients/vibedock-firmware-test/image";
        mvc.perform(get(path).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isOk());
        Assertions.assertNull(clients.get("vibedock-firmware-test").firmware());
        mvc.perform(get("/devices.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Update 0.2.0")));
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Firmware","0.2.0").with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isOk());
        Assertions.assertEquals("0.2.0",clients.get("vibedock-firmware-test").firmware());
        mvc.perform(get("/devices.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Update 0.2.0"))));
        // A device with a newer build than the server's gets no downgrade offered.
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Firmware","0.2.0-4-gabcdef0").with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isOk());
        mvc.perform(get("/devices.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Update 0.2.0"))));
        mvc.perform(get("/firmware.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(">Newer</span>")));
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Firmware","<script>").with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isOk());
        Assertions.assertNull(clients.get("vibedock-firmware-test").firmware());
        // A device names its board: it gets the board's display type and that board's firmware on the firmware page.
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Board","esp32-cyd").with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isOk());
        Assertions.assertEquals("esp32-cyd",clients.get("vibedock-firmware-test").board().id());Assertions.assertEquals("320x240",clients.get("vibedock-firmware-test").display().id());
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Board","../etc").with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.20");return r;})).andExpect(status().isOk());
        Assertions.assertEquals("esp32-cyd",clients.get("vibedock-firmware-test").board().id());
        mvc.perform(get("/firmware.html").param("board","esp32-cyd").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("vibedock-esp32-cyd-0.2.0.bin")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-chip=\"ESP32\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("--chip esp32 ")));
        mvc.perform(get("/internal/firmware/vibedock-esp32-cyd-0.2.0.bin").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().bytes(new byte[]{(byte)0xff,1}));
        clients.remove("vibedock-firmware-test");
    }
    @Test void aDeviceFlashedInTheBrowserIsPairedOverUsb() throws Exception {
        for(var client:clients.views())clients.remove(client.identifier());
        String body="{\"identifier\":\"vibedock-a1b2c3d4e5f6\",\"name\":\"Desk\"}";
        mvc.perform(post("/internal/firmware/setup").contentType("application/json").content(body).with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        // Opened on localhost without an internal address: no address a device could reach.
        clients.configure("","",30);
        mvc.perform(post("/internal/firmware/setup").contentType("application/json").content(body).with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("internal address")));
        clients.configure("http://192.168.1.5:10002","",30);
        mvc.perform(post("/internal/firmware/setup").contentType("application/json").content("{\"identifier\":\"../etc\"}").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isBadRequest());
        var result=mvc.perform(post("/internal/firmware/setup").contentType("application/json").content(body).with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andExpect(jsonPath("$.pairing.servers[0]").value("http://192.168.1.5:10002"))
                .andExpect(jsonPath("$.pairing.name").value("Desk")).andExpect(jsonPath("$.pairing.pollSeconds").value(30)).andReturn();
        String key=JsonCompatibility.mapper().readTree(result.getResponse().getContentAsString()).path("pairing").path("key").asText();
        Assertions.assertTrue(key.matches("[0-9a-f]{64}"));
        mvc.perform(get("/internal/firmware/setup/vibedock-a1b2c3d4e5f6").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(jsonPath("$.status").value("Waiting for first pull")).andExpect(jsonPath("$.ip").value(""));
        mvc.perform(get("/api/v1/clients/vibedock-a1b2c3d4e5f6/image").header("Authorization","Bearer "+key)
                .header("X-VibeDock-Device-IP","192.168.1.44").header("X-VibeDock-Firmware","0.1.0")
                .with(r->{r.setLocalPort(8080);r.setRemoteAddr("172.17.0.1");return r;})).andExpect(status().isOk());
        Assertions.assertEquals("192.168.1.44",clients.address("vibedock-a1b2c3d4e5f6").ip(),"Use the device report, not the Docker gateway");
        mvc.perform(get("/internal/firmware/setup/vibedock-a1b2c3d4e5f6").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(jsonPath("$.status").value("Connected")).andExpect(jsonPath("$.ip").value("192.168.1.44"));
        mvc.perform(get("/api/v1/clients/vibedock-a1b2c3d4e5f6/image").header("Authorization","Bearer "+"0".repeat(64))
                .header("X-VibeDock-Device-IP","192.168.1.44").header("X-VibeDock-Firmware","0.1.1").header("X-VibeDock-Subnet-Mask","255.255.0.0")
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/clients/vibedock-a1b2c3d4e5f6/image").header("Authorization","Bearer "+key)
                .header("X-VibeDock-Device-IP","192.168.1.44").header("X-VibeDock-Firmware","0.1.1").header("X-VibeDock-Subnet-Mask","255.255.254.0")
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk());
        mvc.perform(get("/api/v1/clients/vibedock-a1b2c3d4e5f6/image").header("Authorization","Bearer "+key)
                .header("X-VibeDock-Device-IP","192.168.0.99").header("X-VibeDock-Firmware","0.1.1").header("X-VibeDock-Subnet-Mask","255.255.0.0")
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk());
        Assertions.assertEquals("192.168.0.99",clients.address("vibedock-a1b2c3d4e5f6").ip());
        mvc.perform(get("/api/v1/clients/vibedock-a1b2c3d4e5f6/image").header("Authorization","Bearer "+key)
                .header("X-VibeDock-Device-IP","192.168.2.99").header("X-VibeDock-Firmware","0.1.1").header("X-VibeDock-Subnet-Mask","255.255.0.0")
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk());
        Assertions.assertEquals("192.168.1.44",clients.address("vibedock-a1b2c3d4e5f6").ip());
        mvc.perform(get("/internal/firmware/setup/vibedock-000000000000").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isNotFound());
        clients.remove("vibedock-a1b2c3d4e5f6");clients.configure("","",30);
    }
    @Test void anOwnBuildIsUploadedOnTheAdministrationPortOnly() throws Exception {
        byte[] app=new byte[4096];app[0]=(byte)0xE9;
        byte[] id="VIBEDOCK-FIRMWARE 0.9.9-test vibedock-m1".getBytes();System.arraycopy(id,0,app,100,id.length);
        mvc.perform(post("/internal/firmware/upload").param("board","vibedock-m1").contentType("application/octet-stream").content(app)
                .with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        mvc.perform(post("/internal/firmware/upload").param("board","vibedock-m1").contentType("application/octet-stream").content(app)
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(post("/internal/firmware/upload").param("board","esp32-cyd").contentType("application/octet-stream").content(app)
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("vibedock-m1")));
        mvc.perform(post("/internal/firmware/upload").param("board","vibedock-m1").contentType("application/octet-stream").content(app)
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value("0.9.9-test")).andExpect(jsonPath("$.complete").value(true));
        mvc.perform(get("/firmware.html").param("board","vibedock-m1").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("vibedock-m1-0.9.9-test.bin")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Use the released firmware")));
        mvc.perform(post("/internal/firmware/upload/remove").param("board","vibedock-m1").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(redirectedUrl("/firmware.html?board=vibedock-m1"));
        mvc.perform(get("/firmware.html").param("board","vibedock-m1").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("0.9.9-test"))));
    }
    @Test void devicesUpdateOverWifiOnlyWithSignedFirmware() throws Exception {
        for(var client:clients.views())clients.remove(client.identifier());
        String key="cd".repeat(32),id="vibedock-0a1b2c3d4e5f",path="/api/v1/clients/"+id+"/image";
        clients.paired(id,"Shelf",key,"192.168.1.30",80);
        java.util.function.Function<String,org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder> pull=version->get(path).header("Authorization","Bearer "+key)
                .header("X-VibeDock-Firmware",version).header("X-VibeDock-Ota","1").with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.30");return r;});
        // Firmware without update support cannot be updated over Wi-Fi.
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Firmware","0.1.0").with(r->{r.setLocalPort(8080);return r;}));
        mvc.perform(post("/internal/clients/"+id+"/update").with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(flash().attributeExists("deviceRemovalError"));
        mvc.perform(get(path).header("Authorization","Bearer "+key).header("X-VibeDock-Firmware","0.1.0").header("X-VibeDock-Ota","no-key").with(r->{r.setLocalPort(8080);return r;}));
        mvc.perform(get("/devices.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Pair again to update to 0.2.0 over Wi-Fi")));
        mvc.perform(pull.apply("0.1.0")).andExpect(status().isOk()).andExpect(header().doesNotExist("X-VibeDock-Update"));
        mvc.perform(get("/devices.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Update to 0.2.0")));
        mvc.perform(post("/internal/clients/"+id+"/update").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        mvc.perform(post("/internal/clients/"+id+"/update").with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/devices.html#device-"+id)).andExpect(flash().attributeExists("clientMessage"));
        Assertions.assertTrue(clients.get(id).updating());
        mvc.perform(post("/internal/clients/"+id+"/rename").param("name","Kitchen").with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(jsonPath("$.name").value("Kitchen"));
        Assertions.assertEquals("Kitchen",clients.get(id).name());
        mvc.perform(post("/internal/clients/"+id+"/rename").param("name","x".repeat(41)).with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isBadRequest());
        mvc.perform(pull.apply("0.1.0")).andExpect(header().string("X-VibeDock-Update","0.2.0"));
        mvc.perform(get("/internal/clients/state.json").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(jsonPath("$['"+id+"'].updating").value(true)).andExpect(jsonPath("$['"+id+"'].firmware").value("0.1.0"));
        // The download: only with the device key, only on the device port, signed with the key the device got when paired.
        String firmwarePath="/api/v1/clients/"+id+"/firmware";
        mvc.perform(get(firmwarePath).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isBadRequest());
        mvc.perform(get(firmwarePath).header("Authorization","Bearer "+"0".repeat(64)).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(get(firmwarePath).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isNotFound());
        var download=mvc.perform(get(firmwarePath).header("Authorization","Bearer "+key).with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andReturn().getResponse();
        byte[] signed=download.getContentAsByteArray(),firmware={(byte)0xe9,3,2,0x40};
        Assertions.assertEquals(4+256+4,signed.length);
        Assertions.assertArrayEquals(firmware,java.util.Arrays.copyOf(signed,4));
        Assertions.assertArrayEquals(new byte[]{0,1,0,0},java.util.Arrays.copyOfRange(signed,260,264));  // 256, little endian
        Assertions.assertEquals(java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5").digest(signed)),download.getHeader("x-MD5"));
        Assertions.assertEquals(String.valueOf(signed.length),download.getHeader("X-VibeDock-Length"));
        String pem=otaSigning.publicKeyPem().replaceAll("-----[A-Z ]+-----|\\s","");
        var publicKey=java.security.KeyFactory.getInstance("RSA").generatePublic(new java.security.spec.X509EncodedKeySpec(java.util.Base64.getDecoder().decode(pem)));
        var verifier=java.security.Signature.getInstance("SHA256withRSA");verifier.initVerify(publicKey);verifier.update(firmware);
        Assertions.assertTrue(verifier.verify(java.util.Arrays.copyOfRange(signed,4,260)));
        // A failed attempt is reported and ends the request; the installed version ends it as well.
        mvc.perform(pull.apply("0.1.0").header("X-VibeDock-Update-Error","0.2.0: Signature verification failed"))
                .andExpect(header().doesNotExist("X-VibeDock-Update"));
        Assertions.assertEquals("0.2.0: Signature verification failed",clients.get(id).updateError());Assertions.assertFalse(clients.get(id).updating());
        mvc.perform(post("/internal/clients/all/update").with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(redirectedUrl("/devices.html"));
        Assertions.assertNull(clients.get(id).updateError());
        mvc.perform(pull.apply("0.2.0")).andExpect(header().doesNotExist("X-VibeDock-Update"));
        Assertions.assertFalse(clients.get(id).updating());
        // An update error stays while the device runs the same firmware and ends once it reports another one (e.g. installed over USB).
        mvc.perform(pull.apply("0.2.0").header("X-VibeDock-Update-Error","0.3.0: no answer"));
        mvc.perform(pull.apply("0.2.0"));Assertions.assertEquals("0.3.0: no answer",clients.get(id).updateError());
        mvc.perform(pull.apply("0.3.0"));Assertions.assertNull(clients.get(id).updateError());
        clients.remove(id);
    }
    @Test void invitingIsAdminOnly() throws Exception {
        mvc.perform(post("/internal/clients/invite").param("ip","192.168.1.50").param("code","123456")
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(post("/internal/clients/invite").param("ip","192.168.1.50").param("code","123456").with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
    }
    @Test void sharedDesignEditorAndPreviewAreAuthenticatedAdminOnlyAndPreviewDoesNotSave() throws Exception {
        String body="""
            {"mood":"-","scheme":"classic_mac","weatherLocation":"","layout":{"bands":[{"type":"usage","sources":["claude"]},{"type":"usage","sources":["codex","claude"]},{"type":"context","moodLeft":true}]},"inherit":false}
            """;
        var before=clients.defaultDesign();
        mvc.perform(get("/display.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("layout-editor.js")));
        mvc.perform(get("/internal/designs").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(jsonPath("$.schemes.length()").value(ThemeCatalog.builtins().all().size()))
                .andExpect(jsonPath("$.defaults.layout.bands[2].type").value("context"));
        mvc.perform(post("/internal/design-preview.png").contentType("application/json").content(body).with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        Assertions.assertEquals(before,clients.defaultDesign());
        mvc.perform(post("/internal/designs/default").contentType("application/json").content(body).with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        mvc.perform(get("/internal/designs").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/design-preview.png").contentType("application/json").content(body).with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(post("/internal/designs/default").contentType("application/json").content(body.replace("\"codex\",\"claude\"","\"unknown\""))
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isBadRequest());
        Assertions.assertEquals(before,clients.defaultDesign());
        mvc.perform(post("/internal/designs/default").contentType("application/json").content(body).with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk());
        Assertions.assertEquals(new Layout.Usage(List.of("codex","claude")),clients.defaultDesign().layout().bands().get(1));
        Assertions.assertEquals(Scheme.CLASSIC_MAC,clients.defaultDesign().scheme());
        clients.configureDesign(before);
    }
    @Test void disabledThemesStayOnExistingDesignsButCannotBeSelectedAndAreSkippedBySwipes() throws Exception {
        String id="vibedock-themes",key="f3".repeat(32);var previous=clients.defaultDesign();
        clients.paired(id,"Themes",key,"192.168.1.44",80);
        try{
            clients.configureDesign(previous.withScheme(Scheme.OCEAN));
            mvc.perform(post("/internal/themes/ocean").contentType("application/json").content("{\"enabled\":false}")
                    .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[1].enabled").value(false));
            Assertions.assertEquals(Scheme.OCEAN,clients.designFor(id).scheme());
            String body="""
                    {"scheme":"ocean","mood":"","weatherLocation":"","layout":{"bands":[{"type":"usage","sources":["codex"]},{"type":"usage","sources":["claude"]},{"type":"context","moodLeft":false}]}}
                    """;
            mvc.perform(post("/internal/designs/default").contentType("application/json").content(body)
                    .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk());
            clients.configureDesign(previous.withScheme(Scheme.MIDNIGHT));
            mvc.perform(post("/internal/designs/default").contentType("application/json").content(body)
                    .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isBadRequest());
            mvc.perform(get("/api/v1/clients/"+id+"/image").header("Authorization","Bearer "+key).header("X-VibeDock-Gesture","scheme-next")
                    .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk());
            Assertions.assertEquals(Scheme.FOREST,clients.designFor(id).scheme());
            mvc.perform(post("/internal/themes/ocean").contentType("application/json").content("{\"enabled\":true}")
                    .with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
            mvc.perform(get("/internal/themes/porcelain/preview.png").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(8080);return r;}))
                    .andExpect(status().isNotFound());
            mvc.perform(get("/internal/themes/porcelain/preview.png").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                    .andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        }finally{themes.setEnabled(Scheme.OCEAN,true);clients.remove(id);clients.configureDesign(previous);}
    }
    @Test void deviceDesignCanBeSavedPreviewedAndResetToDefault() throws Exception {
        String id="vibedock-design-access";clients.paired(id,"Design test","a".repeat(64),"192.168.1.44",80);
        String body="""
            {"mood":"-","scheme":"paper","weatherLocation":"","layout":{"bands":[{"type":"usage","sources":["claude"]},{"type":"usage","sources":["codex","claude"]},{"type":"context","moodLeft":true}]},"inherit":false}
            """;
        mvc.perform(post("/internal/designs/"+id).contentType("application/json").content(body).with(user("admin").roles("ADMIN")).with(csrf())
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk());
        Assertions.assertTrue(clients.get(id).overridden());Assertions.assertEquals(Scheme.PAPER,clients.designFor(id).scheme());
        byte[] preview=mvc.perform(post("/internal/design-preview.png").param("target",id).contentType("application/json").content(body)
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        byte[] saved=mvc.perform(get("/internal/clients/"+id+"/preview.png").with(user("admin").roles("ADMIN"))
                .with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        Assertions.assertArrayEquals(saved,preview);
        mvc.perform(post("/internal/designs/"+id).contentType("application/json").content("{\"inherit\":true}")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isOk());
        Assertions.assertFalse(clients.get(id).overridden());Assertions.assertEquals(clients.defaultDesign(),clients.designFor(id));
    }
    @Test void webDisplayBackgroundIsExplicitForEveryThemeBeforeImagesLoad() throws Exception {
        var view=clients.addWeb("Theme background test","240x320",30);
        String page="/web/"+view.web().secret();
        try{
            for(var scheme:ThemeCatalog.builtins().all()){
                clients.setDesign(view.identifier(),clients.designFor(view.identifier()).withScheme(scheme));
                String colour="#%06x".formatted(scheme.background);
                mvc.perform(get(page).with(r->{r.setLocalPort(8080);return r;}))
                        .andExpect(status().isOk())
                        .andExpect(content().string(org.hamcrest.Matchers.containsString("style=\"--display-background:"+colour+"\"")))
                        .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"theme-color\" content=\""+colour+"\"")));
            }
        }finally{clients.remove(view.identifier());}
    }
    @Test void webDisplaysServeTheirPageAndImageOnlyWithTheirSecretOnThePublicPort() throws Exception {
        mvc.perform(post("/internal/clients/web").param("name","Kitchen tablet").param("display","240x320").param("reloadSeconds","30")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().is3xxRedirection());
        var view=clients.views().stream().filter(v->v.web()!=null&&v.name().equals("Kitchen tablet")).findFirst().orElseThrow();
        String secret=view.web().secret();Assertions.assertEquals("240x320",view.display().id());
        mvc.perform(get("/web/"+secret).with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("/web/"+secret+"/image.png")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-reload=\"30\"")));
        var png=mvc.perform(get("/web/"+secret+"/image.png").with(r->{r.setLocalPort(8080);r.setRemoteAddr("192.168.1.77");return r;}))
                .andExpect(status().isOk()).andExpect(content().contentType("image/png")).andReturn().getResponse().getContentAsByteArray();
        var image=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));Assertions.assertEquals(240,image.getWidth());Assertions.assertEquals(320,image.getHeight());
        Assertions.assertEquals("192.168.1.77",clients.get(view.identifier()).ip());Assertions.assertEquals("Connected",clients.get(view.identifier()).status());
        // The page asks for its window's size and pixel ratio: the type's image as large as it fits, drawn sharp.
        var sharp=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(mvc.perform(get("/web/"+secret+"/image.png").param("w","390").param("h","844").param("r","3")
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()));
        Assertions.assertEquals(240*5,sharp.getWidth());Assertions.assertEquals(320*5,sharp.getHeight());  // 390/240 x 3 = 4.875, rounded up to 5
        // The home screen icon, behind the secret as well.
        mvc.perform(get("/web/"+secret+"/icon.png").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        mvc.perform(get("/web/"+"0".repeat(64)+"/icon.png").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/web/"+secret).with(r->{r.setLocalPort(8080);return r;})).andExpect(content().string(org.hamcrest.Matchers.containsString("rel=\"apple-touch-icon\" href=\"/web/"+secret+"/icon.png\"")));
        // Changes: the state tag follows the image; a swipe changes the theme (POST only, no session needed).
        var state=JsonCompatibility.mapper().readTree(mvc.perform(get("/web/"+secret+"/state").with(r->{r.setLocalPort(8080);return r;}))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("tag").asText();
        var scheme=clients.designFor(view.identifier()).scheme();
        mvc.perform(post("/web/"+secret+"/swipe").param("direction","next").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNoContent());
        Assertions.assertEquals(scheme.shifted(1),clients.designFor(view.identifier()).scheme());
        mvc.perform(get("/web/"+secret+"/state").with(r->{r.setLocalPort(8080);return r;})).andExpect(jsonPath("$.tag").value(org.hamcrest.Matchers.not(state)));
        mvc.perform(get("/web/"+secret+"/swipe").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isMethodNotAllowed());
        // A double tap without photos in the design changes nothing.
        mvc.perform(post("/web/"+secret+"/swipe").param("direction","toggle").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNoContent());
        mvc.perform(post("/web/"+secret+"/swipe").param("direction","sideways").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isBadRequest());
        mvc.perform(post("/web/"+"0".repeat(64)+"/swipe").param("direction","next").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(post("/web/"+secret+"/swipe").param("direction","next").with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isNotFound());
        clients.setDesign(view.identifier(),null);
        // Fitting the browser: the window's shape at its full resolution; devices cannot fit.
        clients.setDisplay(view.identifier(),"fit");
        var fitted=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(mvc.perform(get("/web/"+secret+"/image.png").param("w","393").param("h","852").param("r","3")
                .with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()));
        Assertions.assertEquals(360*3.5,fitted.getWidth());Assertions.assertEquals(780*3.5,fitted.getHeight());  // see WebSizeTest
        Assertions.assertThrows(IllegalArgumentException.class,()->{clients.paired("vibedock-fit-test","Desk","a".repeat(64),"192.168.1.30",80);clients.setDisplay("vibedock-fit-test","fit");});
        clients.remove("vibedock-fit-test");clients.setDisplay(view.identifier(),"240x320");
        // Only on the public port, only GET, only with the right secret; the admin list shows the links.
        mvc.perform(get("/web/"+secret).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isNotFound());
        mvc.perform(post("/web/"+secret).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/web/"+"0".repeat(64)+"/image.png").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        mvc.perform(get("/devices.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("/web/"+secret+"/image.png")));
        // New links: the old secret stops working.
        mvc.perform(post("/internal/clients/"+view.identifier()+"/web/renew").with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/web/"+secret).with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isNotFound());
        String renewed=clients.get(view.identifier()).web().secret();Assertions.assertNotEquals(secret,renewed);
        mvc.perform(get("/web/"+renewed+"/image.png").with(r->{r.setLocalPort(8080);return r;})).andExpect(status().isOk());
        // Web displays have no firmware and are never asked to pull.
        mvc.perform(get("/firmware.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Kitchen tablet"))));
        Assertions.assertEquals(ClientPairing.UNKNOWN_IP,clients.address(view.identifier()).ip());
        clients.remove(view.identifier());
    }
    @Test void devicesAndSourcesKeepTheOrderTheyAreDraggedInto() throws Exception {
        for(var client:clients.views())clients.remove(client.identifier());
        String key="a".repeat(64);
        clients.paired("vibedock-order-one","One",key,"192.168.1.11",80);clients.paired("vibedock-order-two","Two",key,"192.168.1.12",80);
        mvc.perform(post("/internal/clients/order").contentType("application/json").content("{\"ids\":[\"vibedock-order-two\",\"unknown\"]}")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ids[0]").value("vibedock-order-two")).andExpect(jsonPath("$.ids[1]").value("vibedock-order-one"));
        Assertions.assertEquals(List.of("vibedock-order-two","vibedock-order-one"),clients.views().stream().map(ClientRegistry.View::identifier).toList());
        mvc.perform(post("/internal/clients/order").contentType("application/json").content("{\"ids\":[]}")
                .with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;})).andExpect(status().isForbidden());
        mvc.perform(post("/internal/sources/order").contentType("application/json").content("{\"ids\":[\"claude\",\"codex\"]}")
                .with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ids[0]").value("claude"));
        Assertions.assertEquals(List.of("claude","codex"),store.get().accounts().stream().map(SettingsStore.Account::id).toList());
        clients.remove("vibedock-order-one");clients.remove("vibedock-order-two");
    }
    @org.junit.jupiter.api.Test void themeIconCatalogAndRastersStayOnTheAuthenticatedAdminListener() throws Exception {
        mvc.perform(get("/internal/designs").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(jsonPath("$.icons.length()").value(79));
        mvc.perform(get("/internal/themes/debugger/icons/theme.png").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().contentType("image/png"));
        mvc.perform(get("/internal/themes/debugger/icons/theme.png").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10002);return r;}))
                .andExpect(status().isNotFound());
        mvc.perform(get("/internal/themes/debugger/icons/absent.png").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isNotFound());
        mvc.perform(get("/internal/themes/debugger/icons/theme.png").header("Accept","application/json").with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isUnauthorized());
    }

    @Test void theFirmwareRequestIsAnsweredWithAPackageAndRefusesWrongAnswers() throws Exception {
        mvc.perform(get("/firmware-request.html").with(user("admin").roles("ADMIN")).with(r->{r.setLocalPort(10001);return r;}))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("data-firmware-request")));
        String ok="{\"answers\":{\"board.label\":\"Acme\",\"board.chip\":\"ESP32\",\"maker.productUrl\":\"https://example.com/acme\"}}";
        mvc.perform(post("/internal/firmware/request").with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})
                .contentType("application/json").content(ok)).andExpect(status().isOk()).andExpect(content().contentType("application/zip"))
                .andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.containsString("firmware-request-acme.zip")));
        mvc.perform(post("/internal/firmware/request").with(user("admin").roles("ADMIN")).with(csrf()).with(r->{r.setLocalPort(10001);return r;})
                .contentType("application/json").content(ok.replace("ESP32","z80"))).andExpect(status().isBadRequest());
    }
}
