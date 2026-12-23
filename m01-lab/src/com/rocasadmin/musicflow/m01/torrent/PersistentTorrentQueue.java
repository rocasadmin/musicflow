package com.rocasadmin.musicflow.m01.torrent;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Exclusive-owner binary queue store. A failed read is never silently
 * treated as an empty queue.
 */
public final class PersistentTorrentQueue implements Closeable {
    private static final int MAGIC = 0x4D465451;
    private static final int VERSION = 1;
    private static final int MAX_TASKS = 10000;
    private static final int MAX_STRING_BYTES = 1024 * 1024;

    private final Path path;
    private final Path lockPath;
    private final FileChannel lockChannel;
    private final FileLock lock;
    private final LinkedHashMap<String, TorrentTask> tasks =
            new LinkedHashMap<String, TorrentTask>();
    private boolean recoveredFromBackup;

    public static PersistentTorrentQueue open(Path path) throws TorrentException {
        if (path == null) {
            throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                    "queue path is required");
        }
        Path absolute = path.toAbsolutePath().normalize();
        Path lockPath = absolute.resolveSibling(absolute.getFileName() + ".lock");
        Path backupPath = absolute.resolveSibling(absolute.getFileName() + ".bak");
        Path temporaryPath = absolute.resolveSibling(absolute.getFileName() + ".tmp");
        if (Files.isSymbolicLink(absolute) || Files.isSymbolicLink(lockPath)
                || Files.isSymbolicLink(backupPath)
                || Files.isSymbolicLink(temporaryPath)) {
            throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                    "queue files may not be symbolic links");
        }
        FileChannel channel = null;
        FileLock fileLock = null;
        try {
            Path parent = absolute.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            channel = FileChannel.open(lockPath,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            fileLock = channel.tryLock();
            if (fileLock == null) {
                throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                        "torrent queue is already owned by another process");
            }
            PersistentTorrentQueue queue =
                    new PersistentTorrentQueue(absolute, lockPath, channel, fileLock);
            queue.load();
            return queue;
        } catch (OverlappingFileLockException e) {
            closeQuietly(fileLock, channel);
            throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                    "torrent queue is already owned in this process", e);
        } catch (IOException e) {
            closeQuietly(fileLock, channel);
            throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                    "cannot open torrent queue", e);
        } catch (TorrentException e) {
            closeQuietly(fileLock, channel);
            throw e;
        }
    }

    private PersistentTorrentQueue(Path path, Path lockPath, FileChannel channel,
                                   FileLock lock) {
        this.path = path;
        this.lockPath = lockPath;
        this.lockChannel = channel;
        this.lock = lock;
    }

    public synchronized List<TorrentTask> tasks() {
        return new ArrayList<TorrentTask>(tasks.values());
    }

    synchronized TorrentTask find(String id) {
        return tasks.get(id);
    }

    public synchronized boolean recoveredFromBackup() {
        return recoveredFromBackup;
    }

    synchronized void put(TorrentTask task) throws TorrentException {
        LinkedHashMap<String, TorrentTask> proposed =
                new LinkedHashMap<String, TorrentTask>(tasks);
        proposed.put(task.descriptor().id(), task);
        save(proposed);
        tasks.clear();
        tasks.putAll(proposed);
    }

    private void load() throws TorrentException {
        TorrentException primaryFailure = null;
        if (Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            try {
                tasks.putAll(read(path));
                return;
            } catch (TorrentException e) {
                primaryFailure = e;
            }
        }
        Path backup = path.resolveSibling(path.getFileName() + ".bak");
        if (Files.exists(backup, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            try {
                tasks.putAll(read(backup));
                recoveredFromBackup = true;
                Path repair = path.resolveSibling(path.getFileName() + ".recover");
                Files.copy(backup, repair, StandardCopyOption.REPLACE_EXISTING);
                atomicReplace(repair, path);
                return;
            } catch (TorrentException | IOException e) {
                String detail = "torrent queue and its backup are corrupt";
                if (primaryFailure != null) {
                    detail += ": " + primaryFailure.getMessage();
                }
                throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                        detail, e);
            }
        }
        if (primaryFailure != null) {
            throw primaryFailure;
        }
    }

    private LinkedHashMap<String, TorrentTask> read(Path input) throws TorrentException {
        try (DataInputStream in = new DataInputStream(Files.newInputStream(input))) {
            if (in.readInt() != MAGIC || in.readInt() != VERSION) {
                throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                        "unsupported or corrupt queue header");
            }
            int count = in.readInt();
            if (count < 0 || count > MAX_TASKS) {
                throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                        "invalid queue entry count");
            }
            LinkedHashMap<String, TorrentTask> decoded =
                    new LinkedHashMap<String, TorrentTask>();
            for (int i = 0; i < count; i++) {
                TorrentDescriptor descriptor = new TorrentDescriptor(
                        readString(in), readString(in), readString(in),
                        readFiles(in));
                List<Integer> selected = readIntegers(in);
                Path destination = input.getFileSystem().getPath(readString(in));
                TorrentTask.State state =
                        TorrentTask.State.valueOf(readString(in));
                long generation = in.readLong();
                if (generation < 0) {
                    throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                            "negative queue generation");
                }
                String failure = readString(in);
                TorrentTask task = new TorrentTask(descriptor, selected, destination,
                        state, generation, failure);
                if (decoded.put(descriptor.id(), task) != null) {
                    throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                            "duplicate queue id");
                }
            }
            if (in.readInt() != MAGIC || in.read() != -1) {
                throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                        "queue has invalid trailer or trailing data");
            }
            return decoded;
        } catch (TorrentException e) {
            throw e;
        } catch (EOFException e) {
            throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                    "truncated torrent queue", e);
        } catch (IOException | IllegalArgumentException e) {
            throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                    "cannot decode torrent queue", e);
        }
    }

    private void save(Map<String, TorrentTask> proposed) throws TorrentException {
        if (proposed.size() > MAX_TASKS) {
            throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                    "queue task limit exceeded");
        }
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        Path backup = path.resolveSibling(path.getFileName() + ".bak");
        Path backupTemporary = path.resolveSibling(path.getFileName() + ".bak.tmp");
        try {
            write(temporary, proposed);
            read(temporary);
            if (Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                Files.deleteIfExists(backupTemporary);
                Files.copy(path, backupTemporary);
                atomicReplace(backupTemporary, backup);
            }
            atomicReplace(temporary, path);
        } catch (TorrentException e) {
            throw e;
        } catch (IOException e) {
            throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                    "cannot persist torrent queue", e);
        } finally {
            try {
                Files.deleteIfExists(temporary);
                Files.deleteIfExists(backupTemporary);
            } catch (IOException ignored) {
                // Originals are authoritative; stale temporary files are never read.
            }
        }
    }

    private void write(Path output, Map<String, TorrentTask> proposed)
            throws IOException, TorrentException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(bytes)) {
            data.writeInt(MAGIC);
            data.writeInt(VERSION);
            data.writeInt(proposed.size());
            for (TorrentTask task : proposed.values()) {
                writeString(data, task.descriptor().id());
                writeString(data, task.descriptor().displayName());
                writeString(data, task.descriptor().source());
                data.writeInt(task.descriptor().files().size());
                for (TorrentFile file : task.descriptor().files()) {
                    data.writeInt(file.index());
                    writeString(data, file.relativePath());
                    data.writeLong(file.size());
                }
                data.writeInt(task.selectedFileIndexes().size());
                for (Integer index : task.selectedFileIndexes()) {
                    data.writeInt(index);
                }
                writeString(data, task.destinationRoot().toString());
                writeString(data, task.state().name());
                data.writeLong(task.generation());
                writeString(data, task.failure());
            }
            data.writeInt(MAGIC);
        }
        Files.deleteIfExists(output);
        try (FileChannel channel = FileChannel.open(output,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes.toByteArray());
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }
    }

    private static void atomicReplace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            throw new IOException("atomic queue replacement is not supported", e);
        }
    }

    private static List<TorrentFile> readFiles(DataInputStream in)
            throws IOException, TorrentException {
        int count = in.readInt();
        if (count < 1 || count > MAX_TASKS) {
            throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                    "invalid queue file count");
        }
        List<TorrentFile> result = new ArrayList<TorrentFile>(count);
        for (int i = 0; i < count; i++) {
            try {
                result.add(new TorrentFile(in.readInt(), readString(in), in.readLong()));
            } catch (IllegalArgumentException e) {
                throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                        "invalid queued torrent file", e);
            }
        }
        return result;
    }

    private static List<Integer> readIntegers(DataInputStream in)
            throws IOException, TorrentException {
        int count = in.readInt();
        if (count < 1 || count > MAX_TASKS) {
            throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                    "invalid selected-file count");
        }
        List<Integer> result = new ArrayList<Integer>(count);
        for (int i = 0; i < count; i++) {
            result.add(in.readInt());
        }
        return result;
    }

    private static void writeString(DataOutputStream out, String value)
            throws IOException, TorrentException {
        byte[] bytes = (value == null ? "" : value).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length > MAX_STRING_BYTES) {
            throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                    "queue value is too large");
        }
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static String readString(DataInputStream in)
            throws IOException, TorrentException {
        int length = in.readInt();
        if (length < 0 || length > MAX_STRING_BYTES) {
            throw new TorrentException(TorrentException.Code.QUEUE_CORRUPT,
                    "invalid queue value length");
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    @Override
    public synchronized void close() throws IOException {
        IOException failure = null;
        try {
            lock.release();
        } catch (IOException e) {
            failure = e;
        }
        try {
            lockChannel.close();
        } catch (IOException e) {
            if (failure == null) {
                failure = e;
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private static void closeQuietly(FileLock fileLock, FileChannel channel) {
        if (fileLock != null) {
            try {
                fileLock.release();
            } catch (IOException ignored) {
            }
        }
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException ignored) {
            }
        }
    }
}
