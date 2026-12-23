package com.rocasadmin.musicflow.m01.torrent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class TorrentCoreTest {
    private static int checks;
    private static Path sandbox;

    public static void main(String[] args) throws Exception {
        sandbox = args.length == 0
                ? Paths.get("target", "torrent-core-test")
                : Paths.get(args[0]);
        deleteTree(sandbox);
        Files.createDirectories(sandbox);
        try {
            consentAndLifecycle();
            fileAndPathSafety();
            duplicateLockAndCancellation();
            failedEngineCancellation();
            persistenceRecoveryAndCorruption();
            System.out.println(checks + " torrent core checks passed");
        } finally {
            deleteTree(sandbox);
        }
    }

    private static void consentAndLifecycle() throws Exception {
        Path root = directory("lifecycle");
        Path queuePath = sandbox.resolve("lifecycle.queue");
        FakeTorrentAdapter fake = new FakeTorrentAdapter();
        PersistentTorrentQueue queue = PersistentTorrentQueue.open(queuePath);
        try {
            TorrentManager manager = new TorrentManager(queue, fake, fixedSpace(Long.MAX_VALUE));
            TorrentDescriptor descriptor = descriptor("ABC123", "music/file.flac", 10);
            TorrentTask queued = manager.enqueue(descriptor,
                    Collections.singletonList(0), root);
            state(queued, TorrentTask.State.QUEUED);

            expectCode(TorrentException.Code.CONSENT_REQUIRED, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.start("abc123", null);
                }
            });
            check(fake.calls().isEmpty(), "engine not called without consent");

            TorrentTask active = manager.start("abc123", consent(EngineConsent.Operation.START));
            state(active, TorrentTask.State.ACTIVE);
            check(fake.calls().get(0).startsWith("START:"), "start reaches fake only");

            TorrentTask paused = manager.pause("abc123", consent(EngineConsent.Operation.PAUSE));
            state(paused, TorrentTask.State.PAUSED);
            TorrentTask resumed = manager.resume("abc123", consent(EngineConsent.Operation.RESUME));
            state(resumed, TorrentTask.State.ACTIVE);
            TorrentTask cancelled = manager.cancel("abc123",
                    consent(EngineConsent.Operation.CANCEL));
            state(cancelled, TorrentTask.State.CANCELLED);
            check(fake.calls().size() == 4, "all four consented calls recorded");
            checkNoNetworkIsPossible(fake);
        } finally {
            queue.close();
        }
    }

    private static void fileAndPathSafety() throws Exception {
        Path root = directory("paths");
        PersistentTorrentQueue queue =
                PersistentTorrentQueue.open(sandbox.resolve("paths.queue"));
        try {
            TorrentManager manager = new TorrentManager(queue, new FakeTorrentAdapter(),
                    fixedSpace(1000));
            expectCode(TorrentException.Code.INVALID_REQUEST, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.enqueue(descriptor("HASH-A", "ok.flac", 1),
                            Collections.<Integer>emptyList(), root);
                }
            });
            expectCode(TorrentException.Code.INVALID_REQUEST, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.enqueue(descriptor("HASH-B", "ok.flac", 1),
                            Arrays.asList(0, 0), root);
                }
            });
            expectCode(TorrentException.Code.PATH_UNSAFE, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.enqueue(descriptor("HASH-C", "../escape.flac", 1),
                            Collections.singletonList(0), root);
                }
            });
            expectCode(TorrentException.Code.PATH_UNSAFE, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.enqueue(descriptor("HASH-D", "/absolute.flac", 1),
                            Collections.singletonList(0), root);
                }
            });
            expectCode(TorrentException.Code.PATH_UNSAFE, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.enqueue(descriptor("HASH-E", "folder\\escape.flac", 1),
                            Collections.singletonList(0), root);
                }
            });
            Files.createDirectories(root.resolve("folder"));
            Files.write(root.resolve("existing.flac"), new byte[]{1});
            expectCode(TorrentException.Code.TARGET_EXISTS, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.enqueue(descriptor("HASH-F", "existing.flac", 1),
                            Collections.singletonList(0), root);
                }
            });

            Path outside = directory("outside");
            Path link = root.resolve("linked");
            boolean symlinkCreated = true;
            try {
                Files.createSymbolicLink(link, outside);
            } catch (UnsupportedOperationException | IOException
                    | SecurityException e) {
                symlinkCreated = false;
            }
            if (symlinkCreated) {
                expectCode(TorrentException.Code.PATH_UNSAFE, new ThrowingCall() {
                    @Override
                    public void run() throws Exception {
                        manager.enqueue(descriptor("HASH-G", "linked/hidden.flac", 1),
                                Collections.singletonList(0), root);
                    }
                });
            }
            TorrentDescriptor tooLarge = descriptor("HASH-H", "large.flac", 1001);
            expectCode(TorrentException.Code.INSUFFICIENT_SPACE, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.enqueue(tooLarge, Collections.singletonList(0), root);
                }
            });
            TorrentDescriptor one = new TorrentDescriptor("HASH-I", "one", "",
                    Arrays.asList(new TorrentFile(0, "same.flac", 1),
                            new TorrentFile(1, "same.flac", 1)));
            expectCode(TorrentException.Code.INVALID_REQUEST, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.enqueue(one, Arrays.asList(0, 1), root);
                }
            });
        } finally {
            queue.close();
        }
    }

    private static void duplicateLockAndCancellation() throws Exception {
        Path root = directory("duplicates");
        Path queuePath = sandbox.resolve("duplicates.queue");
        PersistentTorrentQueue queue = PersistentTorrentQueue.open(queuePath);
        try {
            FakeTorrentAdapter fake = new FakeTorrentAdapter();
            TorrentManager manager = new TorrentManager(queue, fake, fixedSpace(100));
            TorrentDescriptor descriptor = descriptor("DUP", "dup.flac", 1);
            manager.enqueue(descriptor, Collections.singletonList(0), root);
            expectCode(TorrentException.Code.DUPLICATE, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.enqueue(descriptor, Collections.singletonList(0), root);
                }
            });
            expectCode(TorrentException.Code.STORAGE_ERROR, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    PersistentTorrentQueue second = PersistentTorrentQueue.open(queuePath);
                    second.close();
                }
            });
            TorrentTask cancelled = manager.cancel("dup",
                    consent(EngineConsent.Operation.CANCEL));
            state(cancelled, TorrentTask.State.CANCELLED);
            check(fake.calls().isEmpty(),
                    "cancelling an unstarted task does not contact engine");
            expectCode(TorrentException.Code.WRONG_STATE, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.start("dup", consent(EngineConsent.Operation.PAUSE));
                }
            });
        } finally {
            queue.close();
        }
    }

    private static void persistenceRecoveryAndCorruption() throws Exception {
        Path root = directory("recovery");
        Path queuePath = sandbox.resolve("recovery.queue");
        TorrentDescriptor descriptor = descriptor("PERSIST", "persist.flac", 4);
        PersistentTorrentQueue queue = PersistentTorrentQueue.open(queuePath);
        TorrentManager manager = new TorrentManager(queue, new FakeTorrentAdapter(),
                fixedSpace(100));
        manager.enqueue(descriptor, Collections.singletonList(0), root);
        manager.start("persist", consent(EngineConsent.Operation.START));
        queue.close();

        PersistentTorrentQueue reopened = PersistentTorrentQueue.open(queuePath);
        TorrentManager afterRestart = new TorrentManager(reopened,
                new FakeTorrentAdapter(), fixedSpace(100));
        state(afterRestart.task("persist"), TorrentTask.State.PAUSED);
        check(afterRestart.task("persist").failure().contains("explicit resume"),
                "restart requires explicit resume");
        reopened.close();

        PersistentTorrentQueue resumed = PersistentTorrentQueue.open(queuePath);
        TorrentManager resumedManager = new TorrentManager(resumed,
                new FakeTorrentAdapter(), fixedSpace(100));
        resumedManager.resume("persist", consent(EngineConsent.Operation.RESUME));
        check(resumedManager.task("persist").state() == TorrentTask.State.ACTIVE,
                "paused task can resume after restart");
        resumed.close();

        Files.write(queuePath, new byte[]{1, 2, 3});
        PersistentTorrentQueue fromBackup = PersistentTorrentQueue.open(queuePath);
        try {
            check(fromBackup.recoveredFromBackup(), "valid backup used for corrupt primary");
            check(fromBackup.tasks().size() == 1, "backup restores tasks");
        } finally {
            fromBackup.close();
        }

        Files.write(queuePath, new byte[]{9});
        Files.write(Paths.get(queuePath.toString() + ".bak"), new byte[]{8});
        expectCode(TorrentException.Code.QUEUE_CORRUPT, new ThrowingCall() {
            @Override
            public void run() throws Exception {
                PersistentTorrentQueue bothBad = PersistentTorrentQueue.open(queuePath);
                bothBad.close();
            }
        });
    }

    private static void failedEngineCancellation() throws Exception {
        Path root = directory("failed-engine");
        Path queuePath = sandbox.resolve("failed-engine.queue");
        PersistentTorrentQueue queue = PersistentTorrentQueue.open(queuePath);
        FakeTorrentAdapter fake = new FakeTorrentAdapter();
        try {
            TorrentManager manager = new TorrentManager(queue, fake, fixedSpace(100));
            manager.enqueue(descriptor("FAILED", "failed.flac", 1),
                    Collections.singletonList(0), root);
            fake.failNext(EngineConsent.Operation.START);
            expectCode(TorrentException.Code.ENGINE_ERROR, new ThrowingCall() {
                @Override
                public void run() throws Exception {
                    manager.start("failed", consent(EngineConsent.Operation.START));
                }
            });
            state(manager.task("failed"), TorrentTask.State.FAILED);
            TorrentTask cancelled = manager.cancel("failed",
                    consent(EngineConsent.Operation.CANCEL));
            state(cancelled, TorrentTask.State.CANCELLED);
            check(fake.calls().contains("CANCEL:failed:CANCELLING"),
                    "failed task is stopped through engine before cancellation");
        } finally {
            queue.close();
        }

        PersistentTorrentQueue recoveryQueue = PersistentTorrentQueue.open(queuePath);
        TorrentTask cancelled = recoveryQueue.tasks().get(0);
        recoveryQueue.put(cancelled.withState(TorrentTask.State.CANCELLING,
                "simulated crash during cancel"));
        recoveryQueue.close();

        PersistentTorrentQueue reopened = PersistentTorrentQueue.open(queuePath);
        TorrentManager recovered = new TorrentManager(reopened,
                new FakeTorrentAdapter(), fixedSpace(100));
        state(recovered.task("failed"), TorrentTask.State.FAILED);
        check(recovered.task("failed").failure().contains("retry explicit cancel"),
                "interrupted cancellation fails closed");
        reopened.close();
    }

    private static EngineConsent consent(EngineConsent.Operation operation) {
        return EngineConsent.granted("fake-local-engine", operation);
    }

    private static TorrentDescriptor descriptor(String hash, String path, long size) {
        return new TorrentDescriptor(hash, hash, "test-only",
                Collections.singletonList(new TorrentFile(0, path, size)));
    }

    private static FreeSpace fixedSpace(final long bytes) {
        return new FreeSpace() {
            @Override
            public long usableBytes(Path ignored) {
                return bytes;
            }
        };
    }

    private static Path directory(String name) throws IOException {
        Path path = sandbox.resolve(name);
        Files.createDirectories(path);
        return path;
    }

    private static void state(TorrentTask task, TorrentTask.State expected) {
        check(task.state() == expected,
                "state " + task.state() + " should be " + expected);
    }

    private static void expectCode(TorrentException.Code expected, ThrowingCall call)
            throws Exception {
        try {
            call.run();
            throw new AssertionError("expected " + expected);
        } catch (TorrentException e) {
            check(e.code() == expected,
                    "code " + e.code() + " should be " + expected);
        }
    }

    private static void checkNoNetworkIsPossible(FakeTorrentAdapter fake) {
        check(fake.id().equals("fake-local-engine"), "only fake engine identity exists");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        List<Path> paths = Files.walk(path).sorted(
                Comparator.reverseOrder()).collect(java.util.stream.Collectors.toList());
        for (Path item : paths) {
            Files.deleteIfExists(item);
        }
    }

    private interface ThrowingCall {
        void run() throws Exception;
    }
}
