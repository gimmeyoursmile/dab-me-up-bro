package dev.dabmeupbro;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Copy preferences once; never overwrite a local config or modify the old installation. */
final class Upgrade {
    static void copyConfig(Path previous, Path target) throws IOException {
        if (Files.exists(target) || !Files.isRegularFile(previous)) return;
        Files.createDirectories(target.getParent());
        Files.copy(previous,target);
    }
}
