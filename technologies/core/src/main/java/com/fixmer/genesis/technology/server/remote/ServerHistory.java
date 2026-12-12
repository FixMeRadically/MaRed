package com.fixmer.genesis.technology.server.remote;

import com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchFiles;
import com.fixmer.genesis.technology.server.firstlaunch.LocalApply67;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Local owner-authenticated server history with a path-free representation for authorised clients. */
public final class ServerHistory {
    private static final Pattern CODE=Pattern.compile("[A-Z][A-Z0-9_]{0,100}");
    private static final Pattern LABEL=Pattern.compile("[A-Za-z0-9_-]{1,40}");

    private ServerHistory() {}

    public enum Kind { SERVER, RELEASE }

    public record Entry(long sequence, Instant time, Kind kind, String phase, int generation,
                        String label, String release, String reason) {}

    public static List<Entry> read(Path server) throws IOException {
        return decode(authenticatedRows(server));
    }

    public static String wireRows(Path server) throws IOException {
        String rows=authenticatedRows(server);
        decode(rows);
        return rows;
    }

    private static String authenticatedRows(Path server) throws IOException {
        Path profile=FirstLaunchFiles.safe(server);
        Path root=ServerApp104.root(profile), history=root.resolve("events104");
        if (!Files.exists(history,LinkOption.NOFOLLOW_LINKS)) return "";
        byte[] key=FirstLaunchFiles.read(root.resolve("owner74.key"),32);
        var view=LocalApply67.verify(key,FirstLaunchFiles.read(history,16384));
        if (!view.keySet().equals(Set.of("schema","profile","rows")) || !"104".equals(view.get("schema"))
                || !profile.toString().equals(view.get("profile")))
            throw new IOException("SERVER104_HISTORY");
        return view.get("rows");
    }

    public static List<Entry> decode(String rows) throws IOException {
        if (rows.isEmpty()) return List.of();
        if (rows.length()>9000) throw new IOException("SERVER104_HISTORY");
        var entries=new ArrayList<Entry>();
        long previous=0;
        try {
            for (String line:rows.split("\n",-1)) {
                String[] fields=line.split("\\|",-1);
                if (entries.size()>=24 || fields.length!=8 || !CODE.matcher(fields[3]).matches()
                        || !LABEL.matcher(fields[5]).matches()
                        || !fields[7].isEmpty() && !CODE.matcher(fields[7]).matches())
                    throw new IllegalArgumentException();
                long time=number(fields[0],1L,9_999_999_999_999_999L);
                long serial=number(fields[1],previous+1,999_999_999_999L);
                int generation=(int)number(fields[4],0,999_999_999);
                if (!fields[6].equals("none")) {
                    UUID release=UUID.fromString(fields[6]);
                    if (!release.toString().equals(fields[6]) || release.equals(new UUID(0,0)))
                        throw new IllegalArgumentException();
                }
                entries.add(new Entry(serial,Instant.ofEpochMilli(time),Kind.valueOf(fields[2]),fields[3],
                        generation,fields[5],fields[6],fields[7]));
                previous=serial;
            }
        } catch (RuntimeException corrupted) {
            throw new IOException("SERVER104_HISTORY",corrupted);
        }
        return List.copyOf(entries.reversed());
    }

    private static long number(String value,long min,long max) {
        long number=Long.parseLong(value);
        if (number<min || number>max || !Long.toString(number).equals(value))
            throw new IllegalArgumentException();
        return number;
    }
}
