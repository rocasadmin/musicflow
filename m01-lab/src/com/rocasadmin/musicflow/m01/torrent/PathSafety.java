package com.rocasadmin.musicflow.m01.torrent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PathSafety {
    private PathSafety() {
    }

    static Path validateRoot(Path root) throws TorrentException {
        if (root == null || !Files.exists(root) || !Files.isDirectory(root)
                || Files.isSymbolicLink(root)) {
            throw new TorrentException(TorrentException.Code.PATH_UNSAFE,
                    "destination must be an existing, non-symlink directory");
        }
        return root.toAbsolutePath().normalize();
    }

    static void validateSelection(TorrentDescriptor descriptor, List<Integer> indexes,
                                  Path root) throws TorrentException {
        if (indexes == null || indexes.isEmpty()) {
            throw new TorrentException(TorrentException.Code.INVALID_REQUEST,
                    "select at least one file");
        }
        Set<Integer> selected = new HashSet<Integer>();
        Set<String> targets = new HashSet<String>();
        for (Integer index : indexes) {
            if (index == null || !selected.add(index)) {
                throw new TorrentException(TorrentException.Code.INVALID_REQUEST,
                        "file selection contains duplicates");
            }
            TorrentFile file = null;
            for (TorrentFile candidate : descriptor.files()) {
                if (candidate.index() == index.intValue()) {
                    file = candidate;
                    break;
                }
            }
            if (file == null) {
                throw new TorrentException(TorrentException.Code.INVALID_REQUEST,
                        "selected file is not in descriptor: " + index);
            }
            Path target = validateRelative(root, file.relativePath());
            if (!targets.add(target.normalize().toString())) {
                throw new TorrentException(TorrentException.Code.INVALID_REQUEST,
                        "selected files resolve to the same target");
            }
        }
    }

    static Path validateRelative(Path root, String relative) throws TorrentException {
        if (relative == null || relative.length() == 0 || relative.indexOf('\\') >= 0) {
            throw new TorrentException(TorrentException.Code.PATH_UNSAFE,
                    "unsafe torrent file path");
        }
        Path relativePath;
        try {
            relativePath = root.getFileSystem().getPath(relative);
        } catch (RuntimeException e) {
            throw new TorrentException(TorrentException.Code.PATH_UNSAFE,
                    "invalid torrent file path", e);
        }
        if (relativePath.isAbsolute() || relativePath.getNameCount() == 0) {
            throw new TorrentException(TorrentException.Code.PATH_UNSAFE,
                    "torrent file path must be relative");
        }
        for (Path part : relativePath) {
            String name = part.toString();
            if (name.equals(".") || name.equals("..") || name.length() == 0) {
                throw new TorrentException(TorrentException.Code.PATH_UNSAFE,
                        "torrent file path contains traversal");
            }
        }
        Path rootAbsolute = root.toAbsolutePath().normalize();
        Path target = rootAbsolute.resolve(relativePath).normalize();
        if (!target.startsWith(rootAbsolute) || target.equals(rootAbsolute)) {
            throw new TorrentException(TorrentException.Code.PATH_UNSAFE,
                    "torrent file path escapes destination");
        }
        Path current = rootAbsolute;
        Path remainder = rootAbsolute.relativize(target);
        for (Path part : remainder) {
            current = current.resolve(part);
            try {
                if (Files.exists(current, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                        && Files.isSymbolicLink(current)) {
                    throw new TorrentException(TorrentException.Code.PATH_UNSAFE,
                            "symlink in torrent target path: " + current);
                }
            } catch (SecurityException e) {
                throw new TorrentException(TorrentException.Code.PATH_UNSAFE,
                        "cannot safely inspect torrent target", e);
            }
        }
        return target;
    }

    static void requireTargetsAbsent(TorrentDescriptor descriptor, List<Integer> indexes,
                                     Path root) throws TorrentException {
        for (Integer index : indexes) {
            for (TorrentFile file : descriptor.files()) {
                if (file.index() == index.intValue()) {
                    Path target = validateRelative(root, file.relativePath());
                    try {
                        if (Files.exists(target, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                            throw new TorrentException(TorrentException.Code.TARGET_EXISTS,
                                    "refusing to overwrite: " + target);
                        }
                    } catch (SecurityException e) {
                        throw new TorrentException(TorrentException.Code.PATH_UNSAFE,
                                "cannot safely inspect torrent target", e);
                    }
                    break;
                }
            }
        }
    }
}
