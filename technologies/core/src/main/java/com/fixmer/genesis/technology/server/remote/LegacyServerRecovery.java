package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Local recovery of saved generation-based servers. Each operation rechecks the selected source. */
public final class LegacyServerRecovery {
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{1,100}");
    private static final Pattern SEAL = Pattern.compile("[a-f0-9]{64}");
    private static final Set<String> CATALOG_FIELDS = Set.of("schema", "root", "run", "world", "latest",
            "rows", "successor", "successorState", "successorCode", "successorTicket");
    private static final Set<String> COPY_FIELDS = Set.of("schema", "root", "generation", "release");

    public enum Kind { SEALED77, LEGACY76, NONE }
    public enum CopyState { NONE, PENDING, READY, CHECK_REQUIRED }
    public enum Action { COPY, FINISH, OPEN, NONE }

    public record Checkpoint(int generation, boolean eligible, Kind kind, String reason, String ticket,
                             long savedAt, String release) {}

    public record Successor(Path folder, CopyState state, String code, String ticket) {}

    public record Catalog(Path source, UUID run, String world, int latest, List<Checkpoint> checkpoints,
                          Successor successor) {
        public Catalog { checkpoints = List.copyOf(checkpoints); }

        public Action action(Checkpoint selection) {
            return switch (successor.state()) {
                case READY -> Action.OPEN;
                case PENDING -> Action.FINISH;
                case CHECK_REQUIRED -> Action.NONE;
                case NONE -> selection!=null && selection.eligible() && checkpoints.contains(selection)
                        ? Action.COPY : Action.NONE;
            };
        }
    }

    public record Copy(Path folder, int generation, String release) {}

    private final Path bundle;
    private final Path java;

    public LegacyServerRecovery(Path bundle, Path java) {
        this.bundle=bundle;
        this.java=java;
    }

    public Catalog scan(Path source) throws IOException, InterruptedException {
        Path root=origin(FirstLaunchFiles.safe(source));
        return catalog(root,invoke(List.of("catalog",root.toString(),"--record"),Duration.ofMinutes(3)));
    }

    private Path origin(Path selected) throws IOException, InterruptedException {
        if (!Files.isRegularFile(selected.resolve("recovery77"),LinkOption.NOFOLLOW_LINKS)) return selected;
        var response=invoke(List.of("recovery-origin",selected.toString()),Duration.ofSeconds(30));
        if (!response.keySet().equals(Set.of("schema","selected","root")) || !"77".equals(response.get("schema")))
            throw new IOException("DEDICATED77_RESULT_FORMAT");
        boundRoot(selected,response.get("selected"));
        try { return FirstLaunchFiles.safe(absolute(response.get("root"))); }
        catch (RuntimeException malformed) { throw new IOException("DEDICATED77_RESULT_FORMAT",malformed); }
    }

    /** Proposes a sibling directory. The owner refuses an existing or overlapping target. */
    public static Path proposedCopy(Path source) throws IOException {
        Path parent=source.toAbsolutePath().normalize().getParent();
        if (parent==null) throw new IOException("DEDICATED77_NEW_DISJOINT_ROOT");
        return parent.resolve("restored-"+UUID.randomUUID());
    }

    public Copy recover(Catalog catalog, Checkpoint selected, Path destination, boolean confirmOlder)
            throws IOException, InterruptedException {
        if (catalog.action(selected)!=Action.COPY) throw new IOException("DEDICATED77_SELECTION_CHANGED");
        boolean older=selected.generation()!=catalog.latest();
        if (older && !confirmOlder) throw new IOException("DEDICATED77_OLDER_WORLD_REQUIRES_CHOICE");
        Path target=FirstLaunchFiles.safe(destination);
        var args=new ArrayList<>(List.of("recover",catalog.source().toString(),Integer.toString(selected.generation()),
                selected.ticket(),"--target",target.toString(),"--java",java.toString(),"--record"));
        if (older) args.add("--allow-older");
        Copy copy=response(target,"77",invoke(args,Duration.ofMinutes(20)));
        if (copy.generation()!=selected.generation() || !copy.release().equals(selected.release()))
            throw new IOException("DEDICATED77_RESULT_BINDING");
        return copy;
    }

    public Copy finishRegistration(Catalog catalog) throws IOException, InterruptedException {
        if (catalog.action(null)!=Action.FINISH) throw new IOException("DEDICATED77_SELECTION_CHANGED");
        return response(catalog.successor().folder(),"78",invoke(List.of("repair",catalog.source().toString(),
                "--expected",catalog.successor().ticket(),"--java",java.toString(),"--record"),Duration.ofMinutes(20)));
    }

    public Copy openSuccessor(Catalog catalog) throws IOException, InterruptedException {
        if (catalog.action(null)!=Action.OPEN) throw new IOException("DEDICATED77_SELECTION_CHANGED");
        return response(catalog.successor().folder(),"78",invoke(List.of("open-recovery",catalog.source().toString(),
                catalog.successor().ticket(),"--record"),Duration.ofMinutes(3)));
    }

    /** Adds the folder controller to a registered copy at its existing world path. */
    public Copy migrate(Catalog catalog) throws IOException, InterruptedException {
        if (catalog.action(null)!=Action.OPEN) throw new IOException("DEDICATED77_SELECTION_CHANGED");
        Path profile=catalog.successor().folder().resolve("generations/server-"+catalog.latest());
        var copy=response(profile,"104",invoke(List.of("migrate-recovery",catalog.source().toString(),
                catalog.successor().ticket(),"--java",java.toString(),"--record"),Duration.ofMinutes(20)));
        if (copy.generation()!=catalog.latest()) throw new IOException("DEDICATED77_RESULT_BINDING");
        return copy;
    }

    static void requireMigrated(Path server) throws IOException {
        Path profile=FirstLaunchFiles.safe(server);
        Path parent=profile.getParent();
        if (parent!=null && parent.getParent()!=null && parent.getFileName().toString().equals("generations")
                && Files.isRegularFile(parent.getParent().resolve("owner75"),LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(profile.resolve(".genesis/server104/imported77"),LinkOption.NOFOLLOW_LINKS))
            throw new IOException("LEGACY_MIGRATION_REQUIRED");
    }

    private Map<String,String> invoke(List<String> arguments, Duration timeout) throws IOException, InterruptedException {
        String raw=ServerOwnerTool.run(bundle,arguments,timeout,"DEDICATED77_OPERATION","DEDICATED77_REFUSED");
        try { return ControlWire73.decode(raw.getBytes(StandardCharsets.US_ASCII)); }
        catch (IOException invalid) { throw new IOException("DEDICATED77_RESULT_FORMAT",invalid); }
    }

    static Catalog catalog(Path expected, Map<String,String> fields) throws IOException {
        try {
            if (!fields.keySet().equals(CATALOG_FIELDS) || !fields.get("schema").equals("77"))
                throw new IllegalArgumentException();
            Path source=boundRoot(expected,fields.get("root"));
            UUID run=uuid(fields.get("run"));
            int latest=generation(fields.get("latest"));
            Successor successor=successor(fields);
            String[] rows=fields.get("rows").split("\n",-1);
            if (rows.length>33) throw new IllegalArgumentException();
            var checkpoints=new ArrayList<Checkpoint>(rows.length);
            int previous=latest+1;
            for (String row:rows) {
                Checkpoint value=checkpoint(row);
                if (value.generation()>=previous || (value.eligible() && successor.state()!=CopyState.NONE))
                    throw new IllegalArgumentException();
                checkpoints.add(value);
                previous=value.generation();
            }
            if (checkpoints.getFirst().generation()!=latest) throw new IllegalArgumentException();
            return new Catalog(source,run,fields.get("world"),latest,checkpoints,successor);
        } catch (RuntimeException invalid) {
            throw new IOException("DEDICATED77_RESULT_FORMAT",invalid);
        }
    }

    private static Checkpoint checkpoint(String row) {
        String[] columns=row.split("\t",-1);
        if (columns.length!=7) throw new IllegalArgumentException();
        boolean eligible=switch (columns[1]) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException();
        };
        Kind kind=Kind.valueOf(columns[2]);
        if (!CODE.matcher(columns[3]).matches() || (eligible && kind==Kind.NONE)
                || (eligible ? !SEAL.matcher(columns[4]).matches() : !columns[4].isEmpty()))
            throw new IllegalArgumentException();
        long saved=columns[5].isEmpty()?0:Long.parseLong(columns[5]);
        if (saved<0) throw new IllegalArgumentException();
        return new Checkpoint(generation(columns[0]),eligible,kind,columns[3],columns[4],saved,release(columns[6]));
    }

    private static Successor successor(Map<String,String> fields) {
        CopyState state=CopyState.valueOf(fields.get("successorState"));
        String folder=fields.get("successor"), code=fields.get("successorCode"), ticket=fields.get("successorTicket");
        if (state==CopyState.NONE) {
            if (!folder.isEmpty() || !code.isEmpty() || !ticket.isEmpty()) throw new IllegalArgumentException();
            return new Successor(null,state,code,ticket);
        }
        Path path=absolute(folder);
        if (state==CopyState.CHECK_REQUIRED) {
            if (!CODE.matcher(code).matches() || !ticket.isEmpty()) throw new IllegalArgumentException();
        } else if (!code.isEmpty() || !SEAL.matcher(ticket).matches()) throw new IllegalArgumentException();
        return new Successor(path,state,code,ticket);
    }

    private static Copy response(Path expected, String schema, Map<String,String> fields) throws IOException {
        try {
            if (!fields.keySet().equals(COPY_FIELDS) || !schema.equals(fields.get("schema")))
                throw new IllegalArgumentException();
            return new Copy(boundRoot(expected,fields.get("root")),generation(fields.get("generation")),
                    release(fields.get("release")));
        } catch (RuntimeException invalid) {
            throw new IOException("DEDICATED77_RESULT_FORMAT",invalid);
        }
    }

    private static Path boundRoot(Path expected, String raw) throws IOException {
        Path root=FirstLaunchFiles.safe(absolute(raw));
        if (!root.equals(expected)) throw new IOException("DEDICATED77_RESULT_BINDING");
        return root;
    }

    private static Path absolute(String raw) {
        Path path=Path.of(raw);
        if (!path.isAbsolute() || !path.equals(path.normalize())) throw new IllegalArgumentException();
        return path;
    }

    private static int generation(String raw) {
        int value=Integer.parseInt(raw);
        if (value<0 || value>32 || !Integer.toString(value).equals(raw)) throw new IllegalArgumentException();
        return value;
    }

    private static UUID uuid(String raw) {
        UUID value=UUID.fromString(raw);
        if (!value.toString().equals(raw) || value.equals(new UUID(0,0))) throw new IllegalArgumentException();
        return value;
    }

    private static String release(String raw) {
        return raw.equals("none")?raw:uuid(raw).toString();
    }
}
