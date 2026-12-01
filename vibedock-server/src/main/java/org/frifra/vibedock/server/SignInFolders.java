package org.frifra.vibedock.server;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Until 0.6.x a source carried the name of its sign-in folder: auth/codex and auth/claude from before there were
 * several sources, auth/accounts/&lt;readable id&gt; from before the ids became random. The folder is the source's id
 * now, so the field is gone and the folders move here, once, on the first start after the update.
 *
 * <p>The files are not renamed but read and written again, because {@link SecretStore} seals every credential field
 * with the file's path inside the data directory: a plain move would leave a file nobody can decrypt any more.
 *
 * <p>No journal is needed: the target follows from the id, so an interrupted start finds what it already moved and
 * carries on. It runs after {@link SourceIdMigration}, which this bean depends on, so the ids are final first.
 */
@Component
class SignInFolders {
    private static final Logger log=LoggerFactory.getLogger(SignInFolders.class);
    private final SettingsStore settings;
    SignInFolders(SettingsStore settings,SourceIdMigration ids){this.settings=settings;}

    @PostConstruct void migrate() throws IOException {
        var legacy=settings.legacyFolders();
        if(legacy.isEmpty())return;
        Path auth=settings.authRoot();
        int moved=0;
        for(var account:settings.get().accounts()){
            String folder=legacy.get(account.id());
            if(folder==null)continue;
            Path from=auth.resolve(folder).normalize(),to=settings.authDirectory(account);
            if(from.equals(to)||!Files.isDirectory(from,LinkOption.NOFOLLOW_LINKS))continue;
            take(from,to,account);
            moved++;
        }
        // Saved in any case: this drops the folder from the file, so the next start has nothing left to do.
        settings.save(settings.get());
        if(moved>0)log.info("{} sign-in folder(s) now named after their source",moved);
    }

    /**
     * Carries one folder over. A file the target already has is left alone and the old one is dropped: two folders
     * for the same source mean the one named after its id is the one the server has been writing to.
     */
    private void take(Path from,Path to,SettingsStore.Account account) throws IOException {
        if(!Files.isDirectory(to,LinkOption.NOFOLLOW_LINKS)){
            Files.createDirectories(to);
            Files.setPosixFilePermissions(to,PosixFilePermissions.fromString("rwx------"));
        }
        int carried=0,kept=0;
        try(var walk=Files.walk(from)){
            for(Path file:walk.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).toList()){
                Path target=to.resolve(from.relativize(file));
                if(Files.exists(target,LinkOption.NOFOLLOW_LINKS)){kept++;continue;}
                byte[] plain=settings.secrets.read(file);
                try{settings.secrets.write(target,plain);}finally{Arrays.fill(plain,(byte)0);}
                carried++;
            }
        }
        delete(from);
        log.info("Sign-in of \"{}\" moved: auth/{} -> auth/accounts/{} ({} file(s){})",account.label(),
                from.getFileName(),account.id(),carried,kept>0?", "+kept+" already there and kept":"");
    }

    private static void delete(Path root) throws IOException {
        try(var walk=Files.walk(root)){
            for(Path path:walk.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);
        }
    }
}
