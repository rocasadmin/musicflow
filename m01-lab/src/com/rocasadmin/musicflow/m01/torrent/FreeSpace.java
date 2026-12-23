package com.rocasadmin.musicflow.m01.torrent;

import java.nio.file.Path;

public interface FreeSpace {
    long usableBytes(Path root);
}
