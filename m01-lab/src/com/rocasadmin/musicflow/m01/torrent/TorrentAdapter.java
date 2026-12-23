package com.rocasadmin.musicflow.m01.torrent;

/**
 * Pure-Java engine boundary.
 *
 * <p>Implementations must perform no communication before the supplied
 * consent is validated. START/RESUME may communicate; PAUSE/CANCEL also
 * require consent because an engine may implement them remotely. An adapter
 * must treat START, PAUSE, RESUME and CANCEL as idempotent by task id. Every
 * mutating call must be synchronous: when it returns successfully, the
 * operation is durably applied and no engine worker may still communicate for
 * that task (including "handoff" to a background operation). On failure, it
 * must either establish quiescence or preserve enough engine ownership that a
 * later CANCEL can repeat the stop safely. This is fail-closed; callers
 * must never assume a thrown exception means the engine is stopped.</p>
 *
 * <p>This contract does not provide metadata discovery, peer discovery,
 * trackers, DHT, magnet resolution, encryption, persistence of partial piece
 * state, progress reporting, or a native ABI. Path checks in TorrentManager
 * protect the fake/metadata boundary only; they are intentionally not a
 * race-proof output primitive. A real adapter is blocked from this core until
 * it supplies atomic no-follow/no-replace file creation, race-safe parent
 * traversal, partial-file ownership, and crash recovery verified for its ABI.</p>
 */
public interface TorrentAdapter {
    String id();

    void start(EngineConsent consent, TorrentTask task) throws TorrentException;

    void pause(EngineConsent consent, TorrentTask task) throws TorrentException;

    void resume(EngineConsent consent, TorrentTask task) throws TorrentException;

    void cancel(EngineConsent consent, TorrentTask task) throws TorrentException;
}
