package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.firstlaunch.LocalApply67;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Signed foreground status and client-side verification of the owner's HTTPS endpoint. */
public final class ServerHttps {
    private static final Set<String> CONFIG=Set.of("schema","run","revision","enabled","public","cert","key",
            "bind","port","endpoint","certSha","keySha","publicSeal","fingerprint","expires");
    private static final Set<String> STATUS=Set.of("schema","run","at","state","code","revision","endpoint","fingerprint");
    private static final Set<String> SEALS=Set.of("certSha","keySha","publicSeal","fingerprint");

    private ServerHttps() {}

    public record Settings(Path publicFolder,Path certificate,Path key,String bind,String endpoint,
                           UUID revision,String certificateFingerprint,Instant expires,boolean enabled) {}

    public record View(String state,String code,Settings settings) {}

    public static View read(Path owner,long now) throws IOException {
        owner=FirstLaunchFiles.safe(owner);
        Path cfg=owner.resolve("https78.cfg");
        if (!Files.exists(cfg,LinkOption.NOFOLLOW_LINKS)) return new View("NOT_CONFIGURED","",null);
        byte[] key=FirstLaunchFiles.read(owner.resolve("owner74.key"),32);
        var config=LocalApply67.verify(key,FirstLaunchFiles.read(cfg,131072));
        if (!config.keySet().equals(CONFIG) || !"78".equals(config.get("schema")))
            throw new IOException("HTTPS78_CONFIG");
        Settings settings=parse(config);
        Path owner77=owner.resolve("owner77");
        if (!Files.exists(owner77,LinkOption.NOFOLLOW_LINKS)) {
            var imported=LocalApply67.verify(key,FirstLaunchFiles.read(owner.resolve("imported77"),16384));
            if ("77".equals(imported.get("schema")) && config.get("run").equals(imported.get("legacyRun")))
                return new View("SAVED_FOR_OWNER","",settings);
            throw new IOException("HTTPS78_NEW_OWNER_REQUIRED");
        }
        var marker=LocalApply67.verify(key,FirstLaunchFiles.read(owner77,16384));
        if (!marker.keySet().equals(Set.of("schema","run")) || !"77".equals(marker.get("schema")))
            throw new IOException("HTTPS78_NEW_OWNER_REQUIRED");
        if (!config.get("run").equals(marker.get("run")))
            return new View("CHANGE_PENDING","",null);
        Path status=owner.resolve("https78.status");
        if (!Files.exists(status,LinkOption.NOFOLLOW_LINKS)) return new View("SAVED_FOR_OWNER","",settings);
        var observed=LocalApply67.verify(key,FirstLaunchFiles.read(status,16384));
        if (!observed.keySet().equals(STATUS) || !"78".equals(observed.get("schema")))
            throw new IOException("HTTPS78_STATUS");
        if (!config.get("run").equals(observed.get("run"))) return new View("SAVED_FOR_OWNER","",settings);
        if (!config.get("revision").equals(observed.get("revision"))) return new View("CHANGE_PENDING","",settings);
        try {
            long age=Math.subtractExact(now,Long.parseLong(observed.get("at")));
            if (age>10000 || age< -30000) return new View("OWNER_UNAVAILABLE","",settings);
        } catch (RuntimeException bad) { throw new IOException("HTTPS78_STATUS",bad); }
        if (!observed.get("endpoint").equals(settings.endpoint())
                || !observed.get("fingerprint").equals(settings.certificateFingerprint()))
            throw new IOException("HTTPS78_STATUS");
        return new View(observed.get("state"),observed.get("code"),settings);
    }

    public static void verify(Path owner,Settings expected) throws Exception {
        if (expected==null || !expected.enabled()) throw new IOException("HTTPS78_NOT_CONFIGURED");
        Map<String,String> proof=Tls78.probe(expected.endpoint(),owner.resolve("publisher73/public.der"));
        var current=read(owner,System.currentTimeMillis()).settings();
        if (current==null || !expected.revision().equals(current.revision())
                || !expected.endpoint().equals(proof.get("endpoint")))
            throw new IOException("HTTPS78_CONFIG_CHANGED");
    }

    private static Settings parse(Map<String,String> config) throws IOException {
        try {
            if (!Set.of("true","false").contains(config.get("enabled")))
                throw new IllegalArgumentException();
            for (String field:SEALS)
                if (!config.get(field).matches("[a-f0-9]{64}")) throw new IllegalArgumentException();
            UUID revision=UUID.fromString(config.get("revision"));
            if (!revision.toString().equals(config.get("revision"))) throw new IllegalArgumentException();
            Instant expires=Instant.ofEpochMilli(Long.parseLong(config.get("expires")));
            int port=Integer.parseInt(config.get("port"));
            if (port<1 || port>65535) throw new IllegalArgumentException();
            return new Settings(absolute(config.get("public")),absolute(config.get("cert")),absolute(config.get("key")),
                    config.get("bind"),RemoteOffer69.base(config.get("endpoint")),revision,config.get("fingerprint"),
                    expires,Boolean.parseBoolean(config.get("enabled")));
        } catch (RuntimeException bad) { throw new IOException("HTTPS78_CONFIG",bad); }
    }

    private static Path absolute(String value) {
        Path path=Path.of(value);
        if (!path.isAbsolute() || !path.normalize().equals(path)) throw new IllegalArgumentException();
        return path;
    }

}
