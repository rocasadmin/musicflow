package com.rocasadmin.musicflow.m01.torrent;

import java.util.UUID;

/**
 * A process-local capability intentionally acquired by the caller immediately
 * before an engine operation. It is never persisted.
 */
public final class EngineConsent {
    public enum Operation {
        START, PAUSE, RESUME, CANCEL
    }

    private final String engineId;
    private final Operation operation;
    private final String capabilityId;

    private EngineConsent(String engineId, Operation operation) {
        this.engineId = engineId;
        this.operation = operation;
        this.capabilityId = UUID.randomUUID().toString();
    }

    public static EngineConsent granted(String engineId, Operation operation) {
        if (engineId == null || engineId.trim().isEmpty() || operation == null) {
            throw new IllegalArgumentException("engine and operation are required");
        }
        return new EngineConsent(engineId, operation);
    }

    public boolean permits(String expectedEngineId, Operation expectedOperation) {
        return capabilityId != null
                && engineId.equals(expectedEngineId)
                && operation == expectedOperation;
    }
}
