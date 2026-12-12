package com.fixmer.genesis.technology.workspace.collaboration121;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

/** Single-writer, forced hash-chained records. A complete frame must validate before any tail recovery. */
public final class WorkspaceJournal121 implements AutoCloseable {
    public static final int MAX_RECORD = 8 * 1024 * 1024;
    public static final long MAX_BYTES = 256L * 1024 * 1024;

    private static final int PACK = 0x47575a31;
    private static final int PACK_HEADER = 2 * Integer.BYTES + 1;
    private static final int SEAL_SIZE = 32;
    private static final int FRAME_OVERHEAD = Integer.BYTES + SEAL_SIZE;
    private static final int MAX_RECORDS = 65536;
    private static final Set<Path> OPEN = ConcurrentHashMap.newKeySet();

    private final Path identity;
    private final FileChannel channel;
    private final FileLock lock;
    private final List<byte[]> records = new ArrayList<>();
    private byte[] head = new byte[SEAL_SIZE];
    private boolean closed;
    private boolean poisoned;
    private long recovered;

    public WorkspaceJournal121(Path file) throws IOException {
        identity = file.toAbsolutePath().normalize();
        checkPath(identity);
        Files.createDirectories(identity.getParent());
        checkPath(identity);
        if (!OPEN.add(identity)) throw new IOException("LOCKED");

        try {
            channel = FileChannel.open(identity, StandardOpenOption.CREATE, StandardOpenOption.READ,
                                       StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException | RuntimeException failure) {
            OPEN.remove(identity);
            throw failure;
        }

        FileLock acquired = null;
        try {
            acquired = channel.tryLock();
            if (acquired == null) throw new IOException("LOCKED");
            lock = acquired;
            load();
        } catch (IOException | RuntimeException failure) {
            try {
                if (acquired != null) acquired.release();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            try {
                channel.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            } finally {
                OPEN.remove(identity);
            }
            if (failure instanceof IOException io) throw io;
            throw new IOException("LOCKED_OR_CORRUPT", failure);
        }
    }

    private static void checkPath(Path path) throws IOException {
        for (Path entry = path; entry != null; entry = entry.getParent()) {
            if (!Files.exists(entry, LinkOption.NOFOLLOW_LINKS)) continue;
            var attributes = Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attributes.isSymbolicLink() || attributes.isOther()
                    || !entry.toRealPath().equals(entry.toRealPath(LinkOption.NOFOLLOW_LINKS))) {
                throw new IOException("LINK");
            }
        }
    }

    private byte[] digest(byte[] bytes) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(head);
            return digest.digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private ByteBuffer read(ByteBuffer buffer) throws IOException {
        while (buffer.hasRemaining()) {
            if (channel.read(buffer) < 0) throw new EOFException();
        }
        return buffer.flip();
    }

    private void load() throws IOException {
        long size = channel.size();
        if (size > MAX_BYTES) throw new IOException("LIMIT");
        channel.position(0);
        var length = ByteBuffer.allocate(Integer.BYTES);
        var seal = ByteBuffer.allocate(SEAL_SIZE);
        while (channel.position() < size) {
            long start = channel.position();
            if (size - start < Integer.BYTES) {
                recoverTail(start, size);
                break;
            }
            int bytes = read(length.clear()).getInt();
            if (bytes < 1 || bytes > MAX_RECORD + PACK_HEADER) throw new IOException("CORRUPT_LENGTH");
            if (size - channel.position() < bytes + (long) SEAL_SIZE) {
                recoverTail(start, size);
                break;
            }
            byte[] payload = read(ByteBuffer.allocate(bytes)).array();
            byte[] hash = digest(payload);
            if (!MessageDigest.isEqual(hash, read(seal.clear()).array())) throw new IOException("CORRUPT_HASH");
            unpack(payload);
            if (records.size() >= MAX_RECORDS) throw new IOException("LIMIT");
            records.add(payload);
            head = hash;
        }
        channel.position(channel.size());
    }

    private void recoverTail(long offset, long size) throws IOException {
        channel.truncate(offset);
        channel.force(true);
        recovered = size - offset;
    }

    public synchronized void append(byte[] payload) throws IOException {
        Objects.requireNonNull(payload);
        if (closed || poisoned) throw new IOException("CLOSED_OR_POISONED");
        if (payload.length < 1 || payload.length > MAX_RECORD || records.size() >= MAX_RECORDS) {
            throw new IOException("LIMIT");
        }
        byte[] encoded = pack(payload);
        int frameSize = encoded.length + FRAME_OVERHEAD;
        if (channel.size() + frameSize > MAX_BYTES) throw new IOException("LIMIT");
        byte[] hash = digest(encoded);
        var frame = ByteBuffer.allocate(frameSize).putInt(encoded.length).put(encoded).put(hash).flip();
        try {
            while (frame.hasRemaining()) channel.write(frame);
            channel.force(true);
        } catch (IOException failure) {
            poisoned = true;
            throw failure;
        }
        head = hash;
        records.add(encoded);
    }

    private static byte[] pack(byte[] raw) throws IOException {
        var zipped = new ByteArrayOutputStream();
        var deflater = new Deflater(Deflater.BEST_SPEED);
        try (var stream = new DeflaterOutputStream(zipped, deflater)) {
            stream.write(raw);
        } finally {
            deflater.end();
        }
        boolean compressed = zipped.size() + 16 < raw.length;
        byte[] payload = compressed ? zipped.toByteArray() : raw;
        return ByteBuffer.allocate(PACK_HEADER + payload.length).putInt(PACK)
                .put((byte) (compressed ? 1 : 0)).putInt(raw.length).put(payload).array();
    }

    private static byte[] unpack(byte[] encoded) throws IOException {
        if (encoded.length < PACK_HEADER) return encoded.clone();
        var header = ByteBuffer.wrap(encoded);
        if (header.getInt() != PACK) return encoded.clone();
        boolean compressed = header.get() != 0;
        int length = header.getInt();
        if (length < 1 || length > MAX_RECORD) throw new IOException("CORRUPT_LENGTH");
        if (compressed) return inflate(encoded, length);
        if (encoded.length - PACK_HEADER != length) throw new IOException("CORRUPT_LENGTH");
        return Arrays.copyOfRange(encoded, PACK_HEADER, encoded.length);
    }

    private static byte[] inflate(byte[] encoded, int length) throws IOException {
        var inflater = new Inflater();
        try {
            inflater.setInput(encoded, PACK_HEADER, encoded.length - PACK_HEADER);
            byte[] result = new byte[length];
            int total = 0;
            while (!inflater.finished() && total < length) {
                int count = inflater.inflate(result, total, length - total);
                if (count == 0) break;
                total += count;
            }
            if (total != length || !inflater.finished() || inflater.getRemaining() != 0) {
                throw new IOException("CORRUPT_COMPRESSION");
            }
            return result;
        } catch (DataFormatException failure) {
            throw new IOException("CORRUPT_COMPRESSION", failure);
        } finally {
            inflater.end();
        }
    }

    public synchronized List<byte[]> records() {
        var snapshot = List.copyOf(records);
        return Collections.unmodifiableList(new AbstractList<byte[]>() {
            @Override public int size() { return snapshot.size(); }

            @Override public byte[] get(int index) {
                try {
                    return unpack(snapshot.get(index));
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }
        });
    }

    synchronized byte[] record(int index) throws IOException {
        return unpack(records.get(index));
    }

    public long recoveredTailBytes() { return recovered; }

    @Override public synchronized void close() throws IOException {
        if (closed) return;
        closed = true;
        try (FileChannel opened = channel; FileLock acquired = lock) {
            // Release the lock before closing the channel.
        } finally {
            OPEN.remove(identity);
        }
    }
}
