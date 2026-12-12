package com.fixmer.genesis.technology.permissions;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Creates literal commands for the selected server's genuine console. */
public final class ServerPermissionCommands {
    private static final Set<String> RESERVED=Set.of("list","trust","untrust");

    private ServerPermissionCommands() {}

    public static String grant(String target,MaopPolicy113.Role role) {
        return "maop "+subject(target)+" "+role.name().toLowerCase(Locale.ROOT);
    }

    public static String revoke(String target) { return "madeop "+subject(target); }

    public static String trust(String target,String fingerprint) {
        if (!fingerprint.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("AUTH153_FORMAT");
        return "maop trust "+subject(target)+" "+fingerprint;
    }

    private static String subject(String target) {
        String value=target.strip();
        if (value.matches("[A-Za-z0-9_]{1,16}") && !RESERVED.contains(value.toLowerCase(Locale.ROOT))) return value;
        String canonical=value.toLowerCase(Locale.ROOT);
        UUID id=UUID.fromString(canonical);
        if (!id.toString().equals(canonical) || id.equals(new UUID(0,0)))
            throw new IllegalArgumentException("MAOP113_TARGET");
        return canonical;
    }
}
