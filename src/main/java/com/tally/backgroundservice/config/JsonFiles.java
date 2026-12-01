package com.tally.backgroundservice.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Shared helper for writing JSON config files safely.
 *
 * Safe write = write to a temporary file first, then move it over the real file.
 * If the app or PC stops half-way, the real file is never left half-written.
 */
final class JsonFiles {

    /** One shared mapper. INDENT_OUTPUT makes the files readable in Notepad. */
    static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private JsonFiles() {
        // Utility class: no objects needed.
    }

    /**
     * Writes the object as JSON to the target file.
     * If the target already exists, its old content is copied to "<name>.bak" first.
     */
    static void writeSafely(Path target, Object data) throws IOException {
        // Make sure the folder (for example "config") exists.
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        // 1. Keep a backup of the current good file.
        if (Files.exists(target)) {
            Path backup = target.resolveSibling(target.getFileName() + ".bak");
            Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
        }

        // 2. Write the new content to a temporary file.
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        MAPPER.writeValue(temp.toFile(), data);

        // 3. Replace the real file with the temporary one.
        try {
            Files.move(temp, target,
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            // Some drives do not support atomic move; a normal replace is fine then.
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
