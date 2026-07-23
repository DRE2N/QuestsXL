package de.erethon.questsxl.content;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Temporarily swaps the source files represented by compiled snapshots.
 * Files outside either snapshot are deliberately left alone.
 */
public final class ContentSnapshotFiles {

    private ContentSnapshotFiles() {
    }

    public static void replace(Path root, ContentSnapshot current, ContentSnapshot replacement) throws IOException {
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Map<Path, String> currentFiles = files(normalizedRoot, current);
        Map<Path, String> replacementFiles = files(normalizedRoot, replacement);

        for (Path path : currentFiles.keySet()) {
            if (!replacementFiles.containsKey(path)) Files.deleteIfExists(path);
        }
        for (Map.Entry<Path, String> entry : replacementFiles.entrySet()) {
            writeAtomically(entry.getKey(), entry.getValue());
        }
    }

    private static Map<Path, String> files(Path root, ContentSnapshot snapshot) throws IOException {
        Map<Path, String> result = new LinkedHashMap<>();
        for (CompiledContent document : snapshot.documents()) {
            Path path = root.resolve(document.source().path()).normalize();
            if (!path.startsWith(root)) {
                throw new IOException("Content source escapes the data directory: " + document.source().path());
            }
            result.put(path, document.source().yaml());
        }
        return result;
    }

    private static void writeAtomically(Path target, String content) throws IOException {
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".qxl.tmp");
        try {
            Files.writeString(temporary, content, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
