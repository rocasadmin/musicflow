package com.rocasadmin.musicflow.m01.torrent;

import java.util.ArrayList;
import java.util.List;

/**
 * Test-only deterministic adapter. It performs no I/O or communication and
 * is deliberately not part of the src tree or production APK inputs.
 */
final class FakeTorrentAdapter implements TorrentAdapter {
    private final List<String> calls = new ArrayList<String>();
    private EngineConsent.Operation failNext;

    @Override
    public String id() {
        return "fake-local-engine";
    }

    @Override
    public synchronized void start(EngineConsent consent, TorrentTask task)
            throws TorrentException {
        record(consent, task, EngineConsent.Operation.START);
    }

    @Override
    public synchronized void pause(EngineConsent consent, TorrentTask task)
            throws TorrentException {
        record(consent, task, EngineConsent.Operation.PAUSE);
    }

    @Override
    public synchronized void resume(EngineConsent consent, TorrentTask task)
            throws TorrentException {
        record(consent, task, EngineConsent.Operation.RESUME);
    }

    @Override
    public synchronized void cancel(EngineConsent consent, TorrentTask task)
            throws TorrentException {
        record(consent, task, EngineConsent.Operation.CANCEL);
    }

    synchronized List<String> calls() {
        return new ArrayList<String>(calls);
    }

    synchronized void failNext(EngineConsent.Operation operation) {
        failNext = operation;
    }

    private void record(EngineConsent consent, TorrentTask task,
                        EngineConsent.Operation operation) throws TorrentException {
        if (consent == null || !consent.permits(id(), operation)) {
            throw new TorrentException(TorrentException.Code.CONSENT_REQUIRED,
                    "fake engine rejected missing or mismatched consent");
        }
        if (failNext == operation) {
            failNext = null;
            throw new TorrentException(TorrentException.Code.ENGINE_ERROR,
                    "injected fake failure");
        }
        calls.add(operation.name() + ":" + task.descriptor().id()
                + ":" + task.state().name());
    }
}
