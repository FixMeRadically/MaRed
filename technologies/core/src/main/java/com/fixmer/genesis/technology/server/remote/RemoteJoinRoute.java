package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.remote.RemoteConsent72.Frame;

import java.io.IOException;
import java.net.IDN;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** A player's approved Minecraft route, scoped to the existing signed publication and round. */
public final class RemoteJoinRoute {
    private static final List<String> PUBLICATION = List.of("account", "game", "endpoint", "signer", "distribution");
    private static final List<String> ROUND = List.of("instance", "round", "ticket", "client", "release", "archive", "authMode");
    private static final int LIMIT = 8192;

    private RemoteJoinRoute() {}

    public static String normalize(String connected) {
        var address = ServerLocalTarget109.parse(connected == null ? null : connected.strip());
        String host = address.host().contains(":") ? "[" + address.host() + "]"
                : IDN.toASCII(address.host(), IDN.USE_STD3_ASCII_RULES);
        return RemoteOffer69.gameAddress(host + ":" + address.port());
    }

    public static boolean requiresConfirmation(String connected, String published) {
        return !ServerJoin128.sameAddress(normalize(connected), RemoteOffer69.gameAddress(published));
    }

    public static boolean canUse(String connected, String published, String mode) {
        if ("ONLINE".equals(mode) || DeviceRollout.MODE.equals(mode)) return true;
        return "LOCAL_OFFLINE".equals(mode)
                && RemoteOffer69.sameGameAddress159(published, "localhost:" + ServerLocalTarget109.parse(published).port())
                && !requiresConfirmation(connected, published);
    }

    /** A remembered route skips the address prompt only. The offer and pinned publisher are still checked. */
    public static boolean remembered(Path cache, String connected, Frame offer, UUID account) {
        var publication = Map.of("account", account.toString(), "game", offer.game(), "endpoint", offer.endpoint(),
                "signer", offer.signer(), "distribution", offer.distribution().toString());
        try {
            var stored = read(cache, publication);
            return matches(stored, publication, PUBLICATION)
                    && normalize(connected).equals(stored.get("join"));
        } catch (IOException | IllegalArgumentException unavailable) {
            return false;
        }
    }

    public static void remember(Path cache, String connected, Map<String, String> control) throws IOException {
        String join = normalize(connected);
        if (!canUse(join, control.get("game"), control.get("authMode"))) throw new IOException("REMOTE73_JOIN_ROUTE");
        var record = new HashMap<String, String>();
        copy(record, control, PUBLICATION);
        copy(record, control, ROUND);
        record.put("join", join);
        Path path = file(cache, control);
        Files.createDirectories(path.getParent());
        FirstLaunchFiles.privateMode(path.getParent());
        FirstLaunchFiles.write(path, ControlWire73.encode(record), true);
    }

    /** Resolve only after the controller has supplied this local install's control record. */
    static String forRestart(Path cache, Map<String, String> control) throws IOException {
        var stored = read(cache, control);
        String published = control.get("game");
        if (!matches(stored, control, PUBLICATION) || !matches(stored, control, ROUND)) return published;
        String join = stored.get("join");
        if (join == null || !join.equals(normalize(join)) || !canUse(join, published, control.get("authMode")))
            return published;
        return join;
    }

    private static Path file(Path cache, Map<String, String> publication) throws IOException {
        var id = new HashMap<String, String>();
        copy(id, publication, PUBLICATION);
        return FirstLaunchFiles.safe(cache.resolve("join-routes").resolve(FirstLaunchFiles.sha(ControlWire73.encode(id)) + ".route"));
    }

    private static Map<String, String> read(Path cache, Map<String, String> publication) throws IOException {
        Path path = file(cache, publication);
        return Files.exists(path, LinkOption.NOFOLLOW_LINKS)
                ? ControlWire73.decode(FirstLaunchFiles.read(path, LIMIT)) : Map.of();
    }

    private static void copy(Map<String, String> to, Map<String, String> from, List<String> fields) {
        for (String field : fields) to.put(field, Objects.requireNonNull(from.get(field), field));
    }

    private static boolean matches(Map<String, String> stored, Map<String, String> expected, List<String> fields) {
        return fields.stream().allMatch(field -> stored.containsKey(field) && stored.get(field).equals(expected.get(field)));
    }
}
