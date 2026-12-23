package com.rocasadmin.musicflow.m01.torrent;

public final class TorrentException extends Exception {
    public enum Code {
        INVALID_REQUEST,
        CONSENT_REQUIRED,
        DUPLICATE,
        PATH_UNSAFE,
        TARGET_EXISTS,
        INSUFFICIENT_SPACE,
        QUEUE_CORRUPT,
        NOT_FOUND,
        WRONG_STATE,
        ENGINE_ERROR,
        STORAGE_ERROR
    }

    private final Code code;

    public TorrentException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public TorrentException(Code code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
