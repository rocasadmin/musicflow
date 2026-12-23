package com.rocasadmin.musicflow.m01.torrent;

public final class TorrentFile {
    private final int index;
    private final String relativePath;
    private final long size;

    public TorrentFile(int index, String relativePath, long size) {
        if (index < 0) {
            throw new IllegalArgumentException("file index must not be negative");
        }
        if (relativePath == null || relativePath.length() == 0) {
            throw new IllegalArgumentException("relative path is required");
        }
        if (size < 0) {
            throw new IllegalArgumentException("file size must not be negative");
        }
        this.index = index;
        this.relativePath = relativePath;
        this.size = size;
    }

    public int index() {
        return index;
    }

    public String relativePath() {
        return relativePath;
    }

    public long size() {
        return size;
    }
}
