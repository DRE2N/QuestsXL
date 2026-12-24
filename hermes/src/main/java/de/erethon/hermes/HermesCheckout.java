package de.erethon.hermes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Working copies of content files. The original is kept next to every copy, so that publishing can tell whether
 * somebody else changed the live file in the meantime.
 */
final class HermesCheckout {

    enum State {UNCHANGED, READY, CONFLICT}

    private final Path live;
    private final Path copies;
    private final Path originals;

    HermesCheckout(Path live, Path folder) {
        this.live = live.toAbsolutePath().normalize();
        this.copies = folder.resolve("files").toAbsolutePath().normalize();
        this.originals = folder.resolve("originals").toAbsolutePath().normalize();
    }

    Path live(String path) {
        return inside(live, path);
    }

    Path copy(String path) {
        return inside(copies, path);
    }

    /** Creates a fresh copy. A file that doesn't exist yet is checked out empty. */
    void checkout(String path) throws IOException {
        Path source = live(path);
        Path copy = copy(path);
        Path original = inside(originals, path);
        Files.createDirectories(copy.getParent());
        Files.createDirectories(original.getParent());
        if (Files.exists(source)) {
            byte[] content = Files.readAllBytes(source);
            Files.write(original, content);
            Files.write(copy, content);
        } else {
            Files.deleteIfExists(original);
            Files.writeString(copy, "");
        }
    }

    boolean isEdited(String path) throws IOException {
        Path copy = copy(path);
        return Files.exists(copy) && !sameContent(copy, inside(originals, path));
    }

    State state(String path) throws IOException {
        if (!isEdited(path)) return State.UNCHANGED;
        return sameContent(live(path), inside(originals, path)) ? State.READY : State.CONFLICT;
    }

    void discard(String path) throws IOException {
        Files.deleteIfExists(copy(path));
        Files.deleteIfExists(inside(originals, path));
    }

    List<String> list() throws IOException {
        if (!Files.isDirectory(copies)) return List.of();
        try (Stream<Path> files = Files.walk(copies)) {
            return files.filter(Files::isRegularFile).map(file -> copies.relativize(file).toString().replace('\\', '/')).sorted().toList();
        }
    }

    private static boolean sameContent(Path first, Path second) throws IOException {
        byte[] a = Files.exists(first) ? Files.readAllBytes(first) : new byte[0];
        byte[] b = Files.exists(second) ? Files.readAllBytes(second) : new byte[0];
        return java.util.Arrays.equals(a, b);
    }

    private static Path inside(Path root, String path) {
        Path target = root.resolve(path.replace('\\', '/')).normalize();
        if (!target.startsWith(root) || target.equals(root)) {
            throw new IllegalArgumentException("Path is outside of the plugins folder: " + path);
        }
        return target;
    }
}
