package com.fixmer.genesis.technology.workspace.live122;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Stable participant order and one rotating color per file, shared by file-tree renderers. */
public final class WorkspaceActivity152 {
    private WorkspaceActivity152() {}

    public record Person(String actor, String label, int rgb, String tool) {}

    public static final class Index {
        private CaretView151.Snapshot carets;
        private String modelWire = "";
        private Map<String, TreeMap<String, Person>> models = Map.of();
        private String localPath;
        private Person local;
        private Map<String, List<Person>> visible = Map.of();

        public void update(CaretView151.Snapshot carets, String modelWire, String localPath, Person local) {
            boolean changedModels = !this.modelWire.equals(modelWire);
            boolean sameCarets = this.carets == carets || this.carets != null && sameParticipants(this.carets.rows(), carets.rows());
            this.carets = carets;
            if (sameCarets && !changedModels && Objects.equals(this.localPath, localPath)
                && Objects.equals(this.local, local)) return;

            if (changedModels) {
                models = new HashMap<>();
                readPeople(models, modelWire, true);
                this.modelWire = modelWire;
            }
            this.localPath = localPath;
            this.local = local;

            var files = new HashMap<String, TreeMap<String, Person>>();
            for (CaretView151.Row row : carets.rows()) {
                add(files, row.path(), new Person(row.actor(), row.label(), row.rgb(), "Code"));
            }
            if (local != null) add(files, localPath, local);
            models.forEach((path, people) -> files.computeIfAbsent(path, ignored -> new TreeMap<>()).putAll(people));

            var next = new HashMap<String, List<Person>>();
            files.forEach((path, people) -> {
                var list = List.copyOf(people.values());
                var previous = visible.get(path);
                next.put(path, list.equals(previous) ? previous : list);
            });
            visible = next;
        }

        public List<Person> people(String path) { return visible.getOrDefault(path, List.of()); }

        private static boolean sameParticipants(List<CaretView151.Row> before, List<CaretView151.Row> after) {
            if (before.size() != after.size()) return false;
            for (int i = 0; i < before.size(); i++) {
                var a = before.get(i);
                var b = after.get(i);
                if (a != b && (a.rgb() != b.rgb() || !a.actor().equals(b.actor())
                    || !a.path().equals(b.path()) || !a.label().equals(b.label()))) return false;
            }
            return true;
        }
    }

    public static List<Person> people(String path, String carets, String models) {
        var files = new HashMap<String, TreeMap<String, Person>>();
        readPeople(files, carets, false);
        readPeople(files, models, true);
        var people = files.get(path);
        return people == null ? List.of() : List.copyOf(people.values());
    }

    private static void readPeople(Map<String, TreeMap<String, Person>> files, String wire, boolean model) {
        for (var lines = wire.lines().iterator(); lines.hasNext();) {
            String[] fields = lines.next().split("\\|", -1);
            if (fields.length != (model ? 4 : 6)) continue;
            try {
                int rgb = Integer.parseInt(fields[3]);
                if (rgb >= 0 && rgb <= 0xffffff)
                    add(files, fields[model ? 2 : 1], new Person(fields[0], fields[model ? 1 : 2], rgb, model ? "Blockbench" : "Code"));
            } catch (NumberFormatException ignored) {}
        }
    }

    private static void add(Map<String, TreeMap<String, Person>> files, String path, Person person) {
        files.computeIfAbsent(path, ignored -> new TreeMap<>()).put(person.actor(), person);
    }

    public static int color(List<Person> people, long nanos) {
        if (people.isEmpty()) return 0;
        return people.get(Math.floorMod(Math.floorDiv(nanos, 1_500_000_000L), people.size())).rgb();
    }
}
