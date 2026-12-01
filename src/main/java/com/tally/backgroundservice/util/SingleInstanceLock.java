package com.tally.backgroundservice.util;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Makes sure only ONE copy of the app runs on the server.
 *
 * Two copies would both launch Tally every 5 minutes and could open the same
 * company twice. The first copy locks a small file (app.lock); a second copy
 * cannot lock it and exits. The lock is released automatically when the app
 * closes or crashes, so it never stays "stuck".
 */
public final class SingleInstanceLock {

    // Kept in static fields so they are not garbage-collected (which would release the lock).
    private static FileChannel channel;
    private static FileLock lock;

    private SingleInstanceLock() {
        // Utility class: no objects needed.
    }

    /**
     * Tries to become the single running instance.
     *
     * @return true if this is the only copy, false if another copy is already running
     */
    public static synchronized boolean acquire(Path lockFile) {
        try {
            Path parent = lockFile.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            channel = FileChannel.open(lockFile,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            lock = channel.tryLock();
            return lock != null;              // null = somebody else holds the lock
        } catch (OverlappingFileLockException e) {
            return false;                     // lock already held inside this JVM
        } catch (IOException e) {
            // Could not even create the lock file. Do not block start-up because of that.
            System.err.println("Warning: single-instance lock unavailable: " + e.getMessage());
            return true;
        }
    }
}
