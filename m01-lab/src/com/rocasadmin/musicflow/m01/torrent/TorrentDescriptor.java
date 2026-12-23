package com.rocasadmin.musicflow.m01.torrent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Metadata-only torrent description. It deliberately carries no network
 * addresses or tracker credentials.
 */
public final class TorrentDescriptor {
    private final String id;
    private final String displayName;
    private final String source;
    private final List<TorrentFile> files;

    public TorrentDescriptor(String infoHash, String displayName, String source,
                             List<TorrentFile> files) {
        if (infoHash == null || infoHash.trim().isEmpty()) {
            throw new IllegalArgumentException("info hash is required");
        }
        if (displayName == null || displayName.trim().isEmpty()) {
            throw new IllegalArgumentException("display name is required");
        }
        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("at least one file is required");
        }
        Set<Integer> indexes = new HashSet<Integer>();
        for (TorrentFile file : files) {
            if (file == null || !indexes.add(file.index())) {
                throw new IllegalArgumentException("torrent file indexes must be unique");
            }
        }
        this.id = infoHash.trim().toLowerCase(Locale.ROOT);
        this.displayName = displayName;
        this.source = source == null ? "" : source;
        this.files = Collections.unmodifiableList(new ArrayList<TorrentFile>(files));
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String source() {
        return source;
    }

    public List<TorrentFile> files() {
        return files;
    }
}
