package com.rocasadmin.musicflow.m01.torrent;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Single-process serialized facade over one exclusively-owned persistent
 * queue and one engine. Calls are deliberately not automatic on recovery:
 * the owner must explicitly resume an interrupted task.
 */
public final class TorrentManager {
    private final PersistentTorrentQueue queue;
    private final TorrentAdapter engine;
    private final FreeSpace freeSpace;

    public TorrentManager(PersistentTorrentQueue queue, TorrentAdapter engine,
                          FreeSpace freeSpace) throws TorrentException {
        if (queue == null || engine == null || freeSpace == null) {
            throw new TorrentException(TorrentException.Code.INVALID_REQUEST,
                    "queue, engine, and free-space checker are required");
        }
        this.queue = queue;
        this.engine = engine;
        this.freeSpace = freeSpace;
        recover();
    }

    public synchronized TorrentTask enqueue(TorrentDescriptor descriptor,
                                            List<Integer> selectedFileIndexes,
                                            Path destinationRoot) throws TorrentException {
        if (descriptor == null) {
            throw new TorrentException(TorrentException.Code.INVALID_REQUEST,
                    "torrent descriptor is required");
        }
        if (queue.find(descriptor.id()) != null) {
            throw new TorrentException(TorrentException.Code.DUPLICATE,
                    "torrent is already in the queue");
        }
        Path root = PathSafety.validateRoot(destinationRoot);
        List<Integer> selected = immutableSelection(selectedFileIndexes);
        PathSafety.validateSelection(descriptor, selected, root);
        PathSafety.requireTargetsAbsent(descriptor, selected, root);
        requireFreeSpace(descriptor, selected, root);
        TorrentTask task = new TorrentTask(descriptor, selected, root,
                TorrentTask.State.QUEUED, 0, "");
        queue.put(task);
        return task;
    }

    public synchronized TorrentTask start(String id, EngineConsent consent)
            throws TorrentException {
        TorrentTask task = task(id);
        requireState(task, TorrentTask.State.QUEUED);
        requireConsent(consent, EngineConsent.Operation.START);
        PathSafety.validateSelection(task.descriptor(),
                task.selectedFileIndexes(), task.destinationRoot());
        PathSafety.requireTargetsAbsent(task.descriptor(),
                task.selectedFileIndexes(), task.destinationRoot());
        requireFreeSpace(task.descriptor(), task.selectedFileIndexes(),
                task.destinationRoot());
        task = transition(task, TorrentTask.State.STARTING, "");
        try {
            engine.start(consent, task);
            return transition(task, TorrentTask.State.ACTIVE, "");
        } catch (TorrentException e) {
            transition(task, TorrentTask.State.FAILED, e.code() + ": " + e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            transition(task, TorrentTask.State.FAILED, "ENGINE_ERROR: " + e.getMessage());
            throw new TorrentException(TorrentException.Code.ENGINE_ERROR,
                    "engine start failed", e);
        }
    }

    public synchronized TorrentTask pause(String id, EngineConsent consent)
            throws TorrentException {
        TorrentTask task = task(id);
        requireState(task, TorrentTask.State.ACTIVE);
        requireConsent(consent, EngineConsent.Operation.PAUSE);
        task = transition(task, TorrentTask.State.PAUSING, "");
        try {
            engine.pause(consent, task);
            return transition(task, TorrentTask.State.PAUSED, "");
        } catch (TorrentException e) {
            transition(task, TorrentTask.State.FAILED, e.code() + ": " + e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            transition(task, TorrentTask.State.FAILED, "ENGINE_ERROR: " + e.getMessage());
            throw new TorrentException(TorrentException.Code.ENGINE_ERROR,
                    "engine pause failed", e);
        }
    }

    public synchronized TorrentTask resume(String id, EngineConsent consent)
            throws TorrentException {
        TorrentTask task = task(id);
        requireState(task, TorrentTask.State.PAUSED);
        requireConsent(consent, EngineConsent.Operation.RESUME);
        PathSafety.validateSelection(task.descriptor(),
                task.selectedFileIndexes(), task.destinationRoot());
        requireFreeSpace(task.descriptor(), task.selectedFileIndexes(),
                task.destinationRoot());
        task = transition(task, TorrentTask.State.STARTING, "");
        try {
            engine.resume(consent, task);
            return transition(task, TorrentTask.State.ACTIVE, "");
        } catch (TorrentException e) {
            transition(task, TorrentTask.State.FAILED, e.code() + ": " + e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            transition(task, TorrentTask.State.FAILED, "ENGINE_ERROR: " + e.getMessage());
            throw new TorrentException(TorrentException.Code.ENGINE_ERROR,
                    "engine resume failed", e);
        }
    }

    public synchronized TorrentTask cancel(String id, EngineConsent consent)
            throws TorrentException {
        TorrentTask task = task(id);
        if (task.state() == TorrentTask.State.CANCELLED
                || task.state() == TorrentTask.State.COMPLETED) {
            throw new TorrentException(TorrentException.Code.WRONG_STATE,
                    "cannot cancel a terminal task");
        }
        requireConsent(consent, EngineConsent.Operation.CANCEL);
        boolean hasEngine = task.state() == TorrentTask.State.ACTIVE
                || task.state() == TorrentTask.State.PAUSED
                || task.state() == TorrentTask.State.STARTING
                || task.state() == TorrentTask.State.PAUSING
                || task.state() == TorrentTask.State.FAILED;
        task = transition(task, TorrentTask.State.CANCELLING, "");
        try {
            if (hasEngine) {
                engine.cancel(consent, task);
            }
            return transition(task, TorrentTask.State.CANCELLED, "");
        } catch (TorrentException e) {
            transition(task, TorrentTask.State.FAILED, e.code() + ": " + e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            transition(task, TorrentTask.State.FAILED, "ENGINE_ERROR: " + e.getMessage());
            throw new TorrentException(TorrentException.Code.ENGINE_ERROR,
                    "engine cancel failed", e);
        }
    }

    public synchronized List<TorrentTask> tasks() {
        return Collections.unmodifiableList(new ArrayList<TorrentTask>(queue.tasks()));
    }

    public synchronized TorrentTask task(String id) throws TorrentException {
        TorrentTask task = queue.find(id == null ? "" : id.toLowerCase(Locale.ROOT));
        if (task == null) {
            throw new TorrentException(TorrentException.Code.NOT_FOUND,
                    "torrent is not in queue");
        }
        return task;
    }

    private void recover() throws TorrentException {
        for (TorrentTask task : queue.tasks()) {
            TorrentTask.State state = task.state();
            if (state == TorrentTask.State.ACTIVE
                    || state == TorrentTask.State.STARTING
                    || state == TorrentTask.State.PAUSING) {
                queue.put(task.withState(TorrentTask.State.PAUSED,
                        "recovered after restart; explicit resume required"));
            } else if (state == TorrentTask.State.CANCELLING) {
                queue.put(task.withState(TorrentTask.State.FAILED,
                        "cancellation state was interrupted; retry explicit cancel "
                                + "before considering the engine stopped"));
            }
        }
    }

    private void requireConsent(EngineConsent consent,
                                EngineConsent.Operation operation)
            throws TorrentException {
        if (consent == null || !consent.permits(engine.id(), operation)) {
            throw new TorrentException(TorrentException.Code.CONSENT_REQUIRED,
                    "explicit consent is required for " + operation);
        }
    }

    private TorrentTask transition(TorrentTask task, TorrentTask.State state,
                                   String failure) throws TorrentException {
        TorrentTask updated = task.withState(state, failure);
        queue.put(updated);
        return updated;
    }

    private static void requireState(TorrentTask task, TorrentTask.State expected)
            throws TorrentException {
        if (task.state() != expected) {
            throw new TorrentException(TorrentException.Code.WRONG_STATE,
                    "operation requires " + expected + ", found " + task.state());
        }
    }

    private void requireFreeSpace(TorrentDescriptor descriptor,
                                  List<Integer> selected, Path root)
            throws TorrentException {
        long required = 0;
        for (TorrentFile file : descriptor.files()) {
            if (selected.contains(file.index())) {
                if (file.size() > Long.MAX_VALUE - required) {
                    throw new TorrentException(TorrentException.Code.INVALID_REQUEST,
                            "selected size overflows");
                }
                required += file.size();
            }
        }
        long available;
        try {
            available = freeSpace.usableBytes(root);
        } catch (RuntimeException e) {
            throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                    "cannot determine usable space", e);
        }
        if (available < 0) {
            throw new TorrentException(TorrentException.Code.STORAGE_ERROR,
                    "free-space checker returned a negative value");
        }
        if (available < required) {
            throw new TorrentException(TorrentException.Code.INSUFFICIENT_SPACE,
                    "insufficient free space: " + required + " required, "
                            + available + " available");
        }
    }

    private static List<Integer> immutableSelection(List<Integer> selection)
            throws TorrentException {
        if (selection == null) {
            throw new TorrentException(TorrentException.Code.INVALID_REQUEST,
                    "selection is required");
        }
        return Collections.unmodifiableList(new ArrayList<Integer>(selection));
    }
}
