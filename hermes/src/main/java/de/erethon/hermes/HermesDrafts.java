package de.erethon.hermes;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;

/**
 * Unpublished versions of content files. There is one draft per file for the whole team, so every draft knows who saved
 * it and on which published version it is based.
 */
final class HermesDrafts {

    /** The version of something that doesn't exist. */
    static final String MISSING = "";
    private static final String INFO_FOLDER = ".info";
    private static final Gson GSON = new Gson();

    /**
     * @param version changes with the text
     * @param baseVersion the published version the author started from, null for drafts from before that was recorded
     */
    record Draft(String type, String path, String yaml, String version, String author, String baseVersion, String updatedAt) {
    }

    private record Info(String path, String author, String baseVersion) {
    }

    private final Path root;

    HermesDrafts(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    static String version(String text) {
        if (text == null) return MISSING;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 10);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** @return the file below the draft folder, which is not necessarily the path of the content */
    Path file(String type, String relative) {
        Path allowed = root.resolve(type).normalize();
        Path target = allowed.resolve(relative).normalize();
        if (!target.startsWith(allowed) || target.equals(allowed)) {
            throw new IllegalArgumentException("Invalid draft path");
        }
        return target;
    }

    /** @return null if there is no draft */
    synchronized Draft read(String type, String relative) throws IOException {
        Path file = file(type, relative);
        if (!Files.isRegularFile(file)) return null;
        String yaml = Files.readString(file, StandardCharsets.UTF_8);
        Info info = info(type, relative);
        return new Draft(type, info.path() == null ? relative : info.path(), yaml, version(yaml),
                info.author() == null ? "" : info.author(), info.baseVersion(),
                Files.getLastModifiedTime(file).toInstant().toString());
    }

    /**
     * @param knownVersion the draft the author has seen, or null to skip the check
     * @return the draft of somebody else that is in the way, null if this one was saved
     */
    synchronized Draft save(String type, String relative, String path, String yaml, String author, String baseVersion,
                            String knownVersion) throws IOException {
        Draft existing = read(type, relative);
        if (isUnseen(existing, yaml, knownVersion)) return existing;
        Path file = file(type, relative), info = infoFile(type, relative);
        Files.createDirectories(file.getParent());
        Files.createDirectories(info.getParent());
        write(info, info, GSON.toJson(new Info(path, author, baseVersion)));
        write(file, info, yaml);
        return null;
    }

    /**
     * Writes the whole text or nothing, also if the server stops meanwhile. The unfinished file is beside the infos,
     * because every file anywhere else counts as a draft.
     */
    private static void write(Path file, Path info, String text) throws IOException {
        Path part = info.resolveSibling(file.getFileName() + ".part");
        Files.writeString(part, text, StandardCharsets.UTF_8);
        MapUpdateStore.replace(part, file);
    }

    /** Whether writing the text would drop a draft that its author has not seen. */
    static boolean isUnseen(Draft existing, String yaml, String knownVersion) {
        return existing != null && knownVersion != null && !existing.version().equals(knownVersion)
                && !existing.version().equals(version(yaml));
    }

    synchronized boolean delete(String type, String relative) throws IOException {
        Files.deleteIfExists(infoFile(type, relative));
        return Files.deleteIfExists(file(type, relative));
    }

    synchronized void move(String type, String relative, String nextRelative, String nextPath) throws IOException {
        Draft draft = read(type, relative);
        if (draft == null) return;
        Path target = file(type, nextRelative), info = infoFile(type, nextRelative);
        Files.createDirectories(target.getParent());
        Files.createDirectories(info.getParent());
        write(info, info, GSON.toJson(new Info(nextPath, draft.author(), draft.baseVersion())));
        Files.move(file(type, relative), target, StandardCopyOption.REPLACE_EXISTING);
        Files.deleteIfExists(infoFile(type, relative));
    }

    /** @return all drafts, the latest first */
    synchronized List<Draft> list() throws IOException {
        if (!Files.isDirectory(root)) return List.of();
        List<Draft> drafts = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path relative = root.relativize(file);
                if (relative.getNameCount() < 2 || relative.startsWith(INFO_FOLDER)) continue;
                String type = relative.getName(0).toString();
                drafts.add(read(type, relative.subpath(1, relative.getNameCount()).toString().replace('\\', '/')));
            }
        }
        drafts.sort(Comparator.comparing(Draft::updatedAt).reversed());
        return drafts;
    }

    private Path infoFile(String type, String relative) {
        file(type, relative);
        return root.resolve(INFO_FOLDER).resolve(type).resolve(relative + ".json").normalize();
    }

    private Info info(String type, String relative) throws IOException {
        Path file = infoFile(type, relative);
        if (Files.isRegularFile(file)) {
            try {
                Info info = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Info.class);
                if (info != null) return info;
            } catch (JsonParseException ignored) {
                // The draft itself is still fine
            }
        }
        return new Info(null, null, null);
    }
}
