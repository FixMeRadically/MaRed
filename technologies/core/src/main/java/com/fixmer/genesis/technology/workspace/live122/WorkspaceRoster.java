package com.fixmer.genesis.technology.workspace.live122;

import com.fixmer.genesis.technology.workspace.collaboration121.WorkspacePolicy121.Role;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Presents joined, invited and online players from one server view. */
public final class WorkspaceRoster {
    public record Player(UUID id, String name, Role role, Role invitation, boolean online) {
        public boolean joined() { return role != null; }
        public boolean invited() { return invitation != null; }
        public boolean canManage() { return role != Role.OWNER; }
    }

    private WorkspaceRoster() {}

    public static List<Player> read(Map<String,String> view) {
        var names = new HashMap<UUID,String>();
        var roles = new HashMap<UUID,Role>();
        var invited = new HashMap<UUID,Role>();
        var online = new HashSet<UUID>();
        rows(view,"memberNames131",names::put);
        rows(view,"online",(id,name) -> {
            names.put(id,name);
            online.add(id);
        });
        rows(view,"members",(id,name) -> roles.put(id,Role.valueOf(name)));
        rows(view,"pending131",(id,name) -> invited.put(id,Role.valueOf(name)));
        var ids = new HashSet<>(names.keySet());
        ids.addAll(roles.keySet());
        ids.addAll(invited.keySet());
        return ids.stream().map(id -> new Player(id,names.getOrDefault(id,id.toString()),roles.get(id),
                        roles.containsKey(id) ? null : invited.get(id),online.contains(id)))
                .sorted(Comparator.comparingInt(WorkspaceRoster::rank)
                        .thenComparing(Player::name,String.CASE_INSENSITIVE_ORDER).thenComparing(Player::id)).toList();
    }

    private static int rank(Player player) {
        if (player.role()==Role.OWNER) return 0;
        if (player.joined()) return 1;
        return player.invited() ? 2 : 3;
    }

    private static void rows(Map<String,String> view, String key, BiConsumer<UUID,String> read) {
        for (String line : view.getOrDefault(key,"").lines().toList()) {
            var entry = line.split("\\|",2);
            if (entry.length==2 && !entry[1].isBlank()) {
                try {
                    read.accept(UUID.fromString(entry[0]),entry[1]);
                } catch (IllegalArgumentException invalid) {
                    // A malformed row should not make legitimate players disappear.
                }
            }
        }
    }

    public static List<Player> filter(List<Player> players, String query) {
        if (query.isBlank()) return players;
        String needle = query.strip().toLowerCase(Locale.ROOT);
        return players.stream().filter(player -> player.name().toLowerCase(Locale.ROOT).contains(needle)
                || player.id().toString().contains(needle)).toList();
    }
}
