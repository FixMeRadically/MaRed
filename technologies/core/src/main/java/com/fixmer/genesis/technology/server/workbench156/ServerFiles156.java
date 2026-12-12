package com.fixmer.genesis.technology.server.workbench156;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

/** Catalog, drafts and checked writes for one explicitly selected server folder. */
public final class ServerFiles156 {
    private static final int FILE_LIMIT = 2 * 1024 * 1024;
    private static final String PROPERTIES_FILE = "server.properties";
    private static final Set<String> SETTINGS = Set.of(PROPERTIES_FILE,"ops.json","whitelist.json","banned-players.json","banned-ips.json");
    private static final List<String> GLOBAL_CONFIG_ROOTS = List.of("config","defaultconfigs");
    private static final Set<String> EXTENSIONS = Set.of("toml","json","properties","yml","yaml","cfg","conf","ini");

    public record Entry(String path,String group,String kind) {}
    public record Document(String path,String text,String hash) {}
    public record Draft(String base,String text) {}
    public record Edit(Document disk,String base,String text) {
        public boolean dirty() { return !text.equals(disk.text()); }
        public boolean conflict() { return dirty() && !base.equals(disk.hash()); }
        public Edit withText(String draft) { return new Edit(disk,base,draft); }
    }

    private final Path root;

    public ServerFiles156(Path selected) throws IOException {
        root=FirstLaunchFiles.safe(selected);
        if (!Files.isDirectory(root) || !Files.isRegularFile(resolve(PROPERTIES_FILE)))
            throw new IOException("SERVER156_SELECT_FOLDER");
    }

    public Path root() { return root; }

    private Path resolve(String relative) throws IOException {
        if (relative==null || relative.isBlank() || relative.indexOf('\\')>=0 || relative.indexOf(':')>=0
                || relative.startsWith("/") || Arrays.stream(relative.split("/",-1)).anyMatch(ServerFiles156::invalidSegment))
            throw new IOException("SERVER156_PATH");
        Path path=root.resolve(relative).normalize();
        if (!path.startsWith(root) || path.equals(root)) throw new IOException("SERVER156_PATH");
        return FirstLaunchFiles.safe(path);
    }

    private static boolean invalidSegment(String name) {
        return name.isBlank() || name.equals(".") || name.equals("..");
    }

    private static Properties properties(String text) throws IOException {
        var properties=new Properties();
        try {
            properties.load(new StringReader(text.startsWith("\uFEFF") ? text.substring(1) : text));
            return properties;
        } catch (IllegalArgumentException malformed) {
            throw new IOException("SERVER156_INVALID_PROPERTIES",malformed);
        }
    }

    private static String worldName(Properties properties) throws IOException {
        String world=properties.getProperty("level-name","world");
        if (invalidSegment(world) || world.length()>100
                || world.chars().anyMatch(c -> Character.isISOControl(c) || c=='\\' || c=='/' || c==':'))
            throw new IOException("SERVER156_WORLD_PATH");
        return world;
    }

    private String worldConfigRoot() throws IOException {
        String text=new String(FirstLaunchFiles.read(resolve(PROPERTIES_FILE),FILE_LIMIT),StandardCharsets.UTF_8);
        return worldName(properties(text))+"/serverconfig";
    }

    private boolean allowed(String path) throws IOException {
        if (path==null) return false;
        if (SETTINGS.contains(path) || isConfig(path,GLOBAL_CONFIG_ROOTS)) return true;
        if (!path.contains("/serverconfig/")) return false;
        return isConfig(path,List.of(worldConfigRoot()));
    }

    private static boolean isConfig(String path,List<String> roots) {
        return roots.stream().anyMatch(folder -> path.startsWith(folder+"/")) && supportedExtension(path);
    }

    private static boolean supportedExtension(String path) {
        return EXTENSIONS.contains(path.substring(path.lastIndexOf('.')+1).toLowerCase(Locale.ROOT));
    }

    public List<Entry> catalog(boolean settings) throws IOException {
        var result=new ArrayList<Entry>();
        if (settings) {
            for (String name:SETTINGS)
                if (Files.isRegularFile(resolve(name))) result.add(new Entry(name,"Minecraft","settings"));
        } else {
            for (String folder:GLOBAL_CONFIG_ROOTS) listConfig(folder,result);
            String world;
            try { world=worldConfigRoot(); }
            catch (IOException invalid) {
                String code=invalid.getMessage();
                if (!"SERVER156_WORLD_PATH".equals(code) && !"SERVER156_INVALID_PROPERTIES".equals(code)) throw invalid;
                world=null;
            }
            if (world!=null && !GLOBAL_CONFIG_ROOTS.contains(world.substring(0,world.indexOf('/')))) listConfig(world,result);
        }
        result.sort(Comparator.comparing(Entry::group).thenComparing(Entry::path));
        return List.copyOf(result);
    }

    private void listConfig(String folder,List<Entry> result) throws IOException {
        Path directory=resolve(folder);
        if (!Files.isDirectory(directory)) return;
        try (var paths=Files.walk(directory,6)) {
            var entries=paths.iterator();
            int scanned=0;
            while (entries.hasNext()) {
                if (++scanned>4096) throw new IOException("SERVER156_CATALOG_LIMIT");
                Path file=entries.next();
                if (Files.isSymbolicLink(file)) throw new IOException("SERVER156_LINK");
                FirstLaunchFiles.safe(file);
                if (!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) continue;
                String relative=root.relativize(file).toString().replace('\\','/');
                if (!supportedExtension(relative)) continue;
                String part=directory.relativize(file).toString().replace('\\','/');
                String group=part.contains("/") ? part.substring(0,part.indexOf('/')) : part.replaceFirst("[-.].*$", "");
                result.add(new Entry(relative,group,"config"));
                if (result.size()>1024) throw new IOException("SERVER156_CATALOG_LIMIT");
            }
        }
    }

    public Document read(String relative) throws IOException {
        if (!allowed(relative)) throw new IOException("SERVER156_PATH");
        byte[] bytes=FirstLaunchFiles.read(resolve(relative),FILE_LIMIT);
        String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        return new Document(relative,text,FirstLaunchFiles.sha(bytes));
    }

    private Path draftPath(String path) throws IOException {
        if (!allowed(path)) throw new IOException("SERVER156_PATH");
        return root.resolve(".genesis/config-drafts156").resolve(FirstLaunchFiles.sha(path.getBytes(StandardCharsets.UTF_8))+".draft");
    }

    public synchronized void remember(Document before,String text) throws IOException {
        Path target=FirstLaunchFiles.safe(draftPath(before.path()));
        if (text.equals(before.text())) {
            Files.deleteIfExists(target);
            return;
        }
        if (text.getBytes(StandardCharsets.UTF_8).length>FILE_LIMIT) throw new IOException("SERVER156_FILE_LIMIT");
        Files.createDirectories(target.getParent());
        FirstLaunchFiles.privateMode(target.getParent());
        FirstLaunchFiles.write(target,(before.hash()+"\n"+text).getBytes(StandardCharsets.UTF_8),true);
    }

    public synchronized Draft draft(String path) throws IOException {
        Path target=draftPath(path);
        if (!Files.exists(target)) return null;
        String text=new String(FirstLaunchFiles.read(target,FILE_LIMIT+100),StandardCharsets.UTF_8);
        int split=text.indexOf('\n');
        if (split!=64 || !text.substring(0,split).matches("[a-f0-9]{64}")) throw new IOException("SERVER156_DRAFT_FORMAT");
        return new Draft(text.substring(0,split),text.substring(split+1));
    }

    public synchronized Edit open(String path) throws IOException {
        var disk=read(path);
        var draft=draft(path);
        return draft==null || draft.text().equals(disk.text()) ? new Edit(disk,disk.hash(),disk.text())
                : new Edit(disk,draft.base(),draft.text());
    }

    public synchronized void keep(Edit edit) throws IOException {
        remember(baseDocument(edit),edit.text());
    }

    public synchronized Edit saveEdit(Edit edit) throws IOException {
        keep(edit);
        if (edit.conflict()) throw new IOException("SERVER156_CHANGED_RELOAD");
        var saved=save(baseDocument(edit),edit.text());
        try { remember(saved,saved.text()); } catch (IOException cleanup) { /* Reopening identical text starts clean. */ }
        return new Edit(saved,saved.hash(),saved.text());
    }

    private static Document baseDocument(Edit edit) {
        return new Document(edit.disk().path(),edit.disk().text(),edit.base());
    }

    private static void validateSettings(String text) throws IOException {
        var values=properties(text);
        worldName(values);
        for (String name:List.of("server-port","query.port","rcon.port")) {
            String raw=values.getProperty(name);
            if (raw==null) continue;
            try {
                int port=Integer.parseInt(raw);
                if (port<1 || port>65535) throw new NumberFormatException();
            } catch (NumberFormatException invalid) {
                throw new IOException("SERVER156_INVALID_PORT",invalid);
            }
        }
        for (String name:List.of("online-mode","white-list","enable-rcon","enable-query")) {
            String raw=values.getProperty(name);
            if (raw!=null && !raw.equals("true") && !raw.equals("false")) throw new IOException("SERVER156_INVALID_BOOLEAN");
        }
    }

    public synchronized Document save(Document before,String text) throws IOException {
        if (text.getBytes(StandardCharsets.UTF_8).length>FILE_LIMIT) throw new IOException("SERVER156_FILE_LIMIT");
        if (before.path().equals(PROPERTIES_FILE)) validateSettings(text);
        Path lockPath=FirstLaunchFiles.safe(root.resolve(".genesis/config-write156.lock"));
        Files.createDirectories(lockPath.getParent());
        try (var channel=FileChannel.open(lockPath,StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
             var lock=channel.tryLock()) {
            if (lock==null) throw new IOException("SERVER156_CONFIG_BUSY");
            return saveLocked(before,text);
        } catch (OverlappingFileLockException busy) {
            throw new IOException("SERVER156_CONFIG_BUSY",busy);
        }
    }

    private Document saveLocked(Document before,String text) throws IOException {
        var current=read(before.path());
        if (!current.hash().equals(before.hash())) throw new IOException("SERVER156_CHANGED_RELOAD");
        if (text.equals(current.text())) return current;
        Path backup=FirstLaunchFiles.safe(root.resolve(".genesis/config-backups156").resolve(UUID.randomUUID().toString()));
        Files.createDirectories(backup);
        FirstLaunchFiles.privateMode(backup);
        FirstLaunchFiles.write(backup.resolve("before"),current.text().getBytes(StandardCharsets.UTF_8),false);
        FirstLaunchFiles.write(backup.resolve("path"),before.path().getBytes(StandardCharsets.UTF_8),false);
        if (!read(before.path()).hash().equals(before.hash())) throw new IOException("SERVER156_CHANGED_RELOAD");
        FirstLaunchFiles.write(resolve(before.path()),text.getBytes(StandardCharsets.UTF_8),true);
        return read(before.path());
    }
}
