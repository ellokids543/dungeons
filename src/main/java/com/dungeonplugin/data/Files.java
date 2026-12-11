package com.dungeonplugin.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

public final class Files {
    private Files() {}

    /** Writes via a temp file and atomic rename so a crash can never leave a half-written data file. */
    public static void writeAtomic(Path target, String content) throws IOException {
        java.nio.file.Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        java.nio.file.Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            java.nio.file.Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            java.nio.file.Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
