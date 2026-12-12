package com.fixmer.genesis.technology.workspace.live122;

import com.fixmer.genesis.technology.scripts.SourceProjects;
import com.fixmer.genesis.technology.workspace.collaboration121.CollaborativeDocument121;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Capability;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Member;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Panel;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Role;
import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Rule;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Exercises user journeys through encoded collaboration requests and a durable server workspace. */
public final class WorkspaceJourneyChecks {
    private static final UUID OWNER = new UUID(181,1);
    private static final UUID EDITOR = new UUID(181,2);
    private static final UUID REVIEWER = new UUID(181,3);
    private static final UUID VISITOR = new UUID(181,4);
    private static final String MAIN = "src/Main.java";
    private static final String RETIRED = "legacy/Old.java";
    private static final String PRIVATE = "private/Notes.java";
    private static final String TEST = "tests/Smoke.java";
    private static final String BASE = "class Main {}\n";
    private static final Member DEVELOPER = new Member(Role.DEVELOPER,Set.of(),Set.of(),List.of());
    private static final Member READ_ONLY = new Member(Role.VIEWER,Set.of(),Set.of(),List.of());
    private static final Member SCOPED = new Member(Role.DEVELOPER,Set.of(Capability.ERASE_CODE),Set.of(Panel.MEMBERS),
            List.of(new Rule("private",Set.of(Capability.READ),Set.of(Panel.CODE)),
                    new Rule("tests",Set.of(Capability.EDIT,Capability.CREATE),Set.of(Panel.HISTORY))));

    private final Path root;
    private WorkspaceHub122 hub;
    private String project;
    private int assertions;

    private WorkspaceJourneyChecks(Path root) { this.root=root; }

    private Map<String,String> call(UUID actor,String room,String operation,Map<String,String> fields) throws Exception {
        return call(actor,room,operation,fields,UUID.randomUUID().toString());
    }

    private Map<String,String> call(UUID actor,String room,String operation,Map<String,String> fields,String id) throws Exception {
        var request = new HashMap<>(fields);
        request.put("op",operation);
        request.put("project",room);
        request.put("request",id);
        var wire = WorkspaceCodec122.encode(request,WorkspaceCodec122.REQUEST);
        String name = actor.equals(OWNER) ? "Owner" : actor.equals(EDITOR) ? "Editor"
                : actor.equals(REVIEWER) ? "Reviewer" : "Visitor";
        var reply = new HashMap<>(hub.execute(actor,actor.equals(OWNER),name,
                WorkspaceCodec122.decode(wire,WorkspaceCodec122.REQUEST)));
        if (Set.of("VIEW","RIGHTS131","MEMBER","INVITE131","CANCEL_INVITE131").contains(operation)
                && reply.getOrDefault("panels131","").contains("MEMBERS")) {
            reply.put("online",OWNER+"|Owner\n"+EDITOR+"|Editor\n"+REVIEWER+"|Reviewer\n");
        }
        reply.put("request",id);
        return WorkspaceCodec122.decode(WorkspaceCodec122.encode(reply,WorkspaceCodec122.RESPONSE),
                WorkspaceCodec122.RESPONSE);
    }

    private Map<String,String> view(UUID actor) throws Exception { return call(actor,project,"VIEW",Map.of()); }

    private void check(boolean condition,String expectation) {
        assertions++;
        if (!condition) throw new AssertionError(expectation);
    }

    @FunctionalInterface private interface Action { void run() throws Exception; }

    private void rejects(String reason,Action action) throws Exception {
        assertions++;
        try {
            action.run();
        } catch (Exception error) {
            if (reason.equals(error.getMessage())) return;
            throw new AssertionError("Expected "+reason,error);
        }
        throw new AssertionError("Expected "+reason);
    }

    private String inbox(UUID actor,String kind) throws Exception {
        return call(actor,"","INBOX131",Map.of()).get("inbox131").lines()
                .filter(row -> row.contains("|"+kind+"|")).findFirst().orElseThrow().split("\\|",2)[0];
    }

    private void invite(UUID actor,Member rights) throws Exception {
        var fields = new HashMap<>(WorkspaceInvitations131.requestFields(rights));
        fields.put("target",actor.toString());
        call(OWNER,project,"INVITE131",fields);
    }

    private Map<String,String> permissions(UUID actor) throws Exception {
        return call(OWNER,project,"RIGHTS131",Map.of("target",actor.toString()));
    }

    private void grant(UUID actor,Member rights,Map<String,String> form) throws Exception {
        var fields = new HashMap<>(WorkspaceInvitations131.requestFields(rights));
        fields.put("target",actor.toString());
        fields.put("rev",form.get("revision"));
        fields.put("memberRev",form.get("memberRev"));
        call(OWNER,project,"MEMBER",fields);
    }

    private WorkspaceReplica122 open(UUID actor,String path) throws Exception {
        var reply = call(actor,project,"OPEN",Map.of("path",path));
        var replica = new WorkspaceReplica122(actor,WorkspaceCodec122.document(reply.get("document")));
        if (reply.containsKey("lease")) replica.grant(reply.get("lease"),Long.parseLong(reply.get("first")),
                Long.parseLong(reply.get("last")));
        return replica;
    }

    private Map<String,String> edit(UUID actor,String path,WorkspaceReplica122 replica,boolean replay) throws Exception {
        var edit = replica.first();
        var fields = Map.of("path",path,"batch",edit.batch(),"lease",edit.lease());
        var reply = call(actor,project,"EDIT",fields,edit.request().toString());
        if (replay) {
            var retry = call(actor,project,"EDIT",fields,edit.request().toString());
            check(reply.get("revision").equals(retry.get("revision")),"Lost acknowledgement replayed exactly once");
            reply = retry;
        }
        var document = WorkspaceCodec122.document(reply.get("document"));
        replica.acknowledge(edit.request(),document);
        return reply;
    }

    private void shareAndInvite() throws Exception {
        var local = new SourceProjects(root.resolve("sources"));
        local.createEmpty("Workshop");
        for (var file : Map.of(MAIN,BASE,RETIRED,"class Old {}\n",PRIVATE,"class Notes {}\n",
                TEST,"class Smoke {}\n","build.gradle","plugins {}\n").entrySet())
            local.createFile("Workshop",file.getKey(),file.getValue());
        var mirror = new WorkspaceScripts129(local.root(),root.resolve("bindings"));
        var files = WorkspaceProject126.pack(mirror.snapshot("Workshop"));
        var source = Map.of("source","Workshop","data",files);
        rejects("DENIED",() -> call(VISITOR,"","CREATE_SCRIPT",source));
        var created = call(OWNER,"","CREATE_SCRIPT",source);
        project = created.get("project");
        check(project.equals(call(OWNER,"","CREATE_SCRIPT",source).get("project")),"Reopening links to the same room");
        mirror.bind(OWNER,created.get("store"),UUID.fromString(project),"Workshop",files);

        invite(EDITOR,SCOPED);
        invite(VISITOR,READ_ONLY);
        var roster = WorkspaceRoster.read(view(OWNER));
        check(roster.getFirst().id().equals(OWNER) && !roster.getFirst().canManage(),"Owner stays pinned");
        check(roster.stream().anyMatch(p -> p.id().equals(EDITOR) && p.invited() && !p.joined()),"Pending row is shown");
        check(WorkspaceRoster.filter(roster,"editor").stream().anyMatch(p -> p.id().equals(EDITOR) && p.online()),
                "Online roster shows player names and status");
        rejects("DENIED",() -> view(EDITOR));

        String editorOffer = inbox(EDITOR,"INVITE");
        var shown = call(EDITOR,"","OFFER131",Map.of("offer",editorOffer));
        check(SCOPED.equals(WorkspaceInvitations131.rights(shown)),"Invite displays both path rules");
        call(VISITOR,"","DECLINE131",Map.of("offer",inbox(VISITOR,"INVITE")));
        rejects("DENIED",() -> view(VISITOR));
        var joined = call(EDITOR,"","ACCEPT131",Map.of("offer",editorOffer));
        check("true".equals(joined.get("joined131")) && joined.get("files").contains(MAIN)
                && !joined.get("files").contains(PRIVATE),"Accept opens the authorized catalog");
        check(!joined.get("panels131").contains("MEMBERS") && joined.get("members").isEmpty(),"Member panel is private");
        rejects("DENIED",() -> call(EDITOR,project,"OPEN",Map.of("path",PRIVATE)));
        check(!call(EDITOR,project,"OPEN",Map.of("path",TEST)).containsKey("lease"),"Scoped file is read only");

        var rights = permissions(EDITOR);
        check("OWNER".equals(rights.get("role")) && "DEVELOPER".equals(rights.get("targetRole131")),
                "Policy form distinguishes caller and target");
        check(SCOPED.equals(WorkspaceInvitations131.rights(rights)),"Permission form round-trips both path rules");
        var owner = open(OWNER,MAIN);
        var editor = open(EDITOR,MAIN);
        check(owner.prepare(BASE+"// owner\n") && editor.prepare(BASE+"// участник 🧰\n"),"Two drafts started from one file");
        edit(OWNER,MAIN,owner,false);
        edit(EDITOR,MAIN,editor,true);
        String merged = open(OWNER,MAIN).text();
        check(merged.contains("// owner") && merged.contains("// участник 🧰"),"Concurrent text stays merged");

        grant(EDITOR,READ_ONLY,rights);
        rejects("DENIED",() -> editDenied(editor));
        rejects("CONFLICT",() -> grant(EDITOR,SCOPED,rights));
        check("VIEWER".equals(view(EDITOR).get("role")),"Role updates survive a competing editor");
        mirror.sync(OWNER,created.get("store"),UUID.fromString(project),call(OWNER,project,"SOURCE_PULL",Map.of()).get("data"));
        check(local.read("Workshop",MAIN).equals(merged),"Owner can sync the shared text back to the original project");

        var reviewer = new Member(Role.REVIEWER,Set.of(),Set.of(),
                List.of(new Rule("legacy",Set.of(),Set.of(Panel.RELEASES))));
        invite(REVIEWER,reviewer);
        call(REVIEWER,"","ACCEPT131",Map.of("offer",inbox(REVIEWER,"INVITE")));
    }

    private void editDenied(WorkspaceReplica122 draft) throws Exception {
        check(draft.prepare(draft.text()+"// late edit"),"Revoked editor still has a queued draft");
        edit(EDITOR,MAIN,draft,false);
    }

    private Map<String,String> preview(UUID actor,String paths) throws Exception {
        return call(actor,project,"PREVIEW",Map.of("rev",view(actor).get("revision"),"paths",paths));
    }

    private void approve(UUID actor,Map<String,String> preview) throws Exception {
        call(actor,project,"APPROVE",Map.of("hash",preview.get("hash"),"rev",preview.get("revision")));
    }

    private Map<String,String> history(String query,String action,String before) throws Exception {
        return call(OWNER,project,"HLOG131",Map.of("query",query,"action",action,"before",before,"author",""));
    }

    private void releaseAndRestore() throws Exception {
        String latest = Long.toString(Long.MAX_VALUE);
        var first = preview(OWNER,String.join("\n",MAIN,RETIRED,PRIVATE,TEST,"build.gradle"));
        open(OWNER,MAIN);
        approve(OWNER,first);
        var quoted = call(OWNER,project,"DELETE_REVIEW",Map.of("path",RETIRED,"rev",view(OWNER).get("revision")));
        call(OWNER,project,"DELETE",Map.of("path",RETIRED,"rev",quoted.get("revision"),"ticket",quoted.get("ticket")));
        var view = view(OWNER);
        check(view.get("selectable131").lines().anyMatch(RETIRED::equals) && view.get("changes").contains(RETIRED+"|DELETED"),
                "Deletion is selectable for the next release");
        var candidate = preview(OWNER,RETIRED);
        rejects("DENIED",() -> approve(REVIEWER,candidate));
        approve(OWNER,candidate);
        var manifest = call(OWNER,project,"BUILD_SOURCE",Map.of());
        check(manifest.get("sourceHash").equals(candidate.get("hash")),"Build gets the reviewed snapshot");
        var download = new WorkspaceSources125.Download(manifest.get("sourceHash"),manifest.get("sourceFiles"));
        while (download.next()!=null) {
            String path = download.next().path();
            int offset = download.offset();
            var chunk = call(OWNER,project,"BUILD_CHUNK",Map.of("path",path,"offset",Integer.toString(offset),
                    "hash",candidate.get("hash")));
            download.accept(path,offset,chunk.get("chunk"));
        }
        var materialized = download.materialize(root.resolve("approved"));
        check(Files.isRegularFile(materialized.resolve("build.gradle")) && !Files.exists(materialized.resolve(RETIRED)),
                "Verified build input excludes the reviewed deletion");

        var deletion = history("Old.java","DELETE",latest).get("log131").lines().findFirst().orElseThrow();
        String version = deletion.split("\\|",2)[0];
        var diff = call(OWNER,project,"HISTORY_DIFF",Map.of("path",RETIRED,"history",version));
        check(diff.get("beforeText").contains("Old") && diff.get("afterText").isEmpty(),"Journal shows both sides of deletion");
        check("true".equals(diff.get("canRestore131")),"Deletion can be restored");
        call(OWNER,project,"RESTORE",Map.of("rev",diff.get("revision"),"path",RETIRED,
                "history",diff.get("restoreVersion131")));
        check("class Old {}\n".equals(open(OWNER,RETIRED).text()),"The exact pre-deletion source was restored");
        var stale = preview(OWNER,RETIRED);
        var changes = open(OWNER,MAIN);
        check(changes.prepare(changes.text()+"// current draft\n"),"New edit after preview");
        edit(OWNER,MAIN,changes,false);
        rejects("CONFLICT",() -> approve(OWNER,stale));
        check(call(OWNER,project,"BUILD_SOURCE",Map.of()).get("sourceHash").equals(candidate.get("hash")),
                "A later draft stays outside the approved build");

        for (int n=0; n<34; n++) {
            check(changes.prepare(changes.text()+"// "+n+"\n"),"Extra edit for history pagination");
            edit(OWNER,MAIN,changes,false);
        }
        var recent = history("Main.java","EDIT",latest);
        check(recent.get("log131").lines().count()==32 && !recent.get("before131").equals("0"),"History returns one page");
        var older = history("Main.java","EDIT",recent.get("before131"));
        var recentRows = Set.copyOf(recent.get("log131").lines().toList());
        check(!older.get("log131").isEmpty() && older.get("log131").lines().noneMatch(recentRows::contains),
                "History cursor has no duplicates");
        grant(EDITOR,DEVELOPER,permissions(EDITOR));
        rejects("NOT_APPROVED",() -> call(OWNER,project,"BUILD_SOURCE",Map.of()));
    }

    private void commands() throws Exception {
        String scripts = project;
        var command = call(OWNER,"","CREATE_COMMAND133",Map.of("source","Workshop","data",
                WorkspaceProject126.pack(Map.of("welcome.mcfunction","say Hello\n"))));
        project = command.get("project");
        check(!scripts.equals(project) && "COMMANDS".equals(command.get("mode133")),"Commands use a distinct room");
        var editor = open(OWNER,"welcome.mcfunction");
        check(editor.prepare("say Привет\n"),"Command editor accepts Unicode");
        edit(OWNER,"welcome.mcfunction",editor,false);
        call(OWNER,project,"LEAVE",Map.of());
        check("say Привет\n".equals(open(OWNER,"welcome.mcfunction").text()),"Re-entering Commands reloads the edit");
        rejects("COMMANDS_NO_BUILD",() -> call(OWNER,project,"BUILD_SOURCE",Map.of()));
        project = scripts;
    }

    private void run() throws Exception {
        Path server = root.resolve("server");
        try (var active = new WorkspaceHub122(server)) {
            hub=active;
            shareAndInvite();
            releaseAndRestore();
            commands();
        }
        try (var restarted = new WorkspaceHub122(server)) {
            hub=restarted;
            check("DEVELOPER".equals(view(EDITOR).get("role")),"Policy survives controller restart");
            check(open(OWNER,RETIRED).text().contains("Old"),"Restored text survives controller restart");
            check(history("Old.java","RESTORE",Long.toString(Long.MAX_VALUE)).get("log131").contains(RETIRED),
                    "Index is rebuilt from the existing journal");
            check(call(VISITOR,"","INBOX131",Map.of()).get("inbox131").isEmpty(),"Declined invitation stays closed");
        }
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("workspace-journeys-");
        try {
            var suite = new WorkspaceJourneyChecks(root);
            suite.run();
            System.out.println("Workspace journeys passed with "+suite.assertions+" assertions");
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
