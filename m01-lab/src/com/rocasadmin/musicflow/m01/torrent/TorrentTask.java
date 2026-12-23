package com.rocasadmin.musicflow.m01.torrent;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class TorrentTask {
    public enum State {
        QUEUED, STARTING, ACTIVE, PAUSING, PAUSED, CANCELLING,
        COMPLETED, CANCELLED, FAILED
    }

    private final TorrentDescriptor descriptor;
    private final List<Integer> selectedFileIndexes;
    private final Path destinationRoot;
    private final State state;
    private final long generation;
    private final String failure;

    TorrentTask(TorrentDescriptor descriptor, List<Integer> selectedFileIndexes,
                Path destinationRoot, State state, long generation, String failure) {
        this.descriptor = descriptor;
        this.selectedFileIndexes = Collections.unmodifiableList(
                new ArrayList<Integer>(selectedFileIndexes));
        this.destinationRoot = destinationRoot;
        this.state = state;
        this.generation = generation;
        this.failure = failure == null ? "" : failure;
    }

    TorrentTask withState(State newState, String newFailure) {
        return new TorrentTask(descriptor, selectedFileIndexes, destinationRoot,
                newState, generation + 1, newFailure);
    }

    public TorrentDescriptor descriptor() {
        return descriptor;
    }

    public List<Integer> selectedFileIndexes() {
        return selectedFileIndexes;
    }

    public Path destinationRoot() {
        return destinationRoot;
    }

    public State state() {
        return state;
    }

    public long generation() {
        return generation;
    }

    public String failure() {
        return failure;
    }
}
